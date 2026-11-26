import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.Random;

/** Preview + balance bots for ElytraGame. */
public class ElytraPreview {

    /** A model-predictive pilot: tries a set of hold patterns on a copy of the flight, picks the best. */
    static final class Bot implements Harness.Driver {
        final int horizon, replan;
        final float noise;
        final boolean greedy;
        final Random rnd;
        boolean[] plan = new boolean[0];
        boolean planFire;
        int step, sinceReplan = 999;
        boolean lastFire;

        Bot(int horizon, int replan, float noise, boolean greedy, long seed) {
            this.horizon = horizon;
            this.replan = replan;
            this.noise = noise;
            this.greedy = greedy;
            this.rnd = new Random(seed);
        }

        int crashes;
        boolean wasCrashed;
        java.util.List<String> crashLog = new java.util.ArrayList<>();

        public void drive(Microgame game, int tick) {
            ElytraGame g = (ElytraGame) game;
            ElytraGame.Pilot pilot = g.pilot();
            if (pilot.crashed() && !wasCrashed) { crashes++; crashLog.add(String.format("t%d x%.0f", tick, pilot.x)); }
            wasCrashed = pilot.crashed();
            if (pilot.crashed()) {
                Harness.input = Harness.idle();
                sinceReplan = 999;
                return;
            }
            if (++sinceReplan >= replan || step >= plan.length) {
                choose(g);
                sinceReplan = 0;
                step = 0;
            }
            boolean hold = plan[Math.min(step, plan.length - 1)];
            if (noise > 0 && rnd.nextFloat() < noise) hold = rnd.nextBoolean();
            boolean fire = planFire && step == 0 && !lastFire;
            lastFire = fire;
            step++;
            Harness.input = Harness.hold(false, fire, hold, false);
        }

        void choose(ElytraGame g) {
            ElytraGame.Course c = g.course();
            ElytraGame.Pilot base = g.pilot();
            double best = -1e18;
            boolean[] bestPlan = null;
            boolean bestFire = false;
            for (int fireOpt = 0; fireOpt < (base.rockets > 0 ? 2 : 1); fireOpt++) {
                for (int pattern = 0; pattern < 40; pattern++) {
                    boolean[] p = pattern(pattern, horizon);
                    if (p == null) continue;
                    ElytraGame.Pilot q = base.copy();
                    double v = 0;
                    int pts0 = q.points;
                    float x0 = q.x;
                    int crashedAt = -1;
                    for (int t = 0; t < horizon; t++) {
                        q.step(c, p[t], fireOpt == 1 && t == 0, null);
                        if (q.crashed()) { crashedAt = t; break; }
                    }
                    if (crashedAt >= 0) {
                        v = -1e6 + crashedAt * 1000;
                    } else {
                        v += (q.points - pts0) * (greedy ? 60 : 25);
                        v += (q.rockets - base.rockets + (fireOpt == 1 ? 1 : 0)) * 120;
                        v += (q.x - x0) * 0.6;
                        // Stay clear of rock at the end of the plan.
                        if (c.hits(q.x, q.y, 9)) v -= 60;
                        if (c.hits(q.x, q.y, 15)) v -= 25;
                        if (q.speed < 4) v -= (4 - q.speed) * 150;
                        // Head for the next ring beyond the horizon.
                        for (int i = 0; i < c.rings.size(); i++) {
                            ElytraGame.Ring r = c.rings.get(i);
                            if (r.x() <= q.x || q.ringState[i] != ElytraGame.Pilot.ARMED) continue;
                            if (r.x() - q.x < 140 && greedy) v -= Math.abs(q.y - r.y()) * 0.8;
                            break;
                        }
                        // Keep some height above the floor for later.
                        v -= Math.abs(q.y - c.centerAt(q.x + 40)) * 0.15;
                    }
                    if (fireOpt == 1) v -= 40; // rockets are precious: only when it clearly helps
                    if (v > best) {
                        best = v;
                        bestPlan = p;
                        bestFire = fireOpt == 1;
                    }
                }
            }
            plan = bestPlan;
            planFire = bestFire;
        }

        static boolean[] pattern(int id, int h) {
            boolean[] p = new boolean[h];
            if (id < 14) {
                int k = new int[]{0, 1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 18, 21, 99}[id];
                for (int t = 0; t < h; t++) p[t] = t < k;
            } else if (id < 22) {
                int k = new int[]{1, 2, 3, 4, 6, 8, 11, 14}[id - 14];
                for (int t = 0; t < h; t++) p[t] = t >= k;
            } else if (id < 28) {
                int on = new int[]{1, 1, 2, 1, 2, 3}[id - 22], off = new int[]{1, 2, 1, 3, 3, 2}[id - 22];
                for (int t = 0; t < h; t++) p[t] = t % (on + off) < on;
            } else if (id < 34) {
                int k = new int[]{2, 4, 6, 8, 10, 12}[id - 28];
                for (int t = 0; t < h; t++) p[t] = t < k ? true : (t - k) % 2 == 0;
            } else if (id < 40) {
                int k = new int[]{2, 4, 6, 8, 10, 12}[id - 34];
                for (int t = 0; t < h; t++) p[t] = t < k ? false : (t - k) % 2 == 0;
            } else return null;
            return p;
        }
    }

