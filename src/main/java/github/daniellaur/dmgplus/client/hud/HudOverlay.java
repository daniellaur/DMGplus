package github.daniellaur.dmgplus.client.hud;

import github.daniellaur.dmgplus.client.ShapeMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static github.daniellaur.dmgplus.client.hud.HudStyle.*;

/**
 * The always-visible part of the HUD:
 * <ul>
 *   <li>top middle, in games that count players: the 8 team icons with how many are still alive;</li>
 *   <li>right: the sidebar panel. On top the timer block - GAME  n/8, then the timer label
 *       and time, with a thin gold line that drains with the timer (red and blinking in the last
 *       10 seconds). Then map / round / other info (in team-vs-team games: your
 *       team's heads vs the other team's, grey once out), 1st place plus the 3 places
 *       around your team (the datapack's rule), and your stats for this game (one per row, titled
 *       as in CustomTablist's gamestates.yml).</li>
 * </ul>
 */
final class HudOverlay {

    private static final int STRIP_Y = 4;

    private static final int DANGER_S = 10;
    private static final int SIDEBAR_MIN_CONTENT = 120;
    private static final int ROW_H = 10;
    private static final int LINE_H = 6;
    private static final int RULE_H = 7;
    private static final int DUEL_H = 12;
    private static final int HEAD = 8, HEAD_CELL = 10, HEAD_GAP = 2;
    private static final int HEAD_OUT_TINT = 0xFF8C94B4;
    private static final String SIDEBAR_TITLE = "DAN'S MINIGAMES"; // until the first tab list arrives

    /** The same title as the tab list (from CustomTablist), so both read alike. */
    private static String sidebarTitle() {
        String t = HudState.lastTabTitle();
        return t != null ? t : SIDEBAR_TITLE;
    }

    private HudOverlay() {
    }

    // ------------------------------------------------------------------ team strip

    /**
     * The 8 team icons (team order) with their alive count, in one row at the top middle.
     * Knocked-out teams are grey with a cross; your team has a gold underline.
     */
    static void renderTop(GuiGraphicsExtractor g) {
        HudNetwork.StatePayload s = HudState.state();
        if (s == null) return;
        if (s.duel() != null) {
            renderDuel(g, s.duel());
            return;
        }
        if (!s.tracksAlive() || s.teams().isEmpty()) return;
        ShapeMesh mesh = new ShapeMesh(g.guiWidth(), g.guiHeight());
        List<Runnable> texts = new ArrayList<>();

        HudNetwork.TeamRow[] byTeam = new HudNetwork.TeamRow[8];
        for (HudNetwork.TeamRow t : s.teams()) byTeam[t.team()] = t;
        int col = 9, gap = 4, total = 8 * col + 7 * gap;
        int top = STRIP_Y;
        int x = (g.guiWidth() - total) / 2;
        for (int i = 0; i < 8; i++, x += col + gap) {
            HudNetwork.TeamRow t = byTeam[i];
            if (t == null) continue;
            teamIcon(mesh, i, x, top, 9, t.out());
            if (t.out()) cross(mesh, x, top - ICON_RAISE, 9);
            String n = Integer.toString(t.out() ? 0 : t.alive());
            int nx = x + (col - width(n) + 1) / 2;
            int color = t.out() ? GREYED : TEAM_TEXT[i];
            texts.add(() -> text(g, n, nx, top + 10, color));
            if (i == s.viewerTeam()) {
                mesh.rect(x + 1, top + 19, x + col - 1, top + 20, GOLD);
            }
        }
        g.guiRenderState.addGuiElement(mesh);
        texts.forEach(Runnable::run);
    }

