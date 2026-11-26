package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.Sfx;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Solo game "Creeper Sweeper": minesweeper on a grass field with creepers hiding under some of
 * the grass blocks. Left click digs a block and shows how many creepers are next to it (an empty
 * patch digs out its whole area), right click puts a torch on a block you think hides a creeper,
 * and left clicking a number whose torches are all placed digs its other neighbours at once.
 * A shovel marks a guaranteed empty spot to start, and the first dig of a board is always safe.
 *
 * Clearing a board pays a big bonus and brings a bigger board with more creepers. Digging up a
 * creeper blows that board up (the blocks already dug still count) and a fresh board of the same
 * size follows after a short pause. Boards come from the round seed, so everyone gets the same ones.
 *
 * Scoring: 1 point per grass block dug, plus 10 + 2 per creeper for each cleared board.
 */
public final class SweeperGame implements Microgame {

    /** Board sizes by level: columns, rows. */
    private static final int[][] SIZES = {{9, 6}, {11, 7}, {13, 8}, {15, 9}, {16, 10}};
    private static final int HIDDEN = 0, DUG = 1, FLAGGED = 2;
    private static final int FUSE_TICKS = 12;
    private static final int BOOM_TICKS = 34;
    private static final int CLEAR_TICKS = 26;
    private static final int SLIDE_TICKS = 8;
    private static final float TOP = 17;
    private static final int GRASS_TINT = 0xFF8ACF63;
    private static final int FIELD_TINT = 0xFF4F8A3B;
    private static final int[] NUMBER_COLORS = {
            0, 0xFF5555FF, 0xFF55FF55, 0xFFFF5555, 0xFFFF55FF, 0xFFFFAA00, 0xFF55FFFF, 0xFFFFFF55, 0xFFFFFFFF};

    public enum Phase { PLAY, FUSE, BOOM, CLEARED, SLIDE }

    private record Popup(String text, float x, float y, int color, float scale, int[] age) {
    }

    private long seed;
    private float speed;
    private Consumer<Sfx> sound;
    private final Particles particles = new Particles(0.25f);
    private final List<Popup> popups = new ArrayList<>();
    private final Random cosmetic = new Random();
    private float[][] decor; // flowers around the board: x, y, kind

    private int level;
    private int boardNumber;
    private int cols, rows, mineCount;
    private boolean[][] mine;
    private int[][] adjacent;
    private int[][] state;
    private int[][] dugAt;
    private int startCol, startRow;
    private boolean firstDig;
    private int safeLeft;
    private int boomCol = -1, boomRow = -1;
    private float tile, boardX, boardY;

    private Phase phase = Phase.PLAY;
    private int phaseTicks;
    private int ticks;
    private int score;
    private int boardsCleared;
    private int shake;
    private float mouseX = -100, mouseY = -100;

    @Override public String instruction() { return "CREEPER SWEEPER!"; }
    @Override public String[] controls() { return new String[]{"LEFT: DIG", "RIGHT: TORCH"}; }
    @Override public String[] howTo() {
        return new String[]{"Numbers count the creepers next to a block.", "Dig every safe block to clear the field!"};
    }
    @Override public int accentColor() { return 0xFF3E8E2F; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.seed = seed;
        this.speed = Math.max(1f, Math.min(2.5f, speed));
        this.sound = sound;
        Random r = new Random(seed ^ 0x5EED);
        decor = new float[40][];
        for (int i = 0; i < decor.length; i++) {
            decor[i] = new float[]{r.nextFloat() * CANVAS_W, TOP + r.nextFloat() * (CANVAS_H - TOP), r.nextInt(6)};
        }
        newBoard();
    }

    // ---------------------------------------------------------------- boards

