package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Keys;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.PlayerDoll;
import github.daniellaur.dmgplus.client.microgame.Sfx;
import github.daniellaur.dmgplus.client.microgame.TeamLink;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Team game: an elytra flight down a long canyon that turns into a dripstone cave and then the
 * deep dark. The course comes from the round seed, so every player flies the same one.
 *
 * <p>Flight works like a real elytra: gravity pulls your nose down, holding SPACE / W / UP pulls
 * it up. Diving trades height for speed, climbing trades speed back for height, and flying too
 * slowly stalls you. Firework rockets (collected on the way, press D / RIGHT to fire) give a
 * burst of thrust. Crashing into a wall, stalactite or rock respawns you at the last checkpoint
 * after 1.5 s and resets your ring combo, but never costs score.
 *
 * <p>Scoring: each ring is worth 3 points plus up to 3 for flying through its centre, multiplied
 * by the ring combo (x1.0, +0.1 per ring in a row, up to x2.0; missing a ring or crashing resets
 * it). Emeralds give 1, diamonds (always in risky spots) 3, and every 10 blocks of distance 1.
 */
public final class ElytraGame implements Microgame {

    /** One block, in canvas units. The course is a grid of block columns. */
    public static final float B = 12;
    /** Width of the flying area (the team panel covers the rest). */
    public static final float VIEW_W = TeamPanel.PLAY_W;
    public static final float VIEW_H = CANVAS_H;
    /** Columns generated before x = 0, so the start isn't an empty edge. */
    static final int PRE = 14;
    public static final int CRASH_TICKS = 30;
    public static final int MAX_ROCKETS = 3;
    public static final int BOOST_TICKS = 24;
    /** Distance per distance point (10 blocks). */
    public static final float DIST_UNIT = B * 10;
    /** Doll scale: the flyer is about 1.5 blocks long. */
    private static final float DOLL = 0.62f;

    // Flight model (per tick). Pitch is in radians, positive = nose down.
    static final float PITCH_UP = 0.036f;
    static final float PITCH_DOWN = 0.022f;
    static final float PITCH_DAMP = 0.8f;
    static final float MIN_PITCH = -1.2f;
    static final float MAX_PITCH = 1.3f;
    static final float GRAVITY = 0.2f;
    static final float DRAG0 = 0.004f;
    static final float DRAG3 = 0.00012f;
    /** Extra drag above this speed, so dives top out around 8.3. */
    static final float FAST = 6.5f;
    static final float FAST_DRAG = 0.04f;
    static final float BOOST_ACC = 0.3f;
    static final float STALL = 2.4f;
    static final float MIN_SPEED = 1f;
    static final float MAX_SPEED = 9.5f;
    static final float START_SPEED = 5f;

    // ---------------------------------------------------------------- course data

    /** A pointed dripstone: hangs from the ceiling ({@code down}) or rises from the floor. */
    public record Spike(float x, float baseY, float length, boolean down) {
        /** Half the spike's width at height {@code y}, or -1 outside it. */
        float halfWidthAt(float y) {
            float t = down ? (y - baseY) / length : (baseY - y) / length;
            if (t < 0 || t > 1) return -1;
            return 5f - 4f * t;
        }
    }

    /** A floating block of rock (grid aligned). */
    public record Island(float x, float y, float w, float h) {
    }

    public record Ring(float x, float y, float r) {
    }

    public enum GemKind { EMERALD, DIAMOND, ROCKET }

    public record Gem(float x, float y, GemKind kind) {
    }

    /** The whole level, built once from the seed. Immutable. */
    public static final class Course {
        public final float[] ceil;
        public final float[] floor;
        /** Speed of a pilot gliding along the centre line; respawns start at this speed. */
        public final float[] cruise;
        /** Index into spikes per column, or -1. */
        final int[] spikeAt;
        /** Index into islands per column, or -1. */
        final int[] islandAt;
        /** Per column: lava on the floor (deep zone decoration, deadly like any floor). */
        final boolean[] lava;
        /** Per column: a lantern hanging from the ceiling. */
        final boolean[] lantern;
        public final List<Spike> spikes = new ArrayList<>();
        public final List<Island> islands = new ArrayList<>();
        public final List<Ring> rings = new ArrayList<>();
        public final List<Gem> gems = new ArrayList<>();
        /** Checkpoint x positions, ascending. */
        public final List<Float> checkpoints = new ArrayList<>();
        /** Expected distance of a good flight; zones and tightening scale with it. */
        public final float expected;

        Course(int columns, float expected) {
            ceil = new float[columns];
            floor = new float[columns];
            cruise = new float[columns];
            spikeAt = new int[columns];
            islandAt = new int[columns];
            lava = new boolean[columns];
            lantern = new boolean[columns];
            Arrays.fill(spikeAt, -1);
            Arrays.fill(islandAt, -1);
            this.expected = expected;
        }

        public int columns() {
            return ceil.length;
        }

        public int column(float x) {
            return Math.max(0, Math.min(ceil.length - 1, (int) Math.floor(x / B) + PRE));
        }

        public float columnX(int i) {
            return (i - PRE) * B;
        }

        /** Middle of the opening at x. */
        public float centerAt(float x) {
            int i = column(x);
            return (ceil[i] + floor[i]) / 2;
        }

        /** 0 = canyon, 1 = dripstone cave, 2 = deep dark. */
        public int zone(float x) {
            return x < expected * 0.3f ? 0 : x < expected * 0.64f ? 1 : 2;
        }

