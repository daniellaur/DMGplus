package github.daniellaur.dmgplus.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fStack;

/**
 * Draws the Dan's Minigames "Crests" loading transition as a full-screen HUD overlay, drawn
 * last (on its own GUI stratum) so it also hides chat and every other HUD element while active.
 *
 * Eight team banners, each with its team crest, drop from a gold rod (middle ones first) and
 * cover the screen within 0.2 s. The DMG crown pops in front of them, and at the end the rod
 * lifts every banner away together to reveal the game. The whole thing lasts 5 seconds.
 *
 * Everything is drawn in code - banners, crests, the pixel-art team icons, the crown and the
 * vignette are all flat-coloured shapes built in a {@link ShapeMesh}; the team names use the
 * Minecraft font. There are no texture files.
 *
 * The animation is authored on a virtual 1920x1080 canvas in "draft time" (the timeline the
 * drafts were designed in). {@link #draftTime} maps real time onto it: the cover-in is squeezed
 * into the first 0.2 s, the middle plays at normal speed, a short hold follows, and the reveal
 * plays 2x slower than designed, so the banners finish lifting right at the 5 s mark. Banners stretch to fill the screen width; crests, the crown
 * and text use one uniform scale so they never look squashed on non-16:9 windows.
 */
public final class LoadingScreenRenderer {

    private static final Identifier LAYER_ID = Identifier.fromNamespaceAndPath("loadingscreen", "overlay");

    // ---- timing (seconds) ----
    private static final float TOTAL = 5.0f;       // real length of the whole transition
    private static final float IN_TIME = 0.2f;     // real time by which the screen is fully covered
    private static final float COVER = 0.5f;       // draft time at which the banners cover the screen
    private static final float HOLD_AT = 2.6f;     // draft time where the hold starts
    private static final float DRAFT_END = 3.6f;   // draft time where the banners have lifted away
    private static final float STRETCH = 2.0f;     // how much slower the reveal plays than designed
    private static final float MID = HOLD_AT - COVER;
    private static final float HOLD = TOTAL - IN_TIME - MID - (DRAFT_END - HOLD_AT) * STRETCH;

    // ---- layout (virtual 1920x1080 pixels) ----
    private static final float V_W = 1920f;
    private static final float V_H = 1080f;
    private static final float BW = 242f;            // banner width (240 + 1 px overlap each side)
    private static final float BL = 1240f;           // banner length
    private static final float BANNER_TOP = -40f;    // banner tops tuck under the rod
    private static final float CREST_Y = 280f;       // crest centre, measured from the banner top
    private static final float NAME_Y = 1005f;       // team name, measured from the banner top
    private static final float CROWN_Y = 600f;

    // ---- colours ----
    private static final int NAVY = 0xFF2F3A6F;
    private static final int NAVY_DEEP = 0xFF232C5D;
    private static final int INK = 0xFF182048;
    private static final int OUTLINE = 0xFF121428;
    private static final int GOLD = 0xFFF8E45C;
    private static final int GOLD_SHADE = 0xFFECD04A;
    private static final int PINK = 0xFFF080B8;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int HIGHLIGHT = 0x0FFFFFFF;
    private static final int CHEVRON_SHADOW = 0x38000000;
    private static final int NAME_COLOR = 0x99FFFFFF;
    private static final int VIGNETTE_RGB = 0x060820;

    private static final int TEAMS = 8;
    // Drop order: banner i lands as the RANK[i]-th one (middle banners first).
    private static final int[] RANK = {6, 4, 2, 0, 1, 3, 5, 7};
    private static final int[] TEAM_COLOR = {
            0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF84CC16, 0xFF15803D, 0xFF3B82F6, 0xFFA855F7, 0xFFD946EF};
    private static final String[] TEAM_NAME = {
            "ROOSTERS", "ORANGUTANS", "YABBIES", "LIZARDS", "GATORS", "BUTTERFLIES", "PANTHERS", "PIGS"};

    /** A team's 16x16 pixel-art icon: a palette and one string per row ('.' = transparent, digit = palette index). */
    private record TeamIcon(int[] palette, String... rows) {
    }

