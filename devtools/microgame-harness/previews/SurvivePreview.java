import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;
import github.daniellaur.dmgplus.client.microgame.games.SurviveGame.Arrow;
import github.daniellaur.dmgplus.client.microgame.games.SurviveGame.Kind;
import github.daniellaur.dmgplus.client.microgame.games.SurviveGame.Mob;
import github.daniellaur.dmgplus.client.microgame.games.SurviveGame.Orb;

import java.util.Random;

/** Previews and balance bots for SurviveGame. */
public class SurvivePreview {

    /**
     * Steering bot. {@code dodge} 0..1 scales how much it cares about threats (and whether it
     * dodges arrows/pounces at all); {@code plan}: picks orbs by value/distance and safety
     * instead of the nearest one; {@code react}: chance per tick of noticing a threat.
     */
    static Harness.Driver bot(float dodge, boolean plan, float react, long seed) {
        Random r = new Random(seed);
        float[] wobble = {0, 0};
        return (g, t) -> {
            SurviveGame s = (SurviveGame) g;
            float px = s.playerX(), py = s.playerY();
            float ax = 0, ay = 0;

            // Pick an orb.
            Orb best = null;
            float bestScore = -1e9f;
            for (Orb o : s.orbs()) {
                float d = (float) Math.hypot(o.x() - px, o.y() - py);
                if (o.ticksLeft() * SurviveGame.PLAYER_SPEED < d - 10) continue;
                float sc;
                if (plan) {
                    float danger = 0;
                    for (Mob m : s.mobs()) {
                        float md = (float) Math.hypot(o.x() - m.x(), o.y() - m.y());
                        boolean nasty = m.kind() == Kind.CREEPER && m.state() == 1 || m.kind() == Kind.SPIDER && m.state() >= 1;
                        danger += Math.max(0, (nasty ? 40 : 18) - md) * (nasty ? 3 : 1);
                    }
                    sc = (o.value() + 3f) / (d + 10) - danger * 0.004f;
                    // Keep the chain alive: orbs we can't reach in time are worth much less.
                    if (s.chainTimer() > 0 && d / SurviveGame.PLAYER_SPEED > s.chainTimer() + 2) sc *= 0.4f;
                } else {
                    sc = -d;
                }
                if (sc > bestScore) {
                    bestScore = sc;
                    best = o;
                }
            }
            if (best != null) {
                float dx = best.x() - px, dy = best.y() - py;
                float d = Math.max(0.01f, (float) Math.hypot(dx, dy));
                ax += dx / d;
                ay += dy / d;
            } else {
                // Drift toward the middle.
                ax += (160 - px) * 0.01f;
                ay += (95 - py) * 0.01f;
            }

            // Threats.
            float rx = 0, ry = 0;
            for (Mob m : s.mobs()) {
                if (m.spawning()) continue;
                float dx = px - m.x(), dy = py - m.y();
                float d = Math.max(0.01f, (float) Math.hypot(dx, dy));
                float ux = dx / d, uy = dy / d;
                if (r.nextFloat() > react) continue;
                switch (m.kind()) {
                    case ZOMBIE, SKELETON -> {
                        float rad = dodge > 0.9f ? 17 : 28;
                        if (d < rad) { rx += ux * (rad - d) / rad * 2.4f; ry += uy * (rad - d) / rad * 2.4f; }
                    }
                    case CREEPER -> {
                        if (m.state() == 1 && d < SurviveGame.BLAST_RADIUS + 10) { rx += ux * 5; ry += uy * 5; }
                        else if (d < 26) { rx += ux * 1.2f; ry += uy * 1.2f; }
                    }
                    case SPIDER -> {
                        if (m.state() == 1 && d < 75 && dodge > 0.5f) {
                            // Sidestep the coming pounce.
                            float side = ((t / 30) % 2 == 0) ? 1 : -1;
                            rx += -uy * 2.5f * side + ux * 0.6f;
                            ry += ux * 2.5f * side + uy * 0.6f;
                        } else if (m.state() == 2 && dodge > 0.5f) {
                            float vx = m.targetX(), vy = m.targetY();
                            float cross = -dx * vy + dy * vx; // which side of the leap line we're on
                            float sgn = cross >= 0 ? 1 : -1;
                            rx += -vy * 3 * sgn * -1;
                            ry += vx * 3 * sgn * -1;
                        } else if (d < 26) {
                            rx += ux * (26 - d) / 26 * 2.5f;
                            ry += uy * (26 - d) / 26 * 2.5f;
                        }
                    }
                }
            }
            if (dodge > 0.5f) {
                for (Arrow a : s.arrows()) {
                    float rxa = px - a.x(), rya = (py - 5) - a.y();
                    float vv = a.vx() * a.vx() + a.vy() * a.vy();
                    float tc = (rxa * a.vx() + rya * a.vy()) / vv;
                    if (tc < 0 || tc > 30) continue;
                    float cx = rxa - a.vx() * tc, cy = rya - a.vy() * tc;
                    float dc = (float) Math.hypot(cx, cy);
                    if (dc < 10) {
                        if (dc < 0.5f) { cx = -a.vy(); cy = a.vx(); dc = (float) Math.sqrt(vv); }
                        rx += cx / dc * 3.5f;
                        ry += cy / dc * 3.5f;
                    }
                }
            }
            ax += rx * dodge;
            ay += ry * dodge;
            // Stay off the walls a bit.
            if (px < 24) ax += 0.6f;
            if (px > 296) ax -= 0.6f;
            if (py < 28) ay += 0.6f;
            if (py > 160) ay -= 0.6f;

            if (r.nextInt(10) == 0) { wobble[0] = (r.nextFloat() - 0.5f) * (1 - dodge) * 2; wobble[1] = (r.nextFloat() - 0.5f) * (1 - dodge) * 2; }
            ax += wobble[0];
            ay += wobble[1];
            float len = (float) Math.hypot(ax, ay);
            if (len < 0.2f) {
                Harness.input = Harness.idle();
                return;
            }
            ax /= len;
            ay /= len;
            Harness.input = Harness.hold(ax < -0.38f, ax > 0.38f, ay < -0.38f, ay > 0.38f);
        };
    }