    /**
     * Team-vs-team games (an "Opponents:" sidebar line): your team's heads VS the other team's,
     * in a small panel at the top middle (where the boss bar sits). Eliminated players are grey.
     * Before the opponent is known only your team is shown.
     */
    private static void renderDuel(GuiGraphicsExtractor g, HudNetwork.Duel d) {
        if (d.mine().isEmpty()) return;
        ShapeMesh mesh = new ShapeMesh(g.guiWidth(), g.guiHeight());
        ShapeMesh overHeads = new ShapeMesh(g.guiWidth(), g.guiHeight());
        List<Runnable> heads = new ArrayList<>();
        List<Runnable> texts = new ArrayList<>();
        boolean vs = !d.theirs().isEmpty();
        int content = vs ? duelWidth(d) : sideWidth(d.mine());
        int w = content + 2 * 5, h = HEAD_CELL + 2 * 4 + 1;
        int x = (g.guiWidth() - w) / 2, y = STRIP_Y - 1;
        panel(mesh, x, y, w, h, PANEL);
        int top = y + 5;
        int hx = duelSide(mesh, overHeads, heads, g, d.mine(), d.myTeam(), x + 5, top);
        if (vs) {
            final int vsX = hx + 6;
            texts.add(() -> text(g, "VS", vsX, top + 1, MUTED));
            duelSide(mesh, overHeads, heads, g, d.theirs(), d.oppTeam(), vsX + width("VS") + 6, top);
        }
        g.guiRenderState.addGuiElement(mesh);
        heads.forEach(Runnable::run);
        g.guiRenderState.addGuiElement(overHeads);
        texts.forEach(Runnable::run);
    }

    // ------------------------------------------------------------------ sidebar

    private record Row(int kind, String a, String b, int color, HudNetwork.TeamRow team) {
        static final int INFO = 0, RULE = 1, TEAM = 2, STATS = 3, GAME = 4, TIMER = 5, LINE = 6, DUEL = 7;
    }

