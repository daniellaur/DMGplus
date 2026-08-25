package github.daniellaur.dmgplus;

import java.util.Random;

/**
 * Deterministically resolves the wall-shape sequence for a match from a single seed.
 * Mirrors the datapack's original rhythm (verified against random.mcfunction):
 * every 9 slots starting at slot 36, one slot is forced magenta and the next orange,
 * with red joining the same two slots later (from slot 99 onward) as a third forced slot.
 * All other slots draw uniformly from the 75-shape "regular" pool.
 *
 * Each slot is resolved independently from (seed, slot) rather than by replaying a
 * shared Random stream, so the client can jump straight to "what shape is slot N"
 * without needing to regenerate everything before it.
 */
public final class WallScheduleGenerator {

    public static final int REGULAR_MIN = 1,  REGULAR_MAX = 75;
    public static final int MAGENTA_MIN = 76, MAGENTA_MAX = 80;
    public static final int ORANGE_MIN  = 81, ORANGE_MAX  = 85;
    public static final int RED_MIN     = 86, RED_MAX     = 90;

    private static final int CYCLE_START     = 36;
    private static final int CYCLE_LENGTH    = 9;
    private static final int RED_UNLOCK_SLOT = 99;

    private WallScheduleGenerator() {}

    public enum Color { REGULAR, MAGENTA, ORANGE, RED }

    public static Color colorForSlot(int slot) {
        if (slot < CYCLE_START) return Color.REGULAR;
        int offset = (slot - CYCLE_START) % CYCLE_LENGTH;
        if (offset == 0) return Color.MAGENTA;
        if (offset == 1) return Color.ORANGE;
        if (offset == 2 && slot >= RED_UNLOCK_SLOT) return Color.RED;
        return Color.REGULAR;
    }

    /** Resolves which wall shape (1-90) plays at the given schedule slot for the given seed. */
    public static int shapeForSlot(long seed, int slot) {
        Random random = slotRandom(seed, slot);
        return switch (colorForSlot(slot)) {
            case MAGENTA -> MAGENTA_MIN + random.nextInt(MAGENTA_MAX - MAGENTA_MIN + 1);
            case ORANGE  -> ORANGE_MIN  + random.nextInt(ORANGE_MAX  - ORANGE_MIN  + 1);
            case RED     -> RED_MIN     + random.nextInt(RED_MAX     - RED_MIN     + 1);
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