    private static final TeamIcon[] ICONS = {
            // red_roosters
            new TeamIcon(new int[]{0xFF3F0004, 0xFFEB3F3C, 0xFFB90000, 0xFFFF6964},
                    "....00..........",
                    "...01100........",
                    "..0122210.......",
                    "..0221310.......",
                    "..0110130...00..",
                    ".012303310.0130.",
                    "..0133333101330.",
                    ".01131333303300.",
                    ".01131333303300.",
                    ".01313133333030.",
                    ".02112313131110.",
                    "..011323131220..",
                    "..021112222220..",
                    "...0021212220...",
                    ".....0102010....",
                    "....000.000....."),
            // orange_orangutans
            new TeamIcon(new int[]{0xFF240B00, 0xFFEC802A, 0xFFBF6A26, 0xFF63594B, 0xFFA99A86, 0xFF7C6F62, 0xFFFFD1B8, 0xFF81310D},
                    "....00000000....",
                    "...0121221110...",
                    "..012122222210..",
                    ".01232323232210.",
                    ".02244433444210.",
                    ".01450055004420.",
                    ".02330633603320.",
                    ".02533333335520.",
                    "0025550550555200",
                    "0225534004355220",
                    "0725344004435270",
                    ".02304400440520.",
                    ".02350000005320.",
                    ".07733555533370.",
                    "..077777777770..",
                    "...0000000000..."),
            // yellow_yabbies
            new TeamIcon(new int[]{0xFF2B2200, 0xFFEFB608, 0xFFD08300},
                    "....00....00.....",
                    "...0110..0110....",
                    "..01100..00110...",
                    ".01110100101110..",
                    ".01111000011110..",
                    "..011001110110...",
                    "..020011111020...",
                    ".000111110110....",
                    "01100111111000...",
                    ".00102111121110..",
                    ".0100122220000...",
                    "01002211101110...",
                    ".00211220.00010..",
                    "..012210.00.010..",
                    "...01120010..0...",
                    "....011110.......",
                    ".....0000........"),
            // lime_lizards
            new TeamIcon(new int[]{0xFF131E00, 0xFF94ED00, 0xFF2A5400, 0xFF5C8A00, 0xFF346800, 0xFFFFFFFF, 0xFF86BE00},
                    "................",
                    "...000...0000...",
                    "..011100001110..",
                    ".01221333312210.",
                    ".04521633612540.",
                    ".04441666614440.",
                    "..044116611440..",
                    "..016141141610..",
                    "..011111111110..",
                    ".00122444422100.",
                    ".06122433422160.",
                    ".03642233224630.",
                    "..036423324630..",
                    "...0364444630...",
                    "....03111130....",
                    ".....000000....."),
            // green_gators
            new TeamIcon(new int[]{0xFF001902, 0xFF12860D, 0xFF025107, 0xFFE5FFE3, 0xFF003F05},
                    "....00......000..",
                    "...0100....00110.",
                    "...021200000120..",
                    "...0021112112120.",
                    "...03011211002120",
                    "...03001110302110",
                    "...00302200301110",
                    ".0002221122211110",
                    "02021100111122110",
                    "01111111111000210",
                    ".0000000000000110",
                    "00330443330440110",
                    "04344344344300210",
                    "04443334443002110",
                    "0000000000002210.",
                    ".02111111112110..",
                    "..000000000000..."),
            // blue_butterflies
            new TeamIcon(new int[]{0xFF110021, 0xFF0021AB, 0xFF0054FF, 0xFF000949, 0xFF1C80FF},
                    "................",
                    "00............00",
                    "010.........0010",
                    "0110.......01110",
                    "01210......02210",
                    ".01210....01210.",
                    ".012210..002210.",
                    ".01222300322110.",
                    "..033332333330..",
                    "..022212312210..",
                    ".01244223442210.",
                    ".01444200444210.",
                    ".024440..044410.",
                    ".014410..014110.",
                    "..0110....0110..",
                    "...00......00..."),
            // purple_panthers
            new TeamIcon(new int[]{0xFF110021, 0xFF580096, 0xFF2D004D, 0xFF8000D6, 0xFFC9BAD3},
                    "..00........00..",
                    ".01100000000110.",
                    ".02133333333120.",
                    ".01333333333310.",
                    ".01111333311110.",
                    ".01224133142210.",
                    ".03322211222330.",
                    ".03331122113330.",
                    ".01333133133310.",
                    "..013133331310..",
                    "..013322223310..",
                    "..033332233330..",
                    "..013331133310..",
                    "..013311113310..",
                    "...0113331110...",
                    "....00000000...."),
            // pink_pigs
            new TeamIcon(new int[]{0xFF37003A, 0xFF5F0063, 0xFFFF1EE6, 0xFFD400C3, 0xFFFFFFFF},
                    "................",
                    ".0000......0000.",
                    ".01220....02210.",
                    ".011330..033110.",
                    ".01133200233110.",
                    ".03322200222330.",
                    "..014322223410..",
                    "..011322223110..",
                    "..022233332220..",
                    ".02223333332220.",
                    ".03233133133230.",
                    ".03231133113230.",
                    ".03333333333330.",
                    "..033222222330..",
                    "...0332222330...",
                    "....00000000....")
    };