    static Harness.Driver idle() {
        return (g, t) -> Harness.input = Harness.idle();
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        boolean pngs = System.getenv("MODE") == null || "png".equals(System.getenv("MODE"));
        if (pngs) {
            Harness.play(new ElytraGame(), 1, 1.33f, 80000, 42L, new Bot(26, 1, 0, true, 1), "elytra",
                    10, 60, 200, 420, 700, 1000, 1300, 1560, 1640);
            Harness.play(new ElytraGame(), 1, 1.33f, 80000, 42L, new Bot(12, 5, 0.12f, false, 2), "elytra_sloppy",
                    120, 300, 600);
            if ("png".equals(System.getenv("MODE"))) return;
        }

        if ("diag".equals(System.getenv("MODE"))) {
            for (long seed = 1; seed <= 4; seed++) {
                ElytraGame gg = new ElytraGame();
                Bot b = new Bot(26, 1, 0, true, seed);
                int dur = Integer.parseInt(System.getenv().getOrDefault("DUR", "80000")); int sc = Harness.simulate(gg, 1.33f, dur, seed * 7919, b);
                ElytraGame.Pilot pl = gg.pilot();
                int taken = 0;
                for (byte st : pl.ringState) if (st == ElytraGame.Pilot.TAKEN) taken++;
                System.out.printf("seed %d score %d crashes %d maxX %.0f (exp %.0f) rings %d/%d points %d rockets %d  %s%n", seed, sc, b.crashes, pl.maxX,
                        gg.course().expected, taken, gg.course().rings.size(), pl.points, pl.rockets, b.crashLog);
            }
            return;
        }
        if ("dump".equals(System.getenv("MODE"))) {
            long seed = Long.parseLong(System.getenv("SEED"));
            float at = Float.parseFloat(System.getenv("AT"));
            ElytraGame.Course c = ElytraGame.generate(seed * 7919, 1.33f, Integer.parseInt(System.getenv().getOrDefault("DUR", "80000")));
            for (int i = c.column(at) - 12; i <= c.column(at) + 3; i++) {
                System.out.printf("col %d x%.0f ceil %.0f floor %.0f%n", i, c.columnX(i), c.ceil[i], c.floor[i]);
            }
            for (ElytraGame.Spike sp : c.spikes) if (Math.abs(sp.x() - at) < 150) System.out.println(sp);
            for (ElytraGame.Island is : c.islands) if (Math.abs(is.x() - at) < 150) System.out.println(is);
            for (float cp : c.checkpoints) if (Math.abs(cp - at) < 600) System.out.println("cp " + cp);
            return;
        }
        if ("trace".equals(System.getenv("MODE"))) {
            ElytraGame gg = new ElytraGame();
            long sd = Long.parseLong(System.getenv().getOrDefault("SEED", "4"));
            int from = Integer.parseInt(System.getenv().getOrDefault("FROM", "0"));
            Bot b = new Bot(26, 1, 0, true, sd);
            Harness.simulate(gg, 1.33f, Integer.parseInt(System.getenv().getOrDefault("DUR", "80000")), sd * 7919, (g, t) -> {
                b.drive(g, t);
                ElytraGame.Pilot pl = gg.pilot();
                if (t >= from && t < from + 120 && t % 2 == 0) {
                    ElytraGame.Course c = gg.course();
                    int col = c.column(pl.x);
                    System.out.printf("t%d x%.0f y%.0f v%.2f p%.2f ceil %.0f floor %.0f hold %b%n", t, pl.x, pl.y, pl.speed, pl.pitch, c.ceil[col], c.floor[col], Harness.input.up());
                }
            });
            return;
        }
        int[] durations = {65000, 80000, 90000};
        float[] speeds = {1.0f, 1.33f, 1.6f};
        for (float speed : speeds) {
            for (int ms : durations) {
                if (speed != 1.33f && ms != 80000) continue;
                StringBuilder sb = new StringBuilder();
                int sg = 0, ss = 0, si = 0, n = 0;
                for (long seed = 1; seed <= 4; seed++) {
                    int good = Harness.simulate(new ElytraGame(), speed, ms, seed * 7919, new Bot(26, 1, 0, true, seed));
                    ElytraGame gg = new ElytraGame();
                    int sloppy = Harness.simulate(gg, speed, ms, seed * 7919, new Bot(12, 5, 0.12f, false, seed));
                    int idle = Harness.simulate(new ElytraGame(), speed, ms, seed * 7919, idle());
                    sb.append(String.format(" [%d/%d/%d]", good, sloppy, idle));
                    sg += good; ss += sloppy; si += idle; n++;
                }
                System.out.printf("speed %.2f %ds  good %d  sloppy %d  idle %d  %s%n", speed, ms / 1000, sg / n, ss / n, si / n, sb);
            }
        }
    }
}
