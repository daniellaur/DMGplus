import github.daniellaur.dmgplus.client.screen.EventPage;
import github.daniellaur.dmgplus.client.screen.EventPage.Kind;
import github.daniellaur.dmgplus.client.screen.EventPage.Line;
import github.daniellaur.dmgplus.client.screen.EventScreenView;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * The full-screen event intro / outro pages (Block Dash as the example), at 1280x720 (GUI scale 3)
 * and 1920x1080 (GUI scale 4). PNGs in out/EventScreen/.
 */
public class EventScreenPreview {

    static final int WHITE = 0xFFFFFF, LIGHT = 0xD6DCEE;
    static final String GAME = "Block Dash", TAG = "GAME 3/8  •  1.5x POINTS";

    static EventPage page(Kind kind, String title, int number, int step, String timer, int seconds, List<Line> lines) {
        return new EventPage(kind, GAME, TAG, title, number, step, 5, timer, seconds, lines);
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int[][] sizes = {{427, 240, 3}, {480, 270, 4}};
        String[] tags = {"720p", "1080p"};

        EventPage[] pages = {
                page(Kind.TITLE, "", 0, 0, "Starts in", 70, List.of(
                        Line.text("Dodge the walls and be the last one standing on the platform!", LIGHT))),
                page(Kind.TEXT, "Welcome to Block Dash!", 0, 1, "Starts in", 60, List.of(
                        Line.text("Dodge the walls and be the last one standing on the platform!", WHITE))),
                page(Kind.TEXT, "Block Dash:", 0, 2, "Starts in", 50, List.of(
                        Line.bullet("All players start together on one small platform.", WHITE),
                        Line.bullet("Walls move in from the front, sweeping toward the edge.", WHITE),
                        Line.bullet("Jump through the gaps to avoid getting pushed off.", WHITE))),
                page(Kind.TEXT, "Block Dash:", 0, 4, "Starts in", 30, List.of(
                        Line.bullet("3 rounds will be played in total.", WHITE),
                        Line.bullet("Outliving another player earns you 4 points.", WHITE),
                        Line.bullet("Finishing a round awards bonus points based on your placement.", WHITE),
                        Line.bullet("for more on scoring visit www.dansminigames.net", LIGHT))),
                page(Kind.TEXT, "Block Dash will start soon!", 0, 5, "Starts in", 20, List.of(
                        Line.text("...and remember, don't die...", LIGHT))),
                page(Kind.COUNTDOWN, "", 7, 0, "", 0, List.of()),
                page(Kind.COUNTDOWN, "", 2, 0, "", 0, List.of()),
                page(Kind.GAME_OVER, "", 0, 0, "", 0, List.of()),
                page(Kind.EARNED, "You earned:", 124, 0, "Lobby in", 54, List.of(
                        Line.text("points this game", WHITE),
                        Line.text("You placed 4th of 28 players.", LIGHT))),
                page(Kind.LIST, "Top 8 players in Block Dash:", 0, 0, "Lobby in", 46, List.of(
                        Line.row(1, 5, "Kxpow", WHITE, "212", false),
                        Line.row(2, 0, "Steve", WHITE, "198", false),
                        Line.row(3, 3, "Alex", WHITE, "171", false),
                        Line.row(4, 2, "Notch", WHITE, "150", false),
                        Line.row(5, 6, "Jeb_", WHITE, "120", false),
                        Line.row(6, 1, "Dinnerbone", WHITE, "118", false),
                        Line.row(7, 7, "Grumm", WHITE, "104", false),
                        Line.row(8, 4, "Herobrine", WHITE, "99", false),
                        Line.row(14, 0, "Daniel", WHITE, "62", true))),
                page(Kind.LIST, "Top teams in Block Dash: (1.5x)", 0, 0, "Lobby in", 26, List.of(
                        Line.row(1, 5, "Blue Butterflies", 0x5555FF, "612", false),
                        Line.row(2, 0, "Red Roosters", 0xFF5555, "588", true),
                        Line.row(3, 3, "Lime Lizards", 0x55FF55, "540", false),
                        Line.row(4, 6, "Purple Panthers", 0xAA00AA, "498", false),
                        Line.row(5, 1, "Orange Orangutans", 0xFFAA00, "450", false),
                        Line.row(6, 2, "Yellow Yabbies", 0xFFFF55, "432", false),
                        Line.row(7, 7, "Pink Pigs", 0xFF55FF, "401", false),
                        Line.row(8, 4, "Green Gators", 0x00AA00, "377", false))),
        };
        String[] names = {"01_title", "02_welcome", "03_rules", "04_scoring", "05_soon", "06_countdown7",
                "07_countdown2", "08_gameover", "09_earned", "10_top8", "11_teams"};

        for (int s = 0; s < sizes.length; s++) {
            for (int i = 0; i < pages.length; i++) {
                render(pages[i], 3f, sizes[s][0], sizes[s][1], sizes[s][2], names[i] + "_" + tags[s]);
            }
        }
        // The standings: old order, points counting up, sliding to the new places, arrows.
        EventPage standings = new EventPage(Kind.STANDINGS, GAME, TAG, "The current event standings:", 0, 0, 0, "Lobby in", 18, List.of(
                Line.standing(1, 5, "Blue Butterflies", 0x5555FF, 4622, false, 3, 3710),
                Line.standing(2, 0, "Red Roosters", 0xFF5555, 4420, true, 1, 4120),
                Line.standing(3, 6, "Purple Panthers", 0xAA00AA, 4350, false, 4, 3500),
                Line.standing(4, 3, "Lime Lizards", 0x55FF55, 4230, false, 2, 3980),
                Line.standing(5, 2, "Yellow Yabbies", 0xFFFF55, 3620, false, 6, 3200),
                Line.standing(6, 7, "Pink Pigs", 0xFF55FF, 3550, false, 7, 3050),
                Line.standing(7, 1, "Orange Orangutans", 0xFFAA00, 3480, false, 5, 3380),
                Line.standing(8, 4, "Green Gators", 0x00AA00, 3020, false, 8, 2900)));
        float[] times = {1.2f, 2.2f, 3.0f, 3.6f, 5.0f};
        for (int i = 0; i < times.length; i++) render(standings, times[i], 427, 240, 3, "12_standings_" + i + "_t" + times[i]);
        java.io.File frames = new java.io.File(Harness.OUT, "standings_frames");
        frames.mkdirs();
        for (int f = 0; f <= 110; f++) {
            renderTo(standings, f / 20f, 427, 240, 2, new java.io.File(frames, String.format("f%03d.png", f)));
        }

        // The players' event standings: the top 8 before this game, Herobrine and Grumm drop out,
        // Kxpow and Notch come in, and you (Daniel) climb from 15th to 11th below the gap.
        EventPage players = new EventPage(Kind.STANDINGS, GAME, TAG, "Top 8 players of the event:", 0, 0, 0, "Lobby in", 34, List.of(
                Line.standing(1, 3, "Alex", WHITE, 1410, false, 1, 1240),
                Line.standing(2, 5, "Kxpow", WHITE, 1388, false, 10, 1080),
                Line.standing(3, 0, "Steve", WHITE, 1370, false, 2, 1185),
                Line.standing(4, 2, "Notch", WHITE, 1302, false, 9, 1081),
                Line.standing(5, 6, "Jeb_", WHITE, 1290, false, 3, 1160),
                Line.standing(6, 1, "Dinnerbone", WHITE, 1250, false, 4, 1150),
                Line.standing(7, 6, "Ana", WHITE, 1190, false, 5, 1140),
                Line.standing(8, 2, "Pim", WHITE, 1180, false, 6, 1120),
                Line.standing(9, 7, "Grumm", WHITE, 1130, false, 7, 1110),
                Line.standing(10, 4, "Herobrine", WHITE, 1120, false, 8, 1100),
                Line.standing(11, 0, "Daniel", WHITE, 1040, true, 15, 970)));
        float[] ptimes = {1.0f, 2.6f, 3.5f, 3.8f, 5.0f};
        for (int i = 0; i < ptimes.length; i++) render(players, ptimes[i], 427, 240, 3, "13_players_" + i + "_t" + ptimes[i]);
        java.io.File pframes = new java.io.File(Harness.OUT, "players_frames");
        pframes.mkdirs();
        for (int f = 0; f <= 110; f++) {
            renderTo(players, f / 20f, 427, 240, 2, new java.io.File(pframes, String.format("f%03d.png", f)));
        }

        // The card sliding in, and lines appearing, for a feel of the motion.
        render(pages[2], 0.15f, 427, 240, 3, "anim_rules_t0.15");
        render(pages[6], 0.05f, 427, 240, 3, "anim_countdown_t0.05");
        System.out.println("written to " + Harness.OUT);
    }

    static void render(EventPage page, float t, int w, int h, int scale, String name) throws Exception {
        renderTo(page, t, w, h, scale, new File(Harness.OUT, name + ".png"));
    }

    static void renderTo(EventPage page, float t, int w, int h, int scale, File file) throws Exception {
        BufferedImage img = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(scale, scale);
        Harness.J2DPainter p = new Harness.J2DPainter(g);
        p.base = g.getTransform();
        EventScreenView.render(p, w, h, scale, page, t, t);
        g.dispose();
        ImageIO.write(img, "png", file);
    }
}
