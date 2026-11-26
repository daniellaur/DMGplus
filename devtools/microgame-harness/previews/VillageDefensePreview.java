import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;
import github.daniellaur.dmgplus.client.microgame.games.VillageDefenseGame.Kind;
import github.daniellaur.dmgplus.client.microgame.games.VillageDefenseGame.Mob;

import java.util.Random;

/** Previews and balance bots for VillageDefenseGame. */
public class VillageDefensePreview {

    /** Where a mob's point (dx, dy from its feet position) will be after {@code steps} ticks. */
    static float predictX(Mob m, int steps) {
        if (!m.alive()) return m.x();
        float spd = m.walkSpeed();
        float x = m.x();
        for (int k = 1; k <= steps; k++) {
            switch (m.kind()) {
                case SPIDER -> { if (((m.age() + k + m.phase()) % 28) < 17) x -= spd; }
                case SKELETON -> { if (x > m.stopX()) x -= spd; }
                default -> x -= spd;
            }
        }
        return x;
    }

    /**
     * A bot. {@code lead}: predicts movement; {@code heads}: aims at heads; {@code noise}: aim
     * error (canvas units, gaussian); {@code minGap}: fewest ticks between shots;
     * {@code smart}: picks the most urgent target instead of a random one.
     */
    static Harness.Driver bot(boolean lead, boolean heads, float noise, int minGap, boolean smart, long seed) {
        Random r = new Random(seed);
        int[] last = {-100};
        return (g, t) -> {
            VillageDefenseGame game = (VillageDefenseGame) g;
            if (!game.ready() || t - last[0] < minGap) return;
            Mob target = null;
            float best = -1e9f;
            for (Mob m : game.mobs()) {
                if (!m.alive() || m.x() > VillageDefenseGame.W - 6) continue;
                float urgency;
                if (smart) {
                    urgency = 300 - m.x();
                    if (m.kind() == Kind.CREEPER) urgency += m.x() < 110 ? 160 : 40;
                    if (m.kind() == Kind.GOLDEN) urgency += 140;
                    if (m.kind() == Kind.SKELETON && m.x() <= m.stopX() + 2) urgency += 70;
                    if (m.kind() == Kind.SPIDER || m.kind() == Kind.BABY) urgency += 30;
                    // Don't waste arrows on mobs that already have one coming.
                    if (game.arrowsLandingNear(m.headX(), m.headY(), 8) > 0) urgency -= 400;
                } else {
                    urgency = r.nextFloat() * 100 + (m.x() < 90 ? 60 : 0);
                }
                if (urgency > best) {
                    best = urgency;
                    target = m;
                }
            }
            if (target == null || best < -100) return;
            float ox = heads ? target.headX() - target.x() : target.bodyX() - target.x();
            float ty = heads ? target.headY() : target.bodyY();
            float tx = target.x() + ox;
            if (lead) {
                for (int i = 0; i < 3; i++) {
                    int flight = VillageDefenseGame.flightTicks(tx, ty);
                    tx = predictX(target, flight - 1) + ox;
                }
            }
            tx += (float) r.nextGaussian() * noise;
            ty += (float) r.nextGaussian() * noise;
            game.mouseMoved(tx, ty);
            game.mousePressed(tx, ty, false);
            last[0] = t;
        };
    }

    static Harness.Driver strong(long s) { return bot(true, true, 0.6f, 0, true, s); }
    static Harness.Driver decent(long s) { return bot(true, false, 2.5f, 9, true, s); }
    static Harness.Driver sloppy(long s) { return bot(false, false, 5f, 14, false, s); }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int score = Harness.play(new VillageDefenseGame(), 2, 1.17f, 90000, 42L, strong(1),
                "defense", 10, 28, 120, 400, 700, 1100, 1500, 1790);
        System.out.println("preview strong score: " + score);
        Harness.play(new VillageDefenseGame(), 2, 1.17f, 90000, 42L, sloppy(1), "defense_sloppy", 700, 1300);

        for (float speed : new float[]{1.0f, 1.17f, 1.4f}) {
            for (int ms : new int[]{70000, 90000, 100000}) {
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("speed %.2f %3ds:", speed, ms / 1000));
                String[] names = {"strong", "decent", "sloppy", "idle"};
                for (int b = 0; b < 4; b++) {
                    int sum = 0, min = Integer.MAX_VALUE, max = 0;
                    int seeds = 6;
                    String extra = "";
                    for (long seed = 1; seed <= seeds; seed++) {
                        VillageDefenseGame g = new VillageDefenseGame();
                        Harness.Driver d = switch (b) {
                            case 0 -> strong(seed);
                            case 1 -> decent(seed);
                            case 2 -> sloppy(seed);
                            default -> (gg, t) -> {};
                        };
                        int s = Harness.simulate(g, speed, ms, seed * 7919, d);
                        sum += s;
                        min = Math.min(min, s);
                        max = Math.max(max, s);
                        if (seed == 1) extra = String.format(" [k%d sh%d hit%d br%d best%d]", g.kills(), g.shots(), g.hits(), g.breaches(), g.bestCombo());
                    }
                    sb.append(String.format("  %s %d (%d-%d)%s", names[b], sum / seeds, min, max, extra));
                }
                System.out.println(sb);
            }
        }
    }

}