        /** Does a circle at (x, y) with radius r touch any rock? */
        public boolean hits(float x, float y, float r) {
            int i0 = column(x - r), i1 = column(x + r);
            for (int i = i0; i <= i1; i++) {
                if (y - r < ceil[i] || y + r > floor[i]) return true;
                int s = spikeAt[i];
                if (s >= 0) {
                    Spike sp = spikes.get(s);
                    for (float dy = -r; dy <= r; dy += r) {
                        float hw = sp.halfWidthAt(y + dy);
                        if (hw >= 0 && Math.abs(x - sp.x()) < hw + r * 0.7f) return true;
                    }
                }
                int k = islandAt[i];
                if (k >= 0) {
                    Island is = islands.get(k);
                    if (x + r > is.x() && x - r < is.x() + is.w() && y + r > is.y() && y - r < is.y() + is.h()) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /** What the flight reports to the game (for effects). Null in bot look-ahead copies. */
    public interface Events {
        void ring(int index, float accuracy, int points, int streak);

        void ringMissed(int index);

        void gem(int index, int points);

        void crash(float x, float y);

        void respawn();

        void checkpoint(int index);

        void rocket();
    }

    /** The player's flight state. Copyable, so bots can look ahead. */
    public static final class Pilot {
        public float x, y, speed = START_SPEED, pitch, omega;
        public int boost, rockets = 1, crash, streak, checkpoint = -1;
        public float maxX;
        /** Ring and gem points (distance points come on top). */
        public int points;
        public byte[] ringState;
        public boolean[] gemTaken;
        int nextRing, nextGem;

        public static final byte ARMED = 0, TAKEN = 1, MISSED = 2;

        Pilot(Course c) {
            ringState = new byte[c.rings.size()];
            gemTaken = new boolean[c.gems.size()];
            y = c.centerAt(0);
        }

        private Pilot() {
        }

        public Pilot copy() {
            Pilot q = new Pilot();
            q.x = x; q.y = y; q.speed = speed; q.pitch = pitch; q.omega = omega;
            q.boost = boost; q.rockets = rockets; q.crash = crash; q.streak = streak;
            q.checkpoint = checkpoint; q.maxX = maxX; q.points = points;
            q.ringState = ringState.clone();
            q.gemTaken = gemTaken.clone();
            q.nextRing = nextRing; q.nextGem = nextGem;
            return q;
        }

        public boolean crashed() {
            return crash > 0;
        }

        /** Where the next respawn puts you. */
        public float respawnTarget(Course c) {
            return checkpoint < 0 ? 0 : c.checkpoints.get(checkpoint);
        }

        /** Advances one tick. {@code ev} may be null. */
        public void step(Course c, boolean hold, boolean fire, Events ev) {
            if (crash > 0) {
                if (--crash == 0) respawn(c, ev);
                return;
            }
            if (fire && rockets > 0 && boost < BOOST_TICKS - 8) {
                rockets--;
                boost = BOOST_TICKS;
                if (ev != null) ev.rocket();
            }

            // Pulling up needs airflow over the wings: little authority when slow.
            float authority = Draw.clamp01((speed - 1.2f) / 2.5f);
            omega += hold ? -PITCH_UP * authority : PITCH_DOWN;
            // Too slow: the wings lose lift and the nose drops.
            if (speed < STALL) omega += (STALL - speed) * 0.03f;
            omega *= PITCH_DAMP;
            pitch += omega;
            if (pitch < MIN_PITCH) { pitch = MIN_PITCH; omega = Math.max(0, omega); }
            if (pitch > MAX_PITCH) { pitch = MAX_PITCH; omega = Math.min(0, omega); }

            float sin = (float) Math.sin(pitch), cos = (float) Math.cos(pitch);
            speed += GRAVITY * sin;
            speed -= DRAG0 + DRAG3 * speed * speed * speed;
            if (speed > FAST) speed -= FAST_DRAG * (speed - FAST) * (speed - FAST);
            if (boost > 0) {
                boost--;
                speed += BOOST_ACC;
            }
            speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed));
            float sag = Math.max(0, 3.2f - speed) * 0.6f;

            float px = x, py = y;
            x += speed * cos;
            y += speed * sin + sag;
            maxX = Math.max(maxX, x);

            collect(c, px, py, ev);

            // Body hit points: centre, nose and feet, checked at the end and halfway.
            for (float t = 0.5f; t <= 1f; t += 0.5f) {
                float cx = px + (x - px) * t, cy = py + (y - py) * t;
                if (c.hits(cx, cy, 2.5f) || c.hits(cx + cos * 7, cy + sin * 7, 1.8f)
                        || c.hits(cx - cos * 6.5f, cy - sin * 6.5f, 1.8f)) {
                    x = cx;
                    y = cy;
                    crash = CRASH_TICKS;
                    streak = 0;
                    boost = 0;
                    if (ev != null) ev.crash(x, y);
                    return;
                }
            }

            while (checkpoint + 1 < c.checkpoints.size() && x >= c.checkpoints.get(checkpoint + 1)) {
                checkpoint++;
                if (ev != null) ev.checkpoint(checkpoint);
            }
        }

        private void collect(Course c, float px, float py, Events ev) {
            List<Ring> rings = c.rings;
            while (nextRing < rings.size() && rings.get(nextRing).x() <= x) {
                Ring r = rings.get(nextRing);
                int i = nextRing++;
                if (ringState[i] != ARMED || r.x() < px) continue;
                float t = (r.x() - px) / Math.max(0.001f, x - px);
                float dy = Math.abs(py + (y - py) * t - r.y());
                if (dy <= r.r() - 1.5f) {
                    float acc = 1 - dy / (r.r() - 1.5f);
                    streak++;
                    float mult = 1 + 0.1f * Math.min(streak - 1, 10);
                    int pts = Math.round((3 + 3 * acc) * mult);
                    points += pts;
                    ringState[i] = TAKEN;
                    if (ev != null) ev.ring(i, acc, pts, streak);
                } else {
                    ringState[i] = MISSED;
                    streak = 0;
                    if (ev != null) ev.ringMissed(i);
                }
            }
            List<Gem> gems = c.gems;
            while (nextGem < gems.size() && gems.get(nextGem).x() < px - 16) nextGem++;
            for (int i = nextGem; i < gems.size(); i++) {
                Gem g = gems.get(i);
                if (g.x() > x + 16) break;
                if (gemTaken[i]) continue;
                if (segmentDistance(g.x(), g.y(), px, py, x, y) < 8) {
                    gemTaken[i] = true;
                    int pts = switch (g.kind()) {
                        case EMERALD -> 1;
                        case DIAMOND -> 3;
                        case ROCKET -> 0;
                    };
                    if (g.kind() == GemKind.ROCKET) rockets = Math.min(MAX_ROCKETS, rockets + 1);
                    points += pts;
                    if (ev != null) ev.gem(i, pts);
                }
            }
        }

        private void respawn(Course c, Events ev) {
            x = checkpoint < 0 ? 0 : c.checkpoints.get(checkpoint);
            y = c.centerAt(x);
            speed = Math.max(START_SPEED, Math.min(7, c.cruise[c.column(x)]));
            pitch = 0;
            omega = 0;
            boost = 0;
            // Missed rings ahead of the checkpoint can be tried again; taken ones stay taken.
            nextRing = 0;
            while (nextRing < c.rings.size() && c.rings.get(nextRing).x() <= x) nextRing++;
            for (int i = nextRing; i < ringState.length; i++) {
                if (ringState[i] == MISSED) ringState[i] = ARMED;
            }
            // Rockets ahead come back too (points don't, so nothing can be farmed).
            for (int i = 0; i < gemTaken.length; i++) {
                Gem g = c.gems.get(i);
                if (g.kind() == GemKind.ROCKET && g.x() > x) gemTaken[i] = false;
            }
            nextGem = 0;
            if (ev != null) ev.respawn();
        }

        private static float segmentDistance(float qx, float qy, float ax, float ay, float bx, float by) {
            float dx = bx - ax, dy = by - ay;
            float len2 = dx * dx + dy * dy;
            float t = len2 <= 0 ? 0 : Draw.clamp01(((qx - ax) * dx + (qy - ay) * dy) / len2);
            float ex = ax + dx * t - qx, ey = ay + dy * t - qy;
            return (float) Math.sqrt(ex * ex + ey * ey);
        }
    }

    // ---------------------------------------------------------------- generation

    /** Builds the course for a round. Public so bots and previews can inspect it. */
    public static Course generate(long seed, float speed, int durationMs) {
        Random random = new Random(seed);
        int ticks = Math.max(200, durationMs / 50);
        float expected = ticks * 5.2f;
        float length = ticks * 8.5f + 400;
        int n = PRE + (int) (length / B) + 30;
        Course c = new Course(n, expected);
        float gapScale = Math.max(0.82f, 1.08f - 0.08f * speed);

        // 1. The tunnel: a descending centre line with long slope segments and waves.
        float[] center = new float[n];
        float[] half = new float[n];
        float y = 0, slope = 0;
        int segment = 18;
        float ph1 = random.nextFloat() * 7, ph2 = random.nextFloat() * 7, ph3 = random.nextFloat() * 7;
        float l1 = 50 + random.nextFloat() * 14, l2 = 22 + random.nextFloat() * 6;
        List<Integer> climbs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float x = c.columnX(i);
            float p = Draw.clamp01(x / expected);
            if (i > PRE + 16 && --segment <= 0) {
                if (random.nextFloat() < 0.2f && p > 0.08f) {
                    slope = -(0.03f + random.nextFloat() * 0.07f);
                    climbs.add(i);
                    segment = 16 + random.nextInt(14);
                } else {
                    slope = 0.04f + random.nextFloat() * 0.18f;
                    segment = 26 + random.nextInt(34);
                }
            }
            y += slope * B;
            float waveIn = Draw.clamp01((i - PRE - 10) / 20f);
            float wave = (16 + 18 * p) * (float) Math.sin(x / (l1 * B / 12) + ph1)
                    + (5 + 9 * p) * (float) Math.sin(x / (l2 * B / 12) + ph2);
            center[i] = y + wave * waveIn;
            half[i] = (Draw.lerp(p, 58, 38) + 7 * (float) Math.sin(x / 90 + ph3)) * gapScale;
            if (i < PRE + 12) half[i] = 60;
        }
        // Keep it flyable: a pilot following the centre line must never run out of energy, so
        // climbs that would need more speed than a glide can hold get flattened.
        float energy = 15;
        for (int i = 1; i < n; i++) {
            float v = Math.min(8, (float) Math.sqrt(2 * energy));
            float drag = DRAG0 + DRAG3 * v * v * v + (v > FAST ? FAST_DRAG * (v - FAST) * (v - FAST) : 0);
            float next = energy + GRAVITY * (center[i] - center[i - 1]) - drag * B * 1.15f;
            float min = 4.6f * 4.6f / 2;
            if (next < min) {
                center[i] += (min - next) / GRAVITY;
                next = min;
            }
            energy = Math.min(32, next);
            c.cruise[i] = (float) Math.sqrt(2 * energy);
        }
        c.cruise[0] = START_SPEED;
        for (int i = 0; i < n; i++) {
            c.ceil[i] = Math.round((center[i] - half[i]) / B) * B;
            c.floor[i] = Math.round((center[i] + half[i]) / B) * B;
            if (c.floor[i] - c.ceil[i] < B * 5) c.floor[i] = c.ceil[i] + B * 5;
        }

        // 2. Checkpoints every 40 columns; obstacles keep clear of them.
        boolean[] keepClear = new boolean[n];
        for (int i = PRE + 40; i < n - 10; i += 40) {
            c.checkpoints.add(c.columnX(i) + B / 2);
            for (int k = i - 2; k <= i + 11 && k < n; k++) keepClear[k] = true;
        }
        for (int k = 0; k < PRE + 22; k++) keepClear[k] = true;

        // 3. Obstacles, more often and nastier further in.
        int i = PRE + 24;
        while (i < n - 6) {
            float x = c.columnX(i);
            float p = Draw.clamp01(x / expected);
            int zone = c.zone(x);
            if (keepClear[i]) { i++; continue; }
            int gapBlocks = Math.round((c.floor[i] - c.ceil[i]) / B);
            float roll = random.nextFloat();
            if (zone == 0) {
                // Canyon: rock spires from the floor and overhangs from the top.
                if (gapBlocks >= 7) {
                    int h = Math.min(gapBlocks - 5, 2 + random.nextInt(2) + (p > 0.15f ? 1 : 0));
                    if (roll < 0.55f) c.floor[i] -= h * B;
                    else c.ceil[i] += h * B;
                }
            } else {
                if (gapBlocks >= 8 && roll < 0.3f && !keepClear[i + 1] && !keepClear[i + 2]) {
                    // A floating rock splitting the way: above or below?
                    int w = 2 + random.nextInt(2);
                    int h = 2 + (gapBlocks >= 10 ? 1 : 0);
                    int top = Math.round(c.ceil[i] / B) + 2 + random.nextInt(Math.max(1, gapBlocks - h - 4) + 1);
                    float iy = top * B;
                    float ix = c.columnX(i);
                    boolean fits = true;
                    for (int k = i; k < i + w; k++) {
                        if (iy - c.ceil[k] < B * 2.5f || c.floor[k] - (iy + h * B) < B * 2.5f) fits = false;
                    }
                    if (fits) {
                        int idx = c.islands.size();
                        c.islands.add(new Island(ix, iy, w * B, h * B));
                        for (int k = i; k < i + w; k++) c.islandAt[k] = idx;
                        // The tighter side has a diamond.
                        float above = iy - c.ceil[i], below = c.floor[i] - (iy + h * B);
                        float gy = above < below ? (c.ceil[i] + iy) / 2 : (iy + h * B + c.floor[i]) / 2;
                        c.gems.add(new Gem(ix + w * B / 2, gy, GemKind.DIAMOND));
                        i += w + 6 + random.nextInt(5);
                        continue;
                    }
                }
                // Steep stretches get only short spikes: you can't pull out of a dive in time.
                float steep = Math.abs(c.floor[Math.min(n - 1, i + 2)] - c.floor[Math.max(0, i - 4)]);
                if (gapBlocks >= 6) {
                    boolean down = roll < 0.62f;
                    int len = Math.min(steep > 36 ? 1 : gapBlocks - 5, 1 + random.nextInt(2) + (p > 0.5f ? 1 : 0) + (random.nextFloat() < 0.3f ? 1 : 0));
                    float sx = c.columnX(i) + B / 2;
                    float base = down ? c.ceil[i] : c.floor[i];
                    c.spikeAt[i] = c.spikes.size();
                    c.spikes.add(new Spike(sx, base, len * B, down));
                    if (random.nextFloat() < 0.45f) {
                        // A diamond tucked just past the tip.
                        float tip = down ? base + len * B : base - len * B;
                        c.gems.add(new Gem(sx, tip + (down ? 9 : -9), GemKind.DIAMOND));
                    }
                }
            }
            int spacing = Math.round(Draw.lerp(p, 11, 6)) + random.nextInt(5);
            i += Math.max(4, spacing);
        }

        // Decoration: lanterns in the cave, lava in the deep dark.
        for (int k = 0; k < n; k++) {
            float x = c.columnX(k);
            int zone = c.zone(x);
            if (zone >= 1 && k % 13 == 5 && c.spikeAt[k] < 0 && c.floor[k] - c.ceil[k] >= B * 6) c.lantern[k] = true;
            if (zone == 2 && random.nextFloat() < 0.5f) c.lava[k] = true;
        }

        // 4. Rings along the way, alternating high and low, away from obstacles.
        float ringR0 = 16 * gapScale, ringR1 = 11.5f * gapScale;
        int k = PRE + 16;
        boolean high = random.nextBoolean();
        while (k < n - 6) {
            float x = c.columnX(k) + B / 2;
            float p = Draw.clamp01(x / c.expected);
            float r = Math.max(10, Draw.lerp(p, ringR0, ringR1));
            boolean blocked = false;
            for (int d = -2; d <= 2; d++) {
                int kk = k + d;
                if (kk < 0 || kk >= n) continue;
                if (c.spikeAt[kk] >= 0 || c.islandAt[kk] >= 0) blocked = true;
            }
            float top = Math.max(c.ceil[k], Math.max(c.ceil[k - 1], c.ceil[k + 1]));
            float bottom = Math.min(c.floor[k], Math.min(c.floor[k - 1], c.floor[k + 1]));
            float room = (bottom - top) / 2 - r - 7;
            if (blocked || room < 0) { k++; continue; }
            float mid = (top + bottom) / 2;
            float off = room * (0.35f + 0.65f * random.nextFloat()) * (high ? -1 : 1);
            if (random.nextFloat() < 0.25f) off *= 0.2f;
            c.rings.add(new Ring(x, mid + off, r));
            high = !high;
            k += 13 + random.nextInt(7);
        }

        // 5. Emerald trails hugging the walls (risky), and rockets.
        int e = PRE + 30;
        while (e < n - 10) {
            int len = 3 + random.nextInt(3);
            boolean nearFloor = random.nextBoolean();
            boolean ok = true;
            for (int d = 0; d < len * 2; d++) {
                int kk = e + d;
                if (kk >= n || c.spikeAt[kk] >= 0 || c.islandAt[kk] >= 0) ok = false;
            }
            if (ok) {
                for (int d = 0; d < len; d++) {
                    int kk = e + d * 2;
                    float gx = c.columnX(kk) + B / 2;
                    float top = Math.max(c.ceil[kk], c.ceil[Math.min(n - 1, kk + 1)]);
                    float bottom = Math.min(c.floor[kk], c.floor[Math.min(n - 1, kk + 1)]);
                    float gy = nearFloor ? bottom - 10 : top + 10;
                    c.gems.add(new Gem(gx, gy, GemKind.EMERALD));
                }
                e += len * 2 + 10 + random.nextInt(16);
            } else {
                e += 3;
            }
        }
        List<Integer> rocketCols = new ArrayList<>();
        for (int r = PRE + 50; r < n - 10; r += 62 + random.nextInt(20)) rocketCols.add(r);
        for (int climb : climbs) rocketCols.add(Math.max(PRE + 20, climb - 4));
        for (int col : rocketCols) {
            int kk = col;
            while (kk < n - 2 && (c.spikeAt[kk] >= 0 || c.islandAt[kk] >= 0)) kk++;
            float gx = c.columnX(kk) + B / 2;
            c.gems.add(new Gem(gx, (c.ceil[kk] + c.floor[kk]) / 2, GemKind.ROCKET));
        }
        c.gems.sort((a, b) -> Float.compare(a.x(), b.x()));
        return c;
    }

