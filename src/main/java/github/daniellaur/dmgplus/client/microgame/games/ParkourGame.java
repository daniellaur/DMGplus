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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Side-scrolling parkour run through plains, desert, snow and the nether. You run with A / D
 * and jump with SPACE / W / UP: hold the jump longer to jump higher (with coyote time and jump
 * buffering, so it feels tight), and slide under low ceilings with S. The course comes from the
 * round seed and is built from sections: gaps, cacti, lava stepping stones, slime blocks (hold
 * jump when you land for a super bounce), ladders and vines (hold jump to climb), moving
 * platforms, slippery ice, slow soul sand, sticky honey, trapdoors that drop away, and slide
 * tunnels. Every section starts with a checkpoint; falling into the void or lava or touching a
 * cactus respawns you there after a second, so mistakes cost time, never score.
 *
 * <p>Scoring: 1 point per block of distance (your furthest), 5 per emerald (they sit on the
 * risky lines), and a clean bonus for every section finished without dying: 4, 6, 8, 10, then
 * 10 each while the streak lasts.
 */
public final class ParkourGame implements Microgame {

    /** One tile, in canvas units. */
    public static final float T = 16;
    public static final int ROWS = 24;

    public static final byte AIR = 0, GROUND = 1, BRICK = 2, CACTUS = 3, LAVA = 4, SLIME = 5, LADDER = 6,
            ICE = 7, SOUL = 8, HONEY = 9, TRAP = 10, VINE = 11, PLANK = 12;

    /** Player hitbox. */
    public static final float W = 9, H = 27, H_SLIDE = 13;

    // Movement (per tick).
    static final float JUMP = 8.4f;
    static final float G_UP = 0.85f;
    static final float G_CUT = 2.1f;
    static final float G_FALL = 1.1f;
    static final float MAX_FALL = 11f;
    static final float CLIMB = 2.9f;
    static final int COYOTE = 3;
    static final int BUFFER = 4;
    static final int DEATH_TICKS = 22;
    static final int TRAP_DELAY = 8;
    static final int TRAP_OPEN = 50;

    public enum Biome {
        PLAINS(0xFF6C9BF5, 0xFFB7D3FF, "grass_block_side", "dirt", 0xFF79C05A),
        DESERT(0xFF7FB2F0, 0xFFF2E3B3, "sand", "sandstone", 0xFFD9C78A),
        SNOW(0xFF9DB4D8, 0xFFE6EEF7, "grass_block_snow", "dirt", 0xFFF2F6FA),
        NETHER(0xFF3A0E0E, 0xFF8A2B14, "crimson_nylium_side", "netherrack", 0xFF6E1F1F);

        final int skyTop, skyBottom;
        final String top, fill;
        final int hill;

        Biome(int skyTop, int skyBottom, String top, String fill, int hill) {
            this.skyTop = skyTop;
            this.skyBottom = skyBottom;
            this.top = top;
            this.fill = fill;
            this.hill = hill;
        }
    }

    /** A plank platform swinging back and forth (left edge x, top y). Positions come from the tick. */
    public record Platform(float x, float y, float w, float ax, float ay, float omega, float phase) {
        public float left(int tick) {
            return x + ax * (float) Math.sin(tick * omega + phase);
        }

        public float top(int tick) {
            return y + ay * (float) Math.sin(tick * omega + phase);
        }
    }

    public record Emerald(float x, float y) {
    }

    /** A stretch of course; you respawn at its start. {@code hint} is shown the first time. */
    public record Section(String kind, float startX, float endX, float spawnY, String hint) {
    }

    /** The whole course, built once from the seed. */
    public static final class Level {
        final List<byte[]> cols = new ArrayList<>();
        final List<Biome> biomes = new ArrayList<>();
        public final List<Platform> platforms = new ArrayList<>();
        public final List<Emerald> emeralds = new ArrayList<>();
        public final List<Section> sections = new ArrayList<>();
        /** Trapdoor index per tile (col * ROWS + row), -1 if none. */
        int[] trapIndex = new int[0];
        int traps;

        public int columns() {
            return cols.size();
        }

        public byte tile(int c, int r) {
            if (r < 0 || r >= ROWS) return AIR;
            if (c < 0) return BRICK;
            if (c >= cols.size()) return GROUND;
            return cols.get(c)[r];
        }

        public Biome biome(int c) {
            return biomes.get(Math.max(0, Math.min(biomes.size() - 1, c)));
        }

        int trap(int c, int r) {
            if (c < 0 || c >= cols.size() || r < 0 || r >= ROWS) return -1;
            return trapIndex[c * ROWS + r];
        }

        static boolean solid(byte t) {
            return t == GROUND || t == BRICK || t == SLIME || t == ICE || t == SOUL || t == HONEY || t == PLANK;
        }
    }

    /** What the runner reports (for effects). Null in bot look-ahead copies. */
    public interface Events {
        void jump(boolean slime);

        void land(byte tile, float impact);

        void bounce(float x, float y);

        void slide();

        void emerald(int index);

        void death(boolean lava);

        void respawn();

        void sectionDone(int index, int bonus);

        void trapdoor(int index);
    }

    /** Difficulty knobs from the round speed. */
    public record Tuning(float maxRun) {
        public static Tuning forSpeed(float speed) {
            return new Tuning(3.4f + 0.8f * Math.max(0, speed - 1.5f));
        }
    }

    /** The player's state. Copyable, so bots can look ahead. */
    public static final class Runner {
        public float x, y, vx, vy;
        public boolean grounded, sliding, onLadder, facingRight = true;
        public byte groundTile;
        public int onPlatform = -1;
        int coyote, buffer;
        boolean jumpCut, wasOnLadder;
        public int dead;
        public boolean lavaDeath;
        public int tick;
        public int section;
        boolean diedInSection;
        public int streak;
        public int points;
        public float maxX;
        public float runPhase;
        public boolean[] emeraldTaken;
        int[] trapTrigger;
        final Tuning tuning;

        Runner(Level level, Tuning tuning) {
            this.tuning = tuning;
            emeraldTaken = new boolean[level.emeralds.size()];
            trapTrigger = new int[level.traps];
            Arrays.fill(trapTrigger, -1000);
            Section s = level.sections.get(0);
            x = s.startX() + T;
            y = s.spawnY();
            maxX = x;
        }

        private Runner(Tuning tuning) {
            this.tuning = tuning;
        }

