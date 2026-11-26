import github.daniellaur.dmgplus.client.microgame.*;

/**
 * Smoke test of the whole lineup: every game from the registry played through the real
 * controller in its match slot (speed and duration as the plugin schedules them), with a
 * snapshot of the intro, mid-game and the results screen. Random button mashing as input.
 */
public class AllGamesPreview {

    static final String[] ORDER = {"bigdig", "defense", "elytra", "survive", "parkour", "noteblock", "sweeper", "craft", "minecart", "fishing"};
    static final int[] DURATION = {100_000, 90_000, 80_000, 55_000, 52_000, 49_000, 46_000, 43_000, 40_000, 38_000};

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        java.util.Random rnd = new java.util.Random(3);
        int[] keys = {Keys.SPACE, Keys.W, Keys.A, Keys.S, Keys.D, Keys.F, Keys.J, Keys.K, Keys.NUM_1, Keys.E};
        for (int i = 0; i < ORDER.length; i++) {
            int round = i + 1;
            Microgame game = MicrogameRegistry.create(ORDER[i]);
            if (game == null) throw new IllegalStateException("not registered: " + ORDER[i]);
            int ms = DURATION[i];
            int endTick = 30 + ms / 50;
            int score = Harness.play(game, round, Harness.speedFor(round), ms, 1000L + i, (g, t) -> {
                Harness.input = Harness.hold(rnd.nextInt(4) == 0, rnd.nextInt(3) == 0, rnd.nextInt(5) == 0, rnd.nextInt(6) == 0);
                if (rnd.nextInt(4) == 0) g.keyPressed(keys[rnd.nextInt(keys.length)]);
                if (rnd.nextInt(4) == 0) g.keyReleased(keys[rnd.nextInt(keys.length)]);
                float mx = rnd.nextFloat() * 320, my = rnd.nextFloat() * 180;
                g.mouseMoved(mx, my);
                if (rnd.nextInt(6) == 0) g.mousePressed(mx, my, rnd.nextInt(4) == 0);
                if (rnd.nextInt(6) == 0) g.mouseReleased(mx, my, false);
            }, String.format("%02d_%s", round, ORDER[i]), 40, 30 + ms / 100, endTick + 30);
            System.out.printf("game %2d %-10s speed %.2f %3ds  random-input score %d  (%s)%n",
                    round, ORDER[i], Harness.speedFor(round), ms / 1000, score, game.instruction());
        }
    }
}
