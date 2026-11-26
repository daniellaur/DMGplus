package github.daniellaur.dmgplus.client.microgame;

import java.util.ArrayList;
import java.util.List;

/**
 * Round flow, HUD and menu pages for Super Steve, independent of Minecraft: the screen feeds it
 * time, input and a {@link Painter}; it reports results, scores and sounds back through a
 * {@link Listener}. That split lets the whole thing run headless in tests.
 *
 * The menu is open for the whole game: welcome and rules pages, the countdown, then every
 * round (INTRO -> PLAY -> RESULT), then "Game Over!" and the results pages, until the server
 * closes it at the lobby teleport.
 */
public final class MicrogameController {

    public interface Listener {
        /** The round ended for this player (time up or the game ended early). */
        void onResult(int round, boolean success, int timeMs);

        /** The player's score changed (throttled) or is final. */
        void onScore(int round, int score);

        void onSound(Sfx sfx);
    }

    /** The game's name, shown on the waiting screen and as the screen title. */
    public static final String TITLE = "SUPER STEVE";

    public static final int CANVAS_W = 320;
    public static final int CANVAS_H = 180;

    // Layout in canvas units: HUD strip above the canvas, timer bar below.
    private static final int HUD_H = 22;
    private static final int TIMER_H = 20;
    private static final int LAYOUT_H = HUD_H + CANVAS_H + TIMER_H;
    private static final int MARGIN = 10;
    private static final int FRAME = 4;

    private static final String XP_BACKGROUND = "gui/sprites/hud/experience_bar_background";
    private static final String XP_PROGRESS = "gui/sprites/hud/experience_bar_progress";

    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_TEXT_DIM = 0xFFAAAAAA;
    private static final int COLOR_TITLE = 0xFFFFAA00;
    private static final int COLOR_YELLOW = 0xFFFFFF55;
    private static final int COLOR_XP = 0xFF80FF20;
    private static final int COLOR_WIN = 0xFF55FF55;
    private static final int COLOR_RED = 0xFFFF5555;
    private static final int COLOR_DIRT_TINT = 0xFF404040;

    /** Score reports to the server at most this often while it keeps changing. */
    private static final int SCORE_REPORT_TICKS = 5;

    private enum Phase { WAITING, PAGE, INTRO, PLAY, RESULT }

    private final Listener listener;
    private final TeamLink teamLink = () -> this.teamBoard;

    private Phase phase = Phase.WAITING;
    private long phaseStartMs;
    private MenuPage page;
    private Microgame game;
    private int round;
    private int totalRounds;
    private int matchPoints;
    private float speed = 1f;
    private int durationMs = 1;
    private long introEndMs;
    private long playEndMs;
    private long playStartMs;
    private int lastTickSecond;
    private String teamName = "";
    private int teamColor = 0xFFFFFF;
    private TeamBoard teamBoard = TeamBoard.EMPTY;

    private int reportedScore = -1;
    private int ticksSinceReport;
    private int finalScore;

    // Points for the round just played, once the server has sent them.
    private int scoredRound = -1;
    private int roundPoints;
    private int roundPlacement;

    // Layout from the last render, used to map the mouse into the canvas.
    private float layoutScale = 1f;
    private float layoutX;
    private float layoutY;

    public MicrogameController(Listener listener) {
        this.listener = listener;
    }

    // ---------------------------------------------------------------- server events

    public void beginRound(int round, int totalRounds, Microgame newGame, long seed, float newSpeed,
                           int introMs, int playMs, int points, String newTeamName, int newTeamColor, long nowMs) {
        this.game = newGame;
        this.round = round;
        this.totalRounds = Math.max(round, totalRounds);
        this.matchPoints = points;
        this.speed = newSpeed;
        this.durationMs = Math.max(1, playMs);
        this.teamName = newTeamName == null ? "" : newTeamName;
        this.teamColor = newTeamColor;
        this.teamBoard = TeamBoard.EMPTY;
        this.page = null;
        this.reportedScore = -1;
        this.ticksSinceReport = 0;
        this.finalScore = 0;

        introEndMs = nowMs + Math.max(0, introMs);
        playEndMs = introEndMs + durationMs;
        lastTickSecond = Integer.MAX_VALUE;

        if (game.teamGame()) game.attachTeam(teamLink);
        game.start(seed, speed, durationMs, listener::onSound);
        setPhase(Phase.INTRO, nowMs);
        listener.onSound(Sfx.INTRO);
    }