    static void renderSidebar(GuiGraphicsExtractor g) {
        HudNetwork.StatePayload s = HudState.state();
        if (s == null) return;

        // timer block: GAME · GAME n/8 / label ..... time / draining line
        String game = s.game().toUpperCase(Locale.ROOT);
        String round = s.gameNo() <= 0 || s.gameTotal() <= 0 ? "" : s.gameNo() + "/" + s.gameTotal();
        String label = s.timerLabel().toUpperCase(Locale.ROOT);
        int seconds = s.timerSeconds();
        String time = seconds >= 0 ? clock(seconds) : s.timerText();
        // gold, red (and blinking) in the last 10 seconds
        int timeColor = seconds >= 0 && seconds <= DANGER_S ? RED : GOLD;

        List<Row> rows = new ArrayList<>();
        if (!game.isEmpty() || !round.isEmpty()) rows.add(new Row(Row.GAME, game, round, 0, null));
        if (s.timerShown()) {
            rows.add(new Row(Row.TIMER, label, time, timeColor, null));
            if (seconds >= 0) rows.add(new Row(Row.LINE, "", "", timeColor, null));
        }
        if (!rows.isEmpty()) rows.add(new Row(Row.RULE, "", "", 0, null)); // timer | map / round
        int infoStart = rows.size();
        for (HudNetwork.Info in : s.info()) {
            int rgb = in.rgb() & 0xFFFFFF;
            int valueColor = rgb == 0xFFFFFF || rgb == 0xAAAAAA || rgb == 0x555555 ? WHITE : 0xFF000000 | rgb;
            rows.add(new Row(Row.INFO, in.label(), in.value(), valueColor, null));
        }
        if (rows.size() > infoStart) rows.add(new Row(Row.RULE, "", "", 0, null)); // map / round | teams

        // order teams by place; show 1st + the window around the viewer (datapack rule)
        HudNetwork.TeamRow[] byPlace = new HudNetwork.TeamRow[8];
        for (HudNetwork.TeamRow t : s.teams()) {
            if (t.place() >= 1 && t.place() <= 8) byPlace[t.place() - 1] = t;
        }
        int mine = -1;
        for (int p = 0; p < 8; p++) {
            if (byPlace[p] != null && byPlace[p].team() == s.viewerTeam()) mine = p;
        }
        for (int p : places(mine)) {
            if (byPlace[p] != null) rows.add(new Row(Row.TEAM, "", "", 0, byPlace[p]));
        }
        // your stats for this game, one per row, titled as in CustomTablist's gamestates.yml
        if (!s.stats().isEmpty() && s.viewerTeam() >= 0) {
            rows.add(new Row(Row.RULE, "", "", 0, null));
            for (HudNetwork.Stat st : s.stats()) rows.add(new Row(Row.STATS, st.label(), st.value(), WHITE, null));
        }

        // measure
        String title = sidebarTitle();
        int content = Math.max(SIDEBAR_MIN_CONTENT, width(title));
        int bodyH = 0;
        for (Row r : rows) {
            switch (r.kind()) {
                case Row.INFO -> content = Math.max(content, width(r.a()) + (r.a().isEmpty() ? 0 : 3) + width(r.b()));
                case Row.TEAM -> content = Math.max(content, 9 + 3 + 9 + 3 + width(TEAM_NAME[r.team().team()])
                        + 8 + width(Integer.toString(r.team().points())));
                case Row.STATS -> content = Math.max(content, width(r.a()) + 8 + width(r.b()));
                case Row.GAME -> content = Math.max(content, width(r.a())
                        + (r.a().isEmpty() || r.b().isEmpty() ? 0 : 4) + width(r.b()));
                case Row.TIMER -> content = Math.max(content, width(r.a()) + 8 + width(r.b()));
                case Row.DUEL -> content = Math.max(content, duelWidth(s.duel()));
                default -> { }
            }
            bodyH += r.kind() == Row.RULE ? RULE_H : r.kind() == Row.LINE ? LINE_H : r.kind() == Row.DUEL ? DUEL_H : ROW_H;
        }
        int w = content + 8 + 2;
        int h = 17 + bodyH + 3 + 1;
        int x = g.guiWidth() - 2 - w;
        int y = Math.max(2, Math.round(g.guiHeight() / 2f - h * 0.45f));

        ShapeMesh mesh = new ShapeMesh(g.guiWidth(), g.guiHeight());
        ShapeMesh overHeads = new ShapeMesh(g.guiWidth(), g.guiHeight());
        List<Runnable> heads = new ArrayList<>();
        List<Runnable> texts = new ArrayList<>();
        panel(mesh, x, y, w, h, PANEL);
        int tx = x + (w - width(title)) / 2;
        texts.add(() -> text(g, title, tx, y + 7, GOLD));

        int cx = x + 1 + 4, cy = y + 17;
        for (Row r : rows) {
            final int ry = cy;
            switch (r.kind()) {
                case Row.RULE -> {
                    mesh.rect(cx, ry + 3, cx + content, ry + 4, RULE);
                    cy += RULE_H;
                    continue;
                }
                case Row.LINE -> {
                    int ly = ry + 1;
                    mesh.rect(cx, ly, cx + content, ly + 2, LINE_TRACK);
                    float f = HudState.timerFraction();
                    if (f > 0f) {
                        mesh.rect(cx, ly + 2, cx + content * f, ly + 3, LINE_SHADOW);
                        mesh.rect(cx, ly, cx + content * f, ly + 2, r.color());
                    }
                    cy += LINE_H;
                    continue;
                }
                case Row.GAME -> {
                    texts.add(() -> text(g, r.a(), cx, ry + 1, WHITE));
                    int rx = cx + width(r.a());
                    if (!r.a().isEmpty() && !r.b().isEmpty()) rx += 4; // plain gap, no dot
                    final int roundX = rx;
                    texts.add(() -> text(g, r.b(), roundX, ry + 1, MUTED));
                }
                case Row.TIMER -> {
                    texts.add(() -> text(g, r.a(), cx, ry + 1, MUTED));
                    int c = r.color();
                    if (c == RED && (System.currentTimeMillis() / 500) % 2 == 1) c = withAlpha(c, 0.45f);
                    final int tc = c;
                    int tx2 = cx + content - width(r.b());
                    texts.add(() -> text(g, r.b(), tx2, ry + 1, tc));
                }
                case Row.DUEL -> {
                    HudNetwork.Duel d = s.duel();
                    int hx = cx + (content - duelWidth(d)) / 2;
                    hx = duelSide(mesh, overHeads, heads, g, d.mine(), d.myTeam(), hx, ry + 1);
                    final int vsX = hx + 6;
                    texts.add(() -> text(g, r.b(), vsX, ry + 2, MUTED));
                    duelSide(mesh, overHeads, heads, g, d.theirs(), d.oppTeam(), vsX + width(r.b()) + 6, ry + 1);
                    cy += DUEL_H;
                    continue;
                }
                case Row.INFO -> {
                    texts.add(() -> text(g, r.a(), cx, ry + 1, MUTED));
                    int vx = cx + width(r.a()) + (r.a().isEmpty() ? 0 : 3);
                    texts.add(() -> text(g, r.b(), vx, ry + 1, r.color()));
                }
                case Row.TEAM -> {
                    HudNetwork.TeamRow t = r.team();
                    if (t.team() == s.viewerTeam()) {
                        mesh.roundRect(cx - 2, ry, cx + content + 2, ry + 9, 2f, MINE); // 9 px, from the row's top
                    }
                    String rank = t.place() + ".";
                    texts.add(() -> text(g, rank, cx + 9 - width(rank), ry + 1, rankColor(t.place())));
                    teamIcon(mesh, t.team(), cx + 12, ry + 1, 9, t.out()); // sidebar: 1 px lower than elsewhere
                    int nameColor = t.out() ? GREYED : TEAM_TEXT[t.team()];
                    texts.add(() -> text(g, TEAM_NAME[t.team()], cx + 24, ry + 1, nameColor));
                    String pts = Integer.toString(t.points());
                    int px = cx + content - width(pts);
                    texts.add(() -> text(g, pts, px, ry + 1, GOLD));
                }
                case Row.STATS -> {
                    texts.add(() -> text(g, r.a(), cx, ry + 1, MUTED));
                    int vx = cx + content - width(r.b());
                    texts.add(() -> text(g, r.b(), vx, ry + 1, r.color()));
                }
                default -> { }
            }
            cy += ROW_H;
        }
        g.guiRenderState.addGuiElement(mesh);
        heads.forEach(Runnable::run);
        g.guiRenderState.addGuiElement(overHeads);
        texts.forEach(Runnable::run);
    }

