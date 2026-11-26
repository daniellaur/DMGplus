package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.PlayerDoll;
import github.daniellaur.dmgplus.client.microgame.Sfx;
import github.daniellaur.dmgplus.client.microgame.TeamLink;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;

/**
 * Team game: Strip Mine. Tunnel down through a deep cross-section of the world (WASD / arrows,
 * hold to keep digging) and score the ores you break: the deeper, the richer - coal and copper
 * near the top, gold, lapis and diamonds in the deepslate, emeralds and ancient debris at the
 * bottom. Open shafts let you drop down fast; you can climb back up your own tunnels.
 *
 * Your pickaxe upgrades as you score (iron, diamond, netherite), so every block takes fewer
 * hits. Watch out: gravel falls on you when you dig under it, lava flows into tunnels you open
 * next to it (touch it and you're thrown back to the surface), and TNT blocks you hit blow up
 * after a short fuse - collecting every ore in the blast, as long as you're not in it.
 * Each player mines their own copy of the same world; the team's result is their average score.
 */
public final class BigDigGame implements Microgame {

    public static final int COLS = 15;
    public static final int ROWS = 60;
    public static final float TILE = 16;
    public static final int START_COL = 7;
    public static final int START_ROW = 0;
    /** Ticks between digs/steps while a direction is held. */
    public static final int ACTION_TICKS = 3;
    private static final int VIEW_ROWS = 11;
    private static final int FALL_TICKS = 2;
    private static final int BURN_TICKS = 30;
    private static final int GRAVEL_STUN_TICKS = 16;
    private static final int LAVA_FLOW_TICKS = 14;
    private static final int TNT_FUSE_TICKS = 30;
    private static final int TNT_RADIUS = 2;
    private static final float GRID_X = (TeamPanel.PLAY_W - COLS * TILE) / 2f;

    /** Pickaxe tiers: unlocked at a score, each takes this many hits off every block. */
    private static final String[] PICK = {"item/stone_pickaxe", "item/iron_pickaxe", "item/diamond_pickaxe", "item/netherite_pickaxe"};
    private static final String[] PICK_NAME = {"STONE", "IRON PICKAXE!", "DIAMOND PICKAXE!", "NETHERITE PICKAXE!"};
    private static final int[] PICK_AT = {0, 25, 80, 180};

    public enum Tile {
        AIR(0, 0, null),
        GRASS(1, 0, "grass_block_side"),
        DIRT(1, 0, "dirt"),
        STONE(2, 0, "stone"),
        GRAVEL(1, 0, "gravel"),
        DEEPSLATE(3, 0, "deepslate"),
        TNT(1, 0, "tnt_side"),
        COAL(2, 1, "coal_ore"),
        COPPER(2, 1, "copper_ore"),
        IRON(2, 2, "iron_ore"),
        GOLD(3, 3, "gold_ore"),
        DEEP_IRON(3, 2, "deepslate_iron_ore"),
        DEEP_REDSTONE(3, 2, "deepslate_redstone_ore"),
        DEEP_LAPIS(3, 3, "deepslate_lapis_ore"),
        DEEP_GOLD(3, 3, "deepslate_gold_ore"),
        DIAMOND(4, 6, "deepslate_diamond_ore"),
        EMERALD(4, 8, "deepslate_emerald_ore"),
        DEBRIS(6, 12, "ancient_debris_side"),
        LAVA(0, 0, "lava_still"),
        BEDROCK(0, 0, "bedrock");

        public final int hardness;
        public final int value;
        final String texture;

        Tile(int hardness, int value, String texture) {
            this.hardness = hardness;
            this.value = value;
            this.texture = texture;
        }

        public boolean diggable() {
            return hardness > 0;
        }
    }

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    private final Tile[][] grid = new Tile[ROWS][COLS];
    private final int[][] damage = new int[ROWS][COLS];
    /** How many more tiles each lava tile may still flow into. */
    private final int[][] lavaFlow = new int[ROWS][COLS];
    /** Remaining fuse of lit TNT (0 = not lit). */
    private final int[][] fuse = new int[ROWS][COLS];
    /** Ladders left behind where you climbed: you don't fall while standing on one. */
    private final boolean[][] ladder = new boolean[ROWS][COLS];
    private final Particles particles = new Particles(0.3f);
    private final List<Popup> popups = new ArrayList<>();
    private TeamLink team;
    private Consumer<Sfx> sound;
    private int col = START_COL, row = START_ROW;
    private float drawX, drawY, prevDrawX, prevDrawY;
    private float camera, prevCamera;
    private int facingX = 1;
    private int cooldown;
    private int fallTimer;
    private int swing = 10;
    private int burn;
    private int stun;
    private int ticks;
    private int score;
    private int tier;
    private int deepest;
    private float lavaFrame;