    /** A menu page from the server (rules, countdown, results...). Replaces whatever is showing. */
    public void showPage(MenuPage newPage, long nowMs) {
        page = newPage;
        game = null;
        setPhase(Phase.PAGE, nowMs);
    }

    /** Live standings for the current team round. */
    public void updateTeams(int forRound, TeamBoard board) {
        if (forRound == round) teamBoard = board;
    }

    /** Points the server awarded for a round, and the new match total. */
    public void roundScored(int forRound, int points, int total, int placement) {
        if (forRound != round) return;
        scoredRound = forRound;
        roundPoints = points;
        roundPlacement = placement;
        matchPoints = total;
        if (points > 0) listener.onSound(Sfx.XP);
    }

    private void setPhase(Phase newPhase, long nowMs) {
        phase = newPhase;
        phaseStartMs = nowMs;
    }

    // ---------------------------------------------------------------- logic

    public void tick(MicrogameInput input, long nowMs) {
        if (game == null || phase == Phase.PAGE || phase == Phase.WAITING) return;

        if (phase == Phase.INTRO && nowMs >= introEndMs) {
            setPhase(Phase.PLAY, nowMs);
            playStartMs = nowMs;
        }

        game.tick(input, phase == Phase.PLAY);

        if (phase == Phase.PLAY) {
            long remaining = playEndMs - nowMs;
            int second = (int) Math.ceil(remaining / 1000.0);
            if (second < lastTickSecond && second <= 5 && second > 0 && remaining < durationMs - 300) {
                listener.onSound(Sfx.TICK);
            }
            lastTickSecond = Math.min(lastTickSecond, second);

            int score = game.score();
            ticksSinceReport++;
            if (score != reportedScore && ticksSinceReport >= SCORE_REPORT_TICKS) {
                reportScore(score);
            }

            Microgame.Outcome outcome = game.outcome();
            if (outcome == Microgame.Outcome.PENDING && nowMs >= playEndMs) {
                outcome = game.onTimeUp();
            }
            if (outcome != Microgame.Outcome.PENDING) {
                finishRound(nowMs);
            }
        }
    }

    private void reportScore(int score) {
        reportedScore = score;
        ticksSinceReport = 0;
        listener.onScore(round, score);
    }

    private void finishRound(long nowMs) {
        finalScore = game.score();
        reportScore(finalScore);
        setPhase(Phase.RESULT, nowMs);
        listener.onResult(round, true, (int) (nowMs - playStartMs));
        listener.onSound(Sfx.WIN);
    }

    public void keyPressed(int key) {
        if (phase == Phase.PLAY && game != null) game.keyPressed(key);
    }

    public void keyReleased(int key) {
        if (game != null && phase != Phase.PAGE) game.keyReleased(key);
    }

    /** Mouse button pressed, in screen coordinates. */
    public void mousePressed(double screenX, double screenY, boolean right) {
        if (phase != Phase.PLAY || game == null) return;
        game.mousePressed(canvasX(screenX), canvasY(screenY), right);
    }

    /** Mouse button released, in screen coordinates. */
    public void mouseReleased(double screenX, double screenY, boolean right) {
        if (phase != Phase.PLAY || game == null) return;
        game.mouseReleased(canvasX(screenX), canvasY(screenY), right);
    }

    /** Mouse position every frame, in screen coordinates. */
    public void mouseMoved(double screenX, double screenY) {
        if (game == null || phase == Phase.PAGE) return;
        game.mouseMoved(canvasX(screenX), canvasY(screenY));
    }

    private float canvasX(double screenX) {
        return (float) ((screenX - layoutX) / layoutScale);
    }

    private float canvasY(double screenY) {
        return (float) ((screenY - layoutY) / layoutScale) - HUD_H;
    }

    // ---------------------------------------------------------------- rendering