    // ---------------------------------------------------------------- game state

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    /** A streak of wind rushing past, in screen space. Cosmetic. */
    private static final class Streak {
        float x, y, len;
        int alpha;
    }

    private final Particles particles = new Particles(0.12f);
    private final List<Popup> popups = new ArrayList<>();
    private final List<Streak> streaks = new ArrayList<>();
    private final Random fx = new Random();
    private TeamLink team;
    private Consumer<Sfx> sound = s -> { };
    private Course course;
    private Pilot pilot;
    private float prevX, prevY, prevPitch;
    private float camX, camY, prevCamX, prevCamY;
    private float lead = 70;
    private boolean spaceHeld, fireQueued, lastRight;
    private int ticks;
    private int shake;
    private int[] ringFlash;
    private int checkpointFlash, lastCheckpoint = -1;
    private int lastWhoosh = -100;
    private final Events events = new Effects();

    @Override public String instruction() { return "FLY!"; }
    @Override public String[] controls() { return new String[]{"SPACE", "W", "D"}; }
    @Override public String[] howTo() {
        return new String[]{"Hold SPACE/W to pull up, let go to dive.", "Fly through rings - the centre scores more!",
                "D fires a rocket. Don't crash!"};
    }
    @Override public int accentColor() { return 0xFF8E5BD8; }
    @Override public boolean teamGame() { return true; }
    @Override public void attachTeam(TeamLink link) { this.team = link; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        course = generate(seed, speed, durationMs);
        pilot = new Pilot(course);
        ringFlash = new int[course.rings.size()];
        prevX = pilot.x;
        prevY = pilot.y;
        camX = prevCamX = pilot.x - lead;
        camY = prevCamY = pilot.y - VIEW_H / 2;
    }

