package github.daniellaur.dmgplus.client.microgame;

/** Sound cues games and the screen can request; MicrogameScreen maps them to Minecraft sounds. */
public enum Sfx {
    // Round flow
    INTRO,
    SPEED_UP,
    TICK,
    WIN,
    LOSE,
    GAME_OVER,
    // In-game
    HURT,
    LAND_GRAVEL,
    LAND_ANVIL,
    BOW,
    ARROW_HIT,
    ARROW_MISS,
    DIG,
    BREAK,
    XP,
    JUMP,
    LAVA,
    CLICK,
    CRAFT,
    WRONG,
    // Team races
    DIG_HARD,
    BREAK_HARD,
    PLACE,
    TOPPLE,
    CATCH,
    EXPLODE,
    // Fishing & brewing
    CAST,
    BITE,
    REEL,
    BREW_STEP,
    BREW,
    // Note block harp, a major pentatonic scale from low (NOTE_1) to high (NOTE_10)
    NOTE_1, NOTE_2, NOTE_3, NOTE_4, NOTE_5, NOTE_6, NOTE_7, NOTE_8, NOTE_9, NOTE_10,
    // Mobs & movement
    MOB_HIT,
    MOB_DIE,
    SKELETON_HIT,
    SPIDER_DIE,
    CREEPER_FUSE,
    ROCKET,
    WHOOSH,
    SLIME,
    MINECART,
    CHEST,
    BUTTON;

    /** NOTE_1..NOTE_10 by index 0..9 (clamped), for melodies. */
    public static Sfx note(int index) {
        return values()[NOTE_1.ordinal() + Math.max(0, Math.min(9, index))];
    }
}
