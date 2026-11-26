import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.*;

/** Preview + balance bots for SweeperGame (bots click through the real mouse handler). */
public class SweeperPreview {

    /**
     * @param interval   ticks between clicks
     * @param advanced   subset deductions and chord clicks
     * @param guessRate  chance an action is a blind guess instead of a deduction
     */
    static Harness.Driver bot(int interval, boolean advanced, float guessRate, long botSeed) {
        Random rnd = new Random(botSeed);
        return (g, t) -> {
            SweeperGame game = (SweeperGame) g;
            if (game.phase() != SweeperGame.Phase.PLAY || t % interval != 0) return;
            int[] a = decide(game, advanced, guessRate, rnd);
            if (a != null) game.mousePressed(game.tileCenterX(a[0]), game.tileCenterY(a[1]), a[2] == 1);
        };
    }

    /** Returns {col, row, right?1:0}. */
    static int[] decide(SweeperGame g, boolean advanced, float guessRate, Random rnd) {
        int C = g.cols(), R = g.rows();
        if (g.firstDig()) return new int[]{g.startCol(), g.startRow(), 0};
        if (rnd.nextFloat() >= guessRate) {
            // Basic rules.
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int n = g.view(c, r);
                    if (n <= 0) continue;
                    List<int[]> hidden = new ArrayList<>();
                    int flags = 0;
                    for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                        int nc = c + dc, nr = r + dr;
                        if ((dr == 0 && dc == 0) || nc < 0 || nr < 0 || nc >= C || nr >= R) continue;
                        if (g.view(nc, nr) == -1) hidden.add(new int[]{nc, nr});
                        if (g.view(nc, nr) == -2) flags++;
                    }
                    if (hidden.isEmpty()) continue;
                    if (n == flags) {
                        if (advanced && hidden.size() >= 2) return new int[]{c, r, 0}; // chord
                        return new int[]{hidden.get(0)[0], hidden.get(0)[1], 0};
                    }
                    if (n - flags == hidden.size()) return new int[]{hidden.get(0)[0], hidden.get(0)[1], 1};
                }
            }
            if (advanced) {
                int[] s = subsets(g);
                if (s != null) return s;
            }
        }
        // Guess: the hidden tile with the lowest local creeper estimate.
        double best = 9;
        int[] pick = null;
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                if (g.view(c, r) != -1) continue;
                double prob = 0.16, maxP = -1;
                for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                    int nc = c + dc, nr = r + dr;
                    if (nc < 0 || nr < 0 || nc >= C || nr >= R) continue;
                    int n = g.view(nc, nr);
                    if (n <= 0) continue;
                    int[] hf = hiddenFlags(g, nc, nr);
                    maxP = Math.max(maxP, (n - hf[1]) / (double) hf[0]);
                }
                if (maxP >= 0) prob = maxP;
                prob += rnd.nextDouble() * 0.02;
                if (prob < best) { best = prob; pick = new int[]{c, r, 0}; }
            }
        }
        return pick;
    }

    static int[] hiddenFlags(SweeperGame g, int c, int r) {
        int h = 0, f = 0;
        for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
            int nc = c + dc, nr = r + dr;
            if ((dr == 0 && dc == 0) || nc < 0 || nr < 0 || nc >= g.cols() || nr >= g.rows()) continue;
            if (g.view(nc, nr) == -1) h++;
            if (g.view(nc, nr) == -2) f++;
        }
        return new int[]{h, f};
    }

    static Set<Integer> hiddenSet(SweeperGame g, int c, int r) {
        Set<Integer> s = new HashSet<>();
        for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
            int nc = c + dc, nr = r + dr;
            if ((dr == 0 && dc == 0) || nc < 0 || nr < 0 || nc >= g.cols() || nr >= g.rows()) continue;
            if (g.view(nc, nr) == -1) s.add(nr * 100 + nc);
        }
        return s;
    }

    /** If A's hidden set is inside B's: the difference is all safe or all creepers when the counts say so. */
    static int[] subsets(SweeperGame g) {
        List<int[]> nums = new ArrayList<>();
        for (int r = 0; r < g.rows(); r++) for (int c = 0; c < g.cols(); c++) if (g.view(c, r) > 0 && !hiddenSet(g, c, r).isEmpty()) nums.add(new int[]{c, r});
        for (int[] a : nums) {
            Set<Integer> ha = hiddenSet(g, a[0], a[1]);
            int ma = g.view(a[0], a[1]) - hiddenFlags(g, a[0], a[1])[1];
            for (int[] b : nums) {
                if (a == b || Math.abs(a[0] - b[0]) > 2 || Math.abs(a[1] - b[1]) > 2) continue;
                Set<Integer> hb = hiddenSet(g, b[0], b[1]);
                if (!hb.containsAll(ha) || hb.size() == ha.size()) continue;
                int mb = g.view(b[0], b[1]) - hiddenFlags(g, b[0], b[1])[1];
                Set<Integer> diff = new HashSet<>(hb);
                diff.removeAll(ha);
                int k = diff.iterator().next();
                if (mb == ma) return new int[]{k % 100, k / 100, 0};
                if (mb - ma == diff.size()) return new int[]{k % 100, k / 100, 1};
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int s1 = Harness.play(new SweeperGame(), 6, 1.8f, 50000, 42L, bot(6, true, 0, 1), "sweeper", 10, 60, 160, 300, 500, 700, 1000);
        int s2 = Harness.play(new SweeperGame(), 8, 2.2f, 45000, 9L, bot(10, false, 0.25f, 3), "sweeper_sloppy", 120, 200, 260, 400);
        // Find the first explosion and clear of the sloppy run and snapshot around them.
        int[] boomAt = {-1}, clearAt = {-1};
        Harness.simulate(new SweeperGame(), 2.2f, 45000, 9L, (g, t) -> {
            bot(10, false, 0.25f, 3).drive(g, t);
        });
        Harness.Driver probe = bot(10, false, 0.25f, 3);
        SweeperGame pg = new SweeperGame();
        pg.start(9L, 2.2f, 45000, x -> {});
        for (int t = 0; t < 900 && (boomAt[0] < 0 || clearAt[0] < 0); t++) {
            probe.drive(pg, t);
            pg.tick(Harness.idle(), true);
            if (boomAt[0] < 0 && pg.phase() == SweeperGame.Phase.FUSE) boomAt[0] = t;
            if (clearAt[0] < 0 && pg.phase() == SweeperGame.Phase.CLEARED) clearAt[0] = t;
        }
        System.out.println("boom at " + boomAt[0] + " clear at " + clearAt[0]);
        if (boomAt[0] > 0) Harness.play(new SweeperGame(), 8, 2.2f, 45000, 9L, bot(10, false, 0.25f, 3), "sweeper_boom",
                30 + boomAt[0] + 6, 30 + boomAt[0] + 14, 30 + boomAt[0] + 20, 30 + boomAt[0] + 34);
        if (clearAt[0] > 0) Harness.play(new SweeperGame(), 8, 2.2f, 45000, 9L, bot(10, false, 0.25f, 3), "sweeper_clear",
                30 + clearAt[0] + 2, 30 + clearAt[0] + 8, 30 + clearAt[0] + 30);
        System.out.println("preview scores: " + s1 + " " + s2);

        float[][] settings = {{1.5f, 38000}, {1.5f, 55000}, {2.5f, 38000}, {2.5f, 55000}};
        for (float[] st : settings) {
            int n = 8;
            int[] strong = new int[n], avg = new int[n], sloppy = new int[n], idle = new int[n];
            int cleared = 0, boards = 0;
            for (int i = 0; i < n; i++) {
                long seed = 500 + i * 31;
                SweeperGame g = new SweeperGame();
                strong[i] = Harness.simulate(g, st[0], (int) st[1], seed, bot(5, true, 0, i));
                cleared += g.boardsCleared();
                boards += g.boardsPlayed();
                avg[i] = Harness.simulate(new SweeperGame(), st[0], (int) st[1], seed, bot(9, false, 0.05f, i));
                sloppy[i] = Harness.simulate(new SweeperGame(), st[0], (int) st[1], seed, bot(13, false, 0.2f, i));
                idle[i] = Harness.simulate(new SweeperGame(), st[0], (int) st[1], seed, (gg, t) -> {});
            }
            System.out.printf("speed %.1f %ds: strong %s (cleared %d/%d boards) avg %s sloppy %s idle %s%n", st[0], (int) st[1] / 1000,
                    Arrays.toString(strong), cleared, boards, Arrays.toString(avg), Arrays.toString(sloppy), Arrays.toString(idle));
        }
    }
}