        public Runner copy() {
            Runner q = new Runner(tuning);
            q.x = x; q.y = y; q.vx = vx; q.vy = vy;
            q.grounded = grounded; q.sliding = sliding; q.onLadder = onLadder; q.facingRight = facingRight;
            q.groundTile = groundTile; q.onPlatform = onPlatform; q.coyote = coyote; q.buffer = buffer;
            q.jumpCut = jumpCut; q.wasOnLadder = wasOnLadder; q.dead = dead; q.lavaDeath = lavaDeath;
            q.tick = tick; q.section = section; q.diedInSection = diedInSection; q.streak = streak;
            q.points = points; q.maxX = maxX; q.runPhase = runPhase;
            q.emeraldTaken = emeraldTaken.clone();
            q.trapTrigger = trapTrigger.clone();
            return q;
        }

        public float height() {
            return sliding ? H_SLIDE : H;
        }

        public boolean trapOpen(int index) {
            int age = tick - trapTrigger[index];
            return age >= TRAP_DELAY && age < TRAP_DELAY + TRAP_OPEN;
        }

        /** 0..1 shake while a trapdoor is about to drop. */
        public float trapShake(int index) {
            int age = tick - trapTrigger[index];
            return age >= 0 && age < TRAP_DELAY ? 1 : 0;
        }