    /**
     * @param pixelsPerUnit real pixels per screen unit (the GUI scale); used to snap the layout
     *                      scale so pixel art stays crisp.
     */
    public void render(Painter p, int width, int height, int pixelsPerUnit, float partial, long nowMs) {
        // The classic darkened-dirt menu background.
        Draw.tile(p, "block/dirt", 0, 0, width, height, 32, COLOR_DIRT_TINT);

        float fit = Math.min((width - MARGIN * 2) / (float) CANVAS_W, (height - MARGIN * 2) / (float) LAYOUT_H);
        // Snap to whole real pixels per canvas unit so edges stay sharp, unless that would
        // shrink the layout noticeably (small windows), where filling the space matters more.
        float snapped = (float) Math.floor(fit * pixelsPerUnit) / pixelsPerUnit;
        float scale = snapped >= fit * 0.85f ? snapped : fit;
        layoutScale = Math.max(0.1f, scale);
        layoutX = Math.round((width - CANVAS_W * layoutScale) / 2f);
        layoutY = Math.round((height - LAYOUT_H * layoutScale) / 2f);

        p.push();
        p.translate(layoutX, layoutY);
        p.scale(layoutScale, layoutScale);

        renderHud(p);
        renderFrame(p);

        int clipX0 = Math.round(layoutX);
        int clipY0 = Math.round(layoutY + HUD_H * layoutScale);
        int clipX1 = Math.round(layoutX + CANVAS_W * layoutScale);
        int clipY1 = Math.round(layoutY + (HUD_H + CANVAS_H) * layoutScale);
        p.enableClip(clipX0, clipY0, clipX1, clipY1);
        p.push();
        p.translate(0, HUD_H);
        renderCanvas(p, partial, nowMs);
        p.pop();
        p.disableClip();

        renderTimer(p, nowMs);
        p.pop();
    }

    /** Inventory-window style border around the canvas. */
    private void renderFrame(Painter p) {
        float x = -FRAME;
        float y = HUD_H - FRAME;
        float w = CANVAS_W + FRAME * 2;
        float h = CANVAS_H + FRAME * 2;
        Draw.rect(p, x + 3, y + 3, w, h, 0x60000000);
        Draw.rect(p, x, y, w, h, 0xFF000000);
        Draw.rect(p, x + 1, y + 1, w - 2, h - 2, 0xFFC6C6C6);
        Draw.rect(p, x + 1, y + 1, w - 3, 1, 0xFFFFFFFF);
        Draw.rect(p, x + 1, y + 1, 1, h - 3, 0xFFFFFFFF);
        Draw.rect(p, x + 2, y + h - 2, w - 3, 1, 0xFF555555);
        Draw.rect(p, x + w - 2, y + 2, 1, h - 3, 0xFF555555);
        Draw.rect(p, -1, HUD_H - 1, CANVAS_W + 2, CANVAS_H + 2, 0xFF373737);
    }

    private void renderHud(Painter p) {
        float rowH = HUD_H - FRAME;
        float textY = (rowH - p.lineHeight()) / 2f + 1;

        float faceSize = 12;
        PlayerDoll.face(p, 0.5f, (rowH - faceSize) / 2f, faceSize, Draw.WHITE);
        float x = faceSize + 6;
        String left = round > 0 ? "Game " + round + "/" + totalRounds : "Super Steve";
        Draw.text(p, left, x, textY, COLOR_TEXT);

        // Team badge in the middle: the team's wool and name in its color.
        if (!teamName.isEmpty()) {
            String label = "Team " + teamName;
            float w = p.textWidth(label) + 14;
            float bx = (CANVAS_W - w) / 2f;
            Draw.icon(p, TeamBoard.wool(teamName), bx, (rowH - 11) / 2f, 11);
            Draw.text(p, label, bx + 14, textY, 0xFF000000 | teamColor);
        }

        if (round > 0) {
            String scoreText = matchPoints + " pts";
            Draw.text(p, scoreText, CANVAS_W - p.textWidth(scoreText), textY, COLOR_YELLOW);
        }
    }