    private static int sideWidth(List<HudNetwork.DuelPlayer> side) {
        return side.isEmpty() ? 0 : side.size() * HEAD_CELL + (side.size() - 1) * HEAD_GAP;
    }

    private static int duelWidth(HudNetwork.Duel d) {
        return sideWidth(d.mine()) + 6 + width("VS") + 6 + sideWidth(d.theirs());
    }

    /**
     * One side of the duel row: a head per player in a 1 px team-coloured frame. Eliminated
     * players get a grey frame and a greyed-out head. Returns the x just after the last head.
     */
    private static int duelSide(ShapeMesh mesh, ShapeMesh overHeads, List<Runnable> heads, GuiGraphicsExtractor g,
                                List<HudNetwork.DuelPlayer> side, int team, int x, int top) {
        for (int i = 0; i < side.size(); i++) {
            HudNetwork.DuelPlayer p = side.get(i);
            int fx = x + i * (HEAD_CELL + HEAD_GAP);
            mesh.rect(fx, top, fx + HEAD_CELL, top + HEAD_CELL, p.alive() ? TEAM_TEXT[team] : GREYED);
            mesh.rect(fx + 1, top + 1, fx + HEAD_CELL - 1, top + HEAD_CELL - 1, OUTLINE);
            final int hx = fx + 1, hy = top + 1;
            heads.add(() -> PlayerFaceExtractor.extractRenderState(g, skinOf(p.name()), hx, hy, HEAD,
                    p.alive() ? WHITE : HEAD_OUT_TINT));
            if (!p.alive()) overHeads.rect(hx, hy, hx + HEAD, hy + HEAD, 0x73505468);
        }
        return x + sideWidth(side);
    }

    private static PlayerSkin skinOf(String name) {
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfoIgnoreCase(name);
        return info != null ? info.getSkin() : DefaultPlayerSkin.getDefaultSkin();
    }

    /**
     * 0-based places under the title, the same rule as the datapack (gamepoints/team + first):
     * 1st always, then 2nd-4th if you are 1st or 2nd, 6th-8th if you are last, otherwise the
     * place above you, yours and the one below. Spectators see the top 4.
     */
    static int[] places(int mine) {
        if (mine < 0 || mine <= 1) return new int[]{0, 1, 2, 3};
        if (mine >= 7) return new int[]{0, 5, 6, 7};
        return new int[]{0, mine - 1, mine, mine + 1};
    }
}