        /** Advances one tick. {@code ev} may be null. */
        public void step(Level L, boolean left, boolean right, boolean jumpHeld, boolean jumpPressed, boolean down, Events ev) {
            tick++;
            if (dead > 0) {
                if (--dead == 0) respawn(L, ev);
                return;
            }
            if (jumpPressed) buffer = BUFFER;
            else if (buffer > 0) buffer--;

            // Ride the platform you stand on.
            if (grounded && onPlatform >= 0) {
                Platform p = L.platforms.get(onPlatform);
                x += p.left(tick) - p.left(tick - 1);
                y = p.top(tick);
                if (blocked(L, x, y, height())) {
                    x -= p.left(tick) - p.left(tick - 1);
                }
            }

            byte under = grounded ? groundTile : AIR;
            float max = tuning.maxRun();
            float accel = grounded ? 0.75f : 0.45f;
            float friction = grounded ? 0.9f : 0.12f;
            float jump = JUMP;
            switch (under) {
                case ICE -> { accel = 0.16f; friction = 0.04f; max *= 1.15f; }
                case SOUL -> max *= 0.55f;
                case HONEY -> { max *= 0.4f; jump *= 0.75f; }
                case SLIME -> jump *= 1.3f;
                default -> { }
            }

            // Sliding: start while running on the ground, keep going while S is held (or under a ceiling).
            boolean ceiling = ceilingAbove(L);
            int dir = (right ? 1 : 0) - (left ? 1 : 0);
            if (down && grounded && !sliding) {
                sliding = true;
                if (Math.abs(vx) > 1.5f && ev != null) ev.slide();
            }
            if (sliding) {
                float slideFriction = under == ICE ? 0.01f : 0.07f;
                if (grounded) vx = approach(vx, 0, slideFriction);
                // Crawl when slow.
                if (dir != 0 && Math.abs(vx) < 1.2f) vx = approach(vx, dir * 1.2f, 0.3f);
                if (!down && !ceiling) sliding = false;
            }

            if (!sliding) {
                if (dir != 0) {
                    facingRight = dir > 0;
                    float target = dir * max;
                    boolean faster = Math.abs(vx) > max && Math.signum(vx) == dir;
                    vx = approach(vx, target, faster ? friction * 0.5f : accel);
                } else {
                    vx = approach(vx, 0, friction);
                }
            }

            // Ladders and vines: hold jump to climb, S to slide down.
            onLadder = touchesLadder(L);
            boolean climbing = false;
            if (onLadder) {
                if (jumpHeld) {
                    vy = Math.min(vy + G_UP, -CLIMB);
                    climbing = true;
                } else if (down) {
                    vy = 3f;
                } else {
                    vy = Math.min(vy + G_FALL, 1.2f);
                }
                jumpCut = false;
            } else if (wasOnLadder && jumpHeld && vy < 0) {
                vy = Math.min(vy, -5.5f); // hop over the top
            }
            wasOnLadder = onLadder;

            if (grounded) coyote = COYOTE;
            else if (coyote > 0) coyote--;

            if (buffer > 0 && (grounded || coyote > 0) && !climbing && !ceiling) {
                vy = -jump;
                if (sliding && !ceiling) sliding = false;
                if (ev != null) ev.jump(under == SLIME);
                grounded = false;
                onPlatform = -1;
                coyote = 0;
                buffer = 0;
                jumpCut = true;
            }

            if (!onLadder) {
                float g = vy < 0 ? (jumpCut && !jumpHeld ? G_CUT : G_UP) : G_FALL;
                vy = Math.min(vy + g, MAX_FALL);
            }
            if (vy >= 0) jumpCut = false;

            // Move in small steps against the tile grid.
            boolean wasGrounded = grounded;
            float impact = vy;
            grounded = false;
            int prevPlatform = onPlatform;
            onPlatform = -1;
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(vx), Math.abs(vy)) / 5f));
            for (int s = 0; s < steps; s++) {
                moveX(L, vx / steps);
                if (moveY(L, vy / steps, jumpHeld || buffer > 0, ev, impact)) break;
            }
            if (x < W) { x = W; vx = Math.max(0, vx); }
            if (grounded && !wasGrounded && ev != null && groundTile != SLIME) ev.land(groundTile, impact);
            if (grounded && groundTile == TRAP) triggerTrap(L, ev);
            if (onPlatform < 0 && prevPlatform >= 0 && !grounded) {
                // Stepping off a moving platform keeps its speed a little.
                Platform p = L.platforms.get(prevPlatform);
                vx += (p.left(tick) - p.left(tick - 1)) * 0.5f;
            }
            if (grounded) runPhase += Math.abs(vx) * 0.11f;

            if (hazard(L)) {
                die(ev);
                return;
            }
            if (y > ROWS * T + 30) {
                lavaDeath = false;
                die(ev);
                return;
            }
            maxX = Math.max(maxX, x);
            collect(L, ev);
            advanceSection(L, ev);
        }

        private void moveX(Level L, float dx) {
            if (dx == 0) return;
            float nx = x + dx;
            float h = height();
            float left = nx - W / 2, right = nx + W / 2;
            int r0 = (int) Math.floor((y - h) / T), r1 = (int) Math.floor((y - 0.01f) / T);
            int c = dx > 0 ? (int) Math.floor((right - 0.01f) / T) : (int) Math.floor(left / T);
            for (int r = r0; r <= r1; r++) {
                if (Level.solid(L.tile(c, r))) {
                    nx = dx > 0 ? c * T - W / 2 - 0.01f : (c + 1) * T + W / 2 + 0.01f;
                    vx = 0;
                    break;
                }
            }
            x = nx;
        }

        /** Returns true when the move ended (landed or bonked). */
        private boolean moveY(Level L, float dy, boolean jumpHeld, Events ev, float impact) {
            if (dy == 0) return false;
            float h = height();
            float ny = y + dy;
            int c0 = (int) Math.floor((x - W / 2) / T), c1 = (int) Math.floor((x + W / 2 - 0.01f) / T);
            if (dy > 0) {
                int r = (int) Math.floor((ny - 0.01f) / T);
                for (int c = c0; c <= c1; c++) {
                    byte t = L.tile(c, r);
                    boolean land = Level.solid(t);
                    // Trapdoors are thin one-way platforms on the tile top.
                    if (!land && t == TRAP && y <= r * T + 0.01f) {
                        int idx = L.trap(c, r);
                        land = idx >= 0 && !trapOpen(idx);
                    }
                    if (land) {
                        y = r * T;
                        if (t == SLIME && impact > 1.5f) {
                            float v = Math.max(8.6f, impact * 0.85f) + (jumpHeld ? 3.2f : 0);
                            vy = -v;
                            jumpCut = false;
                            grounded = false;
                            if (ev != null) ev.bounce(x, y);
                            return true;
                        }
                        vy = 0;
                        grounded = true;
                        groundTile = t;
                        return true;
                    }
                }
                // Moving platforms (one-way, from above).
                for (int i = 0; i < L.platforms.size(); i++) {
                    Platform p = L.platforms.get(i);
                    float top = p.top(tick), left = p.left(tick);
                    if (x + W / 2 > left && x - W / 2 < left + p.w() && y <= top + 0.5f && ny >= top) {
                        y = top;
                        vy = 0;
                        grounded = true;
                        groundTile = PLANK;
                        onPlatform = i;
                        return true;
                    }
                }
                y = ny;
            } else {
                int r = (int) Math.floor((ny - h) / T);
                for (int c = c0; c <= c1; c++) {
                    if (Level.solid(L.tile(c, r))) {
                        y = (r + 1) * T + h + 0.01f;
                        vy = 0;
                        return true;
                    }
                }
                y = ny;
            }
            return false;
        }

        private boolean blocked(Level L, float px, float py, float h) {
            int c0 = (int) Math.floor((px - W / 2) / T), c1 = (int) Math.floor((px + W / 2 - 0.01f) / T);
            int r0 = (int) Math.floor((py - h) / T), r1 = (int) Math.floor((py - 0.01f) / T);
            for (int c = c0; c <= c1; c++) for (int r = r0; r <= r1; r++) if (Level.solid(L.tile(c, r))) return true;
            return false;
        }

        /** True when standing up would hit a block (so a slide must continue). */
        private boolean ceilingAbove(Level L) {
            return sliding && blocked(L, x, y, H);
        }

        private boolean touchesLadder(Level L) {
            int c = (int) Math.floor(x / T);
            int r0 = (int) Math.floor((y - height()) / T), r1 = (int) Math.floor((y - 1) / T);
            for (int r = r0; r <= r1; r++) {
                byte t = L.tile(c, r);
                if (t == LADDER || t == VINE) return true;
            }
            return false;
        }

        private boolean hazard(Level L) {
            float h = height();
            int c0 = (int) Math.floor((x - W / 2) / T), c1 = (int) Math.floor((x + W / 2 - 0.01f) / T);
            int r0 = (int) Math.floor((y - h) / T), r1 = (int) Math.floor((y - 0.01f) / T);
            for (int c = c0; c <= c1; c++) {
                for (int r = r0; r <= r1; r++) {
                    byte t = L.tile(c, r);
                    if (t == LAVA && y > r * T + 4) { lavaDeath = true; return true; }
                    if (t == CACTUS && x + W / 2 > c * T + 2.5f && x - W / 2 < (c + 1) * T - 2.5f && y > r * T + 2) {
                        lavaDeath = false;
                        return true;
                    }
                }
            }
            return false;
        }

        private void triggerTrap(Level L, Events ev) {
            int r = Math.round(y / T);
            int c0 = (int) Math.floor((x - W / 2) / T), c1 = (int) Math.floor((x + W / 2 - 0.01f) / T);
            for (int c = c0; c <= c1; c++) {
                int idx = L.trap(c, r);
                if (idx >= 0 && tick - trapTrigger[idx] >= TRAP_DELAY + TRAP_OPEN) {
                    trapTrigger[idx] = tick;
                    if (ev != null) ev.trapdoor(idx);
                }
            }
        }

        private void collect(Level L, Events ev) {
            float cy = y - height() / 2;
            for (int i = 0; i < emeraldTaken.length; i++) {
                if (emeraldTaken[i]) continue;
                Emerald e = L.emeralds.get(i);
                if (Math.abs(e.x() - x) < 11 && Math.abs(e.y() - cy) < height() / 2 + 6) {
                    emeraldTaken[i] = true;
                    points += 5;
                    if (ev != null) ev.emerald(i);
                }
            }
        }

        private void advanceSection(Level L, Events ev) {
            while (section + 1 < L.sections.size() && x > L.sections.get(section).endX()) {
                int bonus = 0;
                if (!diedInSection) {
                    streak++;
                    bonus = 2 + 2 * Math.min(streak, 4);
                    points += bonus;
                }
                if (ev != null) ev.sectionDone(section, bonus);
                section++;
                diedInSection = false;
            }
        }

        private void die(Events ev) {
            dead = DEATH_TICKS;
            diedInSection = true;
            streak = 0;
            vx = 0;
            vy = 0;
            if (ev != null) ev.death(lavaDeath);
        }

        private void respawn(Level L, Events ev) {
            Section s = L.sections.get(section);
            x = s.startX() + T;
            y = s.spawnY();
            vx = vy = 0;
            sliding = false;
            grounded = false;
            onPlatform = -1;
            buffer = 0;
            jumpCut = false;
            if (ev != null) ev.respawn();
        }

        private static float approach(float v, float target, float step) {
            return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
        }
    }

    // ---------------------------------------------------------------- generation

    /** Writes the course column by column. */
    private static final class Gen {
        final Level L = new Level();
        final Random r;
        final Tuning tuning;
        final int targetCols;
        final List<int[]> traps = new ArrayList<>();
        int g = 15;
        /** Widest gap a full-speed jump clears with some margin (3 at base speed, 4 when fast). */
        final int maxGap;
        Biome biome = Biome.PLAINS;
        final Set<String> hinted = new HashSet<>();

        Gen(Random r, Tuning tuning, int targetCols) {
            this.r = r;
            this.tuning = tuning;
            this.targetCols = targetCols;
            this.maxGap = (int) ((tuning.maxRun() * 18 - 6) / T);
        }

        int col() {
            return L.cols.size();
        }

        /** Difficulty 0..1 by progress through the expected course. */
        float d() {
            return Draw.clamp01(col() / (float) targetCols * 1.15f);
        }

        byte[] add() {
            byte[] c = new byte[ROWS];
            L.cols.add(c);
            L.biomes.add(biome);
            return c;
        }

        void ground(int n) {
            for (int i = 0; i < n; i++) {
                byte[] c = add();
                for (int row = g; row < ROWS; row++) c[row] = GROUND;
            }
        }

        void surface(int n, byte top) {
            for (int i = 0; i < n; i++) {
                byte[] c = add();
                for (int row = g; row < ROWS; row++) c[row] = GROUND;
                c[g] = top;
            }
        }

        void gap(int n, boolean lava) {
            for (int i = 0; i < n; i++) {
                byte[] c = add();
                if (lava) for (int row = g + 1; row < ROWS; row++) c[row] = LAVA;
            }
        }

        void climb(int dy) {
            g = Math.max(7, Math.min(19, g + dy));
        }

        void emerald(int c, float rowCenter) {
            L.emeralds.add(new Emerald(c * T + T / 2, rowCenter * T));
        }

        boolean lavaBiome() {
            return biome == Biome.NETHER || (biome == Biome.DESERT && r.nextBoolean());
        }

        String hint(String kind, String text) {
            return hinted.add(kind) ? text : null;
        }

        void section(String kind) {
            int start = col();
            int startG = g;
            String hint = null;
            ground(3); // landing zone + checkpoint
            float d = d();
            switch (kind) {
                case "run" -> {
                    for (int k = 0; k < 3; k++) {
                        ground(2 + r.nextInt(3));
                        climb(r.nextInt(3) - 1);
                    }
                    emerald(col() - 2, g - 2.5f);
                    ground(2);
                }
                case "gaps" -> {
                    int n = 2 + r.nextInt(2);
                    boolean lava = lavaBiome();
                    for (int k = 0; k < n; k++) {
                        ground(1 + r.nextInt(2));
                        int dy = r.nextInt(3) - 1;
                        int w = Math.min(maxGap, 2 + r.nextInt(d > 0.4f ? 3 : 2));
                        if (dy < 0) w = Math.min(w, maxGap - 1);
                        int gc = col();
                        gap(w, lava);
                        climb(dy);
                        if (k == n - 1 || r.nextFloat() < 0.4f) emerald(gc + w / 2, g - 3f);
                    }
                    ground(2);
                }
                case "cactus" -> {
                    int n = 3 + r.nextInt(2);
                    boolean prevTall = false;
                    for (int k = 0; k < n; k++) {
                        ground(prevTall ? 4 + r.nextInt(2) : 3 + r.nextInt(3));
                        byte[] c = add();
                        for (int row = g; row < ROWS; row++) c[row] = GROUND;
                        boolean tall = d > 0.3f && r.nextFloat() < 0.5f;
                        prevTall = tall;
                        c[g - 1] = CACTUS;
                        if (tall) {
                            c[g - 2] = CACTUS;
                            emerald(col() - 1, g - 4.2f);
                        }
                    }
                    ground(3);
                }
                case "stones" -> {
                    // Lava pool with one-block stepping stones at different heights.
                    int n = 3 + r.nextInt(2);
                    int baseG = g;
                    int prev = g;
                    for (int k = 0; k < n; k++) {
                        int ph = Math.max(prev - 1, Math.max(baseG - 2, Math.min(baseG, prev + r.nextInt(3) - 1)));
                        int w = Math.min(ph < prev ? maxGap - 1 : maxGap, 1 + r.nextInt(d > 0.5f ? 3 : 2));
                        g = baseG;
                        gap(w, true);
                        if (r.nextFloat() < 0.35f) emerald(col() - 1 - w / 2, Math.min(prev, ph) - 2.4f);
                        byte[] c = add();
                        for (int row = ph; row < ROWS; row++) c[row] = BRICK;
                        prev = ph;
                    }
                    g = baseG;
                    gap(1 + r.nextInt(2), true);
                    g = Math.max(prev - 1, baseG - 1);
                    ground(3);
                }
                case "slime" -> {
                    hint = hint(kind, "HOLD JUMP!");
                    climb(-2);
                    ground(3);
                    climb(2);
                    surface(2, SLIME);
                    int wall = d > 0.4f ? 4 : 3;
                    climb(-wall);
                    emerald(col() - 1, g - 3f);
                    ground(3 + r.nextInt(2));
                    climb(wall - 1);
                    ground(2);
                }
                case "ladder" -> {
                    hint = hint(kind, "HOLD JUMP TO CLIMB");
                    int h = 4 + r.nextInt(d > 0.4f ? 3 : 2);
                    byte rung = biome == Biome.SNOW || biome == Biome.PLAINS && r.nextBoolean() ? VINE : LADDER;
                    byte[] c = add();
                    for (int row = g; row < ROWS; row++) c[row] = GROUND;
                    int top = Math.max(6, g - h);
                    for (int row = top; row < g; row++) c[row] = rung;
                    g = top;
                    ground(2);
                    // A gap up on top, then back down.
                    gap(Math.min(maxGap, 2 + r.nextInt(2)), false);
                    emerald(col() - 1, g - 3f);
                    ground(2);
                    climb(Math.min(h - 1, 3));
                    ground(2);
                }
                case "platforms" -> {
                    int w = 6 + r.nextInt(d > 0.4f ? 4 : 2);
                    boolean lava = lavaBiome();
                    int gc = col();
                    gap(w, lava);
                    float span = w * T;
                    float omega = (float) (Math.PI * 2 / (70 - 20 * d + r.nextInt(16)));
                    if (w >= 8) {
                        float pw = 2 * T;
                        float half = span / 2;
                        L.platforms.add(new Platform(gc * T + half / 2 - pw / 2, g * T, pw, half / 2 - pw / 2 - 2, 0, omega, r.nextFloat() * 6));
                        L.platforms.add(new Platform(gc * T + half + half / 2 - pw / 2, g * T, pw, half / 2 - pw / 2 - 2, 0, omega, r.nextFloat() * 6));
                    } else {
                        float pw = 2.5f * T;
                        L.platforms.add(new Platform(gc * T + span / 2 - pw / 2, g * T, pw, span / 2 - pw / 2 - 6, 0, omega, r.nextFloat() * 6));
                    }
                    emerald(gc + w / 2, g - 3.2f);
                    ground(3);
                }
                case "lift" -> {
                    // A platform going up and down to a higher ledge.
                    int w = 3;
                    boolean lava = lavaBiome();
                    int gc = col();
                    gap(w, lava);
                    float pw = 2 * T;
                    int rise = 3;
                    float omega = (float) (Math.PI * 2 / (64 + r.nextInt(16)));
                    L.platforms.add(new Platform(gc * T + (w * T - pw) / 2, (g - rise / 2f) * T, pw, 0, rise / 2f * T + 4, omega, r.nextFloat() * 6));
                    climb(-rise);
                    emerald(gc + 1, g - 3.5f);
                    ground(3);
                    climb(rise);
                    ground(2);
                }
                case "ice" -> {
                    int n = 2 + r.nextInt(2);
                    for (int k = 0; k < n; k++) {
                        surface(3 + r.nextInt(3), ICE);
                        int w = Math.min(maxGap, 2 + (d > 0.5f ? r.nextInt(2) : 0));
                        int gc = col();
                        gap(w, false);
                        if (r.nextBoolean()) emerald(gc + w / 2, g - 3f);
                        climb(r.nextInt(2));
                    }
                    surface(3, ICE);
                    ground(2);
                }
                case "soul" -> {
                    // Soul sand slows you down: jump over the patches to keep your speed.
                    int n = 2 + r.nextInt(2);
                    for (int k = 0; k < n; k++) {
                        surface(2 + r.nextInt(2), SOUL);
                        int gc = col();
                        gap(1, true);
                        if (k == n - 1) emerald(gc, g - 2.6f);
                        ground(1);
                    }
                    ground(2);
                }
                case "honey" -> {
                    hint = hint(kind, "JUMP OVER THE HONEY");
                    ground(1);
                    int gc = col();
                    surface(3 + r.nextInt(2), HONEY);
                    emerald(gc + 1, g - 2.6f);
                    climb(-1);
                    ground(2);
                    byte[] c = add();
                    for (int row = g; row < ROWS; row++) c[row] = GROUND;
                    c[g - 1] = CACTUS;
                    ground(3);
                }
                case "traps" -> {
                    hint = hint(kind, "DON'T STOP!");
                    int w = 6 + r.nextInt(d > 0.4f ? 4 : 2);
                    boolean lava = lavaBiome();
                    int gc = col();
                    gap(w, lava);
                    for (int k = 0; k < w; k++) {
                        L.cols.get(gc + k)[g] = TRAP;
                        traps.add(new int[]{gc + k, g});
                    }
                    emerald(gc + w / 2, g - 1f);
                    if (w > 6) emerald(gc + w - 2, g - 1f);
                    ground(3);
                }
                case "slide" -> {
                    hint = hint(kind, "S = SLIDE");
                    ground(1);
                    int len = 4 + r.nextInt(3);
                    int gc = col();
                    for (int k = 0; k < len; k++) {
                        byte[] c = add();
                        for (int row = g; row < ROWS; row++) c[row] = GROUND;
                        c[g - 2] = BRICK;
                    }
                    emerald(gc + 1, g - 0.5f);
                    emerald(gc + len - 2, g - 0.5f);
                    ground(3);
                }
                default -> ground(4);
            }
            float spawnY = startG * T;
            L.sections.add(new Section(kind, start * T, col() * T - T * 1.5f, spawnY, hint));
        }

        Level finish() {
            L.trapIndex = new int[L.cols.size() * ROWS];
            Arrays.fill(L.trapIndex, -1);
            for (int[] t : traps) L.trapIndex[t[0] * ROWS + t[1]] = L.traps++;
            return L;
        }
    }

    /** Builds the course for a round. Public so bots and previews can inspect it. */
    public static Level generate(long seed, float speed, int durationMs) {
        Random r = new Random(seed);
        Tuning tuning = Tuning.forSpeed(speed);
        int ticks = Math.max(200, durationMs / 50);
        int expectedCols = (int) (ticks * tuning.maxRun() * 0.85f / T);
        int needCols = (int) (ticks * tuning.maxRun() * 1.2f / T) + 30;
        Gen gen = new Gen(r, tuning, expectedCols);
        gen.section("start");
        gen.section("run");
        gen.section("gaps");
        Biome[] order = {Biome.PLAINS, Biome.DESERT, Biome.SNOW, Biome.NETHER};
        String last = "";
        int b = 0;
        while (gen.col() < needCols) {
            gen.biome = order[b % order.length];
            String[] kinds = switch (gen.biome) {
                case PLAINS -> new String[]{"gaps", "ladder", "platforms", "traps", "slide", "honey", "slime"};
                case DESERT -> new String[]{"cactus", "gaps", "slime", "slide", "cactus", "lift"};
                case SNOW -> new String[]{"ice", "gaps", "platforms", "ladder", "ice", "slide"};
                case NETHER -> new String[]{"stones", "soul", "platforms", "traps", "lift", "stones"};
            };
            for (int k = 0; k < 3; k++) {
                String kind;
                do kind = kinds[r.nextInt(kinds.length)]; while (kind.equals(last));
                last = kind;
                gen.section(kind);
            }
            b++;
        }
        gen.ground(12);
        return gen.finish();
    }

    // ---------------------------------------------------------------- game state

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    private final Particles particles = new Particles(0.3f);
    private final List<Popup> popups = new ArrayList<>();
    private Consumer<Sfx> sound = s -> { };
    private Level level;
    private Runner runner;
    private Tuning tuning;
    private float prevX, prevY;
    private float camX, camY, prevCamX, prevCamY;
    private boolean spaceHeld, jumpQueued, lastUp;
    private int ticks;
    private int bannerFlash, lastBanner = -1;
    private float scenery;
    private final Events events = new Effects();

    @Override public String instruction() { return "PARKOUR!"; }
    @Override public String[] controls() { return new String[]{"A", "D", "SPACE", "S"}; }
    @Override public String[] howTo() {
        return new String[]{"Run with A/D, hold SPACE to jump higher.", "S slides. Grab emeralds, don't fall!",
                "Clean sections give bonus points."};
    }
    @Override public int accentColor() { return 0xFF3E8E3A; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        tuning = Tuning.forSpeed(speed);
        level = generate(seed, speed, durationMs);
        runner = new Runner(level, tuning);
        prevX = runner.x;
        prevY = runner.y;
        camX = prevCamX = targetCamX();
        camY = prevCamY = targetCamY();
    }

    // ---------------------------------------------------------------- input

    @Override
    public void keyPressed(int key) {
        if (key == Keys.SPACE) {
            spaceHeld = true;
            jumpQueued = true;
        }
        // W / UP come in through MicrogameInput (and their own press edge in tick).
    }

    @Override
    public void keyReleased(int key) {
        if (key == Keys.SPACE) spaceHeld = false;
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        scenery += 0.2f;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 22) popups.remove(i);
        }
        if (bannerFlash > 0) bannerFlash--;
        prevX = runner.x;
        prevY = runner.y;
        prevCamX = camX;
        prevCamY = camY;

        boolean up = input.up();
        boolean pressed = jumpQueued || (up && !lastUp);
        lastUp = up;
        jumpQueued = false;
        if (playing) {
            ticks++;
            boolean wasDead = runner.dead > 0;
            runner.step(level, input.left(), input.right(), up || spaceHeld, pressed, input.down(), events);
            if (wasDead && runner.dead == 0) {
                prevX = runner.x;
                prevY = runner.y;
            }
            if (runner.grounded && Math.abs(runner.vx) > 2.5f && ticks % 4 == 0 && runner.dead == 0) {
                particles.burstTexture(runner.x - Math.signum(runner.vx) * 4, runner.y - 1, 1, 0.8f,
                        "block/" + tileTexture(runner.groundTile, runner.x), 1.8f, 6);
            }
            if (runner.sliding && runner.grounded && ticks % 2 == 0) {
                particles.burst(runner.x - Math.signum(runner.vx) * 6, runner.y - 1, 1, 1f, new int[]{0xFFDDDDDD, 0xFFAAAAAA}, 1.6f, 7);
            }
        }
        float tx = targetCamX(), ty = targetCamY();
        camX += (tx - camX) * (runner.dead > 0 ? 0.25f : 0.35f);
        camY += (ty - camY) * 0.15f;
    }

    private float targetCamX() {
        return runner.x - 104 + runner.vx * 7;
    }

    private float targetCamY() {
        float ty = runner.y - 112;
        return Math.max(0, Math.min(ROWS * T - CANVAS_H, ty));
    }

    private String tileTexture(byte t, float x) {
        Biome b = level.biome((int) Math.floor(x / T));
        return switch (t) {
            case ICE -> "packed_ice";
            case SOUL -> "soul_sand";
            case HONEY -> "honey_block_side";
            case SLIME -> "slime_block";
            case BRICK -> b == Biome.NETHER ? "nether_bricks" : "stone_bricks";
            case TRAP, PLANK -> "spruce_planks";
            default -> b.top;
        };
    }

    /** Sounds, popups and particles for runner events. */
    private final class Effects implements Events {
        @Override
        public void jump(boolean slime) {
            sound.accept(slime ? Sfx.SLIME : Sfx.JUMP);
        }

        @Override
        public void land(byte tile, float impact) {
            if (impact > 6) {
                particles.burstTexture(runner.x, runner.y - 1, 5, 1.8f, "block/" + tileTexture(tile, runner.x), 2.2f, 8);
                if (impact > 9) sound.accept(Sfx.LAND_GRAVEL);
            }
        }

        @Override
        public void bounce(float x, float y) {
            sound.accept(Sfx.SLIME);
            particles.burst(x, y, 10, 2.4f, new int[]{0xFF7CC860, 0xFF9BE87C, 0xFF5AA040}, 2.2f, 10);
        }

        @Override
        public void slide() {
            sound.accept(Sfx.WHOOSH);
        }

        @Override
        public void emerald(int index) {
            Emerald e = level.emeralds.get(index);
            popups.add(new Popup("+5", e.x(), e.y() - 10, 0xFF55FF55, new int[1]));
            particles.burst(e.x(), e.y(), 9, 2f, new int[]{0xFF55FF55, 0xFF17DD62, 0xFFFFFFFF}, 1.8f, 10);
            sound.accept(Sfx.XP);
        }

        @Override
        public void death(boolean lava) {
            float cy = runner.y - H / 2;
            if (lava) {
                particles.burst(runner.x, runner.y, 16, 3f, new int[]{0xFFFF8A1E, 0xFFFFD040, 0xFF505050}, 2.5f, 14);
                sound.accept(Sfx.LAVA);
            } else {
                particles.burst(runner.x, cy, 12, 2.6f, new int[]{0xFFFF3030, 0xFFB01010, 0xFFFFFFFF}, 2.2f, 12);
            }
            popups.add(new Popup("OUCH!", runner.x, cy - 18, 0xFFFF5555, new int[1]));
            sound.accept(Sfx.HURT);
        }

        @Override
        public void respawn() {
            sound.accept(Sfx.CLICK);
        }

        @Override
        public void sectionDone(int index, int bonus) {
            if (index <= lastBanner) return;
            lastBanner = index;
            Section s = level.sections.get(index + 1 < level.sections.size() ? index + 1 : index);
            if (bonus > 0) {
                popups.add(new Popup("CLEAN +" + bonus, runner.x, runner.y - H - 14, 0xFFFFD84A, new int[1]));
                sound.accept(Sfx.note(Math.min(9, 3 + runner.streak)));
                bannerFlash = 16;
            }
            sound.accept(Sfx.BUTTON);
            particles.burst(s.startX() + T * 0.5f, s.spawnY() - 30, 8, 1.6f, new int[]{0xFF55FF55, 0xFFFFFFFF}, 1.6f, 10);
        }

        @Override
        public void trapdoor(int index) {
            sound.accept(Sfx.CLICK);
        }
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float cx = Draw.lerp(partial, prevCamX, camX);
        float cy = Draw.lerp(partial, prevCamY, camY);
        float time = ticks + partial;

        renderSky(p, cx, cy, time);
        renderTiles(p, cx, cy, time);
        renderCheckpoints(p, cx, cy);
        renderPlatforms(p, cx, cy, partial);
        renderEmeralds(p, cx, cy, time);
        renderPlayer(p, cx, cy, partial);

        p.push();
        p.translate(-cx, -cy);
        particles.render(p, partial);
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.7f, Draw.fade(pop.color(), 1.6f - t / 14f));
        }
        p.pop();
        renderHud(p, time);
    }

    private void renderSky(Painter p, float cx, float cy, float time) {
        // Average the biome colours across the view so biome changes fade in smoothly.
        int top, bottom;
        int[] tops = new int[8], bots = new int[8];
        for (int i = 0; i < 8; i++) {
            Biome b = level.biome((int) Math.floor((cx + i * CANVAS_W / 7f) / T));
            tops[i] = b.skyTop;
            bots[i] = b.skyBottom;
        }
        top = tops[0];
        bottom = bots[0];
        for (int i = 1; i < 8; i++) {
            top = Draw.mix(top, tops[i], 1f / (i + 1));
            bottom = Draw.mix(bottom, bots[i], 1f / (i + 1));
        }
        Draw.gradient(p, 0, 0, CANVAS_W, CANVAS_H, top, bottom);
        Biome here = level.biome((int) Math.floor((cx + CANVAS_W / 2f) / T));
        if (here != Biome.NETHER) {
            Draw.rect(p, 252, 14 - cy * 0.05f, 22, 22, 0x40FFF6B0);
            Draw.rect(p, 256, 18 - cy * 0.05f, 14, 14, 0xFFFFF6A0);
            for (int i = 0; i < 4; i++) {
                float span = CANVAS_W + 120;
                float w = 44 + (i % 3) * 18;
                float x = (((i * 113 - cx * 0.15f + time * 0.2f * (0.6f + i * 0.15f)) % span) + span) % span - 80;
                float y = 12 + (i * 23) % 44 - cy * 0.05f;
                Draw.rect(p, x, y, w, 8, 0xE8FFFFFF);
                Draw.rect(p, x + 8, y - 4, w * 0.5f, 4, 0xE8FFFFFF);
            }
        }
        // Distant hills of the biome's blocks, scrolling slowly.
        float base = 128 - (cy - 128) * 0.25f;
        float off = -((cx * 0.3f) % 160 + 160) % 160;
        for (float hx = off - 160; hx < CANVAS_W; hx += 160) {
            int c = (int) Math.floor((cx + hx + 80) / T);
            Biome b = level.biome(c);
            hill(p, hx, base, 3, b);
            hill(p, hx + 80, base, 2, b);
        }
        Draw.rect(p, 0, base - 36, CANVAS_W, 36, Draw.withAlpha(bottom, 0x70));
        Draw.rect(p, 0, base, CANVAS_W, CANVAS_H, Draw.withAlpha(Draw.mix(bottom, 0xFF000000, 0.2f), 0xFF));
    }

    private static void hill(Painter p, float x, float baseY, int height, Biome b) {
        float s = 10;
        int haze = Draw.mix(b.hill, b.skyBottom, 0.45f);
        for (int c = 0; c < height * 2 - 1; c++) {
            int column = height - Math.abs(c - (height - 1));
            for (int r = 0; r < column; r++) {
                String block = r == column - 1 ? b.top : b.fill;
                Draw.block(p, block, x + c * s, baseY - (r + 1) * s, s, haze);
            }
        }
    }

    private void renderTiles(Painter p, float cx, float cy, float time) {
        int c0 = (int) Math.floor(cx / T), c1 = (int) Math.floor((cx + CANVAS_W) / T);
        int r0 = Math.max(0, (int) Math.floor(cy / T)), r1 = Math.min(ROWS - 1, (int) Math.floor((cy + CANVAS_H) / T));
        int lavaFrame = (int) (time * 0.5f) % 20;
        for (int c = Math.max(0, c0); c <= Math.min(level.columns() - 1, c1); c++) {
            Biome b = level.biome(c);
            float sx = c * T - cx;
            if (isVoid(c)) {
                // Bottomless pit: fade to black below the neighbouring ground.
                int edge = Math.max(lipRow(c, -1), lipRow(c, 1));
                float top = Math.min(edge, ROWS - 2) * T + 20 - cy;
                Draw.gradient(p, sx, top, T, 60, 0x00000000, 0xA0100808);
                Draw.rect(p, sx, top + 60, T, CANVAS_H, 0xA0100808);
            }
            for (int r = r0; r <= r1; r++) {
                byte t = level.tile(c, r);
                if (t == AIR) continue;
                float sy = r * T - cy;
                boolean topOpen = !Level.solid(level.tile(c, r - 1)) && level.tile(c, r - 1) != LAVA;
                switch (t) {
                    case GROUND -> {
                        int depth = depthBelowSurface(c, r);
                        String tex = depth == 0 ? b.top : b.fill;
                        int shade = depth <= 1 ? Draw.WHITE : depth == 2 ? 0xFFD0D0D0 : 0xFFA8A8A8;
                        Draw.block(p, tex, sx, sy, T, shade);
                    }
                    case BRICK -> Draw.block(p, b == Biome.NETHER ? "nether_bricks" : "stone_bricks", sx, sy, T);
                    case PLANK -> Draw.block(p, "spruce_planks", sx, sy, T);
                    case ICE -> {
                        Draw.block(p, "packed_ice", sx, sy, T);
                        if (topOpen) Draw.rect(p, sx, sy, T, 1.5f, 0xC0FFFFFF);
                    }
                    case SOUL -> Draw.block(p, "soul_sand", sx, sy, T);
                    case HONEY -> {
                        Draw.block(p, "honey_block_side", sx, sy, T);
                        if (topOpen) Draw.rect(p, sx, sy, T, 2, 0xC0F9B233);
                    }
                    case SLIME -> {
                        Draw.rect(p, sx, sy, T, T, 0xFF5E9E44);
                        Draw.block(p, "slime_block", sx, sy, T);
                        Draw.rect(p, sx + 3, sy + 3, T - 6, T - 6, 0x8070D040);
                    }
                    case CACTUS -> {
                        p.texture("block/cactus_side", sx + 1, sy, T - 2, T, 1, 0, 14, 16, 16, 16, Draw.WHITE);
                        if (level.tile(c, r - 1) != CACTUS) {
                            p.texture("block/cactus_top", sx + 1, sy - 1, T - 2, 1, 1, 0, 14, 1, 16, 16, Draw.WHITE);
                        }
                    }
                    case LAVA -> {
                        if (level.tile(c, r - 1) == AIR) {
                            p.texture("block/lava_still", sx, sy + 2, T, T - 2, 0, lavaFrame * 16, 16, 14, 16, 320, Draw.WHITE);
                            Draw.rect(p, sx, sy - 6, T, 8, 0x30FF8A00);
                        } else {
                            p.texture("block/lava_still", sx, sy, T, T, 0, lavaFrame * 16, 16, 16, 16, 320, 0xFFC8C8C8);
                        }
                    }
                    case LADDER -> Draw.block(p, "ladder", sx, sy, T);
                    case VINE -> Draw.block(p, "vine", sx, sy, T, Scenery.LEAVES_TINT);
                    case TRAP -> renderTrap(p, c, r, sx, sy, time);
                    default -> { }
                }
            }
        }
    }

    private boolean isVoid(int c) {
        for (int r = 0; r < ROWS; r++) {
            byte t = level.tile(c, r);
            if (Level.solid(t) || t == LAVA) return false;
        }
        return true;
    }

    /** Surface row of the nearest non-pit column in direction {@code dir}. */
    private int lipRow(int c, int dir) {
        for (int k = 1; k < 16; k++) {
            int row = surfaceRow(c + dir * k);
            if (row < ROWS) return row;
        }
        return ROWS - 4;
    }

    private int surfaceRow(int c) {
        for (int r = 0; r < ROWS; r++) {
            byte t = level.tile(c, r);
            if (Level.solid(t) || t == LAVA) return r;
        }
        return ROWS;
    }

    private int depthBelowSurface(int c, int r) {
        int d = 0;
        while (d < 4 && Level.solid(level.tile(c, r - d - 1))) d++;
        return d;
    }

    private void renderTrap(Painter p, int c, int r, float sx, float sy, float time) {
        int idx = level.trap(c, r);
        if (idx < 0) return;
        if (runner.trapOpen(idx)) {
            // Swung down, hanging from the hinge.
            p.texture("block/spruce_trapdoor", sx, sy, 3, T, 0, 0, 3, 16, 16, 16, Draw.WHITE);
            return;
        }
        float shake = runner.trapShake(idx) > 0 ? (float) Math.sin(time * 3) * 0.8f : 0;
        p.texture("block/spruce_trapdoor", sx, sy + shake, T, 3.5f, 0, 0, 16, 4, 16, 16, Draw.WHITE);
        Draw.rect(p, sx, sy + 3.5f + shake, T, 0.8f, 0x70000000);
    }

    private void renderCheckpoints(Painter p, float cx, float cy) {
        for (int i = 0; i < level.sections.size(); i++) {
            Section s = level.sections.get(i);
            float x = s.startX() + T * 0.5f - cx;
            if (x < -20 || x > CANVAS_W + 20) continue;
            float feet = s.spawnY() - cy;
            boolean reached = runner.section >= i;
            // Fence post with a banner.
            p.texture("block/oak_planks", x - 1, feet - 30, 2.5f, 30, 6, 0, 3, 16, 16, 16, Draw.WHITE);
            p.texture(reached ? "block/lime_wool" : "block/white_wool", x + 1.5f, feet - 29, 8, 12, 0, 0, 8, 12, 16, 16, Draw.WHITE);
            Draw.rect(p, x + 1.5f, feet - 17, 8, 1, 0x50000000);
            if (s.hint() != null && runner.section <= i) {
                Draw.outlinedText(p, s.hint(), x + 40, feet - 46, 0xFFFFFF55);
            }
        }
    }

    private void renderPlatforms(Painter p, float cx, float cy, float partial) {
        int t = runner.tick;
        for (Platform pl : level.platforms) {
            float left = Draw.lerp(partial, pl.left(t), pl.left(t + 1)) - cx;
            float top = Draw.lerp(partial, pl.top(t), pl.top(t + 1)) - cy;
            if (left > CANVAS_W || left + pl.w() < 0) continue;
            for (float x = 0; x < pl.w() - 0.1f; x += T / 2) {
                float w = Math.min(T / 2, pl.w() - x);
                p.texture("block/oak_planks", left + x, top, w, 7, 0, 0, Math.round(w * 2), 7, 16, 16, Draw.WHITE);
            }
            Draw.rect(p, left, top + 7, pl.w(), 1, 0x80000000);
            Draw.rect(p, left, top, pl.w(), 1, 0x60FFFFFF);
        }
    }

    private void renderEmeralds(Painter p, float cx, float cy, float time) {
        for (int i = 0; i < level.emeralds.size(); i++) {
            if (runner.emeraldTaken[i]) continue;
            Emerald e = level.emeralds.get(i);
            float x = e.x() - cx, y = e.y() - cy + (float) Math.sin(time * 0.2f + i) * 1.5f;
            if (x < -10 || x > CANVAS_W + 10) continue;
            Draw.circle(p, x, y, 7, 0x2855FF55);
            Draw.icon(p, "item/emerald", x - 5, y - 5, 10);
            if (((int) time / 3 + i) % 6 == 0) Draw.rect(p, x + 3, y - 5, 1.5f, 1.5f, 0xFFFFFFFF);
        }
    }

    private void renderPlayer(Painter p, float cx, float cy, float partial) {
        Runner rn = runner;
        if (rn.dead > 0 && rn.dead < DEATH_TICKS - 8) return;
        float x = Draw.lerp(partial, prevX, rn.x) - cx;
        float feet = Draw.lerp(partial, prevY, rn.y) - cy;
        float scale = 0.84f;
        int tint = rn.dead > 0 ? (rn.lavaDeath ? 0xFFFF9050 : 0xFFFF6060) : Draw.WHITE;
        boolean right = rn.facingRight;
        if (rn.sliding) {
            // Leaning back, feet first.
            p.push();
            p.translate(x, feet);
            p.rotate((right ? -1 : 1) * 1.15f);
            PlayerDoll.draw(p, right ? -3 : 3, 0, scale, right, 0.9f, 1.2f, 1.0f, null, tint);
            p.pop();
            return;
        }
        float leg, nearArm, farArm;
        if (rn.onLadder && !rn.grounded) {
            float ph = (float) Math.sin(rn.tick * 0.6f);
            leg = ph * 0.5f;
            nearArm = 2.6f + ph * 0.4f;
            farArm = 2.6f - ph * 0.4f;
        } else if (!rn.grounded) {
            leg = rn.vy < 0 ? 0.7f : 0.35f;
            nearArm = rn.vy < 0 ? 2.4f : 1.6f;
            farArm = -0.6f;
        } else if (Math.abs(rn.vx) > 0.3f) {
            float ph = rn.runPhase;
            leg = (float) Math.sin(ph) * 0.95f;
            nearArm = -leg * 0.9f;
            farArm = leg * 0.9f;
        } else {
            leg = 0;
            nearArm = 0.1f;
            farArm = -0.1f;
        }
        // Little shadow on the ground under the player.
        Draw.ellipse(p, x, feet + 0.5f, 5, 1.5f, 0x40000000);
        PlayerDoll.draw(p, x, feet, scale, right, leg, nearArm, farArm, null, tint);
    }

    private void renderHud(Painter p, float time) {
        // The clean-section streak, top left.
        if (runner.streak > 0) {
            String label = "CLEAN x" + runner.streak;
            int color = bannerFlash > 0 && (bannerFlash / 2) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFD84A;
            Draw.outlinedText(p, label, 6 + p.textWidth(label) / 2f, 5, color);
        }
        if (runner.dead > 0 && runner.dead < DEATH_TICKS - 4) {
            Draw.headline(p, "OUCH!", CANVAS_W / 2f, CANVAS_H / 2f - 20, 1.6f, 0xFFFF5555);
        }
    }

    // ---------------------------------------------------------------- bot / preview access

    public Level level() { return level; }
    public Runner runner() { return runner; }
    public Tuning tuning() { return tuning; }

    @Override
    public int score() {
        if (runner == null) return 0;
        float start = level.sections.get(0).startX() + T;
        return runner.points + (int) Math.max(0, (runner.maxX - start) / T);
    }

    @Override public Outcome outcome() { return Outcome.PENDING; }
    @Override public Outcome onTimeUp() { return Outcome.WON; }
}
