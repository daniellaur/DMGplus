package github.daniellaur.dmgplus;

import java.util.Random;

/**
 * Same idea as {@link WallScheduleGenerator} but for the practice-server ("mg") Block
 * Dash variant, which turned out to have different rules once actually read: only 36
 * shapes (30 regular/yellow, 3 magenta, 3 orange — no third tier, no red), and the
 * magenta/orange cycle starts immediately at slot 9 instead of slot 36, with no later
 * unlock delay. Confirmed against
 * datapacks/Minigames/data/minigames/function/blockdash/game/walls/summon/random.mcfunction.
 */
public final class WallScheduleGeneratorMg {

    public static final int REGULAR_MIN = 1,  REGULAR_MAX = 30;
    public static final int MAGENTA_MIN = 31, MAGENTA_MAX = 33;
    public static final int ORANGE_MIN  = 34, ORANGE_MAX  = 36;

    private static final int CYCLE_START  = 9;
    private static final int CYCLE_LENGTH = 9;

    private WallScheduleGeneratorMg() {}

    public enum Color { REGULAR, MAGENTA, ORANGE }

    public static Color colorForSlot(int slot) {
        if (slot < CYCLE_START) return Color.REGULAR;
        int offset = (slot - CYCLE_START) % CYCLE_LENGTH;
        if (offset == 0) return Color.MAGENTA;
        if (offset == 1) return Color.ORANGE;
        return Color.REGULAR;
    }

    public static int shapeForSlot(long seed, int slot) {
        Random random = slotRandom(seed, slot);
        return switch (colorForSlot(slot)) {
            case MAGENTA -> MAGENTA_MIN + random.nextInt(MAGENTA_MAX - MAGENTA_MIN + 1);
            case ORANGE  -> ORANGE_MIN  + random.nextInt(ORANGE_MAX  - ORANGE_MIN  + 1);
            case REGULAR -> REGULAR_MIN + random.nextInt(REGULAR_MAX - REGULAR_MIN + 1);
        };
    }

    private static Random slotRandom(long seed, int slot) {
        long mixed = seed ^ ((long) slot * 0x9E3779B97F4A7C15L);
        mixed ^= (mixed >>> 33);
        mixed *= 0xff51afd7ed558ccdL;
        mixed ^= (mixed >>> 33);
        return new Random(mixed);
    }
}