    private void newBoard() {
        int[] size = SIZES[Math.min(level, SIZES.length - 1)];
        cols = size[0];
        rows = size[1];
        float density = 0.12f + 0.012f * level + 0.02f * (speed - 1.5f);
        mineCount = Math.round(cols * rows * density);
        // Same boards for everyone: board k at level L always comes out the same.
        Random r = new Random(seed * 31 + boardNumber * 1_000_003L + level * 7919L);
        mine = new boolean[rows][cols];
        adjacent = new int[rows][cols];
        state = new int[rows][cols];
        dugAt = new int[rows][cols];
        startCol = cols / 2 - 1 + r.nextInt(3);
        startRow = rows / 2 - 1 + r.nextInt(2);
        int placed = 0;
        while (placed < mineCount) {
            int c = r.nextInt(cols), rr = r.nextInt(rows);
            if (mine[rr][c] || (Math.abs(c - startCol) <= 1 && Math.abs(rr - startRow) <= 1)) continue;
            mine[rr][c] = true;
            placed++;
        }
        countAdjacent();
        safeLeft = cols * rows - mineCount;
        firstDig = true;
        boomCol = boomRow = -1;
        tile = Math.min(20, Math.min((float) Math.floor(304f / cols), (float) Math.floor((CANVAS_H - TOP - 4) / rows)));
        boardX = Math.round((CANVAS_W - cols * tile) / 2f);
        boardY = Math.round(TOP + (CANVAS_H - TOP - rows * tile) / 2f);
        boardNumber++;
    }

