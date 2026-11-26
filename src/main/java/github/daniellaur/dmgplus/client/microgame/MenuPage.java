package github.daniellaur.dmgplus.client.microgame;

import java.util.List;

/**
 * A page of the Super Steve menu outside the games themselves: the welcome and rules pages,
 * the countdown, "Game Over!" and the end-of-game results. Sent by the server; drawn by
 * {@link MicrogameController} in the same style the event uses in chat and titles.
 *
 * @param kind   what to draw
 * @param number countdown number for {@link Kind#COUNTDOWN}
 * @param title  page heading (rules header, results title)
 * @param lines  body lines
 */
public record MenuPage(Kind kind, int number, String title, List<Line> lines) {

    /** The event's title font (resource pack), used for the countdown and "Game Over!". */
    public static final String TITLE_FONT = "dmg:title";

    public enum Kind {
        /** Welcome / "will start soon": big gold header, one line under it. */
        BOOKEND,
        /** Rules page: gold bold header, bullet lines. */
        RULES,
        /** Big countdown number in the title font. */
        COUNTDOWN,
        /** "Game Over!" in the title font. */
        GAME_OVER,
        /** Results: title plus lines with an optional right-aligned column (top players, standings). */
        RESULTS;

        public static Kind of(int id) {
            Kind[] all = values();
            return id >= 0 && id < all.length ? all[id] : RESULTS;
        }
    }

    /**
     * One line, built like the event's tellraw lines: an optional prefix (a bullet " • " or a
     * rank " 1."), the main text, and an optional right-aligned value. Colors are 0xRRGGBB.
     */
    public record Line(String prefix, int prefixColor, String text, int textColor, boolean bold,
                       String right, int rightColor) {

        public static Line text(String text, int color) {
            return new Line("", 0, text, color, false, "", 0);
        }
    }
}