    /**
     * Planning bot: tries 16 directions (and standing still), simulates the next ~0.6 s with
     * every mob and arrow moving on, and picks the move that stays clear of danger while
     * closing in on the best orb.
     */
    static Harness.Driver planner(long seed) {
        return (g, t) -> {
            SurviveGame s = (SurviveGame) g;
            float px = s.playerX(), py = s.playerY();
            Orb target = null;
            float bestScore = -1e9f;
            for (Orb o : s.orbs()) {
                float d = (float) Math.hypot(o.x() - px, o.y() - py);
                if (o.ticksLeft() * SurviveGame.PLAYER_SPEED < d - 10) continue;
                float danger = 0;
                for (Mob m : s.mobs()) {
                    float md = (float) Math.hypot(o.x() - m.x(), o.y() - m.y());
                    boolean nasty = m.kind() == Kind.CREEPER && m.state() == 1 || m.kind() == Kind.SPIDER && m.state() >= 1;
                    danger += Math.max(0, (nasty ? 40 : 16) - md) * (nasty ? 3 : 1);
                }
                float sc = -d - danger * 0.8f + o.value() * 3;
                if (s.chainTimer() > 0 && d / SurviveGame.PLAYER_SPEED > s.chainTimer() + 2) sc -= 80;
                if (sc > bestScore) { bestScore = sc; target = o; }
            }
            float tx = target == null ? 160 : target.x(), ty = target == null ? 95 : target.y();
            int bestDir = -1;
            float bestCost = 1e9f;
            int H = 12;
            for (int dir = -1; dir < 16; dir++) {
                float dx = dir < 0 ? 0 : (float) Math.cos(dir * Math.PI / 8), dy = dir < 0 ? 0 : (float) Math.sin(dir * Math.PI / 8);
                float cost = 0;
                float x = px, y = py;
                for (int k = 1; k <= H; k++) {
                    x = Math.max(SurviveGame.MIN_X, Math.min(SurviveGame.MAX_X, x + dx * SurviveGame.PLAYER_SPEED));
                    y = Math.max(SurviveGame.MIN_Y, Math.min(SurviveGame.MAX_Y, y + dy * SurviveGame.PLAYER_SPEED));
                    for (float[] post : SurviveGame.POSTS) {
                        if (Math.hypot(x - post[0], y - post[1]) < SurviveGame.POST_RADIUS + 4) cost += 3;
                    }
                    float w = 1.2f - k / (float) H;
                    for (Mob m : s.mobs()) {
                        float mx = m.x() + m.vx() * k, my = m.y() + m.vy() * k;
                        float r = 12;
                        if (m.kind() == Kind.SPIDER && m.state() == 1) {
                            // Assume it pounces at where we are now.
                            float lx = px - m.x(), ly = py - m.y();
                            float l = Math.max(0.01f, (float) Math.hypot(lx, ly));
                            int start = Math.max(0, 14 - m.timer());
                            int fly = Math.max(0, Math.min(10, k - start));
                            mx = m.x() + lx / l * 5 * fly;
                            my = m.y() + ly / l * 5 * fly;
                            r = 13;
                        }
                        if (m.kind() == Kind.CREEPER) {
                            if (m.state() == 1) {
                                r = SurviveGame.BLAST_RADIUS + 5;
                                if (s.fuseTicks() - m.timer() > k + 8) r *= 0.6f;
                            } else {
                                r = 15;
                            }
                        }
                        if (m.spawning()) r = 8;
                        float d = (float) Math.hypot(x - mx, (y - my) / (m.kind() == Kind.CREEPER ? 0.8f : 1));
                        if (d < r) cost += (r - d) * (r - d) * w * 0.6f;
                    }
                    for (Arrow a : s.arrows()) {
                        float ax = a.x() + a.vx() * k, ay = a.y() + a.vy() * k;
                        float d = (float) Math.hypot(x - ax, (y - 5) - ay);
                        if (d < 9) cost += (9 - d) * (9 - d) * w * 1.5f;
                    }
                }
                cost += (float) Math.hypot(x - tx, y - ty) * 1.0f;
                if (cost < bestCost) { bestCost = cost; bestDir = dir; }
            }
            if (bestDir < 0) { Harness.input = Harness.idle(); return; }
            float dx = (float) Math.cos(bestDir * Math.PI / 8), dy = (float) Math.sin(bestDir * Math.PI / 8);
            Harness.input = Harness.hold(dx < -0.38f, dx > 0.38f, dy < -0.38f, dy > 0.38f);
        };
    }

