import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.Random;

/** Previews and balance bots for FishingGame. */
public class FishingPreview {

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        Harness.play(new FishingGame(), 7, 1.5f, 45000, 42L, strong(new Random(1)), "strong",
                10, 36, 42, 50, 60, 75, 90, 100, 110, 120, 140, 160, 300, 600, 900);
        Harness.play(new FishingGame(), 9, 2.5f, 45000, 9L, strong(new Random(2)), "fast", 10, 200, 400, 700);
        Harness.play(new FishingGame(), 7, 1.8f, 45000, 42L, sloppy(new Random(3)), "sloppy", 60, 120, 200, 300, 500);

        // Snapshot the interesting moments: find them in a headless run first (same bot, same seed).
        java.util.List<Integer> moments = new java.util.ArrayList<>();
        FishingGame.Phase[] seen = {FishingGame.Phase.READY};
        Harness.Driver probe = strong(new Random(5));
        Harness.simulate(new FishingGame(), 2.0f, 45000, 77L, (g, t) -> {
            probe.drive(g, t);
            FishingGame f = (FishingGame) g;
            if (f.phase() != seen[0]) {
                // Snap a couple of ticks into BITE, CATCH and FAIL, and mid-CHARGE.
                if (f.phase() == FishingGame.Phase.BITE || f.phase() == FishingGame.Phase.CATCH || f.phase() == FishingGame.Phase.FAIL
                        || f.phase() == FishingGame.Phase.CHARGE) {
                    if (moments.size() < 14) moments.add(t + 30 + 4);
                }
                seen[0] = f.phase();
            }
        });
        int[] snaps = moments.stream().mapToInt(Integer::intValue).toArray();
        Harness.play(new FishingGame(), 8, 2.0f, 45000, 77L, strong(new Random(5)), "moments", snaps);

        // Reel stats per fish: success rate and average reel time, for each bot.
        for (float speed : new float[]{1.5f, 2.5f}) {
            for (int b = 0; b < 3; b++) {
                int[] tries = new int[FishingGame.Fish.values().length], wins = new int[tries.length], time = new int[tries.length];
                for (int i = 0; i < 30; i++) {
                    long seed = 900 + i;
                    Random rng = new Random(seed);
                    Harness.Driver d = b == 0 ? strong(rng) : (b == 1 ? medium(rng) : sloppy(rng));
                    FishingGame.Phase[] last = {FishingGame.Phase.READY};
                    int[] start = {0};
                    Harness.simulate(new FishingGame(), speed, 55000, seed, (g, t) -> {
                        FishingGame f = (FishingGame) g;
                        if (f.phase() != last[0]) {
                            if (f.phase() == FishingGame.Phase.REEL) start[0] = t;
                            if (last[0] == FishingGame.Phase.REEL) {
                                int k = f.hooked().ordinal();
                                tries[k]++;
                                time[k] += t - start[0];
                                if (f.phase() == FishingGame.Phase.CATCH) wins[k]++;
                            }
                            last[0] = f.phase();
                        }
                        d.drive(g, t);
                    });
                }
                StringBuilder sb = new StringBuilder(String.format("speed %.1f %s reels:", speed, b == 0 ? "strong" : (b == 1 ? "medium" : "sloppy")));
                for (FishingGame.Fish f : FishingGame.Fish.values()) {
                    int k = f.ordinal();
                    if (tries[k] > 0) sb.append(String.format(" %s %d/%d %.1fs", f.name().substring(0, Math.min(4, f.name().length())), wins[k], tries[k], time[k] / 20f / tries[k]));
                }
                System.out.println(sb);
            }
        }

