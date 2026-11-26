import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;

/** Strip Mine: previews plus a route-planning bot for balance. */
public class StripMinePreview {

    /**
     * Plans the cheapest route (steps + pickaxe hits, away from lava) to the ore with the best
     * value per action within reach, then holds the direction of the next step. {@code greed}
     * scales how much depth/value matters vs. distance (a sloppy player is short-sighted).
     */
    static MicrogameInput bot(BigDigGame g, int lookRows) {
        int cols = BigDigGame.COLS, rows = BigDigGame.ROWS;
        int[][] dist = new int[rows][cols];
        int[][] prev = new int[rows][cols];
        for (int[] d : dist) Arrays.fill(d, Integer.MAX_VALUE);
        PriorityQueue<int[]> queue = new PriorityQueue<>(Comparator.comparingInt(a -> a[0]));
        dist[g.row()][g.col()] = 0;
        queue.add(new int[]{0, g.col(), g.row()});
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int c = cur[1], r = cur[2];
            if (cur[0] > dist[r][c]) continue;
            for (int k = 0; k < 4; k++) {
                int nc = c + dirs[k][0], nr = r + dirs[k][1];
                if (nc < 0 || nc >= cols || nr < 0 || nr >= rows || Math.abs(nr - g.row()) > lookRows) continue;
                BigDigGame.Tile t = g.tile(nc, nr);
                if (t == BigDigGame.Tile.LAVA || t == BigDigGame.Tile.BEDROCK || t == BigDigGame.Tile.TNT || t == BigDigGame.Tile.GRAVEL) continue;
                int cost = 1 + t.hardness + (nearLava(g, nc, nr) ? 10 : 0) + (k == 3 ? 1 : 0);
                if (dist[r][c] + cost < dist[nr][nc]) {
                    dist[nr][nc] = dist[r][c] + cost;
                    prev[nr][nc] = k;
                    queue.add(new int[]{dist[nr][nc], nc, nr});
                }
            }
        }
        int bestC = -1, bestR = -1;
        double best = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                BigDigGame.Tile t = g.tile(c, r);
                if (t.value == 0 || dist[r][c] == Integer.MAX_VALUE) continue;
                double score = t.value / (double) dist[r][c];
                if (score > best) { best = score; bestC = c; bestR = r; }
            }
        }
        if (bestC < 0) return Harness.hold(false, false, false, true); // just dig down
        int c = bestC, r = bestR, k = -1;
        while (!(c == g.col() && r == g.row())) {
            k = prev[r][c];
            int pc = c - dirs[k][0], pr = r - dirs[k][1];
            if (pc == g.col() && pr == g.row()) break;
            c = pc;
            r = pr;
        }
        if (k < 0) return Harness.idle();
        return Harness.hold(dirs[k][0] < 0, dirs[k][0] > 0, dirs[k][1] < 0, dirs[k][1] > 0);
    }

    static boolean nearLava(BigDigGame g, int c, int r) {
        for (int dc = -1; dc <= 1; dc++) {
            for (int dr = -1; dr <= 1; dr++) {
                int nc = c + dc, nr = r + dr;
                if (nc >= 0 && nc < BigDigGame.COLS && nr >= 0 && nr < BigDigGame.ROWS && g.tile(nc, nr) == BigDigGame.Tile.LAVA) return true;
            }
        }
        return false;
    }

    static double average(float speed, int ms, int lookRows, int reactEvery) {
        double total = 0;
        int runs = 12;
        for (int s = 0; s < runs; s++) {
            MicrogameInput[] held = {Harness.idle()};
            total += Harness.simulate(new BigDigGame(), speed, ms, 500 + s, (g, t) -> {
                if (t % reactEvery == 0) held[0] = bot((BigDigGame) g, lookRows);
                Harness.input = held[0];
            });
        }
        return total / runs;
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        if (args.length > 2 && args[2].equals("trace")) {
            BigDigGame g = new BigDigGame();
            g.attachTeam(() -> TeamBoard.EMPTY);
            g.start(500, 1f, 100_000, s -> {});
            for (int t = 0; t < 2000; t++) {
                Harness.input = bot(g, 30);
                g.tick(Harness.input, true);
                if (t % 100 == 0) {
                    MicrogameInput in = Harness.input;
                    System.out.printf("t=%d row=%d col=%d score=%d busy=%b input=%s%s%s%s%n", t, g.row(), g.col(), g.score(), g.busy(),
                            in.left() ? "L" : "", in.right() ? "R" : "", in.up() ? "U" : "", in.down() ? "D" : "");
                }
            }
            return;
        }
        for (int ms : new int[]{100_000, 80_000}) {
            System.out.printf("Strip Mine %ds: planner %.0f | short-sighted %.0f | slow (300ms decisions) %.0f | idle %d%n",
                    ms / 1000, average(1f, ms, 30, 1), average(1f, ms, 3, 1), average(1f, ms, 30, 6),
                    Harness.simulate(new BigDigGame(), 1f, ms, 7, (g, t) -> Harness.input = Harness.idle()));
        }
        MicrogameInput[] held = {Harness.idle()};
        Harness.play(new BigDigGame(), 1, 1f, 100_000, 501L, (g, t) -> {
            if (t % 2 == 0) held[0] = bot((BigDigGame) g, 30);
            Harness.input = held[0];
        }, "stripmine", 10, 300, 900, 1500, 2030);
    }
}
