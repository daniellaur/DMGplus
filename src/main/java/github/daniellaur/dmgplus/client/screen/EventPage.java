package github.daniellaur.dmgplus.client.screen;

import java.util.List;

/**
 * One page of the full-screen event intro / outro (and of Super Steve's menu), sent by the
 * server and drawn by {@link EventScreenView} in the Crests style of the loading screen.
 * No Minecraft classes, so the dev harness can render it.
 *
 * @param kind       what to draw
 * @param game       the game's name ("Block Dash"), shown in the header
 * @param tag        small line under the game name ("GAME 3/8  ·  1.5x POINTS"), may be empty
 * @param title      card heading ("Block Dash:", "Top 5 players in Block Dash:"), may be empty
 * @param number     countdown number ({@link Kind#COUNTDOWN}) or points ({@link Kind#EARNED})
 * @param step       this page's number among the intro pages, 1-based (0 = no page dots)
 * @param steps      how many intro pages there are
 * @param timerLabel label of the clock in the footer ("Starts in", "Lobby in"), empty for none
 * @param seconds    seconds on that clock when the page was sent
 * @param lines      body lines
 */
public record EventPage(Kind kind, String game, String tag, String title, int number,
                        int step, int steps, String timerLabel, int seconds, List<Line> lines) {

    /** The event's title font (resource pack). */
    public static final String TITLE_FONT = "dmg:title";

    public enum Kind {
        /** Opening page: crown, the game's name large, a tagline. */
        TITLE,
        /** A card with a heading and text / bullet lines (welcome, rules, "will start soon", paused). */
        TEXT,
        /** Big countdown number. */
        COUNTDOWN,
        /** "Game Over!" (or the title, e.g. "Round Over!"). */
        GAME_OVER,
        /** The points you earned this game: coin and a big number, lines under it. */
        EARNED,
        /** A ranked list: top players, top teams. */
        LIST,
        /**
         * The event standings, animated: the teams in their order before this game with their old
         * totals, then this game's points count up, then every team slides to its new place with
         * a green / red arrow for the places it climbed / dropped. Rows carry the old rank and total.
         */
        STANDINGS;

        public static Kind of(int id) {
            Kind[] all = values();
            return id >= 0 && id < all.length ? all[id] : TEXT;
        }
    }

    public enum Style {
        /** Plain text (centered on TITLE / EARNED pages, left-aligned in cards). */
        TEXT,
        /** A rule, with a gold diamond in front. */
        BULLET,
        /** A ranked row: rank badge, optional team icon, name, value on the right. */
        ROW;

        public static Style of(int id) {
            Style[] all = values();
            return id >= 0 && id < all.length ? all[id] : TEXT;
        }
    }

    /**
     * @param style     how the line is drawn
     * @param rank      place for {@link Style#ROW} (1 = gold, 2 = silver, 3 = bronze)
     * @param team      team 0-7 (red ... pink) for a team icon in front of the name, -1 for none
     * @param text      the text / name
     * @param color     text colour, 0xRRGGBB
     * @param bold      bold text
     * @param value     right-aligned value for rows ("412"), may be empty
     * @param highlight the viewer's own row (their team or their name)
     * @param prevRank  {@link Kind#STANDINGS}: the place before this game (0 = not used)
     * @param prevValue {@link Kind#STANDINGS}: the total before this game; {@code value} is the new total
     */
    public record Line(Style style, int rank, int team, String text, int color, boolean bold,
                       String value, boolean highlight, int prevRank, int prevValue) {

        public static Line text(String text, int color) {
            return new Line(Style.TEXT, 0, -1, text, color, false, "", false, 0, 0);
        }

        public static Line bullet(String text, int color) {
            return new Line(Style.BULLET, 0, -1, text, color, false, "", false, 0, 0);
        }

        public static Line row(int rank, int team, String name, int color, String value, boolean highlight) {
            return new Line(Style.ROW, rank, team, name, color, false, value, highlight, 0, 0);
        }

        /** A standings row: new place and total, and the place and total before this game. */
        public static Line standing(int rank, int team, String name, int color, int total, boolean highlight,
                                    int prevRank, int prevTotal) {
            return new Line(Style.ROW, rank, team, name, color, false, String.valueOf(total), highlight, prevRank, prevTotal);
        }

        /** The new total as a number (0 if the value isn't one). */
        public int total() {
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }
}