    /** The XP bar is the timer; the seconds left show like the XP level, the score beside it. */
    private void renderTimer(Painter p, long nowMs) {
        float y = HUD_H + CANVAS_H + FRAME + 9;
        float h = 7;
        p.texture(XP_BACKGROUND, 0, y, CANVAS_W, h, 0, 0, 182, 5, 182, 5, Draw.WHITE);

        float remaining = switch (phase) {
            case INTRO -> 1f;
            case PLAY -> Draw.clamp01((playEndMs - nowMs) / (float) durationMs);
            default -> 0f;
        };
        int texels = Math.round(182 * remaining);
        if (texels > 0) {
            int tint = phase == Phase.INTRO ? 0xFFB0B0B0 : Draw.WHITE;
            p.texture(XP_PROGRESS, 0, y, CANVAS_W * texels / 182f, h, 0, 0, texels, 5, 182, 5, tint);
        }

        if (phase == Phase.PLAY) {
            int seconds = (int) Math.ceil(Math.max(0, playEndMs - nowMs) / 1000.0);
            boolean danger = seconds <= 5;
            int color = danger && (nowMs / 150) % 2 == 0 ? 0xFFFFFFFF : COLOR_XP;
            Draw.outlinedText(p, String.valueOf(Math.max(1, seconds)), CANVAS_W / 2f, y - 7, color);
        }
        if ((phase == Phase.PLAY || phase == Phase.RESULT) && game != null) {
            String score = "Score: " + (phase == Phase.PLAY ? game.score() : finalScore);
            Draw.outlinedText(p, score, p.textWidth(score) / 2f + 2, y - 7, COLOR_YELLOW);
        }
    }

    private void renderCanvas(Painter p, float partial, long nowMs) {
        float midX = CANVAS_W / 2f;
        float midY = CANVAS_H / 2f;
        float t = (nowMs - phaseStartMs) / 1000f;

        switch (phase) {
            case WAITING -> {
                Draw.tile(p, "block/dirt", 0, 0, CANVAS_W, CANVAS_H, 32, 0xFF606060);
                float bob = (float) Math.sin(nowMs / 250.0) * 3;
                PlayerDoll.face(p, midX - 12, midY - 58 + bob, 24, Draw.WHITE);
                Draw.headline(p, TITLE, midX, midY - 8 + bob, 3.2f, COLOR_TITLE);
                int dots = (int) (nowMs / 400 % 4);
                Draw.centeredText(p, "Get ready" + ".".repeat(dots), midX, midY + 22, COLOR_TEXT_DIM);
            }
            case PAGE -> renderPage(p, t, nowMs, midX, midY);
            case INTRO -> renderIntro(p, partial, t, midX, midY);
            case PLAY -> game.render(p, partial);
            case RESULT -> renderResult(p, partial, t, midX, midY);
        }
    }

    // ---------------------------------------------------------------- rounds

    private void renderIntro(Painter p, float partial, float t, float midX, float midY) {
        // The level you're about to play, dimmed, so the instruction has context.
        game.render(p, partial);
        p.fill(0, 0, CANVAS_W, CANVAS_H, 0xB0000000);

        int accent = game.accentColor();
        String header = (round == totalRounds ? "Final game" : "Game " + round + " of " + totalRounds)
                + (game.teamGame() ? "  -  TEAM GAME" : "");
        Draw.centeredText(p, header, midX, 8, game.teamGame() ? COLOR_YELLOW : COLOR_TEXT);

        String[] howTo = game.howTo();
        float howY = 22;
        for (int i = 0; i < howTo.length; i++) {
            float in = Draw.clamp01((t - 0.5f - i * 0.25f) / 0.3f);
            Draw.centeredText(p, howTo[i], midX, howY + i * 11, Draw.fade(0xFFE0E0E0, in));
        }

        float bannerY = midY + 4;
        float bannerIn = Draw.easeOutCubic(t / 0.25f);
        float bannerW = CANVAS_W * bannerIn;
        Draw.rect(p, 0, bannerY - 22, bannerW, 44, Draw.withAlpha(Draw.mix(accent, 0xFF000000, 0.15f), 235));
        Draw.rect(p, 0, bannerY - 22, bannerW, 2, Draw.mix(accent, 0xFFFFFFFF, 0.45f));
        Draw.rect(p, 0, bannerY + 20, bannerW, 2, Draw.mix(accent, 0xFF000000, 0.45f));
        float pop = Draw.easeOutBack((t - 0.08f) / 0.3f);
        if (pop > 0) {
            float s = Math.min(3.2f, 260f / Math.max(1, p.textWidth(game.instruction())));
            Draw.headline(p, game.instruction(), midX, bannerY, s * pop, COLOR_TEXT);
        }

        String[] keys = game.controls();
        float gap = 6;
        float total = -gap;
        for (String k : keys) total += Draw.keycapWidth(p, k) + gap;
        float kx = midX - total / 2;
        float keysIn = Draw.easeOutCubic((t - 0.2f) / 0.25f);
        float ky = CANVAS_H - 22 + (1 - keysIn) * 12;
        if (keysIn > 0) {
            for (String k : keys) {
                float w = Draw.keycapWidth(p, k);
                Draw.keycap(p, k, kx + w / 2, ky);
                kx += w + gap;
            }
        }
    }

