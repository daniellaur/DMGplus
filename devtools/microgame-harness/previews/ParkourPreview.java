import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Preview + balance bots for ParkourGame. */
public class ParkourPreview {

    /** One tick of input. */
    record In(boolean left, boolean right, boolean jump, boolean down) {
    }

    /** A look-ahead bot: tries a few dozen input plans on copies of the runner and picks the best. */
    static final class Bot implements Harness.Driver {
        final int horizon, replan;
        final float emeraldValue, noise;
        final Random rnd;
        In[] plan = new In[0];
        int step, since = 999, commit;
        boolean prevJump;
        int deaths;
        boolean wasDead;
        List<String> log = new ArrayList<>();

        Bot(int horizon, int replan, float emeraldValue, float noise, long seed) {
            this.horizon = horizon;
            this.replan = replan;
            this.emeraldValue = emeraldValue;
            this.noise = noise;
            this.rnd = new Random(seed);
        }

        public void drive(Microgame game, int tick) {
            ParkourGame g = (ParkourGame) game;
            ParkourGame.Runner rn = g.runner();
            if (rn.dead > 0 && !wasDead) { deaths++; log.add(String.format("t%d x%.0f %s", tick, rn.x, g.level().sections.get(rn.section).kind())); }
            wasDead = rn.dead > 0;
            if (rn.dead > 0) {
                Harness.input = Harness.idle();
                prevJump = false;
                since = 999;
                return;
            }
            if ((++since >= replan && step >= commit) || step >= plan.length) {
                plan = choose(g);
                since = 0;
                step = 0;
                // A plan that starts by waiting is followed through, or the bot waits forever.
                commit = 0;
                if (!plan[0].right() && !plan[0].left()) {
                    while (commit < plan.length && !plan[commit].right()) commit++;
                }
            }
            In in = plan[Math.min(step++, plan.length - 1)];
            boolean jump = in.jump();
            if (noise > 0 && rnd.nextFloat() < noise) jump = !jump;
            Harness.input = Harness.hold(in.left(), in.right(), jump, in.down());
            prevJump = jump;
        }

        List<In[]> plans() {
            List<In[]> out = new ArrayList<>();
            int[] holds1 = {0, 1, 3, 5, 8, 12, 18};
            List<int[]> sl = new ArrayList<>();
            sl.add(new int[]{-1, 0});
            for (int t2 = 5; t2 <= 27; t2 += 2) { sl.add(new int[]{t2, 5}); sl.add(new int[]{t2, 15}); }
            int[][] second = sl.toArray(new int[0][]);
            for (int h1 : holds1) {
                for (int[] s2 : second) {
                    In[] p = new In[horizon];
                    for (int t = 0; t < horizon; t++) {
                        boolean j = (h1 > 0 && t < h1) || (s2[0] >= 0 && t >= s2[0] && t < s2[0] + s2[1]);
                        p[t] = new In(false, true, j, false);
                    }
                    out.add(p);
                }
            }
            for (int[] s2 : second) {
                In[] p = new In[horizon];
                for (int t = 0; t < horizon; t++) {
                    boolean j = s2[0] >= 0 && t >= s2[0] && t < s2[0] + s2[1];
                    p[t] = new In(false, true, j, t < 12 && !j);
                }
                out.add(p);
            }
            for (int wait : new int[]{3, 6, 10, 15}) {
                for (int h : new int[]{0, 6, 14}) {
                    In[] p = new In[horizon];
                    for (int t = 0; t < horizon; t++) {
                        boolean j = h > 0 && t >= wait && t < wait + h;
                        p[t] = new In(false, t >= wait, j, false);
                    }
                    out.add(p);
                }
            }
            for (int h : new int[]{0, 12}) {
                In[] p = new In[horizon];
                for (int t = 0; t < horizon; t++) p[t] = new In(t < 4, t >= 4, h > 0 && t >= 4 && t < 4 + h, false);
                out.add(p);
            }
            return out;
        }

        boolean debug;

        In[] choose(ParkourGame g) {
            ParkourGame.Level L = g.level();
            ParkourGame.Runner base = g.runner();
            double best = -1e18;
            In[] bestPlan = null;
            for (In[] p : plans()) {
                ParkourGame.Runner q = base.copy();
                boolean prev = prevJump;
                int diedAt = -1;
                for (int t = 0; t < p.length; t++) {
                    In in = p[t];
                    q.step(L, in.left(), in.right(), in.jump(), in.jump() && !prev, in.down(), null);
                    prev = in.jump();
                    if (q.dead > 0) { diedAt = t; break; }
                }
                double v;
                if (diedAt >= 0) {
                    v = -1e6 + diedAt * 1000;
                } else {
                    v = (q.x - base.x) + (q.points - base.points) * emeraldValue;
                    if (!safe(L, q)) v -= 3000;
                    if (q.grounded) v += 4;
                }
                if (debug) System.out.printf("  plan %s%s%s v=%.1f died=%d x=%.1f sl=%b%n", p[0], p[12], p[31], v, diedAt, q.x, q.sliding);
                if (v > best) {
                    best = v;
                    bestPlan = p;
                }
            }
            return bestPlan;
        }

