package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.Sfx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Solo game: survive the night. A top-down walled arena on grass, lit by torches and four
 * lantern posts (solid, good for breaking line of sight). You run around with WASD / arrows
 * collecting XP orbs; each orb scores its value times your chain multiplier. Grab orbs within
 * {@link #CHAIN_TICKS} of each other to build the chain: the multiplier goes up by one every 3
 * orbs (x2 at 3, x3 at 6, ... up to x10).
 *
 * <ul>
 *   <li>Zombies shamble after you.</li>
 *   <li>Skeletons keep their distance, aim (a dotted line shows where) and shoot arrows.</li>
 *   <li>Creepers creep up, then flash and swell: get out of the red circle before they blow.
 *       Their blast also kills other mobs, which drop big orbs: lure them in!</li>
 *   <li>Spiders crouch, then pounce at where you stood: sidestep.</li>
 * </ul>
 *
 * Getting hit knocks you back, stuns you briefly, breaks your chain and leaves you dazed for a
 * moment (no pickups while you blink); the score itself never goes down. Mobs and orbs come from the shared seed; the night gets busier as time runs out, and
 * faster at higher game speeds.
 */
public final class SurviveGame implements Microgame {

    // ---------------------------------------------------------------- layout & tuning

    /** Playable area (the wall is 8 units thick around the canvas). */
    public static final float MIN_X = 12, MAX_X = CANVAS_W - 12, MIN_Y = 18, MAX_Y = CANVAS_H - 10;
    public static final float PLAYER_SPEED = 2.1f;
    public static final int CHAIN_TICKS = 50;
    public static final float BLAST_RADIUS = 32;
    public static final float POST_RADIUS = 5;
    public static final float[][] POSTS = {{100, 66}, {220, 66}, {100, 128}, {220, 128}};
    private static final float[][] TORCHES = {{60, 3}, {160, 3}, {260, 3}, {60, 177}, {160, 177}, {260, 177}, {3, 90}, {317, 90}};
    private static final float SPR = 0.85f;
    private static final int ORB_INTERVAL = 10;
    private static final int CLUSTER_INTERVAL = 110;
    private static final int ORB_LIFE = 140;
    private static final int SPAWN_TICKS = 18;
    private static final int[] TIER_COLOR = {0xFFFFFFFF, 0xFF55FF55, 0xFF55FFFF, 0xFFFFFF55, 0xFFFFAA00};

    // ---------------------------------------------------------------- entities

    public enum Kind { ZOMBIE, SKELETON, CREEPER, SPIDER }

    /** A mob. States: zombie 0; skeleton 0 walk / 1 aim; creeper 0 walk / 1 fuse; spider 0 walk / 1 crouch / 2 leap / 3 rest. */
    public static final class Mob {
        final Kind kind;
        float x, y, prevX, prevY, vx, vy, walk;
        float targetX, targetY, strafe = 1;
        int age, state, timer, life, spawnIn = SPAWN_TICKS, facing;
        boolean gone;

        Mob(Kind kind, float x, float y, int life) {
            this.kind = kind;
            this.x = this.prevX = x;
            this.y = this.prevY = y;
            this.life = life;
        }

        public Kind kind() { return kind; }
        public float x() { return x; }
        public float y() { return y; }
        public float vx() { return vx; }
        public float vy() { return vy; }
        public int state() { return state; }
        public int timer() { return timer; }
        public boolean spawning() { return spawnIn > 0; }
        public float targetX() { return targetX; }
        public float targetY() { return targetY; }
    }

    public static final class Arrow {
        float x, y, prevX, prevY, vx, vy;
        int age;

        public float x() { return x; }
        public float y() { return y; }
        public float vx() { return vx; }
        public float vy() { return vy; }
    }

    public static final class Orb {
        float x, y, prevX, prevY;
        int value, age, life;
        float phase;

        public float x() { return x; }
        public float y() { return y; }
        public int value() { return value; }
        public int ticksLeft() { return life - age; }
    }

    private record Spawn(int tick, Kind kind, float x, float y) {
    }

    private static final class Popup {
        String text;
        float x, y, scale;
        int color, age, life;
    }

    // ---------------------------------------------------------------- state

    private final Particles particles = new Particles(0.04f);
    private final Random fx = new Random();
    private final List<Spawn> spawns = new ArrayList<>();
    private final List<Mob> mobs = new ArrayList<>();
    private final List<Arrow> arrows = new ArrayList<>();
    private final List<Orb> orbs = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private Random orbRandom;
    private Consumer<Sfx> sound;
    private int totalTicks;
    private float mobMul;
    private int nextSpawn, ticks;
    private float px = CANVAS_W / 2f, py = CANVAS_H / 2f + 26, prevPx = px, prevPy = py;
    private float pvx, pvy, kbx, kby, pwalk;
    private int facing; // 0 down, 1 up, 2 left, 3 right
    private int stun, invuln, hurtFlash;
    private int lastInput = -999;
    private int chain, chainTimer, bestChain, score, orbsTaken, timesHit;
    /** Hits taken per cause: zombie, skeleton, creeper blast, spider, arrow (for balancing). */
    private final int[] hitsBy = new int[5];
    private float shake;

    @Override public String instruction() { return "SURVIVE THE NIGHT!"; }
    @Override public String[] controls() { return new String[]{"W", "A", "S", "D"}; }

    @Override
    public String[] howTo() {
        return new String[]{
                "Grab XP orbs quickly in a row for a multiplier.",
                "Dodge mobs: a hit breaks your chain.",
                "Creeper blasts kill mobs: they drop big orbs!"};
    }

    @Override public int accentColor() { return 0xFF2E5A9C; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        this.mobMul = 0.72f + 0.2f * speed;
        this.totalTicks = Math.max(1, durationMs / 50);
        Random random = new Random(seed);
        orbRandom = new Random(seed * 31 + 7);
        generate(random, speed);
    }

    private void generate(Random r, float speed) {
        float pace = 0.7f + 0.2f * speed;
        int t = 20;
        while (t < totalTicks - 30) {
            float f = t / (float) totalTicks;
            float[] weight = {
                    1.0f - 0.4f * f,
                    f > 0.10f ? 0.35f + 0.1f * f : 0,
                    f > 0.18f ? 0.35f + 0.15f * f : 0,
                    f > 0.28f ? 0.40f + 0.2f * f : 0};
            float sum = 0;
            for (float w : weight) sum += w;
            float roll = r.nextFloat() * sum;
            Kind kind = Kind.ZOMBIE;
            for (int i = 0; i < 4; i++) {
                roll -= weight[i];
                if (roll < 0) {
                    kind = Kind.values()[i];
                    break;
                }
            }
            // Somewhere along the inside of the wall.
            int side = r.nextInt(4);
            float along = r.nextFloat();
            float x, y;
            switch (side) {
                case 0 -> { x = Draw.lerp(along, MIN_X + 10, MAX_X - 10); y = MIN_Y; }
                case 1 -> { x = Draw.lerp(along, MIN_X + 10, MAX_X - 10); y = MAX_Y; }
                case 2 -> { x = MIN_X; y = Draw.lerp(along, MIN_Y + 10, MAX_Y - 10); }
                default -> { x = MAX_X; y = Draw.lerp(along, MIN_Y + 10, MAX_Y - 10); }
            }
            spawns.add(new Spawn(t, kind, x, y));
            float interval = Draw.lerp(f, 46, 17) / pace;
            t += Math.max(8, Math.round(interval * (0.7f + r.nextFloat() * 0.6f)));
        }
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        shake *= 0.75f;
        if (hurtFlash > 0) hurtFlash--;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age > popups.get(i).life) popups.remove(i);
        }
        prevPx = px;
        prevPy = py;
        for (Orb o : orbs) {
            o.prevX = o.x;
            o.prevY = o.y;
        }
        if (!playing) return;
        ticks++;
        float f = ticks / (float) totalTicks;

        // Spawns.
        while (nextSpawn < spawns.size() && spawns.get(nextSpawn).tick() <= ticks) {
            Spawn s = spawns.get(nextSpawn++);
            mobs.add(new Mob(s.kind(), s.x(), s.y(), s.kind() == Kind.CREEPER ? 420 : 300));
        }
        if (ticks % ORB_INTERVAL == 1) spawnOrb();
        if (ticks % CLUSTER_INTERVAL == 60) spawnCluster();

        movePlayer(input);
        tickOrbs();
        tickMobs(f);
        tickArrows();

        if (chainTimer > 0 && --chainTimer == 0 && chain >= 5) {
            popup("chain over", px, py - 22, 0xFFAAAAAA, 0.8f, 16);
        }
        if (chainTimer == 0) chain = 0;
        if (stun > 0) stun--;
        if (invuln > 0) invuln--;
    }

    private void movePlayer(MicrogameInput input) {
        float ix = (input.right() ? 1 : 0) - (input.left() ? 1 : 0);
        float iy = (input.down() ? 1 : 0) - (input.up() ? 1 : 0);
        float len = (float) Math.hypot(ix, iy);
        if (len > 0) lastInput = ticks;
        float tx = 0, ty = 0;
        if (len > 0 && stun == 0) {
            tx = ix / len * PLAYER_SPEED;
            ty = iy / len * PLAYER_SPEED;
        }
        pvx += (tx - pvx) * 0.45f;
        pvy += (ty - pvy) * 0.45f;
        px += pvx + kbx;
        py += pvy + kby;
        kbx *= 0.76f;
        kby *= 0.76f;
        float sp = (float) Math.hypot(pvx, pvy);
        pwalk += sp * 0.28f;
        if (sp > 0.3f) facing = faceFor(pvx, pvy);
        float[] fixed = collide(px, py, 4);
        px = fixed[0];
        py = fixed[1];
    }

    private static int faceFor(float vx, float vy) {
        if (Math.abs(vx) > Math.abs(vy) * 1.1f) return vx < 0 ? 2 : 3;
        return vy < 0 ? 1 : 0;
    }

    /** Keeps a circle inside the arena and out of the lantern posts. */
    private static float[] collide(float x, float y, float r) {
        x = Math.max(MIN_X, Math.min(MAX_X, x));
        y = Math.max(MIN_Y, Math.min(MAX_Y, y));
        for (float[] post : POSTS) {
            float dx = x - post[0], dy = y - post[1];
            float d = (float) Math.hypot(dx, dy);
            float min = POST_RADIUS + r;
            if (d < min) {
                if (d < 0.01f) { dx = 1; d = 1; }
                x = post[0] + dx / d * min;
                y = post[1] + dy / d * min;
            }
        }
        return new float[]{x, y};
    }

    // ---------------------------------------------------------------- orbs

    /** One orb, at the first of three seeded spots that isn't right next to you. */
    private void spawnOrb() {
        float[] spot = null;
        for (int i = 0; i < 3; i++) {
            float x = Draw.lerp(orbRandom.nextFloat(), MIN_X + 6, MAX_X - 6);
            float y = Draw.lerp(orbRandom.nextFloat(), MIN_Y + 4, MAX_Y - 4);
            if (spot == null && Math.hypot(x - px, y - py) > 42 && !nearPost(x, y)) spot = new float[]{x, y};
        }
        float roll = orbRandom.nextFloat();
        if (spot == null) return;
        addOrb(spot[0], spot[1], roll < 0.72f ? 1 : roll < 0.96f ? 3 : 7);
    }

    /** A burst of small orbs, like a mob dying in the dark. */
    private void spawnCluster() {
        float[] spot = null;
        for (int i = 0; i < 3; i++) {
            float x = Draw.lerp(orbRandom.nextFloat(), MIN_X + 20, MAX_X - 20);
            float y = Draw.lerp(orbRandom.nextFloat(), MIN_Y + 16, MAX_Y - 16);
            if (spot == null && Math.hypot(x - px, y - py) > 60) spot = new float[]{x, y};
        }
        float turn = orbRandom.nextFloat() * 6.28f;
        if (spot == null) return;
        for (int i = 0; i < 5; i++) {
            double a = turn + i * Math.PI * 2 / 5;
            float x = spot[0] + (float) Math.cos(a) * 11, y = spot[1] + (float) Math.sin(a) * 8;
            if (!nearPost(x, y)) addOrb(x, y, 1);
        }
        particles.burst(spot[0], spot[1], 10, 1.4f, new int[]{0xFFB8FF5A, 0xFFE6FF7A, 0xFF7AFF5A}, 1.6f, 14);
    }

    private static boolean nearPost(float x, float y) {
        for (float[] post : POSTS) if (Math.hypot(x - post[0], y - post[1]) < POST_RADIUS + 6) return true;
        return false;
    }

    private void addOrb(float x, float y, int value) {
        Orb o = new Orb();
        o.x = o.prevX = x;
        o.y = o.prevY = y;
        o.value = value;
        o.life = ORB_LIFE + (value > 1 ? 30 : 0);
        o.phase = fx.nextFloat() * 6.28f;
        orbs.add(o);
    }

    private void tickOrbs() {
        for (int i = orbs.size() - 1; i >= 0; i--) {
            Orb o = orbs.get(i);
            o.age++;
            float dx = px - o.x, dy = (py - 4) - o.y;
            float d = (float) Math.hypot(dx, dy);
            // Dazed after a hit, orbs slip past you; and they only come to a player who's on
            // the move (so standing still while mobs knock you around scores nothing).
            if (invuln > 0 || ticks - lastInput > 30) d = 99;
            if (d < 7) {
                orbs.remove(i);
                collect(o);
                continue;
            }
            if (d < 16) {
                // Orbs drift toward you, faster the closer you are (like vanilla).
                float pull = (1 - d / 16) * 2.2f;
                o.x += dx / d * pull;
                o.y += dy / d * pull;
            }
            if (o.age >= o.life) {
                orbs.remove(i);
                particles.burst(o.x, o.y, 3, 0.5f, new int[]{0xFF8AC850}, 1f, 8);
            }
        }
    }

    private void collect(Orb o) {
        chain = chainTimer > 0 ? chain + 1 : 1;
        chainTimer = CHAIN_TICKS;
        bestChain = Math.max(bestChain, chain);
        int before = multiplierFor(chain - 1);
        int mult = multiplier();
        int gained = o.value * mult;
        score += gained;
        orbsTaken++;
        popup("+" + gained, o.x, o.y - 6, o.value >= 3 ? 0xFFFFFF55 : 0xFFB8FF5A, o.value >= 7 ? 1.3f : 1f, 16);
        particles.burst(o.x, o.y, 4, 1f, new int[]{0xFFE6FF7A, 0xFFB8FF5A}, 1.2f, 8);
        sound.accept(Sfx.XP);
        if (mult > before && chain > 1) {
            popup("x" + mult + "!", px, py - 26, tierColor(mult), 1.2f, 22);
            sound.accept(Sfx.note(2 + mult * 2));
        }
    }

    public int multiplier() {
        return multiplierFor(chain);
    }

    /** One step up every 3 orbs in the chain: x2 at 3, x3 at 6... up to x10 at 27. */
    private static int multiplierFor(int chain) {
        return Math.max(1, Math.min(10, 1 + chain / 3));
    }

    private static int tierColor(int mult) {
        return TIER_COLOR[Math.min(TIER_COLOR.length, mult) - 1];
    }

    // ---------------------------------------------------------------- mobs

    private void tickMobs(float f) {
        float mul = mobMul * (1 + 0.15f * f);
        for (int i = mobs.size() - 1; i >= 0; i--) {
            Mob m = mobs.get(i);
            m.prevX = m.x;
            m.prevY = m.y;
            if (m.gone) {
                mobs.remove(i);
                continue;
            }
            m.age++;
            if (m.spawnIn > 0) {
                if (--m.spawnIn % 4 == 0) {
                    particles.burst(m.x, m.y, 2, 0.8f, new int[]{0xFF5A4A3A, 0xFF3A3028}, 1.5f, 10);
                }
                continue;
            }
            if (m.age > m.life && m.state == 0) {
                poof(m);
                mobs.remove(i);
                continue;
            }
            float dx = px - m.x, dy = py - m.y;
            float d = Math.max(0.01f, (float) Math.hypot(dx, dy));
            float mvx = 0, mvy = 0;
            switch (m.kind) {
                case ZOMBIE -> {
                    mvx = dx / d * 0.78f * mul;
                    mvy = dy / d * 0.78f * mul;
                }
                case SKELETON -> {
                    int period = Math.round(64 / mul);
                    m.timer++;
                    if (m.state == 0) {
                        float sp = 0.7f * mul;
                        if (d < 62) { mvx = -dx / d * sp; mvy = -dy / d * sp; }
                        else if (d > 100) { mvx = dx / d * sp; mvy = dy / d * sp; }
                        else { mvx = -dy / d * sp * 0.6f * m.strafe; mvy = dx / d * sp * 0.6f * m.strafe; }
                        if (m.age % 50 == 0) m.strafe = -m.strafe;
                        if (m.timer >= period && d < 150) {
                            m.state = 1;
                            m.timer = 0;
                        }
                    } else {
                        // Aim a little ahead of where you're running.
                        float flight = d / (2.8f * mul);
                        m.targetX = px + pvx * flight * 0.7f;
                        m.targetY = py - 5 + pvy * flight * 0.7f;
                        if (m.timer >= 16) {
                            shoot(m, mul);
                            m.state = 0;
                            m.timer = 0;
                        }
                    }
                }
                case CREEPER -> {
                    if (m.state == 0) {
                        mvx = dx / d * 0.66f * mul;
                        mvy = dy / d * 0.66f * mul;
                        if (d < 24) {
                            m.state = 1;
                            m.timer = 0;
                            sound.accept(Sfx.CREEPER_FUSE);
                        }
                    } else {
                        mvx = dx / d * 0.2f;
                        mvy = dy / d * 0.2f;
                        if (++m.timer >= fuseTicks()) {
                            explode(m);
                            mobs.remove(i);
                            continue;
                        }
                    }
                }
                case SPIDER -> {
                    m.timer++;
                    switch (m.state) {
                        case 0 -> {
                            mvx = dx / d * 0.92f * mul;
                            mvy = dy / d * 0.92f * mul;
                            if (d < 60 && m.timer > 20) {
                                m.state = 1;
                                m.timer = 0;
                            }
                        }
                        case 1 -> {
                            if (m.timer >= 14) {
                                // Pounce at where you are now.
                                float l = Math.max(0.01f, d);
                                m.targetX = dx / l;
                                m.targetY = dy / l;
                                m.state = 2;
                                m.timer = 0;
                                sound.accept(Sfx.WHOOSH);
                            }
                        }
                        case 2 -> {
                            mvx = m.targetX * 4.4f * mul;
                            mvy = m.targetY * 4.4f * mul;
                            if (m.timer >= 10) {
                                m.state = 3;
                                m.timer = 0;
                            }
                        }
                        default -> {
                            mvx = dx / d * 0.3f;
                            mvy = dy / d * 0.3f;
                            if (m.timer >= 26) {
                                m.state = 0;
                                m.timer = 0;
                            }
                        }
                    }
                }
            }
            m.vx = mvx;
            m.vy = mvy;
            m.x += mvx;
            m.y += mvy;
            float[] fixed = collide(m.x, m.y, 4);
            m.x = fixed[0];
            m.y = fixed[1];
            float sp = (float) Math.hypot(mvx, mvy);
            m.walk += sp * 0.3f;
            if (m.kind == Kind.SKELETON && m.state == 1 || m.kind == Kind.CREEPER && m.state == 1) {
                m.facing = faceFor(dx, dy);
            } else if (sp > 0.05f) {
                m.facing = faceFor(mvx, mvy);
            }

            float reach = m.kind == Kind.SPIDER && m.state == 2 ? 10 : 8.5f;
            if (m.kind != Kind.CREEPER && d < reach && hitPlayer(m.x, m.y, 4.5f, m.kind == Kind.SPIDER ? "BITE!" : "OUCH!")) {
                hitsBy[m.kind.ordinal()]++;
            }
        }
        // Mobs don't stack on top of each other.
        for (int a = 0; a < mobs.size(); a++) {
            Mob m = mobs.get(a);
            if (m.spawnIn > 0) continue;
            for (int b = a + 1; b < mobs.size(); b++) {
                Mob o = mobs.get(b);
                if (o.spawnIn > 0) continue;
                float dx = o.x - m.x, dy = o.y - m.y;
                float d = (float) Math.hypot(dx, dy);
                if (d < 9 && d > 0.01f) {
                    float push = (9 - d) * 0.25f;
                    m.x -= dx / d * push;
                    m.y -= dy / d * push;
                    o.x += dx / d * push;
                    o.y += dy / d * push;
                }
            }
        }
    }

    public int fuseTicks() {
        return Math.round(27 / (float) Math.sqrt(mobMul));
    }

    private void shoot(Mob m, float mul) {
        float sx = m.x, sy = m.y - 6;
        float dx = m.targetX - sx, dy = m.targetY - sy;
        float d = Math.max(0.01f, (float) Math.hypot(dx, dy));
        Arrow a = new Arrow();
        a.x = a.prevX = sx;
        a.y = a.prevY = sy;
        float sp = 2.8f * mul;
        a.vx = dx / d * sp;
        a.vy = dy / d * sp;
        arrows.add(a);
        sound.accept(Sfx.BOW);
    }

    private void tickArrows() {
        for (int i = arrows.size() - 1; i >= 0; i--) {
            Arrow a = arrows.get(i);
            a.prevX = a.x;
            a.prevY = a.y;
            a.x += a.vx;
            a.y += a.vy;
            a.age++;
            boolean dead = a.x < 4 || a.x > CANVAS_W - 4 || a.y < 6 || a.y > CANVAS_H - 2 || a.age > 120;
            for (float[] post : POSTS) {
                if (Math.hypot(a.x - post[0], a.y + 6 - post[1]) < POST_RADIUS + 1) {
                    dead = true;
                    particles.burstTexture(a.x, a.y, 3, 1f, "block/oak_planks", 1.5f, 8);
                    sound.accept(Sfx.ARROW_HIT);
                }
            }
            if (!dead && Math.hypot(a.x - px, a.y - (py - 5)) < 5.5f) {
                if (hitPlayer(a.x - a.vx * 3, a.y - a.vy * 3, 3.8f, "OUCH!")) {
                    dead = true;
                    hitsBy[4]++;
                }
            }
            if (dead) arrows.remove(i);
        }
    }

    private void explode(Mob c) {
        particles.burst(c.x, c.y - 4, 30, 4.5f, new int[]{0xFFFFFFFF, 0xFFDDDDDD, 0xFFAAAAAA, 0xFFFFC040}, 4f, 16);
        particles.burst(c.x, c.y - 4, 12, 2f, new int[]{0xFF555555, 0xFF777777}, 5f, 22);
        shake = Math.max(shake, 6);
        sound.accept(Sfx.EXPLODE);
        int killed = 0;
        for (Mob m : mobs) {
            if (m == c || m.gone || m.spawnIn > 0) continue;
            if (inBlast(c, m.x, m.y)) {
                m.gone = true;
                killed++;
                poof(m);
                addOrb(m.x, m.y - 2, 3);
                popup("BOOM", m.x, m.y - 16, 0xFFFF8A3A, 0.8f, 16);
            }
        }
        if (killed > 0) sound.accept(Sfx.MOB_DIE);
        if (inBlast(c, px, py) && hitPlayer(c.x, c.y, 7f, "BOOM!")) hitsBy[2]++;
    }

    /** The blast is a circle on the ground, which the top-down view squashes to an ellipse. */
    public static boolean inBlast(Mob creeper, float x, float y) {
        return Math.hypot(x - creeper.x, (y - creeper.y) / 0.8f) < BLAST_RADIUS;
    }

    private void poof(Mob m) {
        particles.burst(m.x, m.y - 6, 8, 1f, new int[]{0xFFFFFFFF, 0xFFE0E0E0, 0xFFC0C0C0}, 2.5f, 14);
    }

    /** You got hit from (fromX, fromY): knockback, a short stun, and the chain is gone. */
    private boolean hitPlayer(float fromX, float fromY, float strength, String text) {
        if (invuln > 0) return false;
        float dx = px - fromX, dy = py - fromY;
        float d = Math.max(0.01f, (float) Math.hypot(dx, dy));
        kbx = dx / d * strength;
        kby = dy / d * strength;
        stun = 8;
        invuln = 34;
        hurtFlash = 10;
        shake = Math.max(shake, 4);
        timesHit++;
        popup(chain >= 5 ? text + " chain lost" : text, px, py - 24, 0xFFFF5555, 0.9f, 22);
        chain = 0;
        chainTimer = 0;
        particles.burst(px, py - 6, 8, 1.6f, new int[]{0xFFCC2222, 0xFF881111, 0xFFFF5555}, 1.8f, 10);
        sound.accept(Sfx.HURT);
        return true;
    }

    private void popup(String text, float x, float y, int color, float scale, int life) {
        Popup p = new Popup();
        p.text = text;
        p.x = Math.max(24, Math.min(CANVAS_W - 24, x));
        p.y = Math.max(14, y);
        p.color = color;
        p.scale = scale;
        p.life = life;
        popups.add(p);
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float plx = Draw.lerp(partial, prevPx, px), ply = Draw.lerp(partial, prevPy, py);
        p.push();
        if (shake > 0.3f) p.translate((fx.nextFloat() - 0.5f) * shake, (fx.nextFloat() - 0.5f) * shake);

        renderGround(p, plx, ply);
        renderDanger(p, partial);
        for (Orb o : orbs) renderOrb(p, o, partial);

        // Everything standing, back to front.
        List<Object> things = new ArrayList<>(mobs);
        for (float[] post : POSTS) things.add(post);
        things.add(this);
        things.sort(Comparator.comparingDouble(o -> o == this ? ply
                : o instanceof Mob m ? Draw.lerp(partial, m.prevY, m.y) : ((float[]) o)[1]));
        for (Object o : things) {
            if (o == this) renderPlayer(p, plx, ply);
            else if (o instanceof Mob m) renderMob(p, m, partial);
            else renderPost(p, (float[]) o);
        }
        for (Arrow a : arrows) renderArrow(p, a, partial);
        particles.render(p, partial);
        renderPopups(p, partial);
        p.pop();

        if (hurtFlash > 0) {
            int a = hurtFlash * 12;
            Draw.rect(p, 0, 0, CANVAS_W, 6, Draw.withAlpha(0xFFFF0000, a));
            Draw.rect(p, 0, CANVAS_H - 6, CANVAS_W, 6, Draw.withAlpha(0xFFFF0000, a));
            Draw.rect(p, 0, 6, 6, CANVAS_H - 12, Draw.withAlpha(0xFFFF0000, a));
            Draw.rect(p, CANVAS_W - 6, 6, 6, CANVAS_H - 12, Draw.withAlpha(0xFFFF0000, a));
        }
        renderHud(p, partial);
    }

    /** Light level 0..1 at a point: moonlight plus torches, lanterns and the torch you carry. */
    private float light(float x, float y, float plx, float ply, float flicker) {
        float best = 0;
        for (float[] t : TORCHES) best = Math.max(best, 0.9f - (float) Math.hypot(x - t[0], y - t[1]) / (52 * flicker));
        for (float[] l : POSTS) best = Math.max(best, 0.85f - (float) Math.hypot(x - l[0], y - l[1] + 8) / 50);
        best = Math.max(best, 1f - (float) Math.hypot(x - plx, y - ply + 6) / 56);
        float level = 0.06f + 0.94f * Draw.clamp01(best);
        return Math.round(level * 15) / 15f; // Minecraft-style light levels
    }

    private static int mulColor(int a, int b) {
        int r = ((a >> 16) & 255) * ((b >> 16) & 255) / 255;
        int g = ((a >> 8) & 255) * ((b >> 8) & 255) / 255;
        int bl = (a & 255) * (b & 255) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int lightTint(float level) {
        return Draw.mix(0xFF1A2442, 0xFFFFF0D4, level);
    }

    private void renderGround(Painter p, float plx, float ply) {
        float flicker = 1 + (float) Math.sin(ticks * 0.7) * 0.02f;
        float cell = 8;
        for (int cy = -1; cy < CANVAS_H / cell + 1; cy++) {
            for (int cx = -1; cx < CANVAS_W / cell + 1; cx++) {
                float x = cx * cell, y = cy * cell;
                float level = light(x + 4, y + 4, plx, ply, flicker);
                boolean wall = x < 8 || x >= CANVAS_W - 8 || y < 8 || y >= CANVAS_H - 8;
                int u = ((cx % 2) + 2) % 2 * 8, v = ((cy % 2) + 2) % 2 * 8;
                if (wall) {
                    String tex = ((cx * 7 + cy * 3) % 5 == 0) ? "block/mossy_cobblestone" : "block/cobblestone";
                    p.texture(tex, x, y, cell + 0.05f, cell + 0.05f, u, v, 8, 8, 16, 16, lightTint(level * 0.9f));
                } else {
                    int tint = mulColor(Scenery.GRASS_TINT, lightTint(level));
                    p.texture("block/grass_block_top", x, y, cell + 0.05f, cell + 0.05f, u, v, 8, 8, 16, 16, tint);
                }
            }
        }
        // The wall's inner edge casts a little shadow on the grass.
        Draw.rect(p, 8, 8, CANVAS_W - 16, 2, 0x50000000);
        Draw.rect(p, 8, 10, 2, CANVAS_H - 18, 0x40000000);
        Draw.rect(p, 8, CANVAS_H - 8, CANVAS_W - 16, 1, 0x30FFFFFF);
        // Torches on the wall.
        for (float[] t : TORCHES) {
            float glow = 9 + (float) Math.sin(ticks * 0.5 + t[0]) * 0.8f;
            Draw.ellipse(p, t[0], t[1], glow, glow, 0x26FFC860);
            Draw.ellipse(p, t[0], t[1], glow * 0.55f, glow * 0.55f, 0x30FFD890);
            p.texture("block/torch", t[0] - 4, t[1] - 6, 8, 8, 4, 4, 8, 8, 16, 16, Draw.WHITE);
        }
    }

    /** Red blast circles under fusing creepers and dotted aim lines from skeletons. */
    private void renderDanger(Painter p, float partial) {
        for (Mob m : mobs) {
            float x = Draw.lerp(partial, m.prevX, m.x), y = Draw.lerp(partial, m.prevY, m.y);
            if (m.kind == Kind.CREEPER && m.state == 1) {
                float t = Draw.clamp01((m.timer + partial) / fuseTicks());
                Draw.ellipse(p, x, y, BLAST_RADIUS, BLAST_RADIUS * 0.8f, Draw.withAlpha(0xFFFF2020, Math.round(30 + 60 * t)));
                Draw.ellipse(p, x, y, BLAST_RADIUS * t, BLAST_RADIUS * 0.8f * t, Draw.withAlpha(0xFFFF4020, 50));
                ring(p, x, y, BLAST_RADIUS, BLAST_RADIUS * 0.8f, ((m.timer / 3) % 2 == 0) ? 0xC0FF4040 : 0x90FFFFFF);
            }
            if (m.kind == Kind.SKELETON && m.state == 1) {
                float sx = x, sy = y - 6;
                float dx = m.targetX - sx, dy = m.targetY - sy;
                float d = Math.max(1, (float) Math.hypot(dx, dy));
                int col = Draw.withAlpha(0xFFFF6060, 60 + m.timer * 8);
                for (float s = 6; s < Math.min(d, 120); s += 5) {
                    Draw.rect(p, sx + dx / d * s - 0.5f, sy + dy / d * s - 0.5f, 1.2f, 1.2f, col);
                }
            }
        }
    }

    private static void ring(Painter p, float cx, float cy, float rx, float ry, int color) {
        int n = 36;
        for (int i = 0; i < n; i += 1) {
            if (i % 3 == 2) continue;
            double a = i * Math.PI * 2 / n;
            Draw.rect(p, cx + (float) Math.cos(a) * rx - 0.75f, cy + (float) Math.sin(a) * ry - 0.75f, 1.5f, 1.5f, color);
        }
    }

    private void renderOrb(Painter p, Orb o, float partial) {
        float x = Draw.lerp(partial, o.prevX, o.x), y = Draw.lerp(partial, o.prevY, o.y);
        float t = o.age + partial;
        int left = o.life - o.age;
        if (left < 30 && (left / 3) % 2 == 0) return; // blinking: about to vanish
        float pop = Draw.easeOutBack(t / 6f);
        float bob = (float) Math.sin(t * 0.18f + o.phase) * 1.2f;
        float size = (o.value >= 7 ? 9 : o.value >= 3 ? 7.5f : 6) * pop;
        // Vanilla orb colors: green shifting to yellow.
        float c = (float) Math.sin((t + o.phase * 10) * 0.25f);
        int r = Math.round((c + 1) * 0.5f * 255);
        int b = Math.round((c + 1) * 0.1f * 255);
        int tint = 0xFF00FF00 | (r << 16) | b;
        Draw.ellipse(p, x, y + 2, size * 0.4f, size * 0.18f, 0x50000000);
        Draw.ellipse(p, x, y - 3 + bob, size * 0.9f, size * 0.9f, Draw.withAlpha(tint, 40));
        int frame = o.value >= 7 ? 9 : o.value >= 3 ? 5 : 2;
        p.texture("entity/experience/experience_orb", x - size / 2, y - 3 + bob - size / 2, size, size,
                (frame % 4) * 16, (frame / 4) * 16, 16, 16, 64, 64, tint);
    }

    private void renderPost(Painter p, float[] post) {
        float x = post[0], y = post[1];
        Draw.ellipse(p, x, y, 6, 2.5f, 0x60000000);
        Draw.ellipse(p, x, y - 16, 16, 12, 0x1CFFC860);
        p.texture("block/oak_planks", x - 2, y - 13, 4, 14, 6, 0, 4, 16, 16, 16, 0xFFE0D0B0);
        Draw.rect(p, x + 1, y - 13, 1, 14, 0x40000000);
        p.texture("item/lantern", x - 5, y - 22, 10, 10, 0, 0, 16, 16, 16, 16, Draw.WHITE);
    }

    private void renderPlayer(Painter p, float x, float y) {
        Draw.ellipse(p, x, y, 9, 4, 0x30FFE8B0);
        // A turning gold ring at your feet, so you never lose yourself among the zombies.
        float spin = ticks * 0.12f;
        for (int i = 0; i < 12; i++) {
            if (i % 3 == 2) continue;
            double a = spin + i * Math.PI * 2 / 12;
            Draw.rect(p, x + (float) Math.cos(a) * 7 - 0.7f, y + (float) Math.sin(a) * 3.2f - 0.5f, 1.4f, 1, 0xD0FFD84A);
        }
        int tint = stun > 0 ? 0xFFFF8080 : Draw.WHITE;
        if (invuln > 0 && (invuln / 2) % 2 == 0) tint = Draw.withAlpha(tint, 90); // blinking
        humanoid(p, Painter.SKIN, 64, false, x, y, facing, pwalk, false, tint, true);
    }

    /**
     * A humanoid in a three-quarter top-down view: the side of it facing its way, with the top
     * of the head showing above the face. Feet at (x, y).
     */
    private static void humanoid(Painter p, String tex, int texH, boolean thin, float x, float y, int facing,
                                 float walk, boolean armsOut, int tint, boolean torch) {
        Draw.ellipse(p, x, y, 4.5f, 2, 0x60000000);
        p.push();
        p.translate(x, y);
        p.scale(SPR, SPR);
        float step = (float) Math.sin(walk);
        boolean side = facing >= 2;
        // Face columns per facing: head, body, legs, arms.
        int headU = switch (facing) { case 0 -> 8; case 1 -> 24; case 2 -> 16; default -> 0; };
        int bodyU = switch (facing) { case 0 -> 20; case 1 -> 32; case 2 -> 28; default -> 16; };
        float bodyW = side ? 5 : 8;
        int bodyUw = side ? 4 : 8;
        int legU = thin ? 2 : 4, legV = thin ? 18 : 20, legUw = thin ? 2 : 4;
        int armU = thin ? 42 : 44, armV = thin ? 18 : 20, armUw = thin ? 2 : 4;
        float lw = thin ? 2.5f : 4;
        if (facing == 1) { legU = thin ? 6 : 12; armU = thin ? 46 : 52; }
        if (side) { legU = thin ? 0 : 0; armU = thin ? 40 : 40; }
        int far = Draw.mix(tint, 0xFF000000, 0.3f) | 0xFF000000;

        // Legs (squashed: we look down on them).
        if (side) {
            p.texture(tex, -lw / 2 + step * 1.6f, -6 - Math.max(0, -step), lw, 6, legU, legV, legUw, 12, 64, texH, far);
            p.texture(tex, -lw / 2 - step * 1.6f, -6 - Math.max(0, step), lw, 6, legU, legV, legUw, 12, 64, texH, tint);
        } else {
            p.texture(tex, -lw - 0.1f, -6 - Math.max(0, step), lw, 6, legU, legV, legUw, 12, 64, texH, tint);
            p.texture(tex, 0.1f, -6 - Math.max(0, -step), lw, 6, legU, legV, legUw, 12, 64, texH, tint);
        }
        // Arms beside the body, or held forward (zombies, when seen from the side).
        if (!side) {
            float swing = armsOut ? 0 : step * 1.2f;
            p.texture(tex, -4 - lw, -14 + swing, lw, 8, armU, armV, armUw, 12, 64, texH, tint);
            p.texture(tex, 4, -14 - swing, lw, 8, armU, armV, armUw, 12, 64, texH, tint);
        }
        // Body.
        p.texture(tex, -bodyW / 2, -14, bodyW, 8, bodyU, 20, bodyUw, 12, 64, texH, tint);
        if (side) {
            int dir = facing == 2 ? -1 : 1;
            p.push();
            p.translate(0, -13);
            p.rotate(dir * (armsOut ? -(float) Math.PI / 2 : -step * 0.5f));
            p.texture(tex, -lw / 2, -1, lw, 8, armU, armV, armUw, 12, 64, texH, tint);
            p.pop();
        }
        // Head: top face, then the face below it.
        p.texture(tex, -4, -26, 8, 4, 8, 0, 8, 8, 64, texH, Draw.mix(tint, 0xFFFFFFFF, 0.0f));
        p.texture(tex, -4, -22, 8, 8, headU, 8, 8, 8, 64, texH, tint);
        if (tex.equals(Painter.SKIN)) {
            // Hat layer.
            p.texture(tex, -4.4f, -26.4f, 8.8f, 4.4f, 40, 0, 8, 8, 64, texH, tint);
            p.texture(tex, -4.4f, -22.2f, 8.8f, 8.6f, headU + 32, 8, 8, 8, 64, texH, tint);
        }
        if (torch && facing != 1) {
            float tx = facing == 2 ? -6 : 5;
            p.texture("block/torch", tx - 3, -17, 7, 7, 4, 3, 8, 8, 16, 16, Draw.WHITE);
        }
        p.pop();
    }

    private void renderMob(Painter p, Mob m, float partial) {
        if (m.gone) return;
        float x = Draw.lerp(partial, m.prevX, m.x), y = Draw.lerp(partial, m.prevY, m.y);
        int tint = Draw.WHITE;
        if (m.spawnIn > 0) {
            // Climbing out of the dark.
            float t = 1 - m.spawnIn / (float) SPAWN_TICKS;
            float pulse = 0.5f + 0.5f * (float) Math.sin(m.spawnIn * 0.8f);
            Draw.ellipse(p, x, y, 7, 3, Draw.withAlpha(0xFFFF3030, Math.round(60 + 80 * pulse)));
            tint = Draw.withAlpha(0xFF606060, Math.round(255 * t));
            if (t < 0.4f) return;
        }
        switch (m.kind) {
            case ZOMBIE -> humanoid(p, "entity/zombie/zombie", 64, false, x, y, m.facing, m.walk, true, tint, false);
            case SKELETON -> {
                humanoid(p, "entity/skeleton/skeleton", 32, true, x, y, m.facing, m.walk, m.state == 1, tint, false);
                if (m.state == 1 || m.spawnIn == 0) {
                    float dx = m.targetX - x, dy = m.targetY - (y - 6);
                    if (m.state != 1) { dx = px - x; dy = py - y; }
                    float a = (float) Math.atan2(dy, dx);
                    p.push();
                    p.translate(x + (float) Math.cos(a) * 5, y - 7 + (float) Math.sin(a) * 3);
                    p.rotate(a + (float) Math.toRadians(45));
                    String bow = m.state == 1 ? (m.timer > 10 ? "item/bow_pulling_2" : "item/bow_pulling_0") : "item/bow";
                    p.texture(bow, -4, -4, 8, 8, 0, 0, 16, 16, 16, 16, tint);
                    p.pop();
                }
            }
            case CREEPER -> renderCreeper(p, m, x, y, tint, partial);
            case SPIDER -> renderSpider(p, m, x, y, tint, partial);
        }
    }

    private void renderCreeper(Painter p, Mob m, float x, float y, int tint, float partial) {
        String tex = "entity/creeper/creeper";
        float t = m.state == 1 ? (m.timer + partial) / fuseTicks() : 0;
        float swell = 1 + t * 0.25f + (m.state == 1 ? 0.04f * (float) Math.sin(t * 40) : 0);
        boolean flash = m.state == 1 && ((int) ((m.timer + partial) / (t > 0.6f ? 2 : 4))) % 2 == 0;
        Draw.ellipse(p, x, y, 4.5f * swell, 2, 0x60000000);
        p.push();
        p.translate(x, y);
        p.scale(SPR * swell, SPR * swell);
        float step = (float) Math.sin(m.walk) * 1.2f;
        boolean side = m.facing >= 2;
        int faceU = switch (m.facing) { case 0 -> 8; case 1 -> 24; case 2 -> 16; default -> 0; };
        int bodyU = switch (m.facing) { case 0 -> 20; case 1 -> 32; case 2 -> 28; default -> 16; };
        float bw = side ? 5 : 8;
        // Four stubby legs.
        p.texture(tex, -4, -4 - Math.max(0, step), 4, 4, 4, 20, 4, 6, 64, 32, tint);
        p.texture(tex, 0, -4 - Math.max(0, -step), 4, 4, 4, 20, 4, 6, 64, 32, tint);
        p.texture(tex, -bw / 2, -13, bw, 9, bodyU, 20, side ? 4 : 8, 12, 64, 32, tint);
        p.texture(tex, -4, -25, 8, 4, 8, 0, 8, 8, 64, 32, tint);
        p.texture(tex, -4, -21, 8, 8, faceU, 8, 8, 8, 64, 32, tint);
        if (flash) Draw.rect(p, -4, -25, 8, 21, 0xB0FFFFFF);
        p.pop();
    }

    /** Spiders are drawn straight from above, turned toward where they're going. */
    private void renderSpider(Painter p, Mob m, float x, float y, int tint, float partial) {
        String tex = "entity/spider/spider";
        float heading;
        if (m.state == 2) heading = (float) Math.atan2(m.targetY, m.targetX);
        else heading = (float) Math.atan2(py - y, px - x);
        boolean crouch = m.state == 1;
        boolean leap = m.state == 2;
        float lift = leap ? 4 * (float) Math.sin(Math.PI * (m.timer + partial) / 10f) : 0;
        if (crouch) {
            x += (fx.nextFloat() - 0.5f) * 0.8f;
        }
        Draw.ellipse(p, x, y, 7, 3, 0x60000000);
        p.push();
        p.translate(x, y - 4 - lift);
        p.rotate(heading + (float) Math.PI / 2);
        float s = SPR * (leap ? 1.15f : crouch ? 0.92f : 1);
        p.scale(s, s);
        // Legs: four on each side, stepping.
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 4; i++) {
                float ph = m.walk * 1.4f + i * 1.7f + (side > 0 ? 3.1f : 0);
                float hy = -3 + i * 2.2f;
                float reach = 11 + (crouch ? -2 : 0);
                float ang = (float) Math.toRadians(-50 + i * 33) + (float) Math.sin(ph) * 0.25f;
                float kx = side * 5.5f, ky = hy - 1;
                float fx2 = side * (float) Math.cos(ang) * reach, fy2 = hy + (float) Math.sin(ang) * reach;
                seg(p, tex, side * 2.5f, hy, kx + side * 1.5f, ky, tint);
                seg(p, tex, kx + side * 1.5f, ky, fx2 + side * 2, fy2, tint);
            }
        }
        p.texture(tex, -5, 0, 10, 12, 12, 12, 10, 12, 64, 32, tint);   // abdomen (top)
        p.texture(tex, -3, -3, 6, 4, 6, 0, 6, 6, 64, 32, tint);        // neck
        p.texture(tex, -4, -10, 8, 8, 40, 4, 8, 8, 64, 32, tint);      // head (top)
        p.texture(tex, -4, -12, 8, 3, 40, 14, 8, 4, 64, 32, tint);     // eyes, peeking over the front
        if (crouch) Draw.rect(p, -4, -12, 8, 3, 0x60FF0000);
        p.pop();
    }

    private static void seg(Painter p, String tex, float x0, float y0, float x1, float y1, int tint) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        p.push();
        p.translate(x0, y0);
        p.rotate((float) Math.atan2(y1 - y0, x1 - x0));
        p.texture(tex, 0, -0.9f, len + 0.5f, 1.8f, 20, 2, 16, 2, 64, 32, tint);
        p.pop();
    }

    private void renderArrow(Painter p, Arrow a, float partial) {
        float x = Draw.lerp(partial, a.prevX, a.x), y = Draw.lerp(partial, a.prevY, a.y);
        float angle = (float) Math.atan2(a.vy, a.vx);
        // Shadow on the ground, then the arrow a little above it.
        Draw.rect(p, x - 1.5f, y + 5, 3, 1, 0x50000000);
        p.push();
        p.translate(x, y);
        p.rotate(angle + (float) Math.toRadians(45));
        p.texture("item/arrow", -9 + 2, -2, 9, 9, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        p.pop();
    }

    private void renderPopups(Painter p, float partial) {
        for (Popup pop : popups) {
            float t = pop.age + partial;
            float rise = Draw.easeOutCubic(t / 14f) * 8;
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
        if (ticks == 0) return;
        int mult = multiplier();
        float cx = CANVAS_W / 2f;
        Draw.rect(p, cx - 34, 1, 68, 15, 0x90000000);
        Draw.headline(p, "x" + mult, cx - 16, 9, 1.3f, tierColor(mult));
        String c = String.valueOf(chain);
        p.text(c, cx + 2, 3, 0xFFE0E0E0, true);
        float f = chainTimer / (float) CHAIN_TICKS;
        Draw.rect(p, cx + 1, 12, 30, 2, 0xFF303030);
        Draw.rect(p, cx + 1, 12, 30 * f, 2, f > 0.35f ? 0xFF80FF40 : 0xFFFF8040);
        Draw.icon(p, "item/experience_bottle", cx + 18, 2, 9);
    }

    // ---------------------------------------------------------------- bot / harness access

    public float playerX() { return px; }
    public float playerY() { return py; }
    public boolean invulnerable() { return invuln > 0; }
    public List<Mob> mobs() { return Collections.unmodifiableList(mobs); }
    public List<Arrow> arrows() { return Collections.unmodifiableList(arrows); }
    public List<Orb> orbs() { return Collections.unmodifiableList(orbs); }
    public int chain() { return chain; }
    public int chainTimer() { return chainTimer; }
    public int bestChain() { return bestChain; }
    public int orbsTaken() { return orbsTaken; }
    public int timesHit() { return timesHit; }
    public int[] hitsByCause() { return hitsBy.clone(); }

    @Override public int score() { return score; }
}