        for (float speed : new float[]{1.5f, 2.5f}) {
            for (int ms : new int[]{38000, 55000}) {
                int n = 10;
                int[] sum = new int[4];
                int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = new int[4];
                int catches = 0, fails = 0;
                for (int i = 0; i < n; i++) {
                    long seed = 500 + i * 31L;
                    FishingGame g = new FishingGame();
                    int[] s = {
                            Harness.simulate(g, speed, ms, seed, strong(new Random(seed))),
                            Harness.simulate(new FishingGame(), speed, ms, seed, medium(new Random(seed))),
                            Harness.simulate(new FishingGame(), speed, ms, seed, sloppy(new Random(seed))),
                            Harness.simulate(new FishingGame(), speed, ms, seed, (gg, t) -> Harness.input = Harness.idle())};
                    catches += g.catches().size();
                    fails += g.fails();
                    for (int k = 0; k < 4; k++) {
                        sum[k] += s[k];
                        lo[k] = Math.min(lo[k], s[k]);
                        hi[k] = Math.max(hi[k], s[k]);
                    }
                }
                System.out.printf("speed %.1f %ds: strong %d (%d-%d, %.1f catches, %.1f fails) | medium %d (%d-%d) | sloppy %d (%d-%d) | idle %d%n",
                        speed, ms / 1000, sum[0] / n, lo[0], hi[0], catches / (float) n, fails / (float) n,
                        sum[1] / n, lo[1], hi[1], sum[2] / n, lo[2], hi[2], sum[3] / n);
            }
        }
    }

    // ---------------------------------------------------------------- bots

    /** Shared bot body: skill knobs decide timing accuracy, reaction and reel control. */
    static Harness.Driver bot(Random rng, float aimError, boolean aimHot, int reactMin, int reactMax,
                              float earlyChance, int reelLag, float reelNoise, float lookahead) {
        boolean[] held = {false};
        float[] aim = {-1};
        int[] react = {0};
        float[][] history = new float[16][];
        int[] tick = {0};
        return (g, t) -> {
            FishingGame f = (FishingGame) g;
            Harness.input = Harness.idle();
            tick[0]++;
            history[tick[0] % 16] = new float[]{f.fishPos(), f.fishVelocity()};
            Runnable press = () -> { if (!held[0]) { held[0] = true; g.keyPressed(Keys.SPACE); } };
            Runnable release = () -> { if (held[0]) { held[0] = false; g.keyReleased(Keys.SPACE); } };
            switch (f.phase()) {
                case READY -> {
                    if (held[0]) release.run();
                    else if (f.phaseTick() >= 2 + rng.nextInt(3)) {
                        press.run();
                        float target = aimHot ? f.hotSpot() : 0.4f + rng.nextFloat() * 0.6f;
                        aim[0] = Math.max(0, Math.min(1, target + (rng.nextFloat() * 2 - 1) * aimError));
                    }
                }
                case CHARGE -> {
                    float step = 1f / f.sweep();
                    if (Math.abs(f.power() - aim[0]) <= step * 0.55f) release.run();
                }
                case WAIT -> {
                    if (held[0]) release.run();
                    else if (rng.nextFloat() < earlyChance) press.run();
                    react[0] = reactMin + rng.nextInt(reactMax - reactMin + 1);
                }
                case BITE -> {
                    if (held[0]) release.run();
                    else if (f.phaseTick() >= react[0]) press.run();
                }
                case REEL -> {
                    float[] seen = history[Math.floorMod(tick[0] - reelLag, 16)];
                    if (seen == null) seen = new float[]{f.fishPos(), 0};
                    float fish = seen[0] + seen[1] * lookahead + (rng.nextFloat() * 2 - 1) * reelNoise;
                    float center = f.zoneBottom() + f.zoneHeight() / 2 + f.zoneVelocity() * lookahead;
                    if (fish > center) press.run();
                    else release.run();
                }
                default -> release.run();
            }
        };
    }

    static Harness.Driver strong(Random rng) {
        return bot(rng, 0.02f, true, 3, 4, 0f, 1, 1f, 5f);
    }

    static Harness.Driver medium(Random rng) {
        return bot(rng, 0.08f, true, 4, 7, 0.003f, 3, 4f, 3f);
    }

    static Harness.Driver sloppy(Random rng) {
        return bot(rng, 0.25f, false, 5, 11, 0.008f, 5, 9f, 0f);
    }
}