    // ---------------------------------------------------------------- input

    @Override
    public void keyPressed(int key) {
        if (key == Keys.SPACE) spaceHeld = true;
        if (key == Keys.E || key == Keys.F || key == Keys.LEFT_SHIFT) fireQueued = true;
    }

    @Override
    public void keyReleased(int key) {
        if (key == Keys.SPACE) spaceHeld = false;
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 22) popups.remove(i);
        }
        for (int i = 0; i < ringFlash.length; i++) if (ringFlash[i] > 0) ringFlash[i]--;
        if (checkpointFlash > 0) checkpointFlash--;
        if (shake > 0) shake--;
        prevX = pilot.x;
        prevY = pilot.y;
        prevPitch = pilot.pitch;
        prevCamX = camX;
        prevCamY = camY;

        boolean right = input.right();
        if (right && !lastRight) fireQueued = true;
        lastRight = right;

        if (playing) {
            ticks++;
            boolean hold = input.up() || spaceHeld;
            boolean wasCrashed = pilot.crashed();
            pilot.step(course, hold, fireQueued, events);
            fireQueued = false;
            if (wasCrashed && !pilot.crashed()) {
                prevX = pilot.x;
                prevY = pilot.y;
                prevPitch = pilot.pitch;
            }
            if (!pilot.crashed() && pilot.boost > 0) {
                float cos = (float) Math.cos(pilot.pitch), sin = (float) Math.sin(pilot.pitch);
                particles.burst(pilot.x - cos * 9, pilot.y - sin * 9, 2, 1.2f,
                        new int[]{0xFFFFE070, 0xFFFF9030, 0xFFFFFFFF, 0xFF70D0FF}, 1.8f, 9);
            }
            if (!pilot.crashed() && pilot.speed > 7.2f && ticks - lastWhoosh > 30) {
                lastWhoosh = ticks;
                sound.accept(Sfx.WHOOSH);
            }
        } else {
            fireQueued = false;
        }

