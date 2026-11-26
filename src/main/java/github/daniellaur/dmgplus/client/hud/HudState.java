package github.daniellaur.dmgplus.client.hud;

/**
 * Latest HUD data from the server. The server repeats the state every half second and the tab
 * list every two seconds, so data that stops arriving goes stale and the vanilla sidebar and tab
 * list come back on their own (the safety net if the plugin is off or crashes).
 */
public final class HudState {

    private static final long STATE_STALE_MS = 3000;
    private static final long TAB_STALE_MS = 6000;

    private static volatile HudNetwork.StatePayload state = HudNetwork.StatePayload.inactive();
    private static volatile long stateAt = 0;
    private static volatile HudNetwork.TabPayload tab = null;
    private static volatile long tabAt = 0;

    // Timer line: the length it drains from. Reset whenever the timer jumps up or its label changes.
    private static volatile int timerMax = 0;
    private static volatile String timerKey = "";
    private static volatile int lastSeconds = -1;
    private static volatile long secondsChangedAt = 0;

    private HudState() {
    }

    static void onState(HudNetwork.StatePayload p) {
        long now = System.currentTimeMillis();
        if (p.active() && p.timerShown() && p.timerSeconds() >= 0) {
            String key = p.game() + '\u0000' + p.timerLabel();
            if (!key.equals(timerKey) || p.timerSeconds() > lastSeconds || timerMax <= 0) {
                timerMax = Math.max(1, p.timerSeconds());
                timerKey = key;
            }
            if (p.timerSeconds() != lastSeconds) secondsChangedAt = now;
            lastSeconds = p.timerSeconds();
        } else if (!p.active() || !p.timerShown()) {
            timerKey = "";
            lastSeconds = -1;
            timerMax = 0;
        }
        state = p;
        stateAt = now;
    }

    static void onTab(HudNetwork.TabPayload p) {
        tab = p;
        tabAt = System.currentTimeMillis();
    }

    /** The current state, or null when the vanilla sidebar should show. */
    public static HudNetwork.StatePayload state() {
        HudNetwork.StatePayload s = state;
        if (!s.active() || System.currentTimeMillis() - stateAt > STATE_STALE_MS) return null;
        return s;
    }

    /** The current tab list, or null when the vanilla tab list should show. */
    public static HudNetwork.TabPayload tab() {
        HudNetwork.TabPayload t = tab;
        if (t == null || System.currentTimeMillis() - tabAt > TAB_STALE_MS) return null;
        return t;
    }

    /** The tab list's title as last received (kept when the tab goes stale), or null before any. */
    public static String lastTabTitle() {
        HudNetwork.TabPayload t = tab;
        return t == null || t.title().isBlank() ? null : t.title();
    }

    /** 0..1 of the timer line, eased between whole seconds so it drains smoothly. */
    static float timerFraction() {
        int max = timerMax, s = lastSeconds;
        if (max <= 0 || s < 0) return 0f;
        float within = Math.min(1f, (System.currentTimeMillis() - secondsChangedAt) / 1000f);
        float shown = s > 0 ? s - within : 0f; // counting down: glide toward the next second
        return Math.max(0f, Math.min(1f, shown / max));
    }

    public static void reset() {
        state = HudNetwork.StatePayload.inactive();
        stateAt = 0;
        tab = null;
        tabAt = 0;
        timerMax = 0;
        timerKey = "";
        lastSeconds = -1;
        HudPills.clear();
    }
}
