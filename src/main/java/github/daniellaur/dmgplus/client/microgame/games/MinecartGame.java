package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Keys;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.PlayerDoll;
import github.daniellaur.dmgplus.client.microgame.Sfx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Minecart Rush: a snake game on rails, seen from above. You ride the front minecart over a
 * grassy field; it keeps rolling and you pick the turns (WASD / arrows). Driving over loot (ores,
 * gems, and now and then a chest that only stays for a few seconds) hooks a chest minecart onto
 * your train, and the train follows you along the rails you lay.
 *
 * Scoring: every pickup scores its value (coal 1 ... diamond 6, chest 12) times the train
 * multiplier, which is x1 plus one for every {@link #CARTS_PER_MULT} chest carts. So a long train
 * pays more and more, but it also fills the field and gets in your own way: running into your own
 * train, a boulder, a pond, a cactus or the edge crashes, which snaps the train back to
 * {@link #CRASH_KEEP} carts and stuns you for a moment (your score never goes down). TNT minecarts
 * patrol their own little tracks: one hitting your front cart crashes you, one running into the
 * train blows it apart at that point. Powered rails give a short speed boost.
 *
 * The field, the ore spawn sequence, chest timings and TNT tracks all come from the round seed,
 * so everyone plays the same map. Doing nothing scores 0: the cart only starts once you steer.
 */
public final class MinecartGame implements Microgame {

    public static final int COLS = 26;
    public static final int ROWS = 14;
    public static final float TILE = 12;
    private static final float GRID_X = (CANVAS_W - COLS * TILE) / 2f;
    private static final float GRID_Y = CANVAS_H - ROWS * TILE;

    /** Directions: 0 east, 1 south, 2 west, 3 north (clockwise, matching screen rotation). */
    public static final int[] DX = {1, 0, -1, 0};
    public static final int[] DY = {0, 1, 0, -1};

    public static final int START_C = 5;
    public static final int START_R = 7;
    private static final int START_CARTS = 2;
    public static final int CRASH_KEEP = 2;
    public static final int CARTS_PER_MULT = 4;
    private static final int STUN_TICKS = 18;
    private static final int GHOST_TICKS = 20;
    private static final int BOOST_TICKS = 50;
    private static final float BOOST_FACTOR = 1.55f;
    private static final int ORES_ON_MAP = 7;
    private static final int CHEST_LIFE = 170;
    private static final int TNT_RESPAWN = 70;
    /** How many cells of laid rail stay visible behind the last cart. */
    private static final int RAIL_FADE = 18;

    public static final int FREE = 0, STONE = 1, WATER = 2, CACTUS = 3;

    public enum Loot {
        COAL("item/coal", 1, 0xFF3A3A3A),
        COPPER("item/raw_copper", 1, 0xFFE07B4F),
        IRON("item/raw_iron", 2, 0xFFD8AF93),
        REDSTONE("item/redstone", 2, 0xFFFF2A2A),
        LAPIS("item/lapis_lazuli", 3, 0xFF2A5BD8),
        GOLD("item/raw_gold", 3, 0xFFFFD83A),
        EMERALD("item/emerald", 5, 0xFF2AE070),
        DIAMOND("item/diamond", 6, 0xFF5AF0E8),
        CHEST(null, 12, 0xFFFFC040);

        public final String texture;
        public final int value;
        final int color;

        Loot(String texture, int value, int color) {
            this.texture = texture;
            this.value = value;
            this.color = color;
        }
    }

    /** Spawn weights for the ores (CHEST excluded: chests come on a schedule). */
    private static final int[] ORE_WEIGHTS = {20, 15, 18, 12, 10, 10, 8, 7};

    /** A piece of loot lying on the field. */
    public static final class Item {
        public final int c, r;
        public final Loot kind;
        final int born;
        final int expires;

        Item(int c, int r, Loot kind, int born, int expires) {
            this.c = c;
            this.r = r;
            this.kind = kind;
            this.born = born;
            this.expires = expires;
        }
    }

    /** A TNT minecart rolling back and forth on a straight track. */
    private static final class Tnt {
        final int c0, r0, axis, len;
        float pos, prevPos, vel;
        int respawn;

        Tnt(int c0, int r0, int axis, int len, float vel) {
            this.c0 = c0;
            this.r0 = r0;
            this.axis = axis;
            this.len = len;
            this.vel = vel;
        }

        float cellX(float at) { return c0 + (axis == 0 ? at : 0); }
        float cellY(float at) { return r0 + (axis == 1 ? at : 0); }
    }

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    // ---------------------------------------------------------------- level

    private final int[][] obstacle = new int[ROWS][COLS];
    private final boolean[][] sand = new boolean[ROWS][COLS];
    /** 0 none, 1 east-west, 2 north-south. */
    private final int[][] powered = new int[ROWS][COLS];
    private final int[][] track = new int[ROWS][COLS];
    private final int[][] decor = new int[ROWS][COLS];
    private final List<Tnt> tnts = new ArrayList<>();
    private final List<Item> items = new ArrayList<>();
    private Random lootRng;

    // ---------------------------------------------------------------- train

    private final int[] trailC = new int[COLS * ROWS + 64];
    private final int[] trailR = new int[COLS * ROWS + 64];
    private int trailLen;
    private int carts = START_CARTS;
    private int dir = 0;
    /** 0..1: how far every cart has rolled from trail[i + 1] toward trail[i]. */
    private float frac = 1, prevFrac = 1;
    private boolean moving;
    private boolean started;
    private final int[] queue = new int[2];
    private int queued;
    private final boolean[] prevHeld = new boolean[4];
    private int stun;
    private int ghost;
    private int boost;
    private int crashTick = -100;
    private int crashDir;
    /** Per-cart pop-in timer (index = cart number), so new carts grow in. */
    private final int[] cartBorn = new int[COLS * ROWS + 8];

    // ---------------------------------------------------------------- round

    private final Particles particles = new Particles(0f);
    private final List<Popup> popups = new ArrayList<>();
    private final Random fx = new Random();
    private Consumer<Sfx> sound;
    private float speed;
    private int totalTicks;
    private int ticks;
    private int anim;
    private int nextChest;
    private int score;
    private int pickups;
    private int crashes;
    private int bestTrain;

    @Override public String instruction() { return "MINECART RUSH!"; }
    @Override public String[] controls() { return new String[]{"W", "A", "S", "D"}; }
    @Override public String[] howTo() {
        return new String[]{"Grab ores to grow your train.", "Longer train = bigger multiplier!", "Don't hit rocks, TNT or your train."};
    }
    @Override public int accentColor() { return 0xFF7A5230; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        this.speed = Math.max(1f, Math.min(3f, speed));
        this.totalTicks = Math.max(1, durationMs / 50);
        Random random = new Random(seed);
        generate(random);
        lootRng = new Random(seed * 31 + 7);
        nextChest = 70 + lootRng.nextInt(40);

        // Train lined up facing east, with a little laid track behind it.
        trailLen = 0;
        for (int c = START_C; c >= 0; c--) {
            trailC[trailLen] = c;
            trailR[trailLen] = START_R;
            trailLen++;
        }
        for (int i = 0; i < ORES_ON_MAP; i++) spawnOre();
    }

    // ---------------------------------------------------------------- world generation

    private void generate(Random rng) {
        // Boulders: small random-walk clusters of stone.
        int boulders = 7 + rng.nextInt(4);
        for (int i = 0; i < boulders; i++) blob(rng, STONE, 2 + rng.nextInt(4));
        // Ponds: rounder, bigger blobs of water.
        int ponds = 2 + rng.nextInt(2);
        for (int i = 0; i < ponds; i++) blob(rng, WATER, 5 + rng.nextInt(5));
        // Cactus patches on sand.
        int patches = 2 + rng.nextInt(2);
        for (int i = 0; i < patches; i++) blob(rng, CACTUS, 2 + rng.nextInt(3));

        // Keep the start lane clear.
        for (int r = START_R - 1; r <= START_R + 1; r++) {
            for (int c = 0; c <= START_C + 4; c++) obstacle[r][c] = FREE;
        }
        cleanUp();

        // Sand around the cacti (cosmetic).
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (obstacle[r][c] != CACTUS) continue;
                for (int dr = -1; dr <= 1; dr++) {
                    for (int dc = -1; dc <= 1; dc++) {
                        int rr = r + dr, cc = c + dc;
                        if (inside(cc, rr) && obstacle[rr][cc] == FREE) sand[rr][cc] = true;
                    }
                }
            }
        }

        // Powered rail strips: three in a row along a free line.
        int strips = 3;
        for (int tries = 0; strips > 0 && tries < 200; tries++) {
            int axis = rng.nextInt(2);
            int c = 1 + rng.nextInt(COLS - 4), r = 1 + rng.nextInt(ROWS - 4);
            if (lineFree(c, r, axis, 3, true)) {
                for (int k = 0; k < 3; k++) powered[r + (axis == 1 ? k : 0)][c + (axis == 0 ? k : 0)] = axis + 1;
                strips--;
            }
        }

        // TNT minecart tracks.
        int count = this.speed >= 2.2f ? 3 : 2;
        for (int tries = 0; tnts.size() < count && tries < 400; tries++) {
            int axis = rng.nextInt(2);
            int len = 6 + rng.nextInt(4);
            int c = rng.nextInt(COLS - (axis == 0 ? len : 0));
            int r = rng.nextInt(ROWS - (axis == 1 ? len : 0));
            if (!lineFree(c, r, axis, len, true)) continue;
            for (int k = 0; k < len; k++) track[r + (axis == 1 ? k : 0)][c + (axis == 0 ? k : 0)] = axis + 1;
            Tnt t = new Tnt(c, r, axis, len, 0.08f + 0.025f * (this.speed - 1.5f));
            t.pos = t.prevPos = rng.nextInt(len);
            if (rng.nextBoolean()) t.vel = -t.vel;
            tnts.add(t);
        }

        // Flowers and tufts on some grass tiles.
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int roll = rng.nextInt(100);
                decor[r][c] = roll < 7 ? 1 : (roll < 10 ? 2 : (roll < 12 ? 3 : 0));
            }
        }
    }

    private void blob(Random rng, int type, int size) {
        int c = rng.nextInt(COLS), r = rng.nextInt(ROWS);
        for (int i = 0; i < size; i++) {
            if (inside(c, r)) obstacle[r][c] = type;
            int d = rng.nextInt(4);
            c = Math.max(0, Math.min(COLS - 1, c + DX[d]));
            r = Math.max(0, Math.min(ROWS - 1, r + DY[d]));
        }
    }

    /** True if a straight line of free cells (no obstacle, rails or start lane) fits there. */
    private boolean lineFree(int c, int r, int axis, int len, boolean avoidStart) {
        for (int k = -1; k <= len; k++) {
            int cc = c + (axis == 0 ? k : 0), rr = r + (axis == 1 ? k : 0);
            boolean end = k < 0 || k == len;
            if (!inside(cc, rr)) {
                if (end) continue;
                return false;
            }
            if (powered[rr][cc] != 0 || track[rr][cc] != 0) return false;
            if (end) continue;
            if (obstacle[rr][cc] != FREE) return false;
            if (avoidStart && Math.abs(rr - START_R) <= 1 && cc <= START_C + 5) return false;
        }
        return true;
    }

    /**
     * Fills pockets the train can't reach and dead ends (free cells with fewer than two free
     * neighbors), so every reachable cell always has a way in and a way out.
     */
    private void cleanUp() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int r = 0; r < ROWS; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (obstacle[r][c] != FREE) continue;
                    int open = 0, near = STONE;
                    for (int d = 0; d < 4; d++) {
                        int cc = c + DX[d], rr = r + DY[d];
                        if (inside(cc, rr) && obstacle[rr][cc] == FREE) open++;
                        else if (inside(cc, rr)) near = obstacle[rr][cc];
                    }
                    if (open < 2) {
                        obstacle[r][c] = near;
                        changed = true;
                    }
                }
            }
        }
        boolean[][] seen = new boolean[ROWS][COLS];
        List<int[]> stack = new ArrayList<>();
        stack.add(new int[]{START_C, START_R});
        seen[START_R][START_C] = true;
        while (!stack.isEmpty()) {
            int[] at = stack.remove(stack.size() - 1);
            for (int d = 0; d < 4; d++) {
                int cc = at[0] + DX[d], rr = at[1] + DY[d];
                if (inside(cc, rr) && !seen[rr][cc] && obstacle[rr][cc] == FREE) {
                    seen[rr][cc] = true;
                    stack.add(new int[]{cc, rr});
                }
            }
        }
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (obstacle[r][c] == FREE && !seen[r][c]) obstacle[r][c] = STONE;
            }
        }
    }

    private static boolean inside(int c, int r) {
        return c >= 0 && c < COLS && r >= 0 && r < ROWS;
    }

    // ---------------------------------------------------------------- loot

    private void spawnOre() {
        int total = 0;
        for (int w : ORE_WEIGHTS) total += w;
        for (int attempt = 0; attempt < 200; attempt++) {
            int c = lootRng.nextInt(COLS), r = lootRng.nextInt(ROWS);
            int roll = lootRng.nextInt(total);
            if (!lootSpotOk(c, r, 3)) continue;
            int kind = 0;
            while (roll >= ORE_WEIGHTS[kind]) roll -= ORE_WEIGHTS[kind++];
            // Tight spots next to obstacles hide richer ores.
            if (blockedNeighbors(c, r) >= 2) kind = Math.min(ORE_WEIGHTS.length - 1, kind + 3);
            items.add(new Item(c, r, Loot.values()[kind], ticks, Integer.MAX_VALUE));
            return;
        }
    }

    private void spawnChest() {
        for (int attempt = 0; attempt < 200; attempt++) {
            int c = lootRng.nextInt(COLS), r = lootRng.nextInt(ROWS);
            if (!lootSpotOk(c, r, 6)) continue;
            items.add(new Item(c, r, Loot.CHEST, ticks, ticks + CHEST_LIFE));
            sound.accept(Sfx.CHEST);
            popups.add(new Popup("Chest!", cx(c), cy(r) - 10, 0xFFFFC040, new int[1]));
            return;
        }
    }

    private boolean lootSpotOk(int c, int r, int minDist) {
        if (obstacle[r][c] != FREE || powered[r][c] != 0) return false;
        if (Math.abs(c - trailC[0]) + Math.abs(r - trailR[0]) < minDist) return false;
        for (int i = 0; i <= Math.min(trailLen - 1, carts + 1); i++) {
            if (trailC[i] == c && trailR[i] == r) return false;
        }
        for (Item it : items) if (it.c == c && it.r == r) return false;
        return true;
    }

    private int blockedNeighbors(int c, int r) {
        int n = 0;
        for (int d = 0; d < 4; d++) {
            int cc = c + DX[d], rr = r + DY[d];
            if (!inside(cc, rr) || obstacle[rr][cc] != FREE) n++;
        }
        return n;
    }

    public static int multiplier(int carts) {
        return 1 + carts / CARTS_PER_MULT;
    }

    // ---------------------------------------------------------------- input

    @Override
    public void keyPressed(int key) {
        if (Keys.isRight(key)) enqueue(0);
        else if (Keys.isDown(key)) enqueue(1);
        else if (Keys.isLeft(key)) enqueue(2);
        else if (Keys.isUp(key)) enqueue(3);
    }

    private void enqueue(int d) {
        int last = queued == 0 ? dir : queue[queued - 1];
        if (d == last && (moving || queued > 0)) return;
        if (moving && carts > 0 && d == (last + 2) % 4) return; // can't reverse into the train
        if (queued < queue.length) queue[queued++] = d;
    }

    private int pollQueue() {
        int d = queue[0];
        queue[0] = queue[1];
        queued--;
        return d;
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        anim++;
        prevFrac = frac;
        for (Tnt t : tnts) t.prevPos = t.pos;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 22) popups.remove(i);
        }
        if (!playing) return;
        ticks++;

        // Held keys: a newly held direction queues a turn; a held one keeps asking for it.
        boolean[] held = {input.right(), input.down(), input.left(), input.up()};
        for (int d = 0; d < 4; d++) {
            if (held[d] && !prevHeld[d]) enqueue(d);
        }
        if (queued == 0) {
            for (int d = 0; d < 4; d++) {
                if (held[d] && d != dir && (!moving || d != (dir + 2) % 4)) enqueue(d);
            }
        }
        System.arraycopy(held, 0, prevHeld, 0, 4);

        updateLoot();
        updateTnt();

        if (ghost > 0) ghost--;
        if (boost > 0) boost--;

        if (stun > 0) {
            stun--;
            prevFrac = frac;
        } else {
            if (!moving) tryStart(held);
            if (moving) {
                frac += stepSpeed();
                if (frac >= 1) {
                    float over = frac - 1;
                    frac = 1;
                    if (step()) {
                        frac = Math.min(0.99f, over);
                        prevFrac = 0;
                    } else {
                        prevFrac = 1;
                    }
                }
            }
        }
        checkTntHits();
        if (moving && boost > 0 && anim % 2 == 0) {
            float[] h = cartPos(0, 1);
            particles.burst(h[0] - DX[dir] * 5, h[1] - DY[dir] * 5, 1, 0.6f,
                    new int[]{0xFFFF4040, 0xFFFFB040, 0xFFFFFF80}, 1.6f, 8);
        }
    }

    /** Cells per tick: grows with the round speed and a little over the round. */
    private float stepSpeed() {
        float base = 0.21f + 0.05f * (speed - 1.5f);
        float ramp = 1 + 0.15f * Math.min(1f, ticks / (float) totalTicks);
        return base * ramp * (boost > 0 ? BOOST_FACTOR : 1f);
    }

    /** Standing still (start or after a crash): roll off as soon as there's a free way to go. */
    private void tryStart(boolean[] held) {
        int d = -1;
        while (queued > 0 && d < 0) {
            int q = pollQueue();
            if (cellFree(trailC[0] + DX[q], trailR[0] + DY[q])) d = q;
        }
        for (int k = 0; k < 4 && d < 0; k++) {
            if (held[k] && cellFree(trailC[0] + DX[k], trailR[0] + DY[k])) d = k;
        }
        if (d < 0 && started && cellFree(trailC[0] + DX[dir], trailR[0] + DY[dir])) d = dir;
        if (d < 0 && started) {
            boolean any = false;
            for (int k = 0; k < 4; k++) any |= cellFree(trailC[0] + DX[k], trailR[0] + DY[k]);
            if (!any) carts = 0; // boxed in by your own train: drop it so you can get out
        }
        if (d < 0) return;
        if (!started) sound.accept(Sfx.MINECART);
        dir = d;
        moving = true;
        started = true;
        queued = 0;
    }

    /** True if the head could roll into (c, r) right now: on the field, no obstacle, no cart. */
    public boolean cellFree(int c, int r) {
        return inside(c, r) && obstacle[r][c] == FREE && !hitsTrain(c, r);
    }

    /** Cells carts are rolling into; the last cart's cell is being vacated, so it doesn't count. */
    private boolean hitsTrain(int c, int r) {
        for (int i = 0; i < carts && i < trailLen; i++) {
            if (trailC[i] == c && trailR[i] == r) return true;
        }
        return false;
    }

    /** Moves the head one cell; returns false on a crash. */
    private boolean step() {
        int d = dir;
        while (queued > 0) {
            int q = pollQueue();
            if (carts > 0 && q == (dir + 2) % 4) continue;
            d = q;
            break;
        }
        int nc = trailC[0] + DX[d], nr = trailR[0] + DY[d];
        if (!inside(nc, nr) || obstacle[nr][nc] != FREE || hitsTrain(nc, nr)) {
            crash(d, nc, nr);
            return false;
        }
        dir = d;
        push(nc, nr);

        if (powered[nr][nc] != 0) {
            if (boost < BOOST_TICKS - 10) sound.accept(Sfx.WHOOSH);
            boost = BOOST_TICKS;
            particles.burst(cx(nc), cy(nr), 6, 1.5f, new int[]{0xFFFF3030, 0xFFFFD040}, 1.8f, 10);
        }
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (it.c == nc && it.r == nr) {
                items.remove(i);
                collect(it);
            }
        }
        return true;
    }

    private void push(int c, int r) {
        int keep = Math.min(trailC.length - 1, Math.max(trailLen, carts + 2 + RAIL_FADE));
        System.arraycopy(trailC, 0, trailC, 1, keep);
        System.arraycopy(trailR, 0, trailR, 1, keep);
        trailC[0] = c;
        trailR[0] = r;
        trailLen = Math.min(trailLen + 1, carts + 3 + RAIL_FADE);
    }

    private void collect(Item it) {
        int mult = multiplier(carts);
        int gained = it.kind.value * mult;
        score += gained;
        pickups++;
        carts++;
        cartBorn[carts] = anim;
        bestTrain = Math.max(bestTrain, carts);
        float x = cx(it.c), y = cy(it.r);
        boolean chest = it.kind == Loot.CHEST;
        particles.burst(x, y, chest ? 16 : 9, chest ? 2.6f : 1.8f, new int[]{it.kind.color, 0xFFFFFFFF, Draw.mix(it.kind.color, 0xFF000000, 0.3f)}, 2f, 12);
        popups.add(new Popup("+" + gained, x, y - 8, gained >= 20 ? 0xFF55FFFF : (gained >= 8 ? 0xFFFFD040 : 0xFFFFFFFF), new int[1]));
        if (multiplier(carts) > mult) {
            popups.add(new Popup("x" + multiplier(carts) + "!", x, y - 18, 0xFFFF8040, new int[1]));
            sound.accept(Sfx.note(Math.min(9, 3 + multiplier(carts))));
        }
        sound.accept(chest ? Sfx.CHEST : (it.kind.value >= 5 ? Sfx.XP : Sfx.CATCH));
        if (it.kind.value >= 5 && !chest) sound.accept(Sfx.CATCH);
    }

    private void crash(int d, int nc, int nr) {
        moving = false;
        frac = prevFrac = 1;
        stun = STUN_TICKS;
        queued = 0;
        crashes++;
        crashTick = anim;
        crashDir = d;
        dir = d;
        float x = cx(trailC[0]) + DX[d] * TILE / 2, y = cy(trailR[0]) + DY[d] * TILE / 2;
        if (inside(nc, nr) && obstacle[nr][nc] == WATER) {
            particles.burst(x, y, 12, 2f, new int[]{0xFFFFFFFF, 0xFF9CC4FF, 0xFF3F76E4}, 2f, 12);
        } else if (inside(nc, nr) && obstacle[nr][nc] == CACTUS) {
            particles.burstTexture(x, y, 8, 2f, "block/cactus_side", 2.5f, 12);
        } else {
            particles.burstTexture(x, y, 8, 2f, "block/cobblestone", 2.5f, 12);
        }
        breakTrain(CRASH_KEEP);
        popups.add(new Popup("CRASH!", cx(trailC[0]), cy(trailR[0]) - 12, 0xFFFF5555, new int[1]));
        sound.accept(Sfx.HURT);
        sound.accept(Sfx.MINECART);
    }

    /** Smashes every chest cart after the first {@code keep}. */
    private void breakTrain(int keep) {
        if (carts <= keep) return;
        for (int i = keep + 1; i <= carts; i++) {
            float[] at = cartPos(i, 1);
            particles.breakBlock(at[0] - 5, at[1] - 5, 10, "block/oak_planks", 5);
            particles.burstTexture(at[0], at[1], 3, 1.6f, "block/iron_block", 2f, 10);
        }
        carts = keep;
        sound.accept(Sfx.BREAK);
    }

    private void updateLoot() {
        while (items.stream().filter(it -> it.kind != Loot.CHEST).count() < ORES_ON_MAP) {
            int before = items.size();
            spawnOre();
            if (items.size() == before) break;
        }
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (ticks >= it.expires) {
                items.remove(i);
                particles.burst(cx(it.c), cy(it.r), 8, 1.5f, new int[]{0xFF9A9A9A, 0xFFFFFFFF}, 2f, 10);
            }
        }
        if (ticks >= nextChest) {
            long chests = items.stream().filter(it -> it.kind == Loot.CHEST).count();
            if (chests < 2) spawnChest();
            nextChest = ticks + 110 + lootRng.nextInt(50);
        }
    }

    private void updateTnt() {
        for (Tnt t : tnts) {
            if (t.respawn > 0) {
                if (--t.respawn == 0) {
                    // Come back at the end of the track farther from you, unless a cart is there.
                    float hx = trailC[0], hy = trailR[0];
                    float dStart = Math.abs(t.cellX(0) - hx) + Math.abs(t.cellY(0) - hy);
                    float dEnd = Math.abs(t.cellX(t.len - 1) - hx) + Math.abs(t.cellY(t.len - 1) - hy);
                    float at = dStart > dEnd ? 0 : t.len - 1;
                    if (nearTrain(t.cellX(at), t.cellY(at), 1.5f)) {
                        t.respawn = 10;
                        continue;
                    }
                    t.pos = t.prevPos = at;
                    t.vel = Math.abs(t.vel) * (at == 0 ? 1 : -1);
                }
                continue;
            }
            t.pos += t.vel;
            if (t.pos > t.len - 1) {
                t.pos = 2 * (t.len - 1) - t.pos;
                t.vel = -t.vel;
            } else if (t.pos < 0) {
                t.pos = -t.pos;
                t.vel = -t.vel;
            }
        }
    }

    private boolean nearTrain(float x, float y, float dist) {
        for (int i = 0; i <= carts; i++) {
            float[] at = cartCell(i, frac);
            if (Math.abs(at[0] - x) < dist && Math.abs(at[1] - y) < dist) return true;
        }
        return false;
    }

    private void checkTntHits() {
        for (Tnt t : tnts) {
            if (t.respawn > 0) continue;
            float x = t.cellX(t.pos), y = t.cellY(t.pos);
            for (int i = 0; i <= carts; i++) {
                float[] at = cartCell(i, frac);
                if (Math.abs(at[0] - x) >= 0.7f || Math.abs(at[1] - y) >= 0.7f) continue;
                if (i == 0) {
                    if (stun > 0 || ghost > 0 || !started) continue;
                    explode(t);
                    crash(dir, -1, -1);
                    ghost = STUN_TICKS + GHOST_TICKS;
                } else {
                    explode(t);
                    breakTrain(i - 1);
                    popups.add(new Popup("BOOM!", GRID_X + (x + 0.5f) * TILE, GRID_Y + y * TILE - 6, 0xFFFF7030, new int[1]));
                }
                break;
            }
        }
    }

    private void explode(Tnt t) {
        float x = GRID_X + (t.cellX(t.pos) + 0.5f) * TILE, y = GRID_Y + (t.cellY(t.pos) + 0.5f) * TILE;
        particles.burst(x, y, 22, 3.2f, new int[]{0xFFFF8A1E, 0xFFFFE040, 0xFF707070, 0xFFFFFFFF}, 3f, 14);
        particles.breakBlock(x - 6, y - 6, 12, "block/tnt_side", 8);
        sound.accept(Sfx.EXPLODE);
        t.respawn = TNT_RESPAWN;
    }

    // ---------------------------------------------------------------- positions

    private static float cx(int c) { return GRID_X + (c + 0.5f) * TILE; }
    private static float cy(int r) { return GRID_Y + (r + 0.5f) * TILE; }

    /** Cart i's position in cells (continuous), rolling from trail[i + 1] to trail[i]. */
    private float[] cartCell(int i, float f) {
        int a = Math.min(i + 1, trailLen - 1), b = Math.min(i, trailLen - 1);
        return new float[]{Draw.lerp(f, trailC[a], trailC[b]), Draw.lerp(f, trailR[a], trailR[b])};
    }

    /** Cart i's center on the canvas. */
    private float[] cartPos(int i, float f) {
        float[] cell = cartCell(i, f);
        return new float[]{GRID_X + (cell[0] + 0.5f) * TILE, GRID_Y + (cell[1] + 0.5f) * TILE};
    }

    private int dirBetween(int fromIdx, int toIdx) {
        int dc = trailC[toIdx] - trailC[fromIdx], dr = trailR[toIdx] - trailR[fromIdx];
        if (dc > 0) return 0;
        if (dr > 0) return 1;
        if (dc < 0) return 2;
        if (dr < 0) return 3;
        return dir;
    }

    /** Cart i's heading in radians, easing through corners. */
    private float cartAngle(int i, float f) {
        int a = Math.min(i + 1, trailLen - 1), b = Math.min(i, trailLen - 1);
        int cur = a == b ? dir : dirBetween(a, b);
        int c2 = Math.min(i + 2, trailLen - 1);
        int prev = c2 == a ? cur : dirBetween(c2, a);
        float to = cur * (float) Math.PI / 2;
        float from = prev * (float) Math.PI / 2;
        float delta = to - from;
        while (delta > Math.PI) delta -= (float) (Math.PI * 2);
        while (delta < -Math.PI) delta += (float) (Math.PI * 2);
        return from + delta * Draw.easeOutCubic(Math.min(1, f / 0.6f));
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float f = Draw.lerp(partial, prevFrac, frac);
        if (prevFrac > frac) f = frac; // just stepped: render from the new cell
        float time = anim + partial;

        renderField(p, time);
        renderLaidRails(p);
        renderItems(p, time);
        renderTnt(p, partial, time);
        renderTrain(p, f, time);
        particles.render(p, partial);
        if (!moving && stun == 0) renderArrows(p, time);

        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            float rise = Draw.easeOutCubic(t / 10f) * 8;
            float half = p.textWidth(pop.text()) / 2f + 2;
            float px = Math.max(half, Math.min(CANVAS_W - half, pop.x()));
            float py = Math.max(GRID_Y + 2, pop.y() - rise);
            Draw.outlinedText(p, pop.text(), px, py, Draw.fade(pop.color(), 1.8f - t / 12f));
        }
        renderHud(p, time);
    }

    private void renderField(Painter p, float time) {
        int waterFrame = (int) (time / 2) % 32;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                float x = GRID_X + c * TILE, y = GRID_Y + r * TILE;
                int ob = obstacle[r][c];
                if (ob == WATER) {
                    p.texture("block/water_still", x, y, TILE, TILE, 0, waterFrame * 16, 16, 16, 16, 512, 0xFF3F76E4);
                    continue;
                }
                if (sand[r][c] || ob == CACTUS) {
                    Draw.block(p, "sand", x, y, TILE);
                } else {
                    int tint = (r + c) % 2 == 0 ? 0xFF7CC35C : 0xFF72B853;
                    Draw.block(p, "grass_block_top", x, y, TILE, tint);
                    if (ob == FREE && powered[r][c] == 0 && track[r][c] == 0) {
                        switch (decor[r][c]) {
                            case 1 -> Draw.icon(p, "block/short_grass", x + 2, y + 2, 8, Scenery.GRASS_TINT);
                            case 2 -> Draw.icon(p, "block/dandelion", x + 2, y + 2, 8);
                            case 3 -> Draw.icon(p, "block/poppy", x + 2, y + 2, 8);
                            default -> { }
                        }
                    }
                }
            }
        }
        // Pond edges and raised obstacles drawn after the ground so shadows fall on it.
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                float x = GRID_X + c * TILE, y = GRID_Y + r * TILE;
                switch (obstacle[r][c]) {
                    case WATER -> {
                        if (r == 0 || obstacle[r - 1][c] != WATER) Draw.rect(p, x, y, TILE, 1, 0x60000000);
                        if (c == 0 || obstacle[r][c - 1] != WATER) Draw.rect(p, x, y, 1, TILE, 0x60000000);
                    }
                    case STONE -> {
                        Draw.rect(p, x + 2, y + 2, TILE, TILE, 0x50000000);
                        Draw.block(p, (r * 7 + c * 3) % 5 == 0 ? "mossy_cobblestone" : "cobblestone", x, y, TILE);
                        Draw.rect(p, x, y, TILE, 1, 0x40FFFFFF);
                        Draw.rect(p, x, y + TILE - 1, TILE, 1, 0x50000000);
                    }
                    case CACTUS -> {
                        Draw.rect(p, x + 2.5f, y + 3, TILE - 3, TILE - 3, 0x50000000);
                        Draw.block(p, "cactus_top", x + 0.5f, y + 0.5f, TILE - 1);
                    }
                    default -> { }
                }
            }
        }
        // Pre-placed rails: powered strips (glowing) and TNT tracks with detector rail bumpers.
        float glow = 0.5f + 0.5f * (float) Math.sin(time * 0.3f);
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (powered[r][c] != 0) {
                    rail(p, "block/powered_rail_on", cx(c), cy(r), powered[r][c] == 1 ? 1 : 0, Draw.mix(0xFFFFFFFF, 0xFFFFC0C0, glow));
                } else if (track[r][c] != 0) {
                    int axis = track[r][c] - 1;
                    boolean end = !sameTrack(c - (axis == 0 ? 1 : 0), r - (axis == 1 ? 1 : 0), axis)
                            || !sameTrack(c + (axis == 0 ? 1 : 0), r + (axis == 1 ? 1 : 0), axis);
                    rail(p, end ? "block/detector_rail_on" : "block/rail", cx(c), cy(r), axis == 0 ? 1 : 0, 0xFFE0E0E0);
                }
            }
        }
    }

    private boolean sameTrack(int c, int r, int axis) {
        return inside(c, r) && track[r][c] == axis + 1;
    }

    /** A rail texture centered on (x, y), turned by quarter turns clockwise. */
    private static void rail(Painter p, String texture, float x, float y, int quarters, int tint) {
        p.push();
        p.translate(x, y);
        if (quarters != 0) p.rotate(quarters * (float) Math.PI / 2);
        p.texture(texture, -TILE / 2, -TILE / 2, TILE, TILE, 0, 0, 16, 16, 16, 16, tint);
        p.pop();
    }

    /** Rails the train has laid: straight or curved pieces joining each cell to its neighbors. */
    private void renderLaidRails(Painter p) {
        for (int i = trailLen - 1; i >= 0; i--) {
            float alpha = i <= carts + 1 ? 1 : 1 - (i - carts - 1) / (float) RAIL_FADE;
            if (alpha <= 0.02f) continue;
            int front = i > 0 ? dirBetween(i, i - 1) : dir;
            int back = i + 1 < trailLen ? dirBetween(i, i + 1) : (front + 2) % 4;
            int tint = Draw.withAlpha(0xFFFFFFFF, Math.round(255 * alpha));
            float x = cx(trailC[i]), y = cy(trailR[i]);
            if (front == back) back = (front + 2) % 4;
            if ((front + 2) % 4 == back) {
                rail(p, "block/rail", x, y, front % 2 == 0 ? 1 : 0, tint);
            } else {
                // rail_corner joins south (1) and east (0); k quarter turns join k and k + 1.
                int k = (front + 1) % 4 == back ? front : back;
                rail(p, "block/rail_corner", x, y, k, tint);
            }
        }
    }

    private void renderItems(Painter p, float time) {
        for (Item it : items) {
            float x = cx(it.c), y = cy(it.r);
            float pop = Draw.easeOutBack((time - it.born) / 6f);
            if (pop <= 0) continue;
            if (it.kind == Loot.CHEST) {
                int left = it.expires - ticks;
                if (left < 40 && (anim / 3) % 2 == 0) continue; // blink before vanishing
                float s = 11 * pop;
                Draw.rect(p, x - s / 2 + 1.5f, y - s / 2 + 2, s, s, 0x50000000);
                p.texture("entity/chest/normal", x - s / 2, y - s / 2, s, s, 14, 0, 14, 14, 64, 64, Draw.WHITE);
                Draw.rect(p, x - 1, y + s / 2 - 2, 2, 3, 0xFFD0D0D0);
                // Time left: a thin bar under the chest.
                float frac = Draw.clamp01(left / (float) CHEST_LIFE);
                Draw.rect(p, x - 6, y + 7, 12, 2, 0xA0000000);
                Draw.rect(p, x - 6, y + 7, 12 * frac, 2, frac > 0.3f ? 0xFFFFD040 : 0xFFFF5040);
                if ((anim + it.c * 5) % 16 < 3) {
                    Draw.rect(p, x + 3, y - 6, 1, 3, 0xFFFFFFFF);
                    Draw.rect(p, x + 2, y - 5, 3, 1, 0xFFFFFFFF);
                }
            } else {
                float bob = (float) Math.sin(time * 0.2f + it.c * 1.3f + it.r) * 1.2f;
                float s = 9 * pop;
                Draw.ellipse(p, x, y + 4, 3.5f * pop, 1.2f * pop, 0x50000000);
                Draw.icon(p, it.kind.texture, x - s / 2, y - s / 2 - 1 + bob, s);
                if (it.kind.value >= 5 && (anim + it.r * 7) % 20 < 3) {
                    Draw.rect(p, x - 4, y - 5 + bob, 1, 1, 0xFFFFFFFF);
                }
            }
        }
    }

    private void renderTnt(Painter p, float partial, float time) {
        for (Tnt t : tnts) {
            if (t.respawn > 0) {
                if (t.respawn < 16 && (t.respawn / 2) % 2 == 0) {
                    // Blink where it's about to reappear.
                    float hx = trailC[0], hy = trailR[0];
                    float dStart = Math.abs(t.cellX(0) - hx) + Math.abs(t.cellY(0) - hy);
                    float dEnd = Math.abs(t.cellX(t.len - 1) - hx) + Math.abs(t.cellY(t.len - 1) - hy);
                    float at = dStart > dEnd ? 0 : t.len - 1;
                    drawCart(p, GRID_X + (t.cellX(at) + 0.5f) * TILE, GRID_Y + (t.cellY(at) + 0.5f) * TILE,
                            t.axis == 0 ? 0 : (float) Math.PI / 2, 2, 1, 0x80FFFFFF);
                }
                continue;
            }
            float at = Draw.lerp(partial, t.prevPos, t.pos);
            float x = GRID_X + (t.cellX(at) + 0.5f) * TILE, y = GRID_Y + (t.cellY(at) + 0.5f) * TILE;
            drawCart(p, x, y, t.axis == 0 ? 0 : (float) Math.PI / 2, 2, 1, Draw.WHITE);
            if ((anim / 4) % 2 == 0) Draw.rect(p, x - 3.6f, y - 3.6f, 7.2f, 7.2f, 0x90FFFFFF); // primed flash
            if (anim % 3 == 0) Draw.rect(p, x - 0.5f + fx.nextFloat() * 2 - 1, y - 5 - fx.nextFloat() * 2, 1, 1, 0xFFFFE080);
        }
    }

    private void renderTrain(Painter p, float f, float time) {
        boolean blink = (stun > 0 || ghost > 0) && (anim / 2) % 2 == 0 && started;
        for (int i = carts; i >= 0; i--) {
            float[] at = cartPos(i, f);
            float angle = cartAngle(i, f);
            float x = at[0], y = at[1];
            if (i == 0 && anim - crashTick < 8) {
                // Bump forward into whatever we hit, then bounce back.
                float k = (float) Math.sin((anim - crashTick) / 8f * Math.PI) * 2.5f;
                x += DX[crashDir] * k;
                y += DY[crashDir] * k;
            }
            float grow = Draw.easeOutBack((time - cartBorn[i]) / 6f);
            if (i == 0 || cartBorn[i] == 0) grow = 1;
            int tint = blink && i == 0 ? 0xFFFF9090 : Draw.WHITE;
            drawCart(p, x, y, angle, i == 0 ? 0 : 1, Math.max(0.1f, grow), tint);
            if (i == 0) {
                // You: your face popping up out of the front cart, always upright so it reads.
                Draw.rect(p, x - 4.5f, y - 7, 9, 9, 0xC0141414);
                PlayerDoll.face(p, x - 4, y - 6.5f, 8, tint);
            }
        }
        if (stun > 0) {
            // Dizzy stars over the front cart.
            float[] at = cartPos(0, f);
            for (int k = 0; k < 3; k++) {
                double a = time * 0.35 + k * Math.PI * 2 / 3;
                float sx = at[0] + (float) Math.cos(a) * 6, sy = at[1] - 7 + (float) Math.sin(a) * 2;
                Draw.rect(p, sx - 1, sy - 1, 2, 2, 0xFFFFF060);
            }
        }
    }

    /**
     * A minecart seen from above, pointing along +x after rotation. Content: 0 = you (your head
     * from above), 1 = chest, 2 = TNT.
     */
    private static void drawCart(Painter p, float x, float y, float angle, int content, float scale, int tint) {
        p.push();
        p.translate(x, y);
        p.rotate(angle);
        p.scale(scale, scale);
        Draw.rect(p, -4.5f, -3, 11, 8.5f, 0x55000000); // shadow
        p.texture("entity/minecart/minecart", -5.5f, -4.25f, 11, 8.5f, 0, 12, 22, 16, 64, 32, tint);
        Draw.rect(p, -5.5f, -4.25f, 11, 0.75f, Draw.withAlpha(0xFF2A2A2A, 200));
        Draw.rect(p, -5.5f, 3.5f, 11, 0.75f, Draw.withAlpha(0xFF2A2A2A, 200));
        switch (content) {
            case 0 -> {
                // Your shoulders (top of the skin's body + arms); the face is drawn upright on top.
                p.push();
                p.rotate((float) -Math.PI / 2); // the skin's top faces have their front edge at the bottom
                p.texture(Painter.SKIN, -4.4f, -1, 2.2f, 2.2f, 44, 16, 4, 4, 64, 64, tint);
                p.texture(Painter.SKIN, -2.2f, -1, 4.4f, 2.2f, 20, 16, 8, 4, 64, 64, tint);
                p.texture(Painter.SKIN, 2.2f, -1, 2.2f, 2.2f, 36, 48, 4, 4, 64, 64, tint);
                p.pop();
            }
            case 1 -> {
                p.texture("entity/chest/normal", -3.6f, -3.6f, 7.2f, 7.2f, 14, 0, 14, 14, 64, 64, tint);
                Draw.rect(p, 3.1f, -0.9f, 1.2f, 1.8f, 0xFFC8C8C8);
            }
            default -> p.texture("block/tnt_top", -3.6f, -3.6f, 7.2f, 7.2f, 0, 0, 16, 16, 16, 16, tint);
        }
        p.pop();
    }

    /** Pulsing arrows on the free cells around you while you're standing still. */
    private void renderArrows(Painter p, float time) {
        float pulse = 0.55f + 0.45f * (float) Math.sin(time * 0.4f);
        for (int d = 0; d < 4; d++) {
            int c = trailC[0] + DX[d], r = trailR[0] + DY[d];
            if (!cellFree(c, r)) continue;
            float x = cx(trailC[0]) + DX[d] * 9, y = cy(trailR[0]) + DY[d] * 9;
            int color = Draw.fade(0xFFFFFFFF, pulse);
            p.push();
            p.translate(x, y);
            p.rotate(d * (float) Math.PI / 2);
            // A small chevron pointing along +x.
            Draw.rect(p, -1, -2.5f, 1, 5, color);
            Draw.rect(p, 0, -1.5f, 1, 3, color);
            Draw.rect(p, 1, -0.5f, 1, 1, color);
            p.pop();
        }
        if (!started) {
            float[] at = cartPos(0, 1);
            Draw.outlinedText(p, "Steer to go!", at[0], at[1] - 20, Draw.fade(0xFFFFFF55, pulse + 0.3f));
        }
    }

    private void renderHud(Painter p, float time) {
        Draw.gradient(p, 0, 0, CANVAS_W, GRID_Y, 0xFF4A3524, 0xFF33241A);
        Draw.rect(p, 0, GRID_Y - 1, CANVAS_W, 1, 0xFF1A120C);
        // Side margins: dark wood.
        Draw.rect(p, 0, GRID_Y, GRID_X, ROWS * TILE, 0xFF33241A);
        Draw.rect(p, GRID_X + COLS * TILE, GRID_Y, GRID_X, ROWS * TILE, 0xFF33241A);

        int mult = multiplier(carts);
        Draw.icon(p, "item/chest_minecart", 3, 1.5f, 9);
        String train = String.valueOf(carts);
        p.text(train, 14, 2, 0xFFFFFFFF, true);
        float px = 16 + p.textWidth(train) + 3;
        // Pips toward the next multiplier.
        int into = carts % CARTS_PER_MULT;
        for (int k = 0; k < CARTS_PER_MULT; k++) {
            Draw.rect(p, px + k * 6, 4, 5, 4, 0xFF1A120C);
            if (k < into) Draw.rect(p, px + k * 6 + 1, 5, 3, 2, 0xFFFFC040);
        }
        String m = "x" + mult;
        int mc = mult >= 5 ? 0xFFFF55FF : (mult >= 3 ? 0xFFFF8040 : (mult == 2 ? 0xFFFFD040 : 0xFFFFFFFF));
        float pulse = 1 + 0.25f * Math.max(0, 1 - (time - cartBorn[carts]) / 8f) * (into == 0 && carts > 0 ? 1 : 0);
        Draw.bigText(p, m, px + CARTS_PER_MULT * 6 + 4 + p.textWidth(m) / 2f * 1.2f, 6.5f, 1.2f * pulse, mc);

        if (boost > 0) {
            float bx = CANVAS_W - 60;
            Draw.icon(p, "block/powered_rail_on", bx, 1.5f, 9);
            Draw.rect(p, bx + 11, 4, 44, 4, 0xFF1A120C);
            Draw.rect(p, bx + 12, 5, 42 * boost / (float) BOOST_TICKS, 2, 0xFFFF4040);
        } else if (stun > 0) {
            String s = "CRASHED";
            p.text(s, CANVAS_W - 4 - p.textWidth(s), 2, 0xFFFF5555, true);
        }
    }

    // ---------------------------------------------------------------- bot / harness access

    public int headC() { return trailC[0]; }
    public int headR() { return trailR[0]; }
    public int dir() { return dir; }
    public int carts() { return carts; }
    public boolean waiting() { return !moving && stun == 0; }
    public boolean stunned() { return stun > 0; }
    public int obstacle(int c, int r) { return inside(c, r) ? obstacle[r][c] : STONE; }
    public int trailLength() { return trailLen; }
    public int trailC(int i) { return trailC[i]; }
    public int trailR(int i) { return trailR[i]; }
    public List<Item> items() { return Collections.unmodifiableList(items); }
    public int tntCount() { return tnts.size(); }
    /** TNT i's continuous cell position and velocity (cells/tick along its axis), or null while respawning. */
    public float[] tnt(int i) {
        Tnt t = tnts.get(i);
        if (t.respawn > 0) return null;
        return new float[]{t.cellX(t.pos), t.cellY(t.pos), t.axis, t.vel};
    }
    public boolean onTntTrack(int c, int r) { return inside(c, r) && track[r][c] != 0; }
    public int pickups() { return pickups; }
    public int crashes() { return crashes; }
    public int bestTrain() { return bestTrain; }

    @Override public int score() { return score; }
}
