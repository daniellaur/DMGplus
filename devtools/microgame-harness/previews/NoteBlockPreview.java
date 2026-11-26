import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.*;

/** Preview + balance bots for NoteBlockGame. */
public class NoteBlockPreview {

    /** A bot that plans every press from the chart with a timing error of {@code sigma} ms. */
    static Harness.Driver bot(float sigma, float skip, float randomPress, long botSeed) {
        Map<Integer, List<int[]>> events = new HashMap<>(); // tick -> {lane, press?1:0}
        Random r = new Random(botSeed);
        boolean[] planned = {false};
        return (g, t) -> {
            NoteBlockGame game = (NoteBlockGame) g;
            if (!planned[0]) {
                planned[0] = true;
                for (NoteBlockGame.Note n : game.notes()) {
                    if (r.nextFloat() < skip) continue;
                    int press = Math.round((n.ms + (float) r.nextGaussian() * sigma) / 50f);
                    int release = n.hold() ? Math.round((n.endMs - (r.nextFloat() < skip ? 300 : 0)) / 50f) : press + 1;
                    events.computeIfAbsent(release, k -> new ArrayList<>()).add(new int[]{n.lane, 0});
                    events.computeIfAbsent(press, k -> new ArrayList<>()).add(new int[]{n.lane, 1});
                }
            }
            List<int[]> now = events.getOrDefault(t, List.of());
            for (int[] e : now) if (e[1] == 0) game.keyReleased(NoteBlockGame.KEYS[e[0]]);
            for (int[] e : now) if (e[1] == 1) game.keyPressed(NoteBlockGame.KEYS[e[0]]);
            if (randomPress > 0 && r.nextFloat() < randomPress) {
                int lane = r.nextInt(4);
                game.keyPressed(NoteBlockGame.KEYS[lane]);
                events.computeIfAbsent(t + 1, k -> new ArrayList<>()).add(new int[]{lane, 0});
            }
        };
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int s1 = Harness.play(new NoteBlockGame(), 7, 1.8f, 50000, 42L, bot(15, 0, 0, 1), "noteblock", 10, 120, 400, 700, 950);
        int s2 = Harness.play(new NoteBlockGame(), 9, 2.5f, 40000, 7L, bot(60, 0.12f, 0.01f, 2), "noteblock_fast", 300, 640);
        System.out.println("preview scores: " + s1 + " " + s2);

        float[][] settings = {{1.5f, 38000}, {1.5f, 55000}, {2.5f, 38000}, {2.5f, 55000}};
        for (float[] st : settings) {
            int[] strong = new int[5], decent = new int[5], sloppy = new int[5], idle = new int[5];
            int notes = 0;
            for (int i = 0; i < 5; i++) {
                long seed = 1000 + i * 77;
                NoteBlockGame g = new NoteBlockGame();
                strong[i] = Harness.simulate(g, st[0], (int) st[1], seed, bot(15, 0, 0, i));
                notes = g.notes().size();
                decent[i] = Harness.simulate(new NoteBlockGame(), st[0], (int) st[1], seed, bot(40, 0.05f, 0.003f, i));
                sloppy[i] = Harness.simulate(new NoteBlockGame(), st[0], (int) st[1], seed, bot(75, 0.15f, 0.015f, i));
                idle[i] = Harness.simulate(new NoteBlockGame(), st[0], (int) st[1], seed, (gg, t) -> {});
            }
            System.out.printf("speed %.1f %ds (%d notes): strong %s decent %s sloppy %s idle %s%n", st[0], (int) st[1] / 1000, notes,
                    Arrays.toString(strong), Arrays.toString(decent), Arrays.toString(sloppy), Arrays.toString(idle));
        }
    }
}