    // ---- crown geometry (crown units; the base of the band sits at y = 154) ----
    private static final float[] CROWN_BODY = crownBody();
    private static final float[][] CROWN_LOBES = {{-158, -66, 28}, {158, -66, 28}, {0, -128, 32}, {-36, -96, 30}, {36, -96, 30}};
    private static final float[][] RAYS = {{0, -192, 0, -252}, {-120, -156, -160, -200}, {120, -156, 160, -200}};

    private static volatile long startMillis = -1;

    private LoadingScreenRenderer() {
    }

    public static void show() {
        startMillis = System.currentTimeMillis();
    }

    public static void hide() {
        startMillis = -1;
    }

    /** Whether the loading screen is currently covering the player's view. */
    public static boolean isShowing() {
        return startMillis >= 0;
    }

    public static void register() {
        HudElementRegistry.addLast(LAYER_ID, LoadingScreenRenderer::render);
    }

    /** ARGB colour of team 0-7 (red ... pink), as used on the banners. */
    public static int teamColor(int team) {
        return TEAM_COLOR[team];
    }

    /** Draws team 0-7's pixel-art icon centred on (0, 0), {@code scale} units per icon pixel. */
    public static void drawTeamIcon(ShapeMesh mesh, int team, float scale) {
        drawIcon(mesh, ICONS[team], scale, c -> c);
    }

    /** Same, with every palette colour passed through {@code recolor} (e.g. greyed out or faded). */
    public static void drawTeamIcon(ShapeMesh mesh, int team, float scale, java.util.function.IntUnaryOperator recolor) {
        drawIcon(mesh, ICONS[team], scale, recolor);
    }

    /** Width and height of team 0-7's icon in icon pixels. */
    public static int teamIconWidth(int team) {
        return ICONS[team].rows()[0].length();
    }

    public static int teamIconHeight(int team) {
        return ICONS[team].rows().length;
    }

    private static void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        long start = startMillis;
        if (start < 0) {
            return;
        }
        float real = (System.currentTimeMillis() - start) / 1000f;
        if (real >= TOTAL) {
            hide();
            return;
        }

        float t = draftTime(real);
        float tv = t < HOLD_AT ? t : (t < HOLD_AT + HOLD ? HOLD_AT : t - HOLD);

        int gw = context.guiWidth();
        int gh = context.guiHeight();
        float vx = gw / V_W;
        float vy = gh / V_H;
        float uni = Math.min(vx, vy);

        // Start a fresh stratum so nothing drawn earlier this frame (chat text included) shows through.
        context.guiRenderState.nextStratum();

        // Elements stack in the order they are submitted, so: banners, then the team names over
        // them, then the rod, vignette and crown over everything.
        float lift = inBack(prog(tv, 3.08f, 0.5f), 1.4f) * (BL + 120);
        ShapeMesh back = new ShapeMesh(gw, gh);
        drawBanners(back, t, lift, gw, vy, uni);
        context.guiRenderState.addGuiElement(back);
        drawNames(context, t, lift, gw, vy, uni);