        /** Can the runner survive a little longer from here with a simple continuation? */
        static boolean safe(ParkourGame.Level L, ParkourGame.Runner from) {
            for (int policy = 0; policy < 3; policy++) {
                ParkourGame.Runner q = from.copy();
                boolean ok = true;
                for (int t = 0; t < 12; t++) {
                    boolean right = policy == 0 || policy == 2;
                    boolean jump = policy == 2 && t < 10;
                    q.step(L, false, right, jump, jump && t == 0, false, null);
                    if (q.dead > 0) { ok = false; break; }
                }
                if (ok) return true;
            }
            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        String mode = System.getenv("MODE");
        if (mode == null || "png".equals(mode)) {
            Harness.play(new ParkourGame(), 6, 1.5f, 45000, 42L, new Bot(32, 1, 8, 0, 1), "parkour",
                    10, 60, 140, 220, 300, 380, 460, 540, 620, 700, 780, 860, 940);
            Harness.play(new ParkourGame(), 10, 2.5f, 38000, 42L, new Bot(20, 5, 0, 0.06f, 2), "parkour_sloppy",
                    120, 300, 500);
            if ("png".equals(mode)) return;
        }
        if ("dump".equals(mode)) {
            float speed = Float.parseFloat(System.getenv().getOrDefault("SPEED", "1.5"));
            int dur = Integer.parseInt(System.getenv().getOrDefault("DUR", "45000"));
            long seed = Long.parseLong(System.getenv("SEED"));
            int at = Integer.parseInt(System.getenv("AT")) / 16;
            ParkourGame.Level L = ParkourGame.generate(seed * 7919, speed, dur);
            String chars = ".#BcL~|IsHTvP";
            for (int r = 4; r < ParkourGame.ROWS; r++) {
                StringBuilder sb = new StringBuilder(String.format("%2d ", r));
                for (int c = at - 20; c < at + 20; c++) sb.append(c == at ? '@' == ' ' ? ' ' : chars.charAt(L.tile(c, r)) : chars.charAt(L.tile(c, r)));
                System.out.println(sb);
            }
            StringBuilder cols = new StringBuilder("   ");
            for (int c = at - 20; c < at + 20; c++) cols.append(c == at ? '^' : ' ');
            System.out.println(cols);
            for (ParkourGame.Section sec : L.sections) if (Math.abs(sec.startX() / 16 - at) < 30) System.out.println(sec);
            return;
        }
        if ("trace".equals(mode)) {
            long seed = Long.parseLong(System.getenv("SEED"));
            int from = Integer.parseInt(System.getenv("FROM"));
            ParkourGame g = new ParkourGame();
            Bot b = new Bot(32, 1, 8, 0, seed);
            float spd = Float.parseFloat(System.getenv().getOrDefault("SPEED", "1.5"));
            int dur = Integer.parseInt(System.getenv().getOrDefault("DUR", "45000"));
            Harness.simulate(g, spd, dur, seed * 7919, (gg, t) -> {
                b.debug = t == from;
                b.drive(gg, t);
                ParkourGame.Runner rn = g.runner();
                if (t >= from && t < from + 40) System.out.printf("t%d x%.1f y%.1f vx%.2f vy%.2f gr%b sl%b in[%b %b %b %b]%n", t, rn.x, rn.y, rn.vx, rn.vy, rn.grounded, rn.sliding,
                        Harness.input.left(), Harness.input.right(), Harness.input.up(), Harness.input.down());
            });
            return;
        }
        if ("diag".equals(mode)) {
            float speed = Float.parseFloat(System.getenv().getOrDefault("SPEED", "1.5"));
            int dur = Integer.parseInt(System.getenv().getOrDefault("DUR", "45000"));
            for (long seed = 1; seed <= 4; seed++) {
                ParkourGame g = new ParkourGame();
                Bot b = "sloppy".equals(System.getenv("BOT")) ? new Bot(20, 5, 0, 0.06f, seed) : new Bot(32, 1, 8, 0, seed);
                int sc = Harness.simulate(g, speed, dur, seed * 7919, b);
                ParkourGame.Runner rn = g.runner();
                int em = 0;
                for (boolean e : rn.emeraldTaken) if (e) em++;
                System.out.printf("seed %d score %d deaths %d dist %.0f emeralds %d/%d section %d/%d (%s) x%.0f y%.0f %s%n", seed, sc, b.deaths,
                        rn.maxX / 16, em, rn.emeraldTaken.length, rn.section, g.level().sections.size(), g.level().sections.get(rn.section).kind(), rn.x, rn.y, b.log);
            }
            return;
        }
        float[] speeds = {1.5f, 2.0f, 2.5f};
        int[] durations = {38000, 55000};
        for (float speed : speeds) {
            for (int ms : durations) {
                StringBuilder sb = new StringBuilder();
                int sg = 0, ss = 0, si = 0, n = 0;
                for (long seed = 1; seed <= 4; seed++) {
                    int good = Harness.simulate(new ParkourGame(), speed, ms, seed * 7919, new Bot(32, 1, 8, 0, seed));
                    int sloppy = Harness.simulate(new ParkourGame(), speed, ms, seed * 7919, new Bot(20, 5, 0, 0.06f, seed));
                    int idle = Harness.simulate(new ParkourGame(), speed, ms, seed * 7919, (g, t) -> Harness.input = Harness.idle());
                    sb.append(String.format(" [%d/%d/%d]", good, sloppy, idle));
                    sg += good; ss += sloppy; si += idle; n++;
                }
                System.out.printf("speed %.1f %ds  good %d  sloppy %d  idle %d %s%n", speed, ms / 1000, sg / n, ss / n, si / n, sb);
            }
        }
    }
}