    @Override public String instruction() { return "MINE ORES!"; }
    @Override public String[] controls() { return new String[]{"W", "A", "S", "D"}; }
    @Override public int accentColor() { return 0xFF3A8FA8; }
    @Override public boolean teamGame() { return true; }
    @Override public void attachTeam(TeamLink link) { this.team = link; }

    @Override
    public String[] howTo() {
        return new String[]{
                "Dig with WASD - deeper ores are worth much more.",
                "Your pickaxe upgrades as you score. Hit TNT to blast ores free.",
                "Gravel falls, lava flows: don't get caught!",
        };
    }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        generate(new Random(seed));
        drawX = prevDrawX = col;
        drawY = prevDrawY = row;
    }

    // ---------------------------------------------------------------- world

    private void generate(Random random) {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                grid[r][c] = tileFor(r, random);
            }
        }
        // Lava pools from the deepslate down, more and bigger the deeper.
        int pools = 10 + random.nextInt(4);
        for (int i = 0; i < pools; i++) {
            int r = 18 + random.nextInt(ROWS - 20);
            int c = random.nextInt(COLS);
            int size = r > 40 ? 3 : 2;
            for (int k = 0; k < size; k++) {
                int cc = Math.min(COLS - 1, c + k);
                if (grid[r][cc] == Tile.BEDROCK) continue;
                grid[r][cc] = Tile.LAVA;
                lavaFlow[r][cc] = r > 40 ? 3 : 2;
            }
        }
        // Gravel pockets and TNT: TNT sits in ore-rich spots, worth blowing up.
        for (int i = 0; i < 26; i++) {
            int r = 3 + random.nextInt(ROWS - 6);
            int c = random.nextInt(COLS);
            if (grid[r][c] == Tile.STONE || grid[r][c] == Tile.DIRT) grid[r][c] = Tile.GRAVEL;
        }
        for (int i = 0; i < 9; i++) {
            int r = 8 + random.nextInt(ROWS - 12);
            int c = 1 + random.nextInt(COLS - 2);
            grid[r][c] = Tile.TNT;
            // Seed a cluster of ore around it.
            for (int k = 0; k < 4; k++) {
                int rr = r + random.nextInt(5) - 2, cc = c + random.nextInt(5) - 2;
                if (rr < 3 || rr >= ROWS - 1 || cc < 0 || cc >= COLS) continue;
                if (grid[rr][cc] == Tile.STONE || grid[rr][cc] == Tile.DEEPSLATE) grid[rr][cc] = oreFor(rr, random);
            }
        }
        // The shaft you start in.
        grid[START_ROW][START_COL] = Tile.AIR;
    }

    private static Tile tileFor(int r, Random random) {
        float roll = random.nextFloat();
        if (r == 0) return Tile.AIR;
        if (r == 1) return Tile.GRASS;
        if (r == ROWS - 1) return Tile.BEDROCK;
        if (r <= 4) return roll < 0.65f ? Tile.DIRT : (roll < 0.9f ? Tile.STONE : Tile.COAL);
        float oreChance = r < 18 ? 0.14f : r < 40 ? 0.14f : 0.16f;
        if (roll < oreChance) return oreFor(r, random);
        return r < 18 ? Tile.STONE : Tile.DEEPSLATE;
    }

    private static Tile oreFor(int r, Random random) {
        float roll = random.nextFloat();
        if (r < 18) {
            if (roll < 0.40f) return Tile.COAL;
            if (roll < 0.65f) return Tile.COPPER;
            if (roll < 0.90f) return Tile.IRON;
            return Tile.GOLD;
        }
        if (r < 40) {
            if (roll < 0.25f) return Tile.DEEP_IRON;
            if (roll < 0.50f) return Tile.DEEP_REDSTONE;
            if (roll < 0.70f) return Tile.DEEP_LAPIS;
            if (roll < 0.88f) return Tile.DEEP_GOLD;
            return Tile.DIAMOND;
        }
        if (roll < 0.25f) return Tile.DEEP_GOLD;
        if (roll < 0.40f) return Tile.DEEP_LAPIS;
        if (roll < 0.70f) return Tile.DIAMOND;
        if (roll < 0.88f) return Tile.EMERALD;
        return Tile.DEBRIS;
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        lavaFrame += 0.5f;
        prevDrawX = drawX;
        prevDrawY = drawY;
        prevCamera = camera;
        drawX += (col - drawX) * 0.5f;
        drawY += (row - drawY) * 0.5f;
        float targetCamera = Math.clamp(row - 4, 0, ROWS - VIEW_ROWS);
        camera += (targetCamera - camera) * 0.2f;
        if (swing < 10) swing++;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 22) popups.remove(i);
        }
        if (!playing) return;

        ticks++;
        if (ticks % LAVA_FLOW_TICKS == 0) flowLava();
        tickTnt();
        if (ticks % 4 == 0) dropGravel();

        if (burn > 0) {
            if (--burn == 0) {
                col = START_COL;
                row = START_ROW;
                drawX = prevDrawX = col;
                drawY = prevDrawY = row;
            }
            return;
        }
        if (stun > 0) {
            stun--;
            return;
        }

        int dx = (input.right() ? 1 : 0) - (input.left() ? 1 : 0);
        int dy = (input.down() ? 1 : 0) - (input.up() ? 1 : 0);
        if (dx != 0 && dy != 0) dy = 0; // one axis at a time

        // Gravity: drop through open shafts unless you're climbing or on a ladder.
        if (dy >= 0 && !ladder[row][col] && row + 1 < ROWS && grid[row + 1][col] == Tile.AIR) {
            if (++fallTimer >= FALL_TICKS) {
                fallTimer = 0;
                row++;
                trackDepth();
            }
            if (dx == 0) return;
        } else {
            fallTimer = 0;
        }

        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (dx != 0 || dy != 0) {
            act(dx, dy);
            cooldown = ACTION_TICKS - 1;
        }
    }

    /** One step or one pickaxe hit toward (dx, dy). */
    private void act(int dx, int dy) {
        if (dx != 0) facingX = dx;
        int c = col + dx, r = row + dy;
        if (c < 0 || c >= COLS || r < 0 || r >= ROWS) return;
        Tile tile = grid[r][c];
        switch (tile) {
            case AIR -> {
                if (dy < 0) {
                    // Climbing leaves a ladder, so you can tunnel sideways from up there.
                    ladder[row][col] = true;
                    ladder[r][c] = true;
                }
                col = c;
                row = r;
                trackDepth();
            }
            case LAVA -> burn(c, r);
            case BEDROCK -> sound.accept(Sfx.WRONG);
            case TNT -> lightTnt(c, r);
            default -> hit(c, r, tile);
        }
    }

    private void trackDepth() {
        deepest = Math.max(deepest, row);
    }

    private int hitsFor(Tile tile) {
        int bonus = tier >= 3 ? 3 : tier >= 2 ? 2 : tier >= 1 ? 1 : 0;
        return Math.max(1, tile.hardness - bonus);
    }

    private void hit(int c, int r, Tile tile) {
        swing = 0;
        damage[r][c]++;
        float px = GRID_X + c * TILE + TILE / 2, py = r * TILE + TILE / 2;
        particles.burstTexture(px, py, 3, 2f, "block/" + tile.texture, 2.5f, 8);
        if (damage[r][c] < hitsFor(tile)) {
            sound.accept(tile.hardness >= 4 ? Sfx.DIG_HARD : Sfx.DIG);
            return;
        }
        breakTile(c, r, true);
    }

    /** Breaks a tile (pickaxe or blast) and scores it if it's an ore. */
    private void breakTile(int c, int r, boolean byHand) {
        Tile tile = grid[r][c];
        if (!tile.diggable() || tile == Tile.TNT) return;
        grid[r][c] = Tile.AIR;
        damage[r][c] = 0;
        float px = GRID_X + c * TILE + TILE / 2, py = r * TILE + TILE / 2;
        particles.breakBlock(px - TILE / 2, py - TILE / 2, TILE, "block/" + tile.texture, byHand ? 10 : 6);
        if (tile.value > 0) {
            score += tile.value;
            popups.add(new Popup("+" + tile.value, px, py - 6, tile.value >= 8 ? 0xFF55FF55 : tile.value >= 6 ? 0xFF55FFFF : 0xFFFFFF55, new int[1]));
            if (byHand) sound.accept(tile.value >= 6 ? Sfx.XP : Sfx.BREAK);
            checkUpgrade();
        } else if (byHand) {
            sound.accept(Sfx.BREAK);
        }
    }

    private void checkUpgrade() {
        while (tier + 1 < PICK_AT.length && score >= PICK_AT[tier + 1]) {
            tier++;
            popups.add(new Popup(PICK_NAME[tier], GRID_X + col * TILE + TILE / 2, row * TILE - 10, 0xFFFFAA00, new int[1]));
            sound.accept(Sfx.WIN);
        }
    }

    private void burn(int c, int r) {
        burn = BURN_TICKS;
        col = c;
        row = r;
        float px = GRID_X + c * TILE + TILE / 2, py = r * TILE + TILE / 2;
        particles.burst(px, py, 14, 3f, new int[]{0xFFFF8A1E, 0xFFFFD040, 0xFF505050}, 2.5f, 14);
        popups.add(new Popup("Ouch!", px, py - 8, 0xFFFF5555, new int[1]));
        sound.accept(Sfx.HURT);
        sound.accept(Sfx.LAVA);
    }

    // ---------------------------------------------------------------- hazards

    private void lightTnt(int c, int r) {
        if (fuse[r][c] > 0) return;
        fuse[r][c] = TNT_FUSE_TICKS;
        swing = 0;
        sound.accept(Sfx.CREEPER_FUSE);
    }

    private void tickTnt() {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (fuse[r][c] > 0 && --fuse[r][c] == 0) explode(c, r);
            }
        }
    }

    /** TNT blast: breaks everything in range (ores score!), lights other TNT, hurts you if you're close. */
    private void explode(int c, int r) {
        grid[r][c] = Tile.AIR;
        float px = GRID_X + c * TILE + TILE / 2, py = r * TILE + TILE / 2;
        particles.burst(px, py, 30, 6f, new int[]{0xFFFFFFFF, 0xFFB0B0B0, 0xFF606060, 0xFFFF8A1E}, 4f, 18);
        sound.accept(Sfx.EXPLODE);
        int before = score;
        for (int dr = -TNT_RADIUS; dr <= TNT_RADIUS; dr++) {
            for (int dc = -TNT_RADIUS; dc <= TNT_RADIUS; dc++) {
                if (dr * dr + dc * dc > TNT_RADIUS * TNT_RADIUS + 1) continue;
                int rr = r + dr, cc = c + dc;
                if (rr < 1 || rr >= ROWS || cc < 0 || cc >= COLS) continue;
                if (grid[rr][cc] == Tile.TNT && fuse[rr][cc] == 0) fuse[rr][cc] = 6;
                else breakTile(cc, rr, false);
            }
        }
        if (score > before) {
            popups.add(new Popup("BLAST +" + (score - before), px, py - 14, 0xFFFFAA00, new int[1]));
            sound.accept(Sfx.XP);
        }
        if (burn == 0 && Math.abs(col - c) <= TNT_RADIUS && Math.abs(row - r) <= TNT_RADIUS) {
            stun = BURN_TICKS;
            popups.add(new Popup("Boom!", GRID_X + col * TILE + 8, row * TILE - 6, 0xFFFF5555, new int[1]));
            sound.accept(Sfx.HURT);
        }
    }

    /** Gravel with nothing under it falls a tile; landing on you stuns you briefly. */
    private void dropGravel() {
        for (int r = ROWS - 2; r >= 1; r--) {
            for (int c = 0; c < COLS; c++) {
                if (grid[r][c] != Tile.GRAVEL || grid[r + 1][c] != Tile.AIR) continue;
                boolean onPlayer = c == col && r + 1 == row;
                if (onPlayer) {
                    grid[r][c] = Tile.AIR;
                    stun = Math.max(stun, GRAVEL_STUN_TICKS);
                    particles.burstTexture(GRID_X + c * TILE + 8, row * TILE + 4, 10, 2.5f, "block/gravel", 3f, 10);
                    popups.add(new Popup("Bonk!", GRID_X + c * TILE + 8, row * TILE - 6, 0xFFFFFFFF, new int[1]));
                    sound.accept(Sfx.LAND_GRAVEL);
                } else {
                    grid[r][c] = Tile.AIR;
                    grid[r + 1][c] = Tile.GRAVEL;
                }
            }
        }
    }

    /** Lava next to a dug-out tile flows into it (a few tiles per pool at most). */
    private void flowLava() {
        List<int[]> spread = new ArrayList<>();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (grid[r][c] != Tile.LAVA || lavaFlow[r][c] <= 0) continue;
                int[][] dirs = {{0, 1}, {-1, 0}, {1, 0}};
                for (int[] d : dirs) {
                    int nc = c + d[0], nr = r + d[1];
                    if (nc < 0 || nc >= COLS || nr < 1 || nr >= ROWS) continue;
                    if (grid[nr][nc] == Tile.AIR) {
                        spread.add(new int[]{nc, nr, lavaFlow[r][c] - 1});
                        break;
                    }
                }
            }
        }
        for (int[] s : spread) {
            if (grid[s[1]][s[0]] != Tile.AIR) continue;
            grid[s[1]][s[0]] = Tile.LAVA;
            lavaFlow[s[1]][s[0]] = s[2];
            if (burn == 0 && s[0] == col && s[1] == row) burn(col, row);
        }
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float w = TeamPanel.PLAY_W;
        float cam = Draw.lerp(partial, prevCamera, camera) * TILE;
        Draw.rect(p, 0, 0, w, CANVAS_H, 0xFF141414);
        if (cam < TILE * 2) Draw.gradient(p, 0, -cam, w, TILE * 1.6f, 0xFF6C9BF5, 0xFFB7D3FF);

        p.push();
        p.translate(0, -cam);
        int first = Math.max(0, (int) (cam / TILE) - 1);
        int last = Math.min(ROWS - 1, first + VIEW_ROWS + 2);
        int frame = (int) (lavaFrame % 20);
        boolean blink = (ticks / 3) % 2 == 0;
        for (int r = first; r <= last; r++) {
            for (int c = 0; c < COLS; c++) {
                float x = GRID_X + c * TILE, y = r * TILE;
                Tile t = grid[r][c];
                if (t == Tile.AIR) {
                    if (r >= 1) Draw.block(p, r >= 18 ? "deepslate" : "stone", x, y, TILE, 0xFF3A3A3A);
                    if (ladder[r][c]) Draw.block(p, "ladder", x, y, TILE);
                    continue;
                }
                if (t == Tile.LAVA) {
                    p.texture("block/lava_still", x, y, TILE, TILE, 0, frame * 16, 16, 16, 16, 320, Draw.WHITE);
                    continue;
                }
                boolean lit = t == Tile.TNT && fuse[r][c] > 0;
                Draw.block(p, t.texture, x, y, TILE, lit && blink ? 0xFFFFFFFF : lit ? 0xFFFFB0B0 : Draw.WHITE);
                if (lit && blink) Draw.rect(p, x, y, TILE, TILE, 0x70FFFFFF);
                if (damage[r][c] > 0) {
                    int stage = Math.min(9, damage[r][c] * 10 / hitsFor(t));
                    p.texture("block/destroy_stage_" + stage, x, y, TILE, TILE, 0, 0, 16, 16, 16, 16, 0xB0000000);
                }
            }
        }
        renderPlayer(p, partial);
        particles.render(p, partial);
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.8f, Draw.fade(pop.color(), 1.6f - t / 14f));
        }
        p.pop();

        // Depth gauge and current pickaxe.
        Draw.rect(p, 2, 2, 46, 14, 0xA0000000);
        Draw.icon(p, PICK[tier], 4, 3, 12);
        Draw.text(p, "-" + row + "m", 18, 5, row >= 40 ? 0xFF55FF55 : row >= 18 ? 0xFF55FFFF : 0xFFFFFFFF);

        TeamPanel.render(p, team.board());
    }

    private void renderPlayer(Painter p, float partial) {
        float cx = GRID_X + (Draw.lerp(partial, prevDrawX, drawX) + 0.5f) * TILE;
        float feet = (Draw.lerp(partial, prevDrawY, drawY) + 1) * TILE - 0.5f;
        boolean burning = burn > 0;
        if (burning && (burn / 3) % 2 == 0) return; // blink while burnt
        float t = Math.min(1, (swing + partial) / 4f);
        float arm = swing >= 4 ? 0.8f : Draw.lerp(Draw.easeOutCubic(t), 2.6f, 0.6f);
        int tint = burning ? 0xFFFF9050 : stun > 0 ? 0xFFFFC0C0 : Draw.WHITE;
        PlayerDoll.draw(p, cx, feet, 0.5f, facingX > 0, 0, arm, -0.2f, PICK[tier], tint);
    }

    // ---------------------------------------------------------------- simulator access

    public Tile tile(int c, int r) { return grid[r][c]; }
    public int col() { return col; }
    public int row() { return row; }
    public boolean busy() { return burn > 0 || stun > 0; }

    @Override public int score() { return score; }
}