        updateCamera();
        updateStreaks();
    }

    private void updateCamera() {
        if (pilot.crashed()) {
            // Hold on the crash for a moment, then glide back to the checkpoint.
            if (pilot.crash < CRASH_TICKS - 12) {
                float tx = pilot.respawnTarget(course) - lead;
                float ty = course.centerAt(pilot.respawnTarget(course)) - VIEW_H / 2;
                camX += (tx - camX) * 0.22f;
                camY += (ty - camY) * 0.22f;
            }
            return;
        }
        float targetLead = 74 - Math.max(-6, Math.min(22, (pilot.speed - 5) * 6));
        lead += (targetLead - lead) * 0.08f;
        float tx = pilot.x - lead;
        // Look a little ahead in the direction of travel.
        float ty = pilot.y - VIEW_H / 2 + (float) Math.sin(pilot.pitch) * 26;
        camX += (tx - camX) * 0.5f;
        camY += (ty - camY) * 0.14f;
    }

    private void updateStreaks() {
        float sp = pilot.crashed() ? 0 : pilot.speed;
        for (int i = streaks.size() - 1; i >= 0; i--) {
            Streak s = streaks.get(i);
            s.x -= 6 + sp * 2.2f;
            if (s.x + s.len < 0) streaks.remove(i);
        }
        if (sp > 4.8f && fx.nextFloat() < (sp - 4.8f) * 0.5f) {
            Streak s = new Streak();
            s.x = VIEW_W + fx.nextFloat() * 20;
            s.y = 6 + fx.nextFloat() * (VIEW_H - 12);
            s.len = 12 + sp * 4 + fx.nextFloat() * 14;
            s.alpha = 40 + fx.nextInt(60);
            streaks.add(s);
        }
    }

    /** Sounds, popups and particles for flight events. */
    private final class Effects implements Events {
        @Override
        public void ring(int index, float accuracy, int points, int streak) {
            Ring r = course.rings.get(index);
            ringFlash[index] = 14;
            boolean perfect = accuracy > 0.75f;
            popups.add(new Popup("+" + points, r.x(), r.y() - r.r() - 8, perfect ? 0xFF55FFFF : 0xFFFFFF55, new int[1]));
            if (perfect) popups.add(new Popup("PERFECT", r.x(), r.y() + r.r() + 2, 0xFF55FFFF, new int[1]));
            particles.burst(r.x(), r.y(), perfect ? 16 : 9, 2.4f,
                    perfect ? new int[]{0xFF55FFFF, 0xFFFFFFFF, 0xFFFFE070} : new int[]{0xFFFFE070, 0xFFFFC030}, 2f, 12);
            sound.accept(Sfx.note(Math.min(9, 2 + streak)));
            if (perfect) sound.accept(Sfx.XP);
        }

        @Override
        public void ringMissed(int index) {
            Ring r = course.rings.get(index);
            popups.add(new Popup("miss", r.x(), r.y() - r.r() - 8, 0xFFAAAAAA, new int[1]));
            sound.accept(Sfx.ARROW_MISS);
        }

        @Override
        public void gem(int index, int points) {
            Gem g = course.gems.get(index);
            switch (g.kind()) {
                case EMERALD -> {
                    popups.add(new Popup("+1", g.x(), g.y() - 10, 0xFF55FF55, new int[1]));
                    particles.burst(g.x(), g.y(), 6, 1.6f, new int[]{0xFF55FF55, 0xFF17DD62}, 1.6f, 9);
                    sound.accept(Sfx.CATCH);
                }
                case DIAMOND -> {
                    popups.add(new Popup("+3", g.x(), g.y() - 10, 0xFF55FFFF, new int[1]));
                    particles.burst(g.x(), g.y(), 12, 2f, new int[]{0xFF55FFFF, 0xFFFFFFFF, 0xFF2BC7AC}, 1.8f, 12);
                    sound.accept(Sfx.XP);
                }
                case ROCKET -> {
                    popups.add(new Popup(pilot.rockets >= MAX_ROCKETS ? "FULL" : "ROCKET", g.x(), g.y() - 12, 0xFFFFAA00, new int[1]));
                    particles.burst(g.x(), g.y(), 8, 1.8f, new int[]{0xFFFF5555, 0xFFFFFFFF}, 1.6f, 9);
                    sound.accept(Sfx.CHEST);
                }
            }
        }

        @Override
        public void crash(float x, float y) {
            shake = 8;
            int zone = course.zone(x);
            String tex = zone == 0 ? "block/terracotta" : zone == 1 ? "block/dripstone_block" : "block/deepslate";
            particles.burstTexture(x, y, 14, 3f, tex, 2.6f, 14);
            particles.burst(x, y, 10, 2.6f, new int[]{0xFFFFFFFF, 0xFFB0B0B0}, 2f, 10);
            popups.add(new Popup("CRASH!", x, y - 16, 0xFFFF5555, new int[1]));
            sound.accept(Sfx.HURT);
            sound.accept(Sfx.BREAK);
        }

        @Override
        public void respawn() {
            sound.accept(Sfx.WHOOSH);
        }

        @Override
        public void checkpoint(int index) {
            if (index <= lastCheckpoint) return;
            lastCheckpoint = index;
            checkpointFlash = 30;
            sound.accept(Sfx.BUTTON);
            sound.accept(Sfx.note(7));
        }

        @Override
        public void rocket() {
            sound.accept(Sfx.ROCKET);
            float cos = (float) Math.cos(pilot.pitch), sin = (float) Math.sin(pilot.pitch);
            particles.burst(pilot.x - cos * 8, pilot.y - sin * 8, 14, 2.6f,
                    new int[]{0xFFFFE070, 0xFFFF9030, 0xFFFFFFFF}, 2f, 10);
        }
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float cx = Draw.lerp(partial, prevCamX, camX);
        float cy = Draw.lerp(partial, prevCamY, camY);
        if (shake > 0) {
            cx += (fx.nextFloat() - 0.5f) * shake * 0.6f;
            cy += (fx.nextFloat() - 0.5f) * shake * 0.6f;
        }
        float time = ticks + partial;

        renderBackground(p, cx, cy, time);
        renderCheckpoints(p, cx, cy, time);
        renderRings(p, cx, cy, time, false);
        renderWalls(p, cx, cy, time);
        renderGems(p, cx, cy, time);
        renderPlayer(p, cx, cy, partial);
        renderRings(p, cx, cy, time, true);

        p.push();
        p.translate(-cx, -cy);
        particles.render(p, partial);
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.7f, Draw.fade(pop.color(), 1.6f - t / 14f));
        }
        p.pop();

        for (Streak s : streaks) {
            Draw.rect(p, s.x, s.y, s.len, 1, Draw.withAlpha(0xFFFFFFFF, s.alpha));
        }
        renderHud(p, time);
        // Cover anything drawn past the flying area, then the standings on top.
        Draw.rect(p, VIEW_W, 0, CANVAS_W - VIEW_W, VIEW_H, 0xFF101018);
        TeamPanel.render(p, team.board());
    }

    private void renderBackground(Painter p, float cx, float cy, float time) {
        // Blend between zone backdrops around the zone borders.
        float mid = cx + VIEW_W / 2;
        float b1 = course.expected * 0.3f, b2 = course.expected * 0.64f;
        float t1 = Draw.clamp01((mid - b1 + 160) / 320f);
        float t2 = Draw.clamp01((mid - b2 + 160) / 320f);
        if (t1 < 1) canyonSky(p, cx, cy, 1);
        if (t1 > 0 && t2 < 1) caveBack(p, cx, cy, t1 >= 1 ? 1 : t1, false);
        if (t2 > 0) caveBack(p, cx, cy, t2, true);
    }

    private void canyonSky(Painter p, float cx, float cy, float alpha) {
        // Sunset: purple high up, burning orange near the horizon.
        float horizon = 120 - cy * 0.06f;
        Draw.gradient(p, 0, 0, VIEW_W, Math.max(1, horizon), 0xFF3B2A6B, 0xFFE8743B);
        Draw.gradient(p, 0, horizon, VIEW_W, VIEW_H - horizon + 1, 0xFFF7A34B, 0xFFB5532E);
        // Square setting sun.
        float sunY = horizon - 26;
        Draw.rect(p, 150, sunY - 4, 36, 36, 0x50FFE9A0);
        Draw.rect(p, 156, sunY + 2, 24, 24, 0xFFFFE08A);
        // Distant mesas, two parallax layers of stepped blocks.
        mesas(p, cx * 0.12f, horizon + 4, 10, 0xFF9C4A35, 11);
        mesas(p, cx * 0.25f, horizon + 18, 14, 0xFF7A3527, 29);
    }

    private static void mesas(Painter p, float scroll, float baseY, float block, int color, int seed) {
        float span = 26 * block;
        float off = -(((scroll % span) + span) % span);
        for (float x0 = off; x0 < VIEW_W; x0 += span) {
            for (int c = 0; c < 26; c++) {
                int h = mesaHeight(c, seed);
                if (h <= 0) continue;
                Draw.rect(p, x0 + c * block, baseY - h * block * 0.5f, block + 0.1f, h * block * 0.5f + 200, color);
            }
        }
    }

    private static int mesaHeight(int c, int seed) {
        int[] profile = {0, 0, 3, 5, 6, 6, 6, 5, 0, 0, 0, 2, 3, 4, 4, 2, 0, 0, 4, 7, 8, 8, 8, 7, 4, 0};
        return profile[(c + seed) % profile.length];
    }

    private void caveBack(Painter p, float cx, float cy, float alpha, boolean deep) {
        int a = Math.round(255 * alpha);
        int top = deep ? 0xFF070A12 : 0xFF17151C;
        int bottom = deep ? 0xFF102027 : 0xFF2A2430;
        Draw.gradient(p, 0, 0, VIEW_W, VIEW_H, Draw.withAlpha(top, a), Draw.withAlpha(bottom, a));
        // A far rock wall made of big dim blocks with dark gaps, scrolling slowly.
        float size = 24;
        float sx = cx * 0.45f, sy = cy * 0.45f;
        int c0 = (int) Math.floor(sx / size), r0 = (int) Math.floor(sy / size);
        String tex = deep ? "block/deepslate" : "block/stone";
        int tint = deep ? 0xFF1A2229 : 0xFF2A262B;
        for (int r = r0; r <= r0 + (int) (VIEW_H / size) + 1; r++) {
            for (int c = c0; c <= c0 + (int) (VIEW_W / size) + 1; c++) {
                int h = hash(c, r);
                if ((h & 7) < 2) continue;
                int t = Draw.withAlpha((h & 16) != 0 ? tint : Draw.mix(tint, 0xFF000000, 0.25f), a);
                p.texture(tex, c * size - sx, r * size - sy, size, size, 0, 0, 16, 16, 16, 16, t);
                if (deep && (h & 63) == 3) {
                    Draw.rect(p, c * size - sx + 8, r * size - sy + 8, 4, 4, Draw.withAlpha(0xFF2FE0D0, a / 3));
                }
            }
        }
        if (deep) {
            // Lava glow rising from below.
            Draw.gradient(p, 0, VIEW_H * 0.55f, VIEW_W, VIEW_H * 0.45f, Draw.withAlpha(0x00FF5A00, 0), Draw.withAlpha(0xFFFF5A00, a / 4));
        }
    }

    private static int hash(int a, int b) {
        int h = a * 73856093 ^ b * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return h & 0x7FFFFFFF;
    }

    private static final String[] CANYON_BANDS = {"orange_terracotta", "terracotta", "yellow_terracotta", "terracotta",
            "white_terracotta", "orange_terracotta", "red_terracotta", "brown_terracotta", "terracotta", "light_gray_terracotta"};

    private void renderWalls(Painter p, float cx, float cy, float time) {
        int c0 = course.column(cx) - 1, c1 = course.column(cx + VIEW_W) + 1;
        int r0 = (int) Math.floor(cy / B), r1 = (int) Math.floor((cy + VIEW_H) / B);
        int lavaFrame = (int) (time * 0.5f) % 20;
        for (int i = Math.max(0, c0); i <= Math.min(course.columns() - 1, c1); i++) {
            float x = course.columnX(i);
            int zone = course.zone(x);
            float sx = x - cx;
            float ceil = course.ceil[i], floor = course.floor[i];
            for (int r = r0; r <= r1; r++) {
                float y = r * B;
                int depth;
                boolean isFloor;
                if (y + B <= ceil + 0.1f) {
                    depth = Math.round((ceil - y - B) / B);
                    isFloor = false;
                } else if (y >= floor - 0.1f) {
                    depth = Math.round((y - floor) / B);
                    isFloor = true;
                } else {
                    continue;
                }
                float sy = y - cy;
                if (zone == 2 && isFloor && depth == 0 && course.lava[i]) {
                    p.texture("block/lava_still", sx, sy, B, B, 0, lavaFrame * 16, 16, 16, 16, 320, Draw.WHITE);
                    continue;
                }
                String tex = wallTexture(zone, i, r, depth, isFloor);
                p.texture("block/" + tex, sx, sy, B + 0.05f, B + 0.05f, 0, 0, 16, 16, 16, 16, wallTint(zone, depth));
            }
            // Edge highlights so the walls read clearly against the background.
            Draw.rect(p, sx, floor - cy, B, 1, zone == 0 ? 0x60FFE0B0 : 0x40FFFFFF);
            Draw.rect(p, sx, ceil - cy - 1, B, 1, 0x50000000);
            if (zone == 0 && hash(i, 7) % 5 == 0) {
                Draw.icon(p, "block/dead_bush", sx + 1, floor - cy - B + 1, B - 2);
            }
            if (zone >= 1 && hash(i, 3) % 4 == 0) {
                p.texture("block/glow_lichen", sx, ceil - cy, B, B * 0.6f, 0, 0, 16, 10, 16, 16, 0xFFFFFFFF);
            }
            if (course.lantern[i]) {
                lantern(p, sx + B / 2, ceil - cy, zone == 2);
            }
            int s = course.spikeAt[i];
            if (s >= 0) spike(p, course.spikes.get(s), cx, cy);
        }
        for (Island is : course.islands) {
            if (is.x() + is.w() < cx || is.x() > cx + VIEW_W) continue;
            int zone = course.zone(is.x());
            for (float bx = 0; bx < is.w() - 0.1f; bx += B) {
                for (float by = 0; by < is.h() - 0.1f; by += B) {
                    boolean edge = by == 0;
                    String tex = zone == 2 ? (edge ? "sculk" : "deepslate") : (edge ? "moss_block" : "tuff");
                    p.texture("block/" + tex, is.x() + bx - cx, is.y() + by - cy, B + 0.05f, B + 0.05f, 0, 0, 16, 16, 16, 16,
                            edge ? 0xFFE0E0E0 : 0xFFB8B8B8);
                }
            }
            Draw.rect(p, is.x() - cx, is.y() + is.h() - cy - 1, is.w(), 1, 0x60000000);
        }
    }

    private static String wallTexture(int zone, int col, int row, int depth, boolean isFloor) {
        int h = hash(col, row);
        switch (zone) {
            case 0 -> {
                if (isFloor && depth == 0) return "red_sand";
                return CANYON_BANDS[Math.floorMod(row, CANYON_BANDS.length)];
            }
            case 1 -> {
                if (depth == 0) return isFloor ? (h % 3 == 0 ? "moss_block" : "dripstone_block") : "dripstone_block";
                return h % 5 == 0 ? "tuff" : h % 11 == 0 ? "copper_ore" : "stone";
            }
            default -> {
                if (depth == 0 && isFloor) return h % 3 == 0 ? "sculk" : "deepslate_tiles";
                if (h % 17 == 0) return "amethyst_block";
                if (h % 23 == 0) return "deepslate_diamond_ore";
                return "deepslate";
            }
        }
    }

    private static int wallTint(int zone, int depth) {
        float light = zone == 0 ? 1f : zone == 1 ? 0.85f : 0.75f;
        float d = depth == 0 ? 1f : depth == 1 ? 0.78f : depth == 2 ? 0.62f : 0.5f;
        if (zone == 0) d = 0.72f + 0.28f * d; // sunlit canyon walls stay bright
        int g = Math.round(255 * light * d);
        return 0xFF000000 | g << 16 | g << 8 | g;
    }

    private static void lantern(Painter p, float x, float ceilY, boolean soul) {
        float chain = 9;
        p.texture("block/iron_chain", x - 1.5f, ceilY, 3, chain, 0, 0, 3, 16, 16, 16, Draw.WHITE);
        String tex = soul ? "block/soul_lantern" : "block/lantern";
        int glow = soul ? 0x3040E0FF : 0x30FFB040;
        Draw.circle(p, x, ceilY + chain + 6, 16, Draw.withAlpha(glow, 26));
        Draw.circle(p, x, ceilY + chain + 6, 10, Draw.withAlpha(glow, 40));
        p.texture(tex, x - 3, ceilY + chain, 6, 3, 1, 0, 4, 2, 16, 48, Draw.WHITE);
        p.texture(tex, x - 4.5f, ceilY + chain + 2, 9, 10, 0, 2, 6, 7, 16, 48, Draw.WHITE);
    }

    private static void spike(Painter p, Spike s, float cx, float cy) {
        int blocks = Math.max(1, Math.round(s.length() / B));
        String dir = s.down() ? "down" : "up";
        for (int k = 0; k < blocks; k++) {
            // k = 0 at the base.
            String part;
            if (k == blocks - 1) part = "tip";
            else if (k == blocks - 2) part = "frustum";
            else if (k == 0) part = "base";
            else part = "middle";
            float y = s.down() ? s.baseY() + k * B : s.baseY() - (k + 1) * B;
            p.texture("block/pointed_dripstone_" + dir + "_" + part, s.x() - B / 2 - cx, y - cy, B, B, 0, 0, 16, 16, 16, 16, 0xFFE8E8E8);
        }
    }

    private void renderCheckpoints(Painter p, float cx, float cy, float time) {
        for (int i = 0; i < course.checkpoints.size(); i++) {
            float x = course.checkpoints.get(i);
            if (x < cx - 20 || x > cx + VIEW_W + 20) continue;
            int col = course.column(x);
            float top = course.ceil[col], bottom = course.floor[col];
            boolean passed = pilot.checkpoint >= i;
            int beam = passed ? 0x6055FF55 : 0x40FFFFFF;
            p.texture("entity/beacon/beacon_beam", x - 3 - cx, top - cy, 6, bottom - top, 0,
                    Math.floorMod((int) (-time * 2), 256), 16, 64, 16, 256, beam);
            Draw.rect(p, x - 0.5f - cx, top - cy, 1, bottom - top, passed ? 0x8055FF55 : 0x50FFFFFF);
            lanternFlag(p, x - cx, top - cy, passed);
        }
    }

    private static void lanternFlag(Painter p, float x, float y, boolean passed) {
        // A banner hanging from the ceiling marks the checkpoint.
        Draw.rect(p, x - 5, y, 10, 1.5f, 0xFF6B4A2A);
        p.texture(passed ? "block/lime_wool" : "block/white_wool", x - 4, y + 1.5f, 8, 13, 0, 0, 8, 13, 16, 16, Draw.WHITE);
        Draw.rect(p, x - 4, y + 14.5f, 8, 1, 0x60000000);
    }

    private void renderRings(Painter p, float cx, float cy, float time, boolean front) {
        int next = -1;
        for (int i = pilot.nextRing; i < course.rings.size(); i++) {
            if (pilot.ringState[i] == Pilot.ARMED) { next = i; break; }
        }
        for (int i = 0; i < course.rings.size(); i++) {
            Ring r = course.rings.get(i);
            if (r.x() < cx - 30) continue;
            if (r.x() > cx + VIEW_W + 30) break;
            byte state = pilot.ringState[i];
            float sx = r.x() - cx, sy = r.y() - cy;
            int color, edge;
            float grow = 0;
            if (state == Pilot.TAKEN) {
                if (ringFlash[i] <= 0) continue;
                float t = 1 - ringFlash[i] / 14f;
                grow = t * 8;
                color = Draw.fade(0xFF7CFF5A, 1 - t);
                edge = Draw.fade(0xFF1E5A10, 1 - t);
            } else if (state == Pilot.MISSED) {
                color = 0x70909090;
                edge = 0x50202020;
            } else if (i == next) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.5f);
                color = Draw.mix(0xFFFFD84A, 0xFFFFFFC0, pulse);
                edge = 0xFF6B4A00;
            } else {
                color = 0xFFE8B030;
                edge = 0xFF5A3A00;
            }
            ring(p, sx, sy, r.r() + grow, color, edge, front);
        }
    }

    /** A hoop seen slightly from the side: the far half before the player, the near half after. */
    private static void ring(Painter p, float x, float y, float r, int color, int edge, boolean front) {
        int n = 30;
        float rx = r * 0.36f;
        for (int pass = 0; pass < 2; pass++) {
            float s = pass == 0 ? 3.6f : 2.2f;
            int col = pass == 0 ? edge : color;
            for (int k = 0; k < n; k++) {
                double a = k * Math.PI * 2 / n;
                float ox = (float) Math.cos(a) * rx, oy = (float) Math.sin(a) * r;
                if ((ox >= 0) != front) continue;
                Draw.rect(p, x + ox - s / 2, y + oy - s / 2, s, s, col);
            }
        }
    }

    private void renderGems(Painter p, float cx, float cy, float time) {
        for (int i = 0; i < course.gems.size(); i++) {
            Gem g = course.gems.get(i);
            if (g.x() < cx - 16) continue;
            if (g.x() > cx + VIEW_W + 16) break;
            if (pilot.gemTaken[i]) continue;
            float bob = (float) Math.sin(time * 0.25f + i) * 1.5f;
            float sx = g.x() - cx, sy = g.y() - cy + bob;
            switch (g.kind()) {
                case EMERALD -> Draw.icon(p, "item/emerald", sx - 4.5f, sy - 4.5f, 9);
                case DIAMOND -> {
                    Draw.circle(p, sx, sy, 7, 0x2855FFFF);
                    Draw.icon(p, "item/diamond", sx - 5, sy - 5, 10);
                }
                case ROCKET -> {
                    Draw.circle(p, sx, sy, 9, 0x30FFAA00);
                    Draw.icon(p, "item/firework_rocket", sx - 6, sy - 6, 12);
                    if (((int) time / 3 + i) % 4 == 0) Draw.rect(p, sx + 4, sy - 6, 1.5f, 1.5f, 0xFFFFFFFF);
                }
            }
        }
    }

    private void renderPlayer(Painter p, float cx, float cy, float partial) {
        boolean crashed = pilot.crashed();
        if (crashed && pilot.crash < CRASH_TICKS - 10) return; // gone, waiting to respawn
        float x = Draw.lerp(partial, prevX, pilot.x) - cx;
        float y = Draw.lerp(partial, prevY, pilot.y) - cy;
        float pitch = Draw.lerp(partial, prevPitch, pilot.pitch);
        int tint = crashed ? 0xFFFF6060 : Draw.WHITE;
        boolean pulling = pilot.omega < -0.02f;
        float spread = Draw.clamp01((-pilot.omega) * 6 + 0.35f);

        p.push();
        p.translate(x, y);
        p.rotate((float) Math.PI / 2 + pitch);
        // Local frame: the doll stands upright with its centre at the origin; up = forward.
        float s = DOLL;
        float shoulderX = -1.5f * s, shoulderY = -7.5f * s;
        // Wings swept back along the body; they open up when pulling up (air brake).
        wing(p, shoulderX, shoulderY, s, 0.32f + spread * 0.45f, Draw.mix(tint, 0xFF000000, 0.4f) | 0xFF000000);
        float legs = pulling ? 0.25f : 0.08f;
        PlayerDoll.draw(p, 0, 16 * s, s, true, legs, 0.15f, -0.1f, null, tint);
        wing(p, shoulderX, shoulderY, s, 0.12f + spread * 0.3f, tint);
        if (pilot.boost > 0 && !crashed) {
            // The rocket held out in front.
            p.texture("item/firework_rocket", 1 * s, -22 * s, 7, 7, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        }
        p.pop();
    }

    /** One elytra wing pivoting on the shoulder, swung out by {@code angle} radians. */
    private static void wing(Painter p, float px, float py, float s, float angle, int tint) {
        p.push();
        p.translate(px, py);
        p.rotate(angle);
        p.texture("entity/equipment/wings/elytra", -6.5f * s, -1 * s, 7 * s, 19 * s, 36, 2, 10, 20, 64, 32, tint);
        p.pop();
    }

    private void renderHud(Painter p, float time) {
        // Rockets in hotbar slots, bottom left.
        float slot = 16;
        float y = VIEW_H - slot - 4;
        for (int i = 0; i < MAX_ROCKETS; i++) {
            float x = 4 + i * (slot + 1);
            Draw.slot(p, x, y, slot);
            if (i < pilot.rockets) Draw.icon(p, "item/firework_rocket", x + 2, y + 2, slot - 4);
        }
        if (pilot.rockets > 0) Draw.text(p, "D", 4 + MAX_ROCKETS * (slot + 1) + 2, y + 4, 0xFFFFFFFF);

        // Ring combo, top left.
        if (pilot.streak > 1) {
            float mult = 1 + 0.1f * Math.min(pilot.streak - 1, 10);
            String label = String.format(java.util.Locale.ROOT, "x%.1f", mult);
            Draw.outlinedText(p, label, 4 + p.textWidth(label) / 2f, 5, pilot.streak >= 11 ? 0xFF55FFFF : 0xFFFFD84A);
            String rings = pilot.streak + " rings";
            p.text(rings, 6 + p.textWidth(label), 5, 0xFFE0E0E0, true);
        }
        // Speed gauge, a thin bar under the combo.
        float speedFrac = Draw.clamp01((pilot.speed - 1) / (MAX_SPEED - 1));
        Draw.rect(p, 4, 16, 40, 3, 0x90000000);
        Draw.rect(p, 4.5f, 16.5f, 39 * speedFrac, 2, pilot.boost > 0 ? 0xFFFFAA00 : pilot.speed < STALL + 0.4f ? 0xFFFF5555 : 0xFF7FD0FF);

        if (checkpointFlash > 0) {
            float a = Draw.clamp01(checkpointFlash / 10f);
            Draw.headline(p, "CHECKPOINT", VIEW_W / 2, 26, 1.2f, Draw.fade(0xFF55FF55, a));
        }
        if (pilot.crashed() && pilot.crash < CRASH_TICKS - 8) {
            Draw.headline(p, "CRASHED", VIEW_W / 2, VIEW_H / 2 - 10, 1.6f, 0xFFFF5555);
            Draw.centeredText(p, "back to checkpoint...", VIEW_W / 2, VIEW_H / 2 + 6, 0xFFE0E0E0);
        }
    }

    // ---------------------------------------------------------------- bot / preview access

    public Course course() { return course; }
    public Pilot pilot() { return pilot; }

    @Override
    public int score() {
        return pilot == null ? 0 : pilot.points + (int) (pilot.maxX / DIST_UNIT);
    }

    @Override public Outcome outcome() { return Outcome.PENDING; }
    @Override public Outcome onTimeUp() { return Outcome.WON; }
}