    static Harness.Driver strong(long s) { return bot(1f, true, 1f, s); }
    static Harness.Driver sloppy(long s) { return bot(0.35f, false, 0.4f, s); }
    static Harness.Driver greedy(long s) { return bot(0f, false, 0f, s); }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int sc = Harness.play(new SurviveGame(), 6, 2.0f, 46000, 42L, planner(1), "survive", 10, 28, 100, 300, 500, 700, 900, 940);
        System.out.println("preview strong: " + sc);
        Harness.play(new SurviveGame(), 6, 2.0f, 46000, 42L, sloppy(1), "survive_sloppy", 400, 800);
        // Find a fusing creeper and a pouncing spider near the sloppy bot, and snapshot them.
        SurviveGame probe = new SurviveGame();
        Harness.Driver probeBot = sloppy(1);
        probe.start(42L, 2.0f, 46000, x -> {});
        Harness.input = Harness.idle();
        java.util.List<Integer> moments = new java.util.ArrayList<>();
        boolean creeper = false, spider = false;
        for (int t = 0; t < 920; t++) {
            probeBot.drive(probe, t);
            probe.tick(Harness.input, true);
            for (Mob m : probe.mobs()) {
                float d = (float) Math.hypot(m.x() - probe.playerX(), m.y() - probe.playerY());
                if (!creeper && m.kind() == Kind.CREEPER && m.state() == 1 && m.timer() == 16) { creeper = true; moments.add(t + 31); }
                if (!spider && m.kind() == Kind.SPIDER && m.state() == 2 && m.timer() == 3 && d < 50) { spider = true; moments.add(t + 31); }
            }
        }
        java.util.Collections.sort(moments);
        Harness.play(new SurviveGame(), 6, 2.0f, 46000, 42L, sloppy(1), "survive_moment", moments.stream().mapToInt(i -> i).toArray());

        String[] names = {"planner", "sloppy", "greedy", "idle"};
        for (float speed : new float[]{1.5f, 2.0f, 2.5f}) {
            for (int ms : new int[]{38000, 46000, 55000}) {
                StringBuilder sb = new StringBuilder(String.format("speed %.1f %2ds:", speed, ms / 1000));
                for (int b = 0; b < 4; b++) {
                    int sum = 0, min = Integer.MAX_VALUE, max = 0, seeds = 8;
                    String extra = "";
                    for (long seed = 1; seed <= seeds; seed++) {
                        SurviveGame g = new SurviveGame();
                        Harness.Driver d = switch (b) {
                            case 0 -> planner(seed);
                            case 1 -> sloppy(seed);
                            case 2 -> greedy(seed);
                            default -> (gg, t) -> Harness.input = Harness.idle();
                        };
                        int s = Harness.simulate(g, speed, ms, seed * 104729, d);
                        sum += s;
                        min = Math.min(min, s);
                        max = Math.max(max, s);
                        if (seed == 1) extra = String.format(" [orbs%d hit%d %s best%d]", g.orbsTaken(), g.timesHit(), java.util.Arrays.toString(g.hitsByCause()), g.bestChain());
                    }
                    sb.append(String.format("  %s %d (%d-%d)%s", names[b], sum / seeds, min, max, extra));
                }
                System.out.println(sb);
            }
        }
    }
}
