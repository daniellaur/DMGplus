package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.PlayerDoll;
import github.daniellaur.dmgplus.client.microgame.Sfx;
import github.daniellaur.dmgplus.client.microgame.TeamLink;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;

/**
 * Team game: hold the village wall. You stand on the wall's tower at the left with a bow; mobs
 * walk in from the right along three paths at different depths. Click to shoot: the arrow is
 * lobbed and lands exactly where you clicked, after a flight time that grows with distance, so
 * moving mobs have to be led. A short draw time (~0.35 s) stops spam.
 *
 * <ul>
 *   <li>Zombie: slow, takes 2 hits (a headshot kills at once). 10 points.</li>
 *   <li>Baby zombie: small and fast, 1 hit. 15 points.</li>
 *   <li>Spider: darts forward in bursts and pauses in between, 1 hit. 15 points.</li>
 *   <li>Skeleton: stops at range and shoots arrows at the wall, 1 hit. 20 points.</li>
 *   <li>Creeper: 1 hit. Shot, it explodes where it stands and takes nearby mobs with it
 *       (chain reactions!); reaching the wall, it blows up the wall and stuns you.</li>
 *   <li>Golden husk: rare, fast, worth 60. Lets nothing happen if it gets away.</li>
 * </ul>
 *
 * Scoring: each kill scores its points (+50% for a headshot) times the combo multiplier
 * (x2 from 4 kills in a row, x3 from 10, x4 from 20). Several kills from one arrow (creeper
 * blasts) add a multi-kill bonus. Missing, a mob breaching the wall or a skeleton arrow hitting
 * it resets the combo, but the score itself never goes down. Waves come from the shared seed,
 * so every player faces the same mobs.
 */
public final class VillageDefenseGame implements Microgame {

    // ---------------------------------------------------------------- layout

    public static final float W = TeamPanel.PLAY_W;
    public static final float HORIZON = 64;
    /** Feet line of the three paths, far to near. */
    public static final float[] LANE_Y = {94, 126, 164};
    /** Draw scale (canvas units per texel) on each path. */
    public static final float[] LANE_SCALE = {depthScale(LANE_Y[0]), depthScale(LANE_Y[1]), depthScale(LANE_Y[2])};
    /** Mobs that get this far have reached the wall. */
    public static final float WALL_X = 46;
    public static final float PLAYER_X = 24;
    public static final float PLAYER_FEET = 57;
    private static final float PLAYER_SCALE = 0.9f;
    public static final float SHOULDER_Y = PLAYER_FEET - 22 * PLAYER_SCALE;
    public static final int COOLDOWN_TICKS = 7;
    private static final int BUFFER_TICKS = 3;
    private static final int STUN_TICKS = 30;
    private static final int DEATH_TICKS = 12;
    private static final float SPAWN_X = W + 14;
    private static final int[] TIER_AT = {0, 4, 10, 20};
    private static final int[] TIER_COLOR = {0xFFFFFFFF, 0xFF55FF55, 0xFF55FFFF, 0xFFFFAA00};

    /** Canvas units per texel at a given screen height of the ground (simple perspective). */
    public static float depthScale(float y) {
        return 0.34f + (y - HORIZON) / (CANVAS_H - HORIZON) * 0.56f;
    }

    /** Ticks an arrow takes to land at (x, y): shared with the bots. */
    public static int flightTicks(float x, float y) {
        float dist = (float) Math.hypot(x - PLAYER_X, y - SHOULDER_Y);
        return Math.round(3 + dist / 24f);
    }

    // ---------------------------------------------------------------- mobs

    public enum Kind {
        //       hp  pts  speed size    body box (texels)        head box (texels)
        ZOMBIE(2, 10, 0.40f, 1.0f, -10, -32, 6, 0, -6.5f, -32, 5, -23.5f),
        BABY(1, 15, 1.05f, 0.62f, -9, -35, 6, 0, -8, -35, 6.5f, -24),
        SPIDER(1, 15, 1.55f, 1.0f, -15, -14, 11, 0, -15, -13, -6, -3),
        SKELETON(1, 20, 0.62f, 1.0f, -8, -32, 5, 0, -6.5f, -32, 5, -23.5f),
        CREEPER(1, 15, 0.50f, 1.0f, -5, -26, 6, 0, -5, -26, 6, -17.5f),
        GOLDEN(1, 60, 1.30f, 1.0f, -10, -32, 6, 0, -6.5f, -32, 5, -23.5f);

        public final int hp, points;
        public final float speed, size;
        public final float bx0, by0, bx1, by1, hx0, hy0, hx1, hy1;

        Kind(int hp, int points, float speed, float size, float bx0, float by0, float bx1, float by1,
             float hx0, float hy0, float hx1, float hy1) {
            this.hp = hp;
            this.points = points;
            this.speed = speed;
            this.size = size;
            this.bx0 = bx0;
            this.by0 = by0;
            this.bx1 = bx1;
            this.by1 = by1;
            this.hx0 = hx0;
            this.hy0 = hy0;
            this.hx1 = hx1;
            this.hy1 = hy1;
        }
    }

    /** One mob on a path. Public getters are for the preview bots. */
    public static final class Mob {
        final Kind kind;
        final int lane;
        float x, prevX, vx, knock, walk, spd;
        int hp, age, hurt, dying = -1, fuse, shootTimer, phase;
        float stopX;
        /** Arrows sticking in it: texel x, texel y, angle. */
        final List<float[]> stuck = new ArrayList<>();

        Mob(Kind kind, int lane, float param) {
            this.kind = kind;
            this.lane = lane;
            this.hp = kind.hp;
            this.x = this.prevX = SPAWN_X;
            this.stopX = param;
            this.phase = (int) param;
        }

        public Kind kind() { return kind; }
        public int lane() { return lane; }
        public float x() { return x; }
        /** Movement this tick (negative = toward the wall). */
        public float vx() { return vx; }
        public boolean alive() { return dying < 0; }
        public int hp() { return hp; }
        public float scale() { return LANE_SCALE[lane] * kind.size; }
        public float feetY() { return LANE_Y[lane]; }
        public float headX() { return x + (kind.hx0 + kind.hx1) / 2 * scale(); }
        public float headY() { return LANE_Y[lane] + (kind.hy0 + kind.hy1) / 2 * scale(); }
        public float bodyX() { return x + (kind.bx0 + kind.bx1) / 2 * scale(); }
        public float bodyY() { return LANE_Y[lane] + (kind.by0 + kind.by1) / 2 * scale(); }
        /** True while a spider is resting between dashes. */
        public boolean pausing() { return kind == Kind.SPIDER && spiderCycle() >= 17; }
        public int spiderCycle() { return (age + phase) % 28; }
        public boolean fusing() { return fuse > 0; }
        /** Walking speed per tick (while it walks). */
        public float walkSpeed() { return spd; }
        public int age() { return age; }
        public int phase() { return phase; }
        public float stopX() { return stopX; }
    }

