package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.TeamBoard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Live standings in a team game, drawn as a panel on the right of the canvas: every team's
 * average score (the server sends average x 10), best first, with bars relative to the leader.
 */
public final class TeamPanel {

    public static final float WIDTH = 78;
    /** Team games draw their scene in x = 0 .. PLAY_W. */
    public static final float PLAY_W = CANVAS_W - WIDTH;

    private TeamPanel() {
    }

    public static void render(Painter p, TeamBoard board) {
        float x = PLAY_W;
        Draw.rect(p, x, 0, WIDTH, CANVAS_H, 0xE0101018);
        Draw.rect(p, x, 0, 1, CANVAS_H, 0xFF000000);
        p.text("TEAM AVG", x + 6, 5, 0xFFFFAA00, true);

        List<TeamBoard.Standing> teams = new ArrayList<>(board.teams());
        teams.sort(Comparator.comparingInt(TeamBoard.Standing::progress).reversed());
        if (teams.isEmpty()) {
            p.text("...", x + 6, 20, 0xFFAAAAAA, false);
            return;
        }
        int best = Math.max(1, teams.get(0).progress());

        float top = 18;
        float rowH = Math.min(19, (CANVAS_H - top - 4) / teams.size());
        for (int i = 0; i < teams.size(); i++) {
            TeamBoard.Standing s = teams.get(i);
            float ry = top + i * rowH;
            int color = 0xFF000000 | s.color();
            if (s.mine()) {
                Draw.rect(p, x + 2, ry - 1, WIDTH - 4, rowH, 0x40FFFFFF);
            }
            Draw.icon(p, TeamBoard.wool(s.name()), x + 4, ry + 1, 10);
            float bx = x + 17;
            float bw = WIDTH - 22;
            float fraction = s.progress() / (float) best;
            Draw.rect(p, bx, ry + 2, bw, 5, 0xFF000000);
            Draw.rect(p, bx + 1, ry + 3, (bw - 2) * fraction, 3, color);
            String avg = String.format(Locale.ROOT, "%.1f", s.progress() / 10f);
            p.text((i + 1) + ".", bx, ry + 8.5f, 0xFFAAAAAA, false);
            p.text(avg, x + WIDTH - 5 - p.textWidth(avg), ry + 8.5f, s.mine() ? 0xFFFFFF55 : 0xFFFFFFFF, true);
        }
    }
}
