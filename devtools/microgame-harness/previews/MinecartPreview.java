import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.ArrayDeque;
import java.util.Random;

/** Previews and balance bots for MinecartGame. */
public class MinecartPreview {

    static final int[] KEY = {Keys.D, Keys.S, Keys.A, Keys.W};
    static final int[] DX = MinecartGame.DX, DY = MinecartGame.DY;
    static final int C = MinecartGame.COLS, R = MinecartGame.ROWS;

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        Harness.play(new MinecartGame(), 6, 1.5f, 45000, 42L, strong(), "strong", 10, 60, 200, 400, 700, 950);
        Harness.play(new MinecartGame(), 9, 2.5f, 45000, 7L, strong(), "fast", 10, 300, 600, 900);
        Harness.play(new MinecartGame(), 6, 1.8f, 45000, 42L, sloppy(new Random(3)), "sloppy", 120, 240, 400, 600);
        // Straight into the east edge (or the first thing in the way), to see the crash.
        Harness.play(new MinecartGame(), 6, 1.5f, 45000, 42L, (g, t) -> { if (t == 0) g.keyPressed(Keys.D); }, "crash", 100, 108, 116, 124, 132, 140);
        Harness.play(new MinecartGame(), 6, 1.5f, 45000, 42L, (g, t) -> { }, "idle", 40);

        // Real-input check: hold keys like a player (held state + a keyPressed when a key goes down).
        int heldScore = 0;
        for (int i = 0; i < 4; i++) {
            int[] holding = {-1};
            heldScore += Harness.simulate(new MinecartGame(), 1.8f, 45000, 300 + i, (g, t) -> {
                MinecartGame m = (MinecartGame) g;
                int d = greedy(m);
                if (d != holding[0] && d >= 0) g.keyPressed(KEY[d]);
                holding[0] = d;
                Harness.input = Harness.hold(d == 2, d == 0, d == 3, d == 1);
            });
        }
        System.out.println("held-keys greedy bot avg: " + heldScore / 4);