    private record Spawn(int tick, Kind kind, int lane, float param) {
    }

    private static final class Arrow {
        float fromX, fromY, toX, toY, arc;
        int age, flight;
    }

    /** An arrow stuck in the ground or the wall, fading out after a while. */
    private static final class StuckArrow {
        float x, y, angle, size;
        int age;
    }

    private static final class Popup {
        String text;
        float x, y, scale;
        int color, age, life;
    }

    private record Blast(float x, int lane, boolean shot) {
    }

    // ---------------------------------------------------------------- state

    private final Particles particles = new Particles(0.18f);
    private final Random fx = new Random();
    private final List<Spawn> spawns = new ArrayList<>();
    private final List<Mob> mobs = new ArrayList<>();
    private final List<Arrow> arrows = new ArrayList<>();
    private final List<Arrow> enemyArrows = new ArrayList<>();
    private final List<StuckArrow> stuck = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private final Deque<Blast> blasts = new ArrayDeque<>();
    private final List<float[]> decor = new ArrayList<>();
    private TeamLink team;
    private Consumer<Sfx> sound;
    private float speedMul = 1;
    private int[] waveStarts = new int[0];
    private int nextSpawn;
    private int ticks;
    private int cooldown, stun;
    private float aimX = 150, aimY = 120;
    private boolean pending;
    private float pendingX, pendingY;
    private int combo, bestCombo, score, kills, shots, hits, breaches;
    private int wallFlash, comboFlash, bannerAge = 999, bannerWave;
    private float shake;
    private float clouds;
    private int multiKillCount;

    @Override public String instruction() { return "DEFEND THE VILLAGE!"; }
    @Override public String[] controls() { return new String[]{"MOUSE", "CLICK"}; }

    @Override
    public String[] howTo() {
        return new String[]{
                "Arrows land where you click: lead moving mobs!",
                "Headshots and creeper blasts pay extra.",
                "Misses and breaches reset your combo."};
    }

    @Override public int accentColor() { return 0xFF8A5A2B; }
    @Override public boolean teamGame() { return true; }
    @Override public void attachTeam(TeamLink link) { this.team = link; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        this.speedMul = 0.75f + 0.25f * speed;
        Random random = new Random(seed);
        generate(random, speed, durationMs);
        // Flowers and grass tufts between the paths (cosmetic, but the same for everyone).
        Random d = new Random(seed ^ 0x5DEECE66DL);
        for (int i = 0; i < 26; i++) {
            float y = HORIZON + 6 + d.nextFloat() * (CANVAS_H - HORIZON - 6);
            boolean onPath = false;
            for (float ly : LANE_Y) if (y > ly - 12 * depthScale(ly) && y < ly + 6 * depthScale(ly)) onPath = true;
            if (onPath) continue;
            decor.add(new float[]{WALL_X + 8 + d.nextFloat() * (W - WALL_X - 8), y, d.nextInt(5)});
        }
        decor.sort(Comparator.comparingDouble(a -> a[1]));
    }

    /** Builds every wave from the shared seed: more and nastier mobs as the round goes on. */
    private void generate(Random r, float speed, int durationMs) {
        int total = durationMs / 50;
        int waves = Math.max(3, Math.round(durationMs / 18000f));
        int waveLen = total / waves;
        waveStarts = new int[waves];
        float pace = 0.6f + 0.4f * speed;
        for (int w = 0; w < waves; w++) {
            int start = w * waveLen;
            waveStarts[w] = start;
            float f = w / (float) (waves - 1);
            int t = start + (w == 0 ? 16 : 34);
            int end = start + waveLen - 12;
            if (w >= 1) {
                spawns.add(new Spawn(start + 50 + r.nextInt(Math.max(1, waveLen - 110)), Kind.GOLDEN, r.nextInt(3), 0));
            }
            while (t < end) {
                Kind k = pick(r, f, w);
                int lane = r.nextInt(3);
                boolean packable = k == Kind.ZOMBIE || k == Kind.SPIDER || k == Kind.BABY;
                int pack = packable && r.nextFloat() < 0.12f + 0.2f * f ? 2 + r.nextInt(2) : 1;
                for (int i = 0; i < pack; i++) {
                    float param = k == Kind.SKELETON ? 115 + r.nextFloat() * 60 : r.nextInt(28);
                    spawns.add(new Spawn(t + i * 9, k, lane, param));
                }
                float interval = Draw.lerp(f, 26, 11) / pace * (pack > 1 ? 1.7f : 1f);
                t += Math.max(6, Math.round(interval * (0.7f + r.nextFloat() * 0.6f)));
            }
        }
        spawns.sort(Comparator.comparingInt(Spawn::tick));
    }

    private static Kind pick(Random r, float f, int wave) {
        float[] weight = {
                1.0f - 0.45f * f,                         // zombie
                wave >= 2 ? 0.22f + 0.15f * f : 0,        // baby
                wave >= 1 ? 0.30f + 0.30f * f : 0.08f,    // spider
                wave >= 1 ? 0.18f + 0.14f * f : 0,        // skeleton
                wave >= 1 ? 0.22f + 0.16f * f : 0.10f};   // creeper
        Kind[] kinds = {Kind.ZOMBIE, Kind.BABY, Kind.SPIDER, Kind.SKELETON, Kind.CREEPER};
        float sum = 0;
        for (float x : weight) sum += x;
        float roll = r.nextFloat() * sum;
        for (int i = 0; i < kinds.length; i++) {
            roll -= weight[i];
            if (roll < 0) return kinds[i];
        }
        return Kind.ZOMBIE;
    }

    // ---------------------------------------------------------------- input

    @Override
    public void mouseMoved(float x, float y) {
        aimX = x;
        aimY = y;
    }

    @Override
    public void mousePressed(float x, float y, boolean right) {
        aimX = x;
        aimY = y;
        if (stun > 0) return;
        if (cooldown == 0) {
            fire(x, y);
        } else if (cooldown <= BUFFER_TICKS) {
            // A click just before the bow is drawn still counts: fire as soon as it's ready.
            pending = true;
            pendingX = x;
            pendingY = y;
        }
    }

    private void fire(float x, float y) {
        x = Math.max(WALL_X + 4, Math.min(W - 2, x));
        y = Math.max(2, Math.min(CANVAS_H - 2, y));
        Arrow a = new Arrow();
        float[] tip = bowTip(x, y);
        a.fromX = tip[0];
        a.fromY = tip[1];
        a.toX = x;
        a.toY = y;
        a.flight = flightTicks(x, y);
        a.arc = 6 + (float) Math.hypot(x - a.fromX, y - a.fromY) * 0.13f;
        arrows.add(a);
        cooldown = COOLDOWN_TICKS;
        shots++;
        sound.accept(Sfx.BOW);
    }

