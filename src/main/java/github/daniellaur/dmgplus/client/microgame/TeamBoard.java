package github.daniellaur.dmgplus.client.microgame;

import java.util.List;

/**
 * Snapshot of every team's progress in a team race, as last sent by the server. The server is
 * the source of truth; games only draw it and decide "my team finished" from it.
 */
public record TeamBoard(List<Standing> teams) {

    /** One team. {@code color} is 0xRRGGBB; {@code place} is 0 until the team finishes. */
    public record Standing(String name, int color, int progress, int goal, int place, boolean mine) {

        public float fraction() {
            return goal <= 0 ? 0 : Math.min(1f, progress / (float) goal);
        }

        public boolean finished() {
            return place > 0;
        }
    }

    public static final TeamBoard EMPTY = new TeamBoard(List.of());

    /** The player's own team, or null before the first update. */
    public Standing mine() {
        for (Standing s : teams) {
            if (s.mine()) return s;
        }
        return null;
    }

    /**
     * Wool texture for a team, matched on its name ("Red" -> red_wool). Unknown names (players
     * without an event team, e.g. while testing) get white wool.
     */
    public static String wool(String teamName) {
        String n = teamName == null ? "" : teamName.toLowerCase(java.util.Locale.ROOT);
        for (String color : new String[]{"red", "orange", "yellow", "lime", "green", "blue", "purple", "pink"}) {
            if (n.contains(color)) {
                // "green" also matches inside nothing else, but check lime before green on purpose.
                return "block/" + color + "_wool";
            }
        }
        return "block/white_wool";
    }
}
