package github.daniellaur.dmgplus.client.hud;

import github.daniellaur.dmgplus.client.ShapeMesh;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static github.daniellaur.dmgplus.client.hud.HudStyle.*;

/**
 * The tab list, in the same layout CustomTablist uses today: event title, then all 8 teams two
 * per row in placement order (1|2, 3|4, ...) with their 4 players and each player's points, then
 * the spectators. One panel in the sidebar's style. (The game's stats live in the sidebar.)
 */
final class HudTab {

    private static final int W = 400;
    private static final int PAD = 10;
    private static final int COL_GAP = 20;

    private HudTab() {
    }

    static void render(GuiGraphicsExtractor g, HudNetwork.TabPayload tab) {
        int gw = g.guiWidth();
        int w = Math.min(W, gw - 8);
        int x = (gw - w) / 2;
        int y = 8;
        int inner = w - 2 - 2 * PAD;
        int colW = (inner - COL_GAP) / 2;
        int viewerTeam = -1;
        HudNetwork.StatePayload st = HudState.state();
        if (st != null) viewerTeam = st.viewerTeam();

        // heights
        int titleH = 3 + 8;
        int rows = (tab.teams().size() + 1) / 2;
        int teamH = 9 + 1 + 4 * 9;
        List<String> specLines = wrapSpectators(tab.spectators(), inner);
        int h = 1 + 3 + titleH + 3 + 1 + 3 + rows * teamH + Math.max(0, rows - 1) * 6
                + (specLines.isEmpty() ? 0 : 6 + 1 + 4 + specLines.size() * 9) + 6 + 1;

        g.nextStratum(); // above the sidebar, timer and their text
        ShapeMesh mesh = new ShapeMesh(gw, g.guiHeight());
        List<Runnable> texts = new ArrayList<>();
        panel(mesh, x, y, w, h, PANEL_TAB);

        // title, default size, centred
        int cy = y + 4 + 3;
        String title = tab.title();
        int titleX = x + (w - width(title)) / 2;
        final int ty = cy;
        texts.add(() -> text(g, title, titleX, ty, GOLD));
        cy += 8;

        cy += 3;
        mesh.rect(x + 1 + PAD, cy, x + w - 1 - PAD, cy + 1, RULE);
        cy += 1 + 3;

        // teams, two per row
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < 2; c++) {
                int idx = r * 2 + c;
                if (idx >= tab.teams().size()) break;
                int bx = x + 1 + PAD + c * (colW + COL_GAP);
                teamBlock(mesh, texts, g, tab.teams().get(idx), bx, cy, colW, viewerTeam);
            }
            cy += teamH + 6;
        }
        cy -= 6;

        if (!specLines.isEmpty()) {
            cy += 6;
            mesh.rect(x + 1 + PAD, cy, x + w - 1 - PAD, cy + 1, RULE);
            cy += 1 + 4;
            for (String line : specLines) {
                final int ly = cy;
                texts.add(() -> text(g, line, x + (w - width(line)) / 2, ly, MUTED));
                cy += 9;
            }
        }

        g.guiRenderState.addGuiElement(mesh);
        texts.forEach(Runnable::run);
    }

    private static void teamBlock(ShapeMesh mesh, List<Runnable> texts, GuiGraphicsExtractor g,
                                  HudNetwork.TabTeam t, int x, int y, int w, int viewerTeam) {
        if (t.team() == viewerTeam) {
            mesh.roundRect(x - 3, y, x + w + 3, y + 9, 2f, MINE); // the header row itself
        }
        String rank = t.place() + ".";
        texts.add(() -> text(g, rank, x + 10 - width(rank), y + 1, rankColor(t.place())));
        teamIcon(mesh, t.team(), x + 13, y + 1, 9, false); // 1 px lower than in the sidebar
        texts.add(() -> text(g, TEAM_NAME[t.team()], x + 25, y + 1, TEAM_TEXT[t.team()]));
        String pts = Integer.toString(t.points());
        texts.add(() -> text(g, pts, x + w - width(pts), y + 1, GOLD));

        int py = y + 10;
        for (int i = 0; i < 4; i++, py += 9) {
            if (i >= t.players().size()) continue;
            HudNetwork.TabPlayer p = t.players().get(i);
            int color = p.state() == 0 ? SILVER : withAlpha(SILVER, 0.45f);
            final int ly = py;
            // offline players are struck through, like the tablist today
            Component name = p.state() == 2
                    ? Component.literal(p.name()).withStyle(ChatFormatting.STRIKETHROUGH)
                    : Component.literal(p.name());
            texts.add(() -> g.text(font(), name, x + 25, ly, color, true));
            String playerPts = Integer.toString(p.points());
            int pc = p.state() == 0 ? MUTED : withAlpha(MUTED, 0.45f);
            texts.add(() -> text(g, playerPts, x + w - width(playerPts), ly, pc));
        }
    }

    private static List<String> wrapSpectators(List<String> names, int maxW) {
        List<String> lines = new ArrayList<>();
        if (names.isEmpty()) return lines;
        StringBuilder line = new StringBuilder("Spectators: ");
        boolean first = true;
        for (String n : names) {
            String add = (first ? "" : ", ") + n;
            if (!first && width(line + add) > maxW) {
                lines.add(line.append(',').toString());
                line = new StringBuilder(n);
            } else {
                line.append(add);
            }
            first = false;
        }
        lines.add(line.toString());
        return lines;
    }
}