    private float[] bowTip(float x, float y) {
        double angle = Math.atan2(y - SHOULDER_Y, x - PLAYER_X);
        return new float[]{PLAYER_X + (float) Math.cos(angle) * 13, SHOULDER_Y + (float) Math.sin(angle) * 13};
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        clouds += 0.12f;
        shake *= 0.8f;
        if (wallFlash > 0) wallFlash--;
        if (comboFlash > 0) comboFlash--;
        bannerAge++;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age > popups.get(i).life) popups.remove(i);
        }
        for (int i = stuck.size() - 1; i >= 0; i--) {
            if (++stuck.get(i).age > 110) stuck.remove(i);
        }
        if (!playing) return;

        ticks++;
        for (int w = 0; w < waveStarts.length; w++) {
            if (ticks == waveStarts[w] + 1) {
                bannerWave = w;
                bannerAge = 0;
                if (w > 0) sound.accept(Sfx.SPEED_UP);
            }
        }
        while (nextSpawn < spawns.size() && spawns.get(nextSpawn).tick() <= ticks) {
            Spawn s = spawns.get(nextSpawn++);
            Mob m = new Mob(s.kind(), s.lane(), s.param());
            if (m.kind == Kind.SKELETON) m.shootTimer = 24;
            mobs.add(m);
        }

        if (cooldown > 0) cooldown--;
        if (stun > 0) stun--;
        if (pending && cooldown == 0) {
            pending = false;
            if (stun == 0) fire(pendingX, pendingY);
        }

        for (int i = arrows.size() - 1; i >= 0; i--) {
            Arrow a = arrows.get(i);
            if (++a.age >= a.flight) {
                arrows.remove(i);
                land(a);
            }
        }

        tickMobs();

        for (int i = enemyArrows.size() - 1; i >= 0; i--) {
            Arrow a = enemyArrows.get(i);
            if (++a.age >= a.flight) {
                enemyArrows.remove(i);
                StuckArrow s = new StuckArrow();
                s.x = a.toX;
                s.y = a.toY;
                s.angle = (float) Math.PI + 0.35f;
                s.size = 9;
                stuck.add(s);
                wallFlash = 6;
                particles.burstTexture(a.toX + 2, a.toY, 4, 1.5f, "block/stone_bricks", 2f, 8);
                sound.accept(Sfx.ARROW_HIT);
                loseCombo("HIT!", a.toX + 14, a.toY - 6);
            }
        }
    }

    /** An arrow came down: hit the front-most mob under the landing point, or stick in the ground. */
    private void land(Arrow a) {
        Mob best = null;
        boolean head = false;
        for (Mob m : mobs) {
            if (!m.alive()) continue;
            float s = m.scale();
            float lx = (a.toX - m.x) / s, ly = (a.toY - m.feetY()) / s;
            float slack = 2.2f / s;
            Kind k = m.kind;
            if (lx < k.bx0 - slack || lx > k.bx1 + slack || ly < k.by0 - slack || ly > k.by1 + slack) continue;
            if (best == null || m.lane > best.lane || (m.lane == best.lane && m.x < best.x)) {
                best = m;
                float hs = slack * 0.6f;
                head = lx >= k.hx0 - hs && lx <= k.hx1 + hs && ly >= k.hy0 - hs && ly <= k.hy1;
            }
        }
        if (best == null) {
            // Landing on a mob that died on the way (say, in a creeper blast) isn't your miss.
            for (Mob m : mobs) {
                if (m.alive()) continue;
                float s = m.scale();
                float lx = (a.toX - m.x) / s, ly = (a.toY - m.feetY()) / s;
                if (lx >= m.kind.bx0 - 3 && lx <= m.kind.bx1 + 3 && ly >= m.kind.by0 - 3 && ly <= 3) return;
            }
            miss(a);
            return;
        }
        hits++;
        float s = best.scale();
        float angle = (float) Math.atan2(a.toY - (a.fromY - a.arc), a.toX - a.fromX);
        best.stuck.add(new float[]{(a.toX - best.x) / s, (a.toY - best.feetY()) / s, angle});
        sound.accept(Sfx.ARROW_HIT);
        best.hp -= head ? 2 : 1;
        multiKillCount = 0;
        if (best.hp <= 0) {
            kill(best, head);
        } else {
            best.hurt = 6;
            best.knock = 2.4f * s;
            particles.burst(a.toX, a.toY, 5, 1.6f, colors(best.kind), 1.6f, 8);
            sound.accept(Sfx.MOB_HIT);
            if (head) popup("HEADSHOT", a.toX, a.toY - 8, 0xFFFFFF55, 0.8f, 18);
        }
        while (!blasts.isEmpty()) explode(blasts.poll());
        if (multiKillCount >= 2) {
            int bonus = 25 * (multiKillCount - 1) * multiplier();
            score += bonus;
            popup("MULTI x" + multiKillCount + " +" + bonus, Math.min(W - 50, a.toX), a.toY - 24, 0xFFFF55FF, 1f, 30);
            sound.accept(Sfx.XP);
        }
    }

    private void miss(Arrow a) {
        if (a.toY > HORIZON + 2) {
            StuckArrow s = new StuckArrow();
            s.x = a.toX;
            s.y = a.toY;
            s.angle = (float) Math.atan2(a.arc * 2.2f, a.toX - a.fromX);
            s.size = 4 + 14 * depthScale(a.toY);
            stuck.add(s);
            particles.burstTexture(a.toX, a.toY, 3, 1.2f, "block/dirt", 1.5f, 6);
        }
        sound.accept(Sfx.ARROW_MISS);
        if (combo > 0) {
            loseCombo("MISS", a.toX, a.toY - 10);
        } else {
            popup("miss", a.toX, a.toY - 10, 0xFFAAAAAA, 0.8f, 14);
        }
    }

    private void kill(Mob m, boolean head) {
        m.dying = 0;
        m.hurt = DEATH_TICKS;
        kills++;
        multiKillCount++;
        int before = multiplier();
        combo++;
        bestCombo = Math.max(bestCombo, combo);
        int mult = multiplier();
        int base = m.kind.points + (head ? m.kind.points / 2 : 0);
        int gained = base * mult;
        score += gained;
        float s = m.scale();
        float px = m.headX(), py = m.feetY() + m.kind.by0 * s - 4;
        popup("+" + gained, px, py, m.kind == Kind.GOLDEN ? 0xFFFFD700 : 0xFFFFFFFF, m.kind == Kind.GOLDEN ? 1.3f : 1f, 22);
        if (head) popup("HEADSHOT", px, py - 9, 0xFFFFFF55, 0.8f, 20);
        particles.burst(m.bodyX(), m.bodyY(), 10, 2.2f, colors(m.kind), 2f, 12);
        switch (m.kind) {
            case SPIDER -> sound.accept(Sfx.SPIDER_DIE);
            case SKELETON -> sound.accept(Sfx.SKELETON_HIT);
            case GOLDEN -> sound.accept(Sfx.XP);
            default -> sound.accept(Sfx.MOB_DIE);
        }
        if (mult > before) {
            comboFlash = 14;
            popup("x" + mult + " COMBO!", W - 40, 30, TIER_COLOR[mult - 1], 1f, 26);
            sound.accept(Sfx.note(3 + mult * 2));
        }
        if (m.kind == Kind.CREEPER) blasts.add(new Blast(m.x, m.lane, true));
    }

    /** A shot creeper explodes where it stands, killing what's close (more creepers chain). */
    private void explode(Blast b) {
        float s = LANE_SCALE[b.lane()];
        float y = LANE_Y[b.lane()] - 12 * s;
        explosionFx(b.x(), y, s);
        float reach = 46 * s;
        for (Mob m : mobs) {
            if (!m.alive()) continue;
            int dl = Math.abs(m.lane - b.lane());
            float r = dl == 0 ? reach : dl == 1 ? reach * 0.6f : 0;
            if (Math.abs(m.x - b.x()) < r) kill(m, false);
        }
    }

    private void explosionFx(float x, float y, float s) {
        particles.burst(x, y, 26, 5f * s + 1.5f, new int[]{0xFFFFFFFF, 0xFFDDDDDD, 0xFFAAAAAA, 0xFFFFC040}, 3.5f * s + 1.5f, 16);
        particles.burst(x, y, 10, 2f, new int[]{0xFF555555, 0xFF777777}, 4f * s + 2, 22);
        shake = Math.max(shake, 5);
        sound.accept(Sfx.EXPLODE);
    }

    private void tickMobs() {
        for (int i = mobs.size() - 1; i >= 0; i--) {
            Mob m = mobs.get(i);
            m.prevX = m.x;
            m.age++;
            if (m.hurt > 0) m.hurt--;
            if (m.dying >= 0) {
                if (++m.dying >= DEATH_TICKS) {
                    particles.burst(m.bodyX(), m.bodyY(), 8, 1.2f, new int[]{0xFFFFFFFF, 0xFFE0E0E0, 0xFFC0C0C0}, 2.5f, 14);
                    mobs.remove(i);
                }
                continue;
            }
            float s = LANE_SCALE[m.lane];
            float spd = m.kind.speed * speedMul * s / LANE_SCALE[1];
            float before = m.x;
            m.spd = spd;
            switch (m.kind) {
                case SPIDER -> {
                    if (!m.pausing()) m.x -= spd;
                }
                case SKELETON -> {
                    if (m.x > m.stopX) {
                        m.x -= spd;
                    } else {
                        int period = Math.round(62 / speedMul);
                        if (++m.shootTimer >= period) {
                            m.shootTimer = 0;
                            skeletonShot(m);
                        }
                    }
                }
                case CREEPER -> {
                    m.x -= spd;
                    if (m.x - WALL_X < 46 * s) {
                        if (m.fuse == 0) sound.accept(Sfx.CREEPER_FUSE);
                        m.fuse++;
                    }
                }
                default -> m.x -= spd;
            }
            m.vx = m.x - before;
            m.walk += Math.abs(m.vx) / Math.max(0.1f, m.scale()) * 0.22f;
            if (m.knock > 0.05f) {
                m.x += m.knock;
                m.knock *= 0.55f;
            }
            if (m.kind == Kind.GOLDEN && m.age % 3 == 0) {
                particles.burst(m.bodyX() + (fx.nextFloat() - 0.5f) * 8, m.bodyY() + (fx.nextFloat() - 0.5f) * 14,
                        1, 0.4f, new int[]{0xFFFFF080, 0xFFFFD700}, 1.4f, 10);
            }
            if (m.x + m.kind.bx0 * m.scale() <= WALL_X) {
                mobs.remove(i);
                reachWall(m);
            }
        }
    }

    private void skeletonShot(Mob m) {
        float s = m.scale();
        Arrow a = new Arrow();
        a.fromX = m.x - 12 * s;
        a.fromY = m.feetY() - 22 * s;
        a.toX = WALL_X - 3;
        a.toY = m.feetY() - 16 * s;
        a.flight = 18;
        a.arc = 10;
        enemyArrows.add(a);
        sound.accept(Sfx.BOW);
    }

    private void reachWall(Mob m) {
        float y = m.feetY() - 14 * m.scale();
        switch (m.kind) {
            case GOLDEN -> {
                popup("got away", WALL_X + 18, y - 6, 0xFFAAAAAA, 0.8f, 18);
                particles.burst(WALL_X + 4, y, 8, 1.2f, new int[]{0xFFFFFFFF, 0xFFFFE080}, 2.5f, 12);
            }
            case CREEPER -> {
                explosionFx(WALL_X + 2, y, m.scale() * 1.4f);
                particles.breakBlock(WALL_X - 14, y - 8, 16, "block/stone_bricks", 12);
                shake = 9;
                stun = STUN_TICKS;
                wallFlash = 10;
                breaches++;
                loseCombo("BOOM!", WALL_X + 22, y - 8);
            }
            default -> {
                particles.breakBlock(WALL_X - 10, y - 6, 12, "block/stone_bricks", 6);
                particles.burst(WALL_X + 2, y, 8, 1.2f, new int[]{0xFFFFFFFF, 0xFFD0D0D0}, 2.5f, 12);
                wallFlash = 8;
                shake = Math.max(shake, 2.5f);
                breaches++;
                sound.accept(Sfx.HURT);
                loseCombo("BREACH!", WALL_X + 22, y - 6);
            }
        }
    }

    private void loseCombo(String text, float x, float y) {
        popup(text, x, y, 0xFFFF5555, 0.9f, 22);
        if (combo >= 4) sound.accept(Sfx.WRONG);
        combo = 0;
    }

    private void popup(String text, float x, float y, int color, float scale, int life) {
        Popup p = new Popup();
        p.text = text;
        p.x = x;
        p.y = y;
        p.color = color;
        p.scale = scale;
        p.life = life;
        popups.add(p);
    }

    public int multiplier() {
        int tier = 0;
        for (int i = 0; i < TIER_AT.length; i++) if (combo >= TIER_AT[i]) tier = i;
        return tier + 1;
    }

    private static int[] colors(Kind k) {
        return switch (k) {
            case ZOMBIE, BABY -> new int[]{0xFF4E8A3E, 0xFF2E9E9E, 0xFF3A3A8C};
            case SPIDER -> new int[]{0xFF3B332D, 0xFF5A4E44, 0xFFC01818};
            case SKELETON -> new int[]{0xFFE0E0E0, 0xFFB0B0B0, 0xFF8A8A8A};
            case CREEPER -> new int[]{0xFF4CC34C, 0xFF2E7D2E, 0xFF9BE29B};
            case GOLDEN -> new int[]{0xFFFFD700, 0xFFFFF080, 0xFFE0A000};
        };
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        p.push();
        if (shake > 0.3f) p.translate((fx.nextFloat() - 0.5f) * shake, (fx.nextFloat() - 0.5f) * shake);

        renderBackdrop(p, partial);
        for (StuckArrow s : stuck) {
            if (s.x > WALL_X) renderStuck(p, s);
        }
        for (int lane = 0; lane < 3; lane++) {
            for (Mob m : mobs) if (m.lane == lane) renderMob(p, m, partial);
        }
        renderWall(p);
        for (StuckArrow s : stuck) {
            if (s.x <= WALL_X) renderStuck(p, s);
        }
        renderPlayer(p, partial);
        for (Arrow a : enemyArrows) renderFlying(p, a, partial, 9);
        for (Arrow a : arrows) renderFlying(p, a, partial, 12);
        particles.render(p, partial);
        renderAim(p, partial);
        renderPopups(p, partial);
        renderHud(p, partial);
        p.pop();

        // Nothing may peek out under the standings panel.
        Draw.rect(p, W, 0, TeamPanel.WIDTH, CANVAS_H, 0xFF101018);
        TeamPanel.render(p, team.board());
    }

    private void renderBackdrop(Painter p, float partial) {
        Draw.gradient(p, -6, -6, W + 12, HORIZON + 6, 0xFF6F9EEE, 0xFFC9DEFF);
        Draw.rect(p, 112, 8, 20, 20, 0x40FFF6B0);
        Draw.rect(p, 116, 12, 12, 12, 0xFFFFF6A0);
        float c = clouds + partial * 0.12f;
        for (int i = 0; i < 3; i++) {
            float span = W + 100;
            float w = 40 + (i % 2) * 18;
            float x = ((i * 97 + c * (0.5f + i * 0.2f)) % span) - 60;
            float y = 8 + i * 13;
            Draw.rect(p, x, y, w, 7, 0xF0FFFFFF);
            Draw.rect(p, x + 7, y - 3, w * 0.5f, 3, 0xF0FFFFFF);
            Draw.rect(p, x, y + 5, w, 2, 0xF0E2E8F2);
        }
        // Far hills, then the village and the dark woods the mobs come out of.
        for (int x = -6; x < W + 6; x += 6) {
            float h = 10 + 6 * (float) Math.sin(x * 0.031) + 4 * (float) Math.sin(x * 0.077 + 1);
            Draw.rect(p, x, HORIZON - h, 6, h + 1, 0xFF8FB4A0);
        }
        house(p, 54, 5, 3, "oak_planks", "spruce_planks");
        tree(p, 98, 4);
        house(p, 108, 4, 2, "white_terracotta", "dark_oak_planks");
        tree(p, 140, 3);
        for (int i = 0; i < 6; i++) spruce(p, 160 + i * 15 + (i % 2) * 4, 4 + (i % 3));
        Draw.rect(p, -6, HORIZON - 40, W + 12, 40, 0x30C9DEFF); // haze

        // Grass field in perspective: rows of tiles growing toward the viewer.
        float y = HORIZON;
        int row = 0;
        while (y < CANVAS_H + 6) {
            float size = 24 * depthScale(y);
            float off = (row % 2) * size * 0.5f;
            int shade = Draw.mix(0xFF8FA0A8, 0xFFFFFFFF, Draw.clamp01((y - HORIZON) / 50f));
            int tint = mulColor(Scenery.GRASS_TINT, shade);
            for (float x = -off - 6; x < W + 6; x += size) {
                p.texture("block/grass_block_top", x, y, size + 0.05f, size + 0.05f, 0, 0, 16, 16, 16, 16, tint);
            }
            y += size;
            row++;
        }
        // The three dirt paths.
        for (int lane = 0; lane < 3; lane++) {
            float s = LANE_SCALE[lane];
            float top = LANE_Y[lane] - 12 * s, bottom = LANE_Y[lane] + 6 * s;
            float tile = 22 * s;
            int tint = Draw.mix(0xFF9AA4AC, 0xFFFFFFFF, lane / 2f);
            for (float x = WALL_X - 4; x < W + 6; x += tile) {
                p.texture("block/dirt_path_top", x, top, tile + 0.05f, bottom - top, 0, 0, 16, 11, 16, 16, tint);
            }
            Draw.rect(p, WALL_X - 4, top - 1, W - WALL_X + 10, 1, 0x40000000);
            Draw.rect(p, WALL_X - 4, bottom, W - WALL_X + 10, 1, 0x30FFFFFF);
        }
        String[] plants = {"block/poppy", "block/dandelion", "block/short_grass", "block/short_grass", "block/oxeye_daisy"};
        for (float[] d : decor) {
            float s = depthScale(d[1]) * 16;
            int kind = (int) d[2];
            int tint = plants[kind].endsWith("grass") ? Scenery.GRASS_TINT : Draw.WHITE;
            p.texture(plants[kind], d[0] - s / 2, d[1] - s, s, s, 0, 0, 16, 16, 16, 16, tint);
        }
    }

    private static int mulColor(int a, int b) {
        int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
        int g = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
        int bl = (a & 255) * (b & 255) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** A little village house on the horizon: cobblestone base, walls, log corners, a stepped roof. */
    private void house(Painter p, float x, int width, int height, String wall, String roof) {
        float b = 6;
        float base = HORIZON + 2;
        for (int c = 0; c < width; c++) {
            Draw.block(p, "cobblestone", x + c * b, base - b, b);
            for (int r = 1; r < height; r++) {
                boolean corner = c == 0 || c == width - 1;
                Draw.block(p, corner ? "oak_log" : wall, x + c * b, base - b * (r + 1), b);
            }
        }
        int mid = width / 2;
        p.texture("block/oak_door_bottom", x + mid * b, base - b, b, b, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        if (height > 2) {
            p.texture("block/oak_door_top", x + mid * b, base - 2 * b, b, b, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        }
        Draw.rect(p, x + b * 0.3f, base - b * (height) + 1.5f, b * 0.6f, b * 0.6f, 0xFF8EC5E8);
        Draw.rect(p, x + (width - 1) * b + b * 0.1f, base - b * (height) + 1.5f, b * 0.6f, b * 0.6f, 0xFF8EC5E8);
        float top = base - b * height;
        for (int step = 0; step <= width / 2; step++) {
            float rx = x - b * 0.5f + step * b;
            float rw = (width + 1 - step * 2) * b;
            if (rw <= 0) break;
            Draw.tile(p, "block/" + roof, rx, top - b * (step + 1) * 0.7f, rw, b * 0.7f, b, Draw.WHITE);
        }
    }

    private void tree(Painter p, float x, int h) {
        float b = 6;
        float base = HORIZON + 2;
        for (int i = 0; i < h; i++) Draw.block(p, "oak_log", x, base - b * (i + 1), b);
        float top = base - b * h;
        for (int dx = -2; dx <= 2; dx++) Draw.block(p, "oak_leaves", x + dx * b, top, b, Scenery.LEAVES_TINT);
        for (int dx = -1; dx <= 1; dx++) Draw.block(p, "oak_leaves", x + dx * b, top - b, b, Scenery.LEAVES_TINT);
    }

    private void spruce(Painter p, float x, int h) {
        float b = 5.5f;
        float base = HORIZON + 2;
        Draw.block(p, "spruce_log", x, base - b, b);
        int tint = 0xFF3E6B48;
        for (int i = 0; i < h; i++) {
            int half = Math.max(0, (h - i) / 2);
            for (int dx = -half; dx <= half; dx++) {
                Draw.block(p, "spruce_leaves", x + dx * b, base - b * (i + 2), b, tint);
            }
        }
    }

    /** The stone wall and its tower on the left, where you stand. */
    private void renderWall(Painter p) {
        float top = PLAYER_FEET;
        float right = WALL_X - 2;
        Draw.tile(p, "block/stone_bricks", 0, top, right, CANVAS_H - top, 14, 0xFFDADADA);
        // Right face in shadow, top lit edge.
        Draw.rect(p, right - 3, top, 3, CANVAS_H - top, 0x50000000);
        Draw.rect(p, right, top, 1, CANVAS_H - top, 0xFF2A2A2A);
        Draw.rect(p, 0, top, right, 1, 0x60FFFFFF);
        // Crenellations.
        for (int i = 0; i < 4; i++) {
            float cx = 1 + i * 11.5f;
            if (i == 1 || i == 2) continue; // gap where you stand
            Draw.block(p, "cobblestone", cx, top - 9, 9, 0xFFE8E8E8);
            Draw.rect(p, cx, top - 9, 9, 1, 0x50FFFFFF);
        }
        // Mossy base and a little banner.
        Draw.tile(p, "block/mossy_stone_bricks", 0, CANVAS_H - 14, right, 14, 14, 0xFFDADADA);
        Draw.rect(p, 6, top + 8, 7, 22, 0xFF2A2A2A);
        Draw.rect(p, 7, top + 9, 5, 20, 0xFFB02E26);
        Draw.rect(p, 7, top + 15, 5, 3, 0xFFF9D84A);
        if (wallFlash > 0) {
            Draw.rect(p, 0, top - 9, right + 1, CANVAS_H - top + 9, Draw.withAlpha(0xFFFF2020, wallFlash * 9));
        }
    }

    private void renderPlayer(Painter p, float partial) {
        float dx = aimX - PLAYER_X;
        float dy = aimY - SHOULDER_Y;
        float arm = (float) Math.atan2(Math.max(4, dx), dy);
        String bow;
        if (cooldown > 5) bow = "item/bow";
        else if (cooldown > 3) bow = "item/bow_pulling_0";
        else if (cooldown > 1) bow = "item/bow_pulling_1";
        else bow = "item/bow_pulling_2";
        int tint = Draw.WHITE;
        if (stun > 0) {
            arm = 0.3f;
            tint = (stun / 3) % 2 == 0 ? 0xFFFF9090 : Draw.WHITE;
            bow = "item/bow";
        }
        PlayerDoll.draw(p, PLAYER_X, PLAYER_FEET, PLAYER_SCALE, true, 0, arm, arm * 0.85f, bow, tint);
        if (stun > 0) {
            float t = (ticks + partial) * 0.3f;
            for (int i = 0; i < 3; i++) {
                double a = t + i * Math.PI * 2 / 3;
                float sx = PLAYER_X + (float) Math.cos(a) * 7;
                float sy = PLAYER_FEET - 32 + (float) Math.sin(a) * 2;
                Draw.rect(p, sx - 1, sy - 1, 2, 2, 0xFFFFFF55);
            }
        }
    }

    private void renderMob(Painter p, Mob m, float partial) {
        float x = Draw.lerp(partial, m.prevX, m.x);
        float feet = m.feetY();
        float s = m.scale();
        Draw.ellipse(p, x - 1 * s, feet, 8 * s * (m.kind == Kind.SPIDER ? 1.6f : 1), 1.6f * s + 0.5f, 0x40000000);
        boolean red = m.hurt > 0;
        int tint = red ? 0xFFFF6060 : (m.kind == Kind.GOLDEN ? 0xFFFFD84A : Draw.WHITE);
        float walk = m.walk + (m.alive() ? Math.abs(m.vx) / Math.max(0.1f, s) * 0.22f * partial : 0);

        p.push();
        p.translate(x, feet);
        p.scale(s, s);
        if (m.dying >= 0) {
            float t = Math.min(1, (m.dying + partial) / 8f);
            p.translate(4, 0);
            p.rotate(t * (float) Math.PI / 2);
            p.translate(-4, 0);
        }
        switch (m.kind) {
            case ZOMBIE -> humanoid(p, "entity/zombie/zombie", 64, false, walk, (float) Math.PI / 2, 1, tint, false);
            case BABY -> humanoid(p, "entity/zombie/zombie", 64, false, walk, (float) Math.PI / 2, 1.35f, tint, false);
            case GOLDEN -> humanoid(p, "entity/zombie/husk", 64, false, walk, (float) Math.PI / 2, 1, tint, false);
            case SKELETON -> {
                boolean stopped = m.alive() && m.x <= m.stopX;
                int period = Math.round(62 / speedMul);
                float pose = stopped ? (m.shootTimer > period - 14 ? (float) Math.PI / 2 : 1.2f) : 0;
                humanoid(p, "entity/skeleton/skeleton", 32, true, stopped ? 0 : walk, pose, 1, tint, true);
            }
            case CREEPER -> creeper(p, m, walk, tint, partial);
            case SPIDER -> spider(p, walk, m.pausing() && m.alive(), tint);
        }
        // Arrows stuck in it.
        for (float[] a : m.stuck) {
            p.push();
            p.translate(a[0], a[1]);
            p.rotate(a[2] + (float) Math.toRadians(45));
            float size = 12 / Math.max(0.3f, s) * 0.55f;
            p.texture("item/arrow", -size + 2, -2, size, size, 0, 0, 16, 16, 16, 16, Draw.WHITE);
            p.pop();
        }
        p.pop();
    }

    /**
     * A humanoid mob facing left in a three-quarter view, in texel units with the feet at the
     * origin: front and left faces of head and body, swinging legs, arms at {@code armPose}
     * radians (0 = hanging, pi/2 = straight forward).
     */
    private static void humanoid(Painter p, String tex, int texH, boolean thin, float walk, float armPose,
                                 float headScale, int tint, boolean bow) {
        int far = Draw.mix(tint, 0xFF000000, 0.3f) | 0xFF000000;
        float lw = thin ? 2.5f : 4;
        int lu = thin ? 2 : 4, lv = thin ? 18 : 20, luw = thin ? 2 : 4;
        int armNearU = thin ? 44 : 48, armFarU = thin ? 40 : 40, av = thin ? 18 : 20;
        float swing = (float) Math.sin(walk) * 0.6f;
        float armSwing = armPose == 0 ? swing * 0.8f : (float) Math.sin(walk) * 0.08f;

        // Far arm, far leg, near leg.
        p.push();
        p.translate(1.5f, -22.5f);
        p.rotate(armPose - armSwing);
        Draw.rect(p, -lw / 2 - 0.5f, -1, lw + 1, 12.5f, 0x50000000);
        p.texture(tex, -lw / 2, -1, lw, 12, armFarU, av, luw, 12, 64, texH, far);
        p.pop();
        p.push();
        p.translate(1.2f, -12);
        p.rotate(-swing);
        p.texture(tex, -lw / 2, 0, lw, 12, lu, lv, luw, 12, 64, texH, far);
        p.pop();
        p.push();
        p.translate(-1.8f, -12);
        p.rotate(swing);
        p.texture(tex, -lw / 2, 0, lw, 12, lu, lv, luw, 12, 64, texH, tint);
        p.pop();

        // Body: front face plus a sliver of the left side.
        p.texture(tex, -4.5f, -24, 7, 12, 20, 20, 8, 12, 64, texH, tint);
        p.texture(tex, 2.5f, -24, 2, 12, 28, 20, 4, 12, 64, texH, far);

        // Head.
        p.push();
        p.translate(-0.5f, -24);
        p.scale(headScale, headScale);
        p.texture(tex, -5.5f, -8, 7, 8, 8, 8, 8, 8, 64, texH, tint);
        p.texture(tex, 1.5f, -8, 4, 8, 16, 8, 8, 8, 64, texH, far);
        p.pop();

        // Near arm (with the bow).
        p.push();
        p.translate(-1.8f, -22.5f);
        p.rotate(armPose + armSwing);
        if (bow) {
            p.push();
            p.translate(0, 10.5f);
            p.rotate((float) Math.toRadians(135));
            p.texture("item/bow", -5, -5, 10, 10, 0, 0, 16, 16, 16, 16, tint);
            p.pop();
        }
        Draw.rect(p, -lw / 2 - 0.5f, -1, lw + 1, 12.5f, 0x50000000);
        p.texture(tex, -lw / 2, -1, lw, 12, armNearU, av, luw, 12, 64, texH, tint);
        p.pop();
    }

    private void creeper(Painter p, Mob m, float walk, int tint, float partial) {
        String tex = "entity/creeper/creeper";
        int far = Draw.mix(tint, 0xFF000000, 0.3f) | 0xFF000000;
        float fuse = m.fuse > 0 ? m.fuse + partial : 0;
        float swell = fuse > 0 ? 1 + 0.05f * (float) Math.sin(fuse * 0.9f) + Math.min(0.12f, fuse * 0.003f) : 1;
        boolean flash = fuse > 0 && ((int) (fuse / (fuse > 30 ? 2 : 4))) % 2 == 0;
        float a = (float) Math.sin(walk) * 0.5f;
        // Back legs, then front legs.
        leg(p, tex, 2.5f, -a, far);
        leg(p, tex, 5.0f, a, far);
        p.push();
        p.translate(0.5f, -6);
        p.scale(swell, swell);
        p.translate(-0.5f, 6);
        p.texture(tex, -4, -18, 7, 12, 20, 20, 8, 12, 64, 32, tint);
        p.texture(tex, 3, -18, 2, 12, 28, 20, 4, 12, 64, 32, far);
        p.texture(tex, -5, -26.5f, 7.5f, 8.5f, 8, 8, 8, 8, 64, 32, tint);
        p.texture(tex, 2.5f, -26.5f, 3.5f, 8.5f, 16, 8, 8, 8, 64, 32, far);
        if (flash) {
            Draw.rect(p, -5, -26.5f, 11, 8.5f, 0xB0FFFFFF);
            Draw.rect(p, -4, -18, 9, 12, 0xB0FFFFFF);
        }
        p.pop();
        leg(p, tex, -3.5f, a, tint);
        leg(p, tex, -0.5f, -a, tint);
    }

    private static void leg(Painter p, String tex, float x, float angle, int tint) {
        p.push();
        p.translate(x, -6);
        p.rotate(angle);
        p.texture(tex, -2, 0, 3.6f, 6, 4, 20, 4, 6, 64, 32, tint);
        p.pop();
    }

    private static void spider(Painter p, float walk, boolean crouch, int tint) {
        String tex = "entity/spider/spider";
        int far = Draw.mix(tint, 0xFF000000, 0.35f) | 0xFF000000;
        float lift = crouch ? 2 : 0;
        // Far legs, body, near legs.
        for (int i = 0; i < 4; i++) spiderLeg(p, tex, i, walk + i * 1.6f + 0.8f, far, lift, -1.5f);
        p.texture(tex, -3, -14 + lift, 14, 10, 22, 24, 12, 8, 64, 32, tint);   // abdomen, left side
        p.texture(tex, -7, -12 + lift, 6, 6, 12, 6, 6, 6, 64, 32, tint);      // neck
        p.texture(tex, -15, -12.5f + lift, 9, 9, 40, 12, 8, 8, 64, 32, tint); // head with the eyes
        for (int i = 0; i < 4; i++) spiderLeg(p, tex, i, walk + i * 1.6f, tint, lift, 0);
    }

    private static void spiderLeg(Painter p, String tex, int i, float phase, int tint, float lift, float dy) {
        float hipX = -6 + i * 3.2f;
        float hipY = -8 + lift + dy;
        float step = (float) Math.sin(phase) * 2.5f;
        float spread = (i - 1.5f) * 7.5f;
        float kneeX = hipX + spread * 0.45f + step * 0.5f;
        float kneeY = -17 + lift * 0.5f + dy - Math.max(0, (float) Math.cos(phase)) * 1.5f;
        float footX = hipX + spread + step;
        float footY = 0 + dy * 0.3f;
        segment(p, tex, hipX, hipY, kneeX, kneeY, tint);
        segment(p, tex, kneeX, kneeY, footX, footY, tint);
    }

    private static void segment(Painter p, String tex, float x0, float y0, float x1, float y1, int tint) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        p.push();
        p.translate(x0, y0);
        p.rotate((float) Math.atan2(y1 - y0, x1 - x0));
        p.texture(tex, 0, -0.9f, len + 0.6f, 1.8f, 20, 2, 16, 2, 64, 32, tint);
        p.pop();
    }

    private void renderStuck(Painter p, StuckArrow s) {
        float alpha = Draw.clamp01((110 - s.age) / 20f);
        p.push();
        p.translate(s.x, s.y);
        p.rotate(s.angle + (float) Math.toRadians(45));
        float size = s.size;
        p.texture("item/arrow", -size * 0.75f, -size * 0.05f - 1.5f, size, size, 0, 0, 16, 16, 16, 16,
                Draw.withAlpha(0xFFFFFFFF, Math.round(255 * alpha)));
        p.pop();
    }

    /** An arrow in flight along its lob: tip on the curve, pointing along it. */
    private void renderFlying(Painter p, Arrow a, float partial, float baseSize) {
        float t = Math.min(1, (a.age + partial) / a.flight);
        float[] pos = lob(a, t);
        float[] next = lob(a, Math.min(1, t + 0.04f));
        float[] prev = lob(a, Math.max(0, t - 0.04f));
        float angle = (float) Math.atan2(next[1] - prev[1], next[0] - prev[0]);
        float size = Draw.lerp(t, baseSize, baseSize * 0.55f + 10 * depthScale(Math.max(HORIZON, a.toY)) * (baseSize / 12f));
        p.push();
        p.translate(pos[0], pos[1]);
        p.rotate(angle + (float) Math.toRadians(45));
        p.texture("item/arrow", -size + 2, -2, size, size, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        p.pop();
    }

    private static float[] lob(Arrow a, float t) {
        return new float[]{Draw.lerp(t, a.fromX, a.toX), Draw.lerp(t, a.fromY, a.toY) - a.arc * 4 * t * (1 - t)};
    }

    /** Crosshair plus a dotted preview of the lob. */
    private void renderAim(Painter p, float partial) {
        if (ticks == 0) return;
        float x = Math.max(WALL_X + 4, Math.min(W - 2, aimX));
        float y = Math.max(2, Math.min(CANVAS_H - 2, aimY));
        boolean ready = cooldown == 0 && stun == 0;
        Arrow a = new Arrow();
        float[] tip = bowTip(x, y);
        a.fromX = tip[0];
        a.fromY = tip[1];
        a.toX = x;
        a.toY = y;
        a.arc = 6 + (float) Math.hypot(x - a.fromX, y - a.fromY) * 0.13f;
        int dot = ready ? 0x70FFFFFF : 0x40FFFFFF;
        for (int i = 1; i < 12; i++) {
            float[] pt = lob(a, i / 12f);
            Draw.rect(p, pt[0] - 0.5f, pt[1] - 0.5f, 1, 1, dot);
        }
        int col = ready ? 0xFFFFFFFF : 0xFF909090;
        Draw.rect(p, x - 4, y - 0.5f, 3, 1, 0xC0000000);
        Draw.rect(p, x + 1, y - 0.5f, 3, 1, 0xC0000000);
        Draw.rect(p, x - 0.5f, y - 4, 1, 3, 0xC0000000);
        Draw.rect(p, x - 0.5f, y + 1, 1, 3, 0xC0000000);
        Draw.rect(p, x - 4, y - 0.5f - 0.6f, 3, 0.8f, col);
        Draw.rect(p, x + 1, y - 0.5f - 0.6f, 3, 0.8f, col);
        Draw.rect(p, x - 0.5f - 0.6f, y - 4, 0.8f, 3, col);
        Draw.rect(p, x - 0.5f - 0.6f, y + 1, 0.8f, 3, col);
    }

    private void renderPopups(Painter p, float partial) {
        for (Popup pop : popups) {
            float t = pop.age + partial;
            float rise = Draw.easeOutCubic(t / 14f) * 9;
            float pin = Draw.easeOutBack(t / 5f);
            int color = Draw.fade(pop.color, (pop.life - t) / 8f);
            p.push();
            p.translate(pop.x, pop.y - rise);
            p.scale(pop.scale * pin, pop.scale * pin);
            Draw.outlinedText(p, pop.text, 0, -4, color);
            p.pop();
        }
    }

    private void renderHud(Painter p, float partial) {
        if (ticks == 0) return; // keep the intro banner clean
        // Combo meter, top right of the field.
        int mult = multiplier();
        float cx = W - 26;
        float pulse = comboFlash > 0 ? 1 + comboFlash / 30f : 1;
        Draw.headline(p, "x" + mult, cx, 12, 1.6f * pulse, TIER_COLOR[mult - 1]);
        String c = "streak " + combo;
        p.text(c, W - 4 - p.textWidth(c), 23, 0xFFE0E0E0, true);
        if (mult < 4) {
            int from = TIER_AT[mult - 1], to = TIER_AT[mult];
            float f = (combo - from) / (float) (to - from);
            Draw.rect(p, W - 46, 32, 42, 3, 0xA0000000);
            Draw.rect(p, W - 46, 32, 42 * f, 3, TIER_COLOR[mult]);
        }
        // Wave banner.
        if (bannerAge < 44 && waveStarts.length > 0) {
            float t = bannerAge + partial;
            float in = Draw.easeOutBack(t / 8f);
            float alpha = Draw.clamp01((44 - t) / 10f);
            String text = bannerWave == waveStarts.length - 1 ? "FINAL WAVE" : "WAVE " + (bannerWave + 1);
            Draw.headline(p, text, (WALL_X + W) / 2f - 10, 44, 2f * in, Draw.fade(0xFFFFE070, alpha));
        }
    }

    // ---------------------------------------------------------------- bot / harness access

    public List<Mob> mobs() { return Collections.unmodifiableList(mobs); }
    public boolean ready() { return cooldown == 0 && stun == 0; }
    public int cooldown() { return cooldown; }
    public int combo() { return combo; }
    public int bestCombo() { return bestCombo; }
    public int kills() { return kills; }
    public int shots() { return shots; }
    public int hits() { return hits; }
    public int breaches() { return breaches; }
    /** Arrows already flying at a mob, so a bot doesn't waste shots on it. */
    public int arrowsLandingNear(float x, float y, float r) {
        int n = 0;
        for (Arrow a : arrows) if (Math.abs(a.toX - x) < r && Math.abs(a.toY - y) < r * 2) n++;
        return n;
    }

    @Override public int score() { return score; }
}