        for (float speed : new float[]{1.5f, 2.5f}) {
            for (int ms : new int[]{38000, 55000}) {
                int[] s = new int[3];
                int n = 8;
                int lo = Integer.MAX_VALUE, hi = 0, slo = Integer.MAX_VALUE, shi = 0, crashes = 0, best = 0;
                for (int i = 0; i < n; i++) {
                    long seed = 1000 + i * 77L;
                    MinecartGame g = new MinecartGame();
                    int a = Harness.simulate(g, speed, ms, seed, strong());
                    crashes += g.crashes();
                    if (args.length > 2) System.out.println("  seed " + seed + ": " + a + " pickups " + g.pickups() + " crashes " + g.crashes() + " best " + g.bestTrain());
                    best = Math.max(best, g.bestTrain());
                    int b = Harness.simulate(new MinecartGame(), speed, ms, seed, sloppy(new Random(seed)));
                    int c = Harness.simulate(new MinecartGame(), speed, ms, seed, (gg, t) -> Harness.input = Harness.idle());
                    s[0] += a; s[1] += b; s[2] += c;
                    lo = Math.min(lo, a); hi = Math.max(hi, a); slo = Math.min(slo, b); shi = Math.max(shi, b);
                }
                System.out.printf("speed %.1f %ds: strong avg %d (%d-%d, %.1f crashes, best train %d) | sloppy avg %d (%d-%d) | idle avg %d%n",
                        speed, ms / 1000, s[0] / n, lo, hi, crashes / (float) n, best, s[1] / n, slo, shi, s[2] / n);
            }
        }
    }

    // ---------------------------------------------------------------- bots

    /** Decides once per cell: BFS to the best value-per-distance loot, keeping enough room to survive. */
    static Harness.Driver strong() {
        int[] last = {-1};
        return (g, t) -> {
            MinecartGame m = (MinecartGame) g;
            Harness.input = Harness.idle();
            if (m.stunned()) return;
            int key = m.headC() * 100 + m.headR();
            if (!m.waiting() && key == last[0]) return;
            last[0] = key;
            int d = chooseStrong(m);
            if (d >= 0 && (m.waiting() || d != m.dir())) m.keyPressed(KEY[d]);
        };
    }

    /** Greedy toward the nearest loot, sometimes forgets to turn or turns at random. */
    static Harness.Driver sloppy(Random rng) {
        int[] last = {-1};
        return (g, t) -> {
            MinecartGame m = (MinecartGame) g;
            Harness.input = Harness.idle();
            if (m.stunned()) return;
            int key = m.headC() * 100 + m.headR();
            if (!m.waiting() && key == last[0]) return;
            last[0] = key;
            if (m.waiting() && rng.nextFloat() < 0.85f) return; // slow to get going again
            float roll = rng.nextFloat();
            if (!m.waiting() && roll < 0.30f) return; // didn't react this cell
            int d;
            if (roll < 0.40f) {
                d = rng.nextInt(4);
            } else {
                d = greedy(m);
            }
            if (d >= 0) m.keyPressed(KEY[d]);
        };
    }

    static int greedy(MinecartGame m) {
        int hc = m.headC(), hr = m.headR();
        MinecartGame.Item best = null;
        int bestD = 999;
        for (MinecartGame.Item it : m.items()) {
            int dist = Math.abs(it.c - hc) + Math.abs(it.r - hr);
            if (dist < bestD) { bestD = dist; best = it; }
        }
        int pick = -1, pickD = 999;
        for (int d = 0; d < 4; d++) {
            int c = hc + DX[d], r = hr + DY[d];
            if (!m.cellFree(c, r)) continue;
            int dist = best == null ? 0 : Math.abs(best.c - c) + Math.abs(best.r - r);
            if (dist < pickD) { pickD = dist; pick = d; }
        }
        return pick;
    }

    static int chooseStrong(MinecartGame m) {
        int hc = m.headC(), hr = m.headR();
        int carts = m.carts();
        // Static blocking: obstacles; train cells by how many steps until they clear.
        int[][] clearAt = new int[R][C];
        for (int i = 0; i < carts && i < m.trailLength(); i++) {
            int c = m.trailC(i), r = m.trailR(i);
            clearAt[r][c] = Math.max(clearAt[r][c], carts - i + 1);
        }
        boolean[][] danger = new boolean[R][C];
        for (int i = 0; i < m.tntCount(); i++) {
            float[] t = m.tnt(i);
            if (t == null) continue;
            for (int k = -3; k <= 3; k++) {
                // Cells near the TNT, weighted toward where it's heading.
                float along = k * Math.signum(t[3]);
                if (along < -1.5f) continue;
                int c = Math.round(t[0] + (t[2] == 0 ? along : 0)), r = Math.round(t[1] + (t[2] == 1 ? along : 0));
                if (c >= 0 && c < C && r >= 0 && r < R) danger[r][c] = true;
            }
        }
        int[][] dist = new int[R][C];
        int[][] first = new int[R][C];
        for (int[] row : dist) java.util.Arrays.fill(row, -1);
        ArrayDeque<int[]> q = new ArrayDeque<>();
        dist[hr][hc] = 0;
        q.add(new int[]{hc, hr});
        while (!q.isEmpty()) {
            int[] at = q.poll();
            int dd = dist[at[1]][at[0]];
            for (int d = 0; d < 4; d++) {
                int c = at[0] + DX[d], r = at[1] + DY[d];
                if (c < 0 || c >= C || r < 0 || r >= R || dist[r][c] >= 0) continue;
                if (m.obstacle(c, r) != MinecartGame.FREE) continue;
                if (clearAt[r][c] > dd + 1) continue;
                if (dd == 0 && (danger[r][c] || (!m.waiting() && carts > 0 && d == (m.dir() + 2) % 4))) continue;
                if (dd <= 2 && danger[r][c]) continue;
                dist[r][c] = dd + 1;
                first[r][c] = dd == 0 ? d : first[at[1]][at[0]];
                q.add(new int[]{c, r});
            }
        }
        int bestMove = -1;
        float bestScore = -1;
        for (MinecartGame.Item it : m.items()) {
            int dd = dist[it.r][it.c];
            if (dd <= 0) continue;
            float s = it.kind.value / (float) (dd + 3);
            if (s > bestScore) { bestScore = s; bestMove = first[it.r][it.c]; }
        }
        // Safety: make sure the chosen move leaves room for the whole train.
        int[] area = new int[4];
        int bestArea = -1, roomiest = -1;
        for (int d = 0; d < 4; d++) {
            int c = hc + DX[d], r = hr + DY[d];
            if (!m.cellFree(c, r) || danger[r][c]) { area[d] = -1; continue; }
            if (!m.waiting() && carts > 0 && d == (m.dir() + 2) % 4) { area[d] = -1; continue; }
            area[d] = flood(m, c, r, clearAt);
            if (area[d] > bestArea) { bestArea = area[d]; roomiest = d; }
        }
        if (bestMove >= 0 && area[bestMove] >= Math.min(bestArea, carts + 8)) return bestMove;
        return roomiest >= 0 ? roomiest : bestMove;
    }

    static int flood(MinecartGame m, int sc, int sr, int[][] clearAt) {
        boolean[][] seen = new boolean[R][C];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{sc, sr});
        seen[sr][sc] = true;
        int n = 0;
        while (!q.isEmpty() && n < 400) {
            int[] at = q.poll();
            n++;
            for (int d = 0; d < 4; d++) {
                int c = at[0] + DX[d], r = at[1] + DY[d];
                if (c < 0 || c >= C || r < 0 || r >= R || seen[r][c]) continue;
                if (m.obstacle(c, r) != MinecartGame.FREE || clearAt[r][c] > 2) continue;
                seen[r][c] = true;
                q.add(new int[]{c, r});
            }
        }
        return n;
    }
}