    private void countAdjacent() {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int n = 0;
                for (int dr = -1; dr <= 1; dr++) {
                    for (int dc = -1; dc <= 1; dc++) {
                        int nr = r + dr, nc = c + dc;
                        if ((dr != 0 || dc != 0) && inside(nc, nr) && mine[nr][nc]) n++;
                    }
                }
                adjacent[r][c] = n;
            }
        }
    }

    private boolean inside(int c, int r) {
        return c >= 0 && r >= 0 && c < cols && r < rows;
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 24) popups.remove(i);
        }
        if (shake > 0) shake--;
        if (!playing) return;
        ticks++;
        phaseTicks++;
        switch (phase) {
            case FUSE -> {
                if (phaseTicks >= FUSE_TICKS) explode();
            }
            case BOOM -> {
                if (phaseTicks >= BOOM_TICKS) nextBoard();
            }
            case CLEARED -> {
                if (phaseTicks >= CLEAR_TICKS) {
                    level++;
                    nextBoard();
                }
            }
            case SLIDE -> {
                if (phaseTicks >= SLIDE_TICKS) setPhase(Phase.PLAY);
            }
            default -> {
            }
        }
    }

    private void setPhase(Phase p) {
        phase = p;
        phaseTicks = 0;
    }

    private void nextBoard() {
        newBoard();
        setPhase(Phase.SLIDE);
        sound.accept(Sfx.WHOOSH);
    }

    @Override
    public void mouseMoved(float x, float y) {
        mouseX = x;
        mouseY = y;
    }

    @Override
    public void mousePressed(float x, float y, boolean right) {
        mouseX = x;
        mouseY = y;
        if (phase != Phase.PLAY) return;
        int c = (int) Math.floor((x - boardX) / tile), r = (int) Math.floor((y - boardY) / tile);
        if (!inside(c, r)) return;
        if (right) toggleFlag(c, r);
        else if (state[r][c] == HIDDEN) dig(c, r);
        else if (state[r][c] == DUG && adjacent[r][c] > 0) chord(c, r);
    }

    private void toggleFlag(int c, int r) {
        if (state[r][c] == DUG) return;
        if (state[r][c] == FLAGGED) {
            state[r][c] = HIDDEN;
            sound.accept(Sfx.CLICK);
        } else {
            state[r][c] = FLAGGED;
            sound.accept(Sfx.PLACE);
            float cx = boardX + (c + 0.5f) * tile, cy = boardY + (r + 0.5f) * tile;
            particles.burst(cx, cy - tile * 0.2f, 4, 1.2f, new int[]{0xFFFFD040, 0xFFFF8A1E}, 1.5f, 8);
        }
    }

    /** Left click on a number with all its torches placed: dig all its other neighbours. */
    private void chord(int c, int r) {
        int flags = 0;
        List<int[]> toDig = new ArrayList<>();
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                int nc = c + dc, nr = r + dr;
                if (!inside(nc, nr)) continue;
                if (state[nr][nc] == FLAGGED) flags++;
                else if (state[nr][nc] == HIDDEN) toDig.add(new int[]{nc, nr});
            }
        }
        if (flags != adjacent[r][c] || toDig.isEmpty()) return;
        // A wrong torch means one of these is a creeper: that one goes off.
        for (int[] t : toDig) {
            if (mine[t[1]][t[0]]) {
                trigger(t[0], t[1]);
                return;
            }
        }
        int gained = 0;
        for (int[] t : toDig) gained += reveal(t[0], t[1]);
        afterDig(c, r, gained);
    }

    private void dig(int c, int r) {
        if (mine[r][c]) {
            if (firstDig) {
                moveMine(c, r);
            } else {
                trigger(c, r);
                return;
            }
        }
        firstDig = false;
        afterDig(c, r, reveal(c, r));
    }

    /** First dig of a board is never a creeper: it moves to the first free spot (same for everyone). */
    private void moveMine(int c, int r) {
        mine[r][c] = false;
        outer:
        for (int rr = 0; rr < rows; rr++) {
            for (int cc = 0; cc < cols; cc++) {
                boolean startZone = Math.abs(cc - startCol) <= 1 && Math.abs(rr - startRow) <= 1;
                if (!mine[rr][cc] && (cc != c || rr != r) && !startZone) {
                    mine[rr][cc] = true;
                    break outer;
                }
            }
        }
        countAdjacent();
    }

    /** Digs a tile (flood-filling empty areas); returns the number of tiles dug. */
    private int reveal(int c, int r) {
        int count = 0;
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{c, r, 0});
        while (!queue.isEmpty()) {
            int[] t = queue.poll();
            int tc = t[0], tr = t[1];
            if (!inside(tc, tr) || state[tr][tc] != HIDDEN || mine[tr][tc]) continue;
            state[tr][tc] = DUG;
            dugAt[tr][tc] = ticks + Math.min(10, t[2] / 2); // ripple outwards
            count++;
            if (adjacent[tr][tc] == 0) {
                for (int dr = -1; dr <= 1; dr++) {
                    for (int dc = -1; dc <= 1; dc++) {
                        if (dr != 0 || dc != 0) queue.add(new int[]{tc + dc, tr + dr, t[2] + 1});
                    }
                }
            }
        }
        return count;
    }

    private void afterDig(int c, int r, int gained) {
        if (gained <= 0) return;
        firstDig = false;
        safeLeft -= gained;
        score += gained;
        float cx = boardX + (c + 0.5f) * tile, cy = boardY + (r + 0.5f) * tile;
        particles.breakBlock(cx - tile / 2, cy - tile / 2, tile, "block/dirt", gained > 3 ? 10 : 6);
        popups.add(new Popup("+" + gained, cx, cy - 8, 0xFFFFFF55, gained >= 10 ? 1.4f : 1f, new int[1]));
        sound.accept(Sfx.JUMP);
        if (gained >= 4) sound.accept(Sfx.LAND_GRAVEL);
        if (safeLeft <= 0) clearBoard();
    }

    private void clearBoard() {
        int bonus = 10 + 2 * mineCount;
        score += bonus;
        boardsCleared++;
        // Torches on every creeper: they're defused.
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) if (mine[r][c]) state[r][c] = FLAGGED;
        popups.add(new Popup("CLEARED! +" + bonus, CANVAS_W / 2f, CANVAS_H / 2f, 0xFF7CFF6B, 1.8f, new int[1]));
        sound.accept(Sfx.XP);
        sound.accept(Sfx.ROCKET);
        for (int i = 0; i < 5; i++) {
            float fx = boardX + cosmetic.nextFloat() * cols * tile, fy = boardY + cosmetic.nextFloat() * rows * tile;
            particles.burst(fx, fy, 14, 3.5f, new int[]{0xFFFF5555, 0xFFFFFF55, 0xFF55FFFF, 0xFFFF55FF, 0xFF55FF55}, 2f, 16);
        }
        setPhase(Phase.CLEARED);
    }

    /** Dug up a creeper: it hisses, then blows. */
    private void trigger(int c, int r) {
        boomCol = c;
        boomRow = r;
        state[r][c] = DUG;
        sound.accept(Sfx.CREEPER_FUSE);
        setPhase(Phase.FUSE);
    }

    private void explode() {
        float cx = boardX + (boomCol + 0.5f) * tile, cy = boardY + (boomRow + 0.5f) * tile;
        sound.accept(Sfx.EXPLODE);
        shake = 10;
        particles.breakBlock(cx - tile * 1.5f, cy - tile * 1.5f, tile * 3, "block/dirt", 22);
        particles.burstTexture(cx, cy, 12, 4f, "block/coarse_dirt", 3f, 18);
        particles.burst(cx, cy, 24, 5f, new int[]{0xFFFFFFFF, 0xFFD0D0D0, 0xFF808080, 0xFF505050}, 3.5f, 20);
        // The blast digs a crater: neighbouring grass is blown away (no points for that).
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                int nc = boomCol + dc, nr = boomRow + dr;
                if (inside(nc, nr) && !mine[nr][nc] && state[nr][nc] != DUG) {
                    state[nr][nc] = DUG;
                    dugAt[nr][nc] = ticks;
                }
            }
        }
        popups.add(new Popup("BOOM!", cx, cy - 14, 0xFFFF5555, 1.8f, new int[1]));
        setPhase(Phase.BOOM);
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float now = ticks + partial;
        p.push();
        if (shake > 0) {
            float s = shake * 0.35f;
            p.translate((cosmetic.nextFloat() - 0.5f) * s * 2, (cosmetic.nextFloat() - 0.5f) * s * 2);
        }
        renderField(p);

        // The board slides in from the right when it's new.
        float slide = phase == Phase.SLIDE ? 1 - Draw.easeOutCubic((phaseTicks + partial) / SLIDE_TICKS) : 0;
        p.push();
        p.translate(slide * CANVAS_W, 0);
        renderBoard(p, now, partial);
        p.pop();

        particles.render(p, partial);
        p.pop();

        if (phase == Phase.BOOM && phaseTicks < 4) {
            p.fill(0, 0, CANVAS_W, CANVAS_H, Draw.withAlpha(0xFFFFFFFF, Math.round(160 * (1 - (phaseTicks + partial) / 4f))));
        }
        renderHeader(p);
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            float s = pop.scale() * (t < 4 ? Draw.easeOutBack(t / 4f) : 1);
            int color = Draw.fade(pop.color(), 2f - t / 12f);
            if (pop.scale() > 1.2f) {
                Draw.headline(p, pop.text(), pop.x(), pop.y() - t * 0.4f, s, color);
            } else {
                Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.7f, color);
            }
        }
    }

    private void renderField(Painter p) {
        Draw.tile(p, "block/grass_block_top", -8, -8, CANVAS_W + 16, CANVAS_H + 16, 16, FIELD_TINT);
        String[] flowers = {"block/dandelion", "block/poppy", "block/short_grass", "block/cornflower", "block/short_grass", "block/oxeye_daisy"};
        for (float[] d : decor) {
            int kind = (int) d[2];
            int tint = flowers[kind].endsWith("short_grass") ? FIELD_TINT : Draw.WHITE;
            Draw.icon(p, flowers[kind], d[0] - 6, d[1] - 6, 12, tint);
        }
    }

    private void renderBoard(Painter p, float now, float partial) {
        float w = cols * tile, h = rows * tile;
        // Raised border of dirt with a shadow, like the board is a dug plot.
        Draw.rect(p, boardX - 1, boardY + 2, w + 4, h + 2, 0x50000000);
        Draw.rect(p, boardX - 3, boardY - 3, w + 6, h + 6, 0xFF3B2A1A);
        Draw.rect(p, boardX - 2, boardY - 2, w + 4, h + 4, 0xFF5A4028);
        int hoverC = (int) Math.floor((mouseX - boardX) / tile), hoverR = (int) Math.floor((mouseY - boardY) / tile);
        boolean lost = phase == Phase.FUSE || phase == Phase.BOOM;

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                float x = boardX + c * tile, y = boardY + r * tile;
                boolean checker = (r + c) % 2 == 0;
                int st = state[r][c];
                boolean isBoom = c == boomCol && r == boomRow;
                boolean crater = boomCol >= 0 && phase == Phase.BOOM && Math.abs(c - boomCol) <= 1 && Math.abs(r - boomRow) <= 1;
                if (st == DUG && now >= dugAt[r][c]) {
                    if (crater) {
                        Draw.block(p, "coarse_dirt", x, y, tile, isBoom ? 0xFF4A4A4A : 0xFF8A8A8A);
                    } else {
                        Draw.block(p, "dirt", x, y, tile, checker ? 0xFFF0F0F0 : 0xFFD8D8D8);
                        Draw.rect(p, x, y, tile, 1, 0x40000000);
                        Draw.rect(p, x, y, 1, tile, 0x30000000);
                    }
                    if (!mine[r][c] && adjacent[r][c] > 0) {
                        String n = String.valueOf(adjacent[r][c]);
                        Draw.outlinedText(p, n, x + tile / 2 + 0.5f, y + (tile - p.lineHeight()) / 2f + 1, NUMBER_COLORS[adjacent[r][c]]);
                    }
                    // A pop as the grass comes off.
                    float age = now - dugAt[r][c];
                    if (age < 3) Draw.rect(p, x, y, tile, tile, Draw.withAlpha(0xFFFFFFFF, Math.round(90 * (1 - age / 3))));
                } else {
                    grass(p, x, y, checker, c == hoverC && r == hoverR && phase == Phase.PLAY);
                    if (st == FLAGGED) torch(p, x, y);
                }
                if (lost && mine[r][c] && !isBoom) {
                    // Reveal the other creepers one after another.
                    float delay = phase == Phase.FUSE ? 999 : (Math.abs(c - boomCol) + Math.abs(r - boomRow)) * 1.5f;
                    float t = (phaseTicks + partial - delay) / 4f;
                    if (t > 0) {
                        if (st == FLAGGED) {
                            torch(p, x, y);
                        } else {
                            Draw.block(p, "coarse_dirt", x, y, tile, 0xFFB0B0B0);
                            creeperFace(p, x + tile / 2, y + tile / 2, tile * 0.7f * Draw.easeOutBack(t), Draw.WHITE, 0);
                        }
                    }
                }
                if (lost && st == FLAGGED && !mine[r][c] && phase == Phase.BOOM) {
                    // Wrong torch.
                    Draw.outlinedText(p, "x", x + tile / 2, y + (tile - p.lineHeight()) / 2f, 0xFFFF5555);
                }
            }
        }

        // Start marker: a shovel bobbing over a block that's sure to be empty.
        if (firstDig && phase != Phase.CLEARED && state[startRow][startCol] == HIDDEN) {
            float bob = (float) Math.sin(now * 0.3f) * 2;
            float x = boardX + startCol * tile, y = boardY + startRow * tile;
            Draw.rect(p, x + 1, y + 1, tile - 2, tile - 2, Draw.withAlpha(0xFFFFFF80, (int) (50 + 40 * Math.sin(now * 0.3f))));
            Draw.icon(p, "item/wooden_shovel", x + tile * 0.15f, y - tile * 0.35f + bob, tile * 0.8f);
        }

        // The creeper that got dug up: swells and flashes, then is gone in the blast.
        if (phase == Phase.FUSE) {
            float x = boardX + (boomCol + 0.5f) * tile, y = boardY + (boomRow + 0.5f) * tile;
            float t = (phaseTicks + partial) / FUSE_TICKS;
            boolean flash = ((int) ((phaseTicks + partial) / 2)) % 2 == 0;
            creeperFace(p, x, y - tile * 0.2f * Draw.easeOutCubic(t * 3), tile * (0.9f + 0.45f * t), Draw.WHITE, flash ? 0.6f : 0);
        }
        if (phase == Phase.BOOM && phaseTicks < 16) {
            float x = boardX + (boomCol + 0.5f) * tile, y = boardY + (boomRow + 0.5f) * tile;
            int[][] puffs = {{0, 0}, {-9, -5}, {8, -7}, {-6, 8}, {9, 6}};
            for (int i = 0; i < puffs.length; i++) {
                int frame = Math.min(15, (int) ((phaseTicks + partial) * 1.1f) + i * 2);
                float s = tile * 2.2f;
                p.texture("particle/explosion_" + frame, x + puffs[i][0] - s / 2, y + puffs[i][1] - s / 2, s, s, 0, 0, 32, 32, 32, 32, Draw.WHITE);
            }
        }
    }

    private void grass(Painter p, float x, float y, boolean checker, boolean hover) {
        Draw.block(p, "grass_block_top", x, y, tile, checker ? GRASS_TINT : Draw.mix(GRASS_TINT, 0xFF000000, 0.1f));
        Draw.rect(p, x, y, tile, 1, 0x60FFFFFF);
        Draw.rect(p, x, y, 1, tile, 0x40FFFFFF);
        Draw.rect(p, x, y + tile - 1, tile, 1, 0x50000000);
        Draw.rect(p, x + tile - 1, y, 1, tile, 0x40000000);
        if (hover) Draw.rect(p, x, y, tile, tile, 0x40FFFFFF);
    }

    private void torch(Painter p, float x, float y) {
        Draw.circle(p, x + tile / 2, y + tile * 0.4f, tile * 0.32f, 0x40FFD040);
        Draw.icon(p, "block/torch", x - tile * 0.1f, y - tile * 0.2f, tile * 1.2f);
    }

    /** The creeper's face from its skin texture, centered on (cx, cy). */
    private static void creeperFace(Painter p, float cx, float cy, float size, int tint, float white) {
        if (size <= 0) return;
        p.texture("entity/creeper/creeper", cx - size / 2, cy - size / 2, size, size, 8, 8, 8, 8, 64, 32, tint);
        if (white > 0) Draw.rect(p, cx - size / 2, cy - size / 2, size, size, Draw.withAlpha(0xFFFFFFFF, Math.round(255 * white)));
    }

    private void renderHeader(Painter p) {
        Draw.rect(p, 0, 0, CANVAS_W, TOP - 2, 0xB0000000);
        Draw.rect(p, 0, TOP - 2, CANVAS_W, 1, 0x60000000);
        String board = "Field " + boardNumber;
        Draw.text(p, board, 5, 4, 0xFFFFFFFF);
        // Creepers left (creepers minus torches), with a creeper face.
        int flags = 0;
        for (int[] line : state) for (int s : line) if (s == FLAGGED) flags++;
        String left = String.valueOf(Math.max(0, mineCount - flags));
        float lx = CANVAS_W / 2f - 12;
        creeperFace(p, lx, TOP / 2f - 1, 10, Draw.WHITE, 0);
        Draw.text(p, "x " + left, lx + 8, 4, 0xFF7CFF6B);
        String cleared = "Cleared " + boardsCleared;
        Draw.text(p, cleared, CANVAS_W - 5 - p.textWidth(cleared), 4, 0xFFFFFF55);
    }

    // ---------------------------------------------------------------- bot / test access

    public Phase phase() { return phase; }
    public int cols() { return cols; }
    public int rows() { return rows; }
    /** -1 hidden, -2 torch, else the number on a dug block. */
    public int view(int c, int r) {
        return state[r][c] == HIDDEN ? -1 : state[r][c] == FLAGGED ? -2 : adjacent[r][c];
    }
    public boolean firstDig() { return firstDig; }
    public int startCol() { return startCol; }
    public int startRow() { return startRow; }
    public float tileCenterX(int c) { return boardX + (c + 0.5f) * tile; }
    public float tileCenterY(int r) { return boardY + (r + 0.5f) * tile; }
    public int boardsCleared() { return boardsCleared; }
    public int boardsPlayed() { return boardNumber; }

    @Override public int score() { return score; }
}