        ShapeMesh front = new ShapeMesh(gw, gh);
        drawRod(front, outCubic(prog(t, 0f, 0.25f)), lift, vx, vy);
        float vignette = Math.min(prog(t, 0.3f, 0.4f), 1f - prog(tv, 3.08f, 0.5f)) * 0.6f;
        if (vignette > 0f) {
            Matrix3x2fStack pose = front.pose();
            pose.pushMatrix();
            pose.scale(vx, vy);
            front.gradientRing(V_W / 2, V_H / 2, 320f, 1180f, VIGNETTE_RGB, withAlpha(VIGNETTE_RGB, 0.62f * vignette));
            pose.popMatrix();
        }
        drawCrown(front, t, tv, vx, vy, uni);
        context.guiRenderState.addGuiElement(front);
    }

    /** Real seconds -> draft seconds: squeeze the cover-in, play the middle 1:1, hold, slow the reveal. */
    private static float draftTime(float real) {
        if (real < IN_TIME) {
            return real / IN_TIME * COVER;
        }
        if (real < IN_TIME + MID) {
            return COVER + (real - IN_TIME);
        }
        if (real < IN_TIME + MID + HOLD) {
            return HOLD_AT + (real - IN_TIME - MID);
        }
        return HOLD_AT + HOLD + (real - IN_TIME - MID - HOLD) / STRETCH;
    }

    /** Top edge of banner i in virtual pixels, or NaN while it is not on screen. */
    private static float bannerTop(int i, float t, float lift) {
        float in = outBack(prog(t, RANK[i] * 0.035f, 0.32f), 1.2f);
        if (in <= 0f) {
            return Float.NaN;
        }
        float top = -(1f - in) * BL - lift + BANNER_TOP;
        return top + BL < 0f ? Float.NaN : top;
    }

    private static float bannerSway(int i, float t) {
        return sway(t, RANK[i] * 0.035f + 0.25f);
    }

    private static void drawBanners(ShapeMesh mesh, float t, float lift, int gw, float vy, float uni) {
        Matrix3x2fStack pose = mesh.pose();
        float slot = gw / (float) TEAMS;
        for (int i = 0; i < TEAMS; i++) {
            float top = bannerTop(i, t, lift);
            if (Float.isNaN(top)) {
                continue;
            }
            pose.pushMatrix();
            pose.translate(slot * i + slot / 2f, top * vy);
            pose.rotate(bannerSway(i, t));

            // Cloth: stretched to fill the slot horizontally, scaled with the screen height vertically.
            pose.pushMatrix();
            pose.scale(slot / 240f, vy);
            pose.translate(-BW / 2, 0f);
            drawCloth(mesh, i);
            pose.popMatrix();

            // Crest: team-coloured ring around a dark disc, then the pixel-art team icon scaled up 8x.
            pose.pushMatrix();
            pose.translate(0f, CREST_Y * vy);
            pose.scale(uni);
            mesh.disc(0f, 0f, 96f, TEAM_COLOR[i]);
            mesh.disc(0f, 0f, 88f, INK);
            drawIcon(mesh, ICONS[i], 8f);
            pose.popMatrix();

            pose.popMatrix();
        }
    }

    /**
     * Team names near the bottom of each banner, in the Minecraft font. Every name uses the same
     * size (the largest that still fits the longest name in its slot) and is centred on the banner
     * at sub-pixel precision, without the drop shadow that would shift it right and down.
     */
    private static void drawNames(GuiGraphicsExtractor context, float t, float lift, int gw, float vy, float uni) {
        Font font = Minecraft.getInstance().font;
        Matrix3x2fStack pose = context.pose();
        float slot = gw / (float) TEAMS;
        int widest = 1;
        for (String name : TEAM_NAME) {
            widest = Math.max(widest, font.width(name) - 1);
        }
        float textScale = Math.min(30f / 9f * uni, slot * 0.8f / widest);
        for (int i = 0; i < TEAMS; i++) {
            float top = bannerTop(i, t, lift);
            if (Float.isNaN(top)) {
                continue;
            }
            String name = TEAM_NAME[i];
            // font.width counts one empty pixel column after the last letter; leave it out so the ink is centred.
            float inkWidth = font.width(name) - 1;
            pose.pushMatrix();
            pose.translate(slot * i + slot / 2f, top * vy);
            pose.rotate(bannerSway(i, t));
            pose.translate(0f, NAME_Y * vy);
            pose.scale(textScale);
            pose.translate(-inkWidth / 2f, -3.5f); // capitals are 7 pixels tall
            context.text(font, name, 0, 0, NAME_COLOR, false);
            pose.popMatrix();
        }
    }

    private static void drawCloth(ShapeMesh m, int i) {
        float w = BW, l = BL, mid = BW / 2;
        int body = i % 2 == 0 ? NAVY : NAVY_DEEP;
        int team = TEAM_COLOR[i];
        // body with a V notch cut into the bottom
        m.rect(0f, 0f, w, l - 70f, body);
        m.tri(0f, l - 70f, mid, l - 70f, 0f, l, body);
        m.tri(mid, l - 70f, w, l - 70f, w, l, body);
        m.rect(16f, 0f, 22f, l - 110f, HIGHLIGHT);
        // team chevron under the rod, with a soft shadow below it
        m.rect(0f, 50f, w, 120f, team);
        m.tri(0f, 120f, w, 120f, mid, 162f, team);
        m.quad(0f, 120f, mid, 162f, mid, 176f, 0f, 134f, CHEVRON_SHADOW);
        m.quad(mid, 162f, w, 120f, w, 134f, mid, 176f, CHEVRON_SHADOW);
        // team-coloured tip (only visible while the banner is dropping)
        m.quad(0f, l - 40f, mid, l - 110f, mid, l - 70f, 0f, l, team);
        m.quad(mid, l - 110f, w, l - 40f, w, l, mid, l - 70f, team);
    }

    private static void drawIcon(ShapeMesh m, TeamIcon icon, float scale) {
        drawIcon(m, icon, scale, c -> c);
    }

    private static void drawIcon(ShapeMesh m, TeamIcon icon, float scale, java.util.function.IntUnaryOperator recolor) {
        int h = icon.rows().length;
        int w = icon.rows()[0].length();
        float x0 = -w * scale / 2f, y0 = -h * scale / 2f;
        for (int y = 0; y < h; y++) {
            String row = icon.rows()[y];
            int x = 0;
            while (x < w) {
                char c = row.charAt(x);
                int run = 1;
                while (x + run < w && row.charAt(x + run) == c) {
                    run++;
                }
                if (c != '.') {
                    m.rect(x0 + x * scale, y0 + y * scale, x0 + (x + run) * scale, y0 + (y + 1) * scale,
                            recolor.applyAsInt(icon.palette()[c - '0']));
                }
                x += run;
            }
        }
    }

    private static void drawRod(ShapeMesh m, float width, float lift, float vx, float vy) {
        if (width <= 0f) {
            return;
        }
        float half = V_W * width / 2f;
        Matrix3x2fStack pose = m.pose();
        pose.pushMatrix();
        pose.scale(vx, vy);
        m.rect(V_W / 2 - half - 10f, -lift, V_W / 2 + half + 10f, -lift + 36f, OUTLINE);
        m.rect(V_W / 2 - half, -lift, V_W / 2 + half, -lift + 26f, GOLD);
        pose.popMatrix();
    }

    private static void drawCrown(ShapeMesh m, float t, float tv, float vx, float vy, float uni) {
        float pop = prog(t, 0.62f, 0.42f);
        float exit = prog(tv, 3.0f, 0.26f);
        float s = pop > 0f ? outBack(pop, 2.1f) : 0f;
        s *= 1f - inBack(exit, 2.2f);
        if (t > 1.22f) {
            s *= 1f + 0.012f * (float) Math.sin((t - 1.22f) * 3.2f);
        }
        if (s <= 0.002f) {
            return;
        }
        float raysOut = 1f - prog(tv, 2.95f, 0.12f);
        float sparkle = (float) Math.sin(Math.PI * prog(t, 1.42f, 0.45f));

        Matrix3x2fStack pose = m.pose();
        pose.pushMatrix();
        pose.translate(V_W / 2 * vx, (CROWN_Y - 30f * outCubic(exit)) * vy);
        pose.scale(uni);
        // Scale around the bottom of the band so the crown pops up off its base.
        pose.translate(0f, 154f * s);
        pose.scale(s);
        pose.translate(0f, -154f);

        for (int i = 0; i < RAYS.length; i++) {
            float k = Math.min(1.3f, outBack(prog(t, 0.8f + i * 0.07f, 0.3f), 2f) * raysOut);
            if (k > 0.01f) {
                float[] r = RAYS[i];
                m.line(r[0], r[1], lerp(r[0], r[2], k), lerp(r[1], r[3], k), 18f, OUTLINE);
            }
        }

        // Thick dark outline: every crown part grown by 20 units...
        m.stroke(CROWN_BODY, 40f, OUTLINE);
        m.fan(CROWN_BODY, 0f, 50f, OUTLINE);
        for (float[] c : CROWN_LOBES) {
            m.disc(c[0], c[1], c[2] + 20f, OUTLINE);
        }
        m.roundRect(-44f, -130f, 44f, -30f, 20f, OUTLINE);
        m.roundRect(-170f, 42f, 170f, 174f, 44f, OUTLINE);
        // ...then the gold parts on top.
        m.fan(CROWN_BODY, 0f, 50f, GOLD);
        for (float[] c : CROWN_LOBES) {
            m.disc(c[0], c[1], c[2], GOLD);
        }
        m.rect(-24f, -110f, 24f, -50f, GOLD);
        m.roundRect(-150f, 62f, 150f, 154f, 24f, GOLD);
        m.quad(-161.6f, 34f, -151.9f, 64f, 151.9f, 64f, 161.6f, 34f, GOLD_SHADE);

        // band lines, dot and the pink gem
        m.line(-178f, 62f, 178f, 62f, 16f, OUTLINE);
        m.line(-116f, 110f, -30f, 110f, 16f, OUTLINE);
        m.line(30f, 110f, 116f, 110f, 16f, OUTLINE);
        m.disc(0f, 110f, 9f, OUTLINE);
        m.disc(0f, 4f, 35f, OUTLINE);
        m.disc(0f, 4f, 21f, PINK);

        if (sparkle > 0.01f) {
            m.fan(star(16f, -10f, 32f * sparkle, sparkle * 2f), 16f, -10f, WHITE);
        }
        pose.popMatrix();
    }

    /** The main crown outline: two straight sides and a scalloped top, as x,y pairs. */
    private static float[] crownBody() {
        java.util.List<float[]> p = new java.util.ArrayList<>();
        p.add(new float[]{-150, 70});
        p.add(new float[]{-205, -100});
        curve(p, -205, -100, -120, -20, -40, -60);
        p.add(new float[]{40, -60});
        curve(p, 40, -60, 120, -20, 205, -100);
        p.add(new float[]{150, 70});
        float[] out = new float[p.size() * 2];
        for (int i = 0; i < p.size(); i++) {
            out[i * 2] = p.get(i)[0];
            out[i * 2 + 1] = p.get(i)[1];
        }
        return out;
    }

    private static void curve(java.util.List<float[]> p, float x0, float y0, float cx, float cy, float x1, float y1) {
        int steps = 12;
        for (int i = 1; i <= steps; i++) {
            float u = i / (float) steps, a = (1 - u) * (1 - u), b = 2 * u * (1 - u), c = u * u;
            p.add(new float[]{a * x0 + b * cx + c * x1, a * y0 + b * cy + c * y1});
        }
    }

    private static float[] star(float cx, float cy, float r, float rot) {
        float[] pts = new float[16];
        for (int i = 0; i < 8; i++) {
            float rr = i % 2 == 1 ? r * 0.3f : r;
            double a = i * Math.PI / 4 + rot;
            pts[i * 2] = cx + (float) Math.cos(a) * rr;
            pts[i * 2 + 1] = cy + (float) Math.sin(a) * rr;
        }
        return pts;
    }

    // ---- easing helpers (match the drafts) ----

    private static float prog(float t, float start, float duration) {
        return clamp01((t - start) / duration);
    }

    private static float clamp01(float x) {
        return Math.max(0f, Math.min(1f, x));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float outCubic(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    private static float outBack(float t, float s) {
        if (t <= 0f) {
            return 0f;
        }
        float u = t - 1f;
        return 1f + (s + 1f) * u * u * u + s * u * u;
    }

    private static float inBack(float t, float s) {
        return (s + 1f) * t * t * t - s * t * t;
    }

    /** Damped swing after a banner lands. */
    private static float sway(float t, float land) {
        if (t <= land || t >= land + 1.6f) {
            return 0f;
        }
        float d = t - land;
        return 0.03f * (float) Math.exp(-5f * d) * (float) Math.sin(d * 14f);
    }

    private static int withAlpha(int rgb, float a) {
        return (Math.round(clamp01(a) * 255f) << 24) | (rgb & 0xFFFFFF);
    }
}