    private void renderResult(Painter p, float partial, float t, float midX, float midY) {
        game.render(p, partial);
        float fadeIn = Draw.clamp01(t / 0.2f);
        p.fill(0, 0, CANVAS_W, CANVAS_H, Draw.withAlpha(0xFF000000, Math.round(130 * fadeIn)));

        float bandW = CANVAS_W * Draw.easeOutCubic(t / 0.2f);
        Draw.rect(p, midX - bandW / 2, midY - 40, bandW, 84, Draw.withAlpha(0xFF000000, 160));
        Draw.rect(p, midX - bandW / 2, midY - 40, bandW, 2, Draw.withAlpha(COLOR_TITLE, 220));
        Draw.rect(p, midX - bandW / 2, midY + 42, bandW, 2, Draw.withAlpha(COLOR_TITLE, 220));

        float scale = 4f * Draw.easeOutBack(t / 0.3f);
        if (scale > 0) {
            Draw.headline(p, "TIME!", midX, midY - 18, scale, COLOR_TITLE);
        }
        float subIn = Draw.clamp01((t - 0.25f) / 0.2f);
        Draw.bigText(p, "Score: " + finalScore, midX, midY + 10, 1.5f, Draw.fade(COLOR_TEXT, subIn));

        // Placement and points arrive from the server once everyone's score is in.
        if (scoredRound == round) {
            float in = Draw.clamp01((t - 0.1f) / 0.2f);
            String place = roundPlacement > 0 ? (game.teamGame() ? "Team #" : "#") + roundPlacement + "   " : "";
            Draw.centeredText(p, place + "+" + roundPoints + " pts", midX, midY + 26,
                    Draw.fade(roundPoints > 0 ? COLOR_YELLOW : COLOR_TEXT_DIM, in));
        } else {
            int dots = (int) (t * 2.5f) % 4;
            Draw.centeredText(p, "Waiting for the others" + ".".repeat(dots), midX, midY + 26, Draw.fade(COLOR_TEXT_DIM, subIn));
        }
    }

    // ---------------------------------------------------------------- menu pages
    // Same colors and layout as the event's tellraw messages and titles: gold (#F8E45C) bold
    // headers, " • " bullets in #A5B4FC, light text in #D6DCEE, ranks and scores in gold, and the
    // countdown and "Game Over!" in the dmg:title font.

    private static final int PAGE_GOLD = 0xFFF8E45C;
    private static final int PAGE_LIGHT = 0xFFD6DCEE;
    private static final int COUNTDOWN_GOLD = 0xFFF8E45C;
    private static final int COUNTDOWN_3 = 0xFFFF5555;
    private static final int COUNTDOWN_2 = 0xFFFFAA00;
    private static final int COUNTDOWN_1 = 0xFF55FF55;
    private static final int GAME_OVER_RED = 0xFFFF8A8A;

    private void renderPage(Painter p, float t, long nowMs, float midX, float midY) {
        Draw.tile(p, "block/dirt", 0, 0, CANVAS_W, CANVAS_H, 32, 0xFF505050);
        if (page == null) return;
        switch (page.kind()) {
            case BOOKEND -> {
                float in = Draw.easeOutBack(t / 0.35f);
                PlayerDoll.face(p, midX - 12, 22, 24, Draw.WHITE);
                if (in > 0) styled(p, page.title().trim(), midX, midY - 10, 1.6f * in, PAGE_GOLD, true);
                float y = midY + 18;
                for (MenuPage.Line line : page.lines()) {
                    int color = Draw.fade(0xFF000000 | line.textColor(), (t - 0.2f) / 0.3f);
                    for (String part : wrap(p, line.text().trim(), CANVAS_W - 40, false)) {
                        styled(p, part, midX, y, 1f, color, line.bold());
                        y += 11;
                    }
                }
            }
            case RULES -> {
                float x = 20;
                float y = 26;
                styledLeft(p, page.title().trim(), x, y, 1.4f, PAGE_GOLD, true);
                y += 26;
                for (int i = 0; i < page.lines().size(); i++) {
                    MenuPage.Line line = page.lines().get(i);
                    float in = Draw.clamp01((t - 0.1f - i * 0.15f) / 0.25f);
                    float lx = x + (1 - in) * 6;
                    String prefix = line.prefix();
                    float indent = prefix.isEmpty() ? 0 : p.styledWidth(prefix, false);
                    if (!prefix.isEmpty()) styledLeft(p, prefix, lx, y, 1f, Draw.fade(0xFF000000 | line.prefixColor(), in), false);
                    List<String> wrapped = wrap(p, line.text().trim(), CANVAS_W - x * 2 - indent, line.bold());
                    for (String part : wrapped) {
                        styledLeft(p, part, lx + indent, y, 1f, Draw.fade(0xFF000000 | line.textColor(), in), line.bold());
                        y += 11;
                    }
                    y += 4;
                }
            }
            case COUNTDOWN -> {
                int n = page.number();
                int color = switch (n) {
                    case 3 -> COUNTDOWN_3;
                    case 2 -> COUNTDOWN_2;
                    case 1 -> COUNTDOWN_1;
                    default -> COUNTDOWN_GOLD;
                };
                if (!page.title().isEmpty()) Draw.centeredText(p, page.title(), midX, 30, PAGE_LIGHT);
                float s = 6f * (1 + 0.25f * (1 - Draw.easeOutCubic(t / 0.25f)));
                titleFont(p, String.valueOf(n), midX, midY + 4, s, color);
            }
            case GAME_OVER -> {
                float s = 4f * Draw.easeOutBack(t / 0.35f);
                if (s > 0) titleFont(p, page.title().isEmpty() ? "Game Over!" : page.title(), midX, midY, s, GAME_OVER_RED);
            }
            case RESULTS -> {
                float y = 18;
                styled(p, page.title(), midX, y, 1.2f, PAGE_GOLD, true);
                y += 22;
                float left = 44;
                float right = CANVAS_W - 44;
                for (int i = 0; i < page.lines().size(); i++) {
                    MenuPage.Line line = page.lines().get(i);
                    float in = Draw.clamp01((t - 0.1f - i * 0.12f) / 0.25f);
                    if (line.prefix().isEmpty() && line.right().isEmpty()) {
                        // A plain sentence ("You earned 120.0 points this game.") is centered.
                        styled(p, line.text().trim(), midX, y + 4, 1f, Draw.fade(0xFF000000 | line.textColor(), in), line.bold());
                    } else {
                        float x = left;
                        if (!line.prefix().isEmpty()) {
                            styledLeft(p, line.prefix(), x, y, 1f, Draw.fade(0xFF000000 | line.prefixColor(), in), false);
                            x += p.styledWidth(line.prefix() + " ", false);
                        }
                        styledLeft(p, line.text(), x, y, 1f, Draw.fade(0xFF000000 | line.textColor(), in), line.bold());
                        if (!line.right().isEmpty()) {
                            int w = p.styledWidth(line.right(), false);
                            p.styledText(line.right(), right - w, y - p.lineHeight() / 2f + 1,
                                    Draw.fade(0xFF000000 | line.rightColor(), in), true, false, false);
                        }
                    }
                    y += 13;
                }
            }
        }
    }

    /** Text in the event's title font, centered on (cx, cy). */
    private static void titleFont(Painter p, String text, float cx, float cy, float scale, int color) {
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        p.fontText(text, MenuPage.TITLE_FONT, -p.fontWidth(text, MenuPage.TITLE_FONT) / 2f, -p.lineHeight() / 2f + 1, color, true);
        p.pop();
    }

    /** Splits text into lines no wider than maxWidth, breaking between words. */
    private static List<String> wrap(Painter p, String text, float maxWidth, boolean bold) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && p.styledWidth(candidate, bold) > maxWidth) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (!current.isEmpty() || lines.isEmpty()) lines.add(current.toString());
        return lines;
    }

    /** Styled text centered on (cx, cy) at a scale. */
    private static void styled(Painter p, String text, float cx, float cy, float scale, int color, boolean bold) {
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        p.styledText(text, -p.styledWidth(text, bold) / 2f, -p.lineHeight() / 2f + 1, color, true, bold, false);
        p.pop();
    }

    /** Styled text with its left edge at x, vertically centered on y. */
    private static void styledLeft(Painter p, String text, float x, float y, float scale, int color, boolean bold) {
        p.push();
        p.translate(x, y);
        p.scale(scale, scale);
        p.styledText(text, 0, -p.lineHeight() / 2f + 1, color, true, bold, false);
        p.pop();
    }
}
