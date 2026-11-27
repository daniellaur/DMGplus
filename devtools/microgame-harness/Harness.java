import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;
import github.daniellaur.dmgplus.client.screen.EventPage;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Dev tool, not part of the mod: renders the real microgame code to PNGs (with the real
 * vanilla textures, read from Loom's cached Minecraft jar) and runs balance bots.
 * See README.md next to this file for how to run it.
 */
public class Harness {

    // ---------------------------------------------------------------- textures

    static ZipFile mcJar;
    /** The DMG resource pack (env DMG_PACK, or the newest zip in ../../resourcepack/dist), if found. */
    static ZipFile packZip;
    static PackFont packFont;
    static String skinPath = "entity/player/wide/steve";
    static final Map<String, BufferedImage> TEXTURES = new HashMap<>();
    static final Map<String, BufferedImage> TINTED = new HashMap<>();

    static BufferedImage texture(String path) {
        return TEXTURES.computeIfAbsent(path, p -> {
            String id = p.equals(Painter.SKIN) ? skinPath : p;
            String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : "minecraft";
            String name = "assets/" + ns + "/textures/" + id.substring(id.indexOf(':') + 1) + ".png";
            ZipFile source = packZip != null && packZip.getEntry(name) != null ? packZip : mcJar;
            ZipEntry entry = source.getEntry(name);
            if (entry == null) {
                System.out.println("  missing texture: " + name);
                return magenta();
            }
            try (InputStream in = source.getInputStream(entry)) {
                BufferedImage raw = ImageIO.read(in);
                BufferedImage img = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
                img.getGraphics().drawImage(raw, 0, 0, null);
                return img;
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    static BufferedImage magenta() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) img.setRGB(x, y, ((x / 8 + y / 8) % 2 == 0) ? 0xFFFF00FF : 0xFF000000);
        return img;
    }

    static BufferedImage tinted(String path, int argb) {
        if (argb == 0xFFFFFFFF) return texture(path);
        return TINTED.computeIfAbsent(path + "#" + Integer.toHexString(argb), k -> {
            BufferedImage src = texture(path);
            BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            int ta = argb >>> 24, tr = (argb >> 16) & 255, tg = (argb >> 8) & 255, tb = argb & 255;
            for (int y = 0; y < src.getHeight(); y++) {
                for (int x = 0; x < src.getWidth(); x++) {
                    int c = src.getRGB(x, y);
                    int a = (c >>> 24) * ta / 255, r = ((c >> 16) & 255) * tr / 255, g = ((c >> 8) & 255) * tg / 255, b = (c & 255) * tb / 255;
                    out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
                }
            }
            return out;
        });
    }

    // ---------------------------------------------------------------- Java2D painter

    static final class J2DPainter implements Painter {
        final Graphics2D g;
        final Deque<AffineTransform> stack = new ArrayDeque<>();
        AffineTransform base = new AffineTransform();

        J2DPainter(Graphics2D g) {
            this.g = g;
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        }

        public void fill(float x0, float y0, float x1, float y1, int argb) {
            if (x1 <= x0 || y1 <= y0) return;
            g.setColor(new Color(argb, true));
            g.fill(new Rectangle2D.Float(x0, y0, x1 - x0, y1 - y0));
        }

        public void texture(String texture, float x, float y, float w, float h,
                            int u, int v, int uw, int vh, int texW, int texH, int argb) {
            if (uw <= 0 || vh <= 0) return;
            BufferedImage img = tinted(texture, argb);
            AffineTransform t = g.getTransform();
            g.translate(x, y);
            g.scale(w / uw, h / vh);
            g.drawImage(img, 0, 0, uw, vh, u, v, u + uw, v + vh, null);
            g.setTransform(t);
        }

        public void text(String text, float x, float y, int argb, boolean shadow) {
            packFont.draw(g, "minecraft:default", text, x, y, argb, shadow, false);
        }

        public int textWidth(String text) { return Math.round(packFont.width("minecraft:default", text, false)); }

        public void styledText(String text, float x, float y, int argb, boolean shadow, boolean bold, boolean italic) {
            packFont.draw(g, "minecraft:default", text, x, y, argb, shadow, bold);
        }

        public int styledWidth(String text, boolean bold) { return Math.round(packFont.width("minecraft:default", text, bold)); }

        public void fontText(String text, String font, float x, float y, int argb, boolean shadow) {
            packFont.draw(g, font, text, x, y, argb, shadow, false);
        }

        public int fontWidth(String text, String font) { return Math.round(packFont.width(font, text, false)); }

        public void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
            java.awt.geom.Path2D.Float path = new java.awt.geom.Path2D.Float();
            path.moveTo(x0, y0);
            path.lineTo(x1, y1);
            path.lineTo(x2, y2);
            path.lineTo(x3, y3);
            path.closePath();
            g.setColor(new Color(argb, true));
            g.fill(path);
        }

        public int lineHeight() { return 9; }
        public void push() { stack.push(g.getTransform()); }
        public void pop() { g.setTransform(stack.pop()); }
        public void translate(float x, float y) { g.translate(x, y); }
        public void scale(float sx, float sy) { g.scale(sx, sy); }
        public void rotate(float radians) { g.rotate(radians); }

        public void enableClip(int x0, int y0, int x1, int y1) {
            AffineTransform t = g.getTransform();
            g.setTransform(base);
            g.setClip(x0, y0, x1 - x0, y1 - y0);
            g.setTransform(t);
        }

        public void disableClip() {
            AffineTransform t = g.getTransform();
            g.setTransform(base);
            g.setClip(null);
            g.setTransform(t);
        }
    }

    // ---------------------------------------------------------------- preview kit
    // Game previews live in previews/<Name>Preview.java and use these helpers:
    //   Harness.setup(args);                                   load textures, pick the out folder
    //   Harness.play(game, round, speed, ms, seed, driver, "name", ticks...)   render a round to PNGs
    //   Harness.simulate(game, speed, ms, seed, driver)        play a round headless, return the score

    public static File OUT;
    /** What the driver wants held this tick (left/right/up/down); set it from a Driver. */
    public static MicrogameInput input = idle();

    public static MicrogameInput idle() { return new MicrogameInput(false, false, false, false); }

    public static MicrogameInput hold(boolean left, boolean right, boolean up, boolean down) {
        return new MicrogameInput(left, right, up, down);
    }

    /** Called once per tick before the game ticks; tick 0 is the first tick of play. */
    public interface Driver { void drive(Microgame game, int tick); }

    static final String[] TEAM_NAMES = {"Red", "Orange", "Yellow", "Lime", "Green", "Blue", "Purple", "Pink"};
    static final int[] TEAM_COLORS = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x00AA00, 0x5555FF, 0xAA00AA, 0xFF55FF};

    /**
     * Stand-in for the plugin: in team games the player is on team Red (with the player's own
     * score as Red's average) and the other 7 teams' averages grow at their own pace.
     */
    static final class FakeServer implements MicrogameController.Listener {
        final double[] pace = {0, 1.15, 0.95, 0.8, 1.05, 0.6, 0.9, 0.7};
        double expectedFinal = 50;
        int myScore;

        public void onResult(int round, boolean success, int timeMs) {}
        public void onScore(int round, int score) { myScore = score; }
        public void onSound(Sfx sfx) {}

        TeamBoard board(float elapsed) {
            int[] avg10 = new int[8];
            avg10[0] = myScore * 10;
            for (int i = 1; i < 8; i++) avg10[i] = (int) Math.round(expectedFinal * pace[i] * Draw.clamp01(elapsed) * 10);
            List<TeamBoard.Standing> list = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int rank = 1;
                for (int j = 0; j < 8; j++) if (avg10[j] > avg10[i]) rank++;
                list.add(new TeamBoard.Standing(TEAM_NAMES[i], TEAM_COLORS[i], avg10[i], 0, rank, i == 0));
            }
            return new TeamBoard(list);
        }
    }

    /** The plugin's game schedule (keep in sync with MicrogameSession). */
    public static float speedFor(int round) { return 1f + 1.5f * (round - 1) / 9f; }

    public static void snapshot(MicrogameController c, long now, String name, int guiW, int guiH, int guiScale) throws Exception {
        BufferedImage img = new BufferedImage(guiW * guiScale, guiH * guiScale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.scale(guiScale, guiScale);
        J2DPainter p = new J2DPainter(g);
        p.base = g.getTransform();
        c.render(p, guiW, guiH, guiScale, 0.5f, now);
        g.dispose();
        ImageIO.write(img, "png", new File(OUT, name + ".png"));
    }

    /**
     * Plays one round through the real controller (1.5s intro, then play) and saves PNG
     * snapshots at the given ticks (counted from the start of the intro: play starts at 30).
     * Mouse aiming: call game.mouseMoved(...) from the driver. Returns the final score.
     */
    public static int play(Microgame game, int round, float speed, int durationMs, long seed, Driver driver,
                           String name, int... snapTicks) throws Exception {
        int W = 427, H = 240, S = 3; // a 1280x720 window at GUI scale 3
        FakeServer server = new FakeServer();
        MicrogameController c = new MicrogameController(server);
        int introMs = 1500;
        c.beginRound(round, 10, game, seed, speed, introMs, durationMs, 86, "Red", 0xFF5555, 0);
        input = idle();
        int snap = 0;
        int last = snapTicks.length == 0 ? (introMs + durationMs) / 50 + 20 : snapTicks[snapTicks.length - 1];
        for (int tick = 0; tick <= last; tick++) {
            long now = tick * 50L;
            if (tick * 50 >= introMs) driver.drive(game, tick - introMs / 50);
            if (game.teamGame()) {
                c.updateTeams(round, server.board((now - introMs) / (float) durationMs));
            }
            c.tick(input, now);
            if (snap < snapTicks.length && tick == snapTicks[snap]) {
                snapshot(c, now, name + "_" + snap + "_t" + tick, W, H, S);
                snap++;
            }
        }
        return game.score();
    }

    /** Plays a round headless (no intro, no rendering) and returns the score. */
    public static int simulate(Microgame game, float speed, int durationMs, long seed, Driver driver) {
        if (game.teamGame()) game.attachTeam(() -> TeamBoard.EMPTY);
        game.start(seed, speed, durationMs, s -> {});
        input = idle();
        for (int tick = 0; tick < durationMs / 50; tick++) {
            driver.drive(game, tick);
            game.tick(input, true);
            if (game.outcome() != Microgame.Outcome.PENDING) break;
        }
        return game.score();
    }

    // ---------------------------------------------------------------- setup

    static Path findMinecraftJar(Path project) throws IOException {
        String version = "";
        Path props = project.resolve("gradle.properties");
        if (Files.exists(props)) {
            for (String line : Files.readAllLines(props)) {
                if (line.startsWith("minecraft_version=")) version = line.substring(line.indexOf('=') + 1).trim();
            }
        }
        Path cache = project.resolve(".gradle/loom-cache/minecraftMaven");
        String v = version;
        try (Stream<Path> files = Files.walk(cache)) {
            List<Path> jars = files.filter(f -> {
                String n = f.getFileName().toString();
                return n.startsWith("minecraft-merged") && n.endsWith("-" + v + ".jar");
            }).toList();
            if (jars.isEmpty()) throw new IllegalStateException("No Minecraft " + v + " jar under " + cache + " (run a Gradle build first)");
            return jars.getFirst();
        }
    }

    /** args: [projectDir] [outDir]. Loads the vanilla textures and creates the output folder. */
    public static void setup(String[] args) throws Exception {
        Path project = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        OUT = new File(args.length > 1 ? args[1] : project.resolve("devtools/microgame-harness/out").toString());
        OUT.mkdirs();
        if (mcJar == null) mcJar = new ZipFile(findMinecraftJar(project).toFile());
        if (packFont == null) {
            Path pack = findPack(project);
            if (pack != null) {
                packZip = new ZipFile(pack.toFile());
                System.out.println("resource pack: " + pack.getFileName());
            } else {
                System.out.println("no resource pack found (set DMG_PACK): vanilla font, no DMG glyphs");
            }
            packFont = new PackFont(packZip != null ? List.of(packZip, mcJar) : List.of(mcJar));
        }
    }

    static Path findPack(Path project) throws IOException {
        String env = System.getenv("DMG_PACK");
        if (env != null && !env.isBlank()) return Path.of(env);
        Path dist = project.resolve("../../resourcepack/dist").normalize();
        if (!Files.isDirectory(dist)) return null;
        try (Stream<Path> files = Files.list(dist)) {
            return files.filter(f -> f.getFileName().toString().startsWith("DMG Resource Pack") && f.toString().endsWith(".zip"))
                    .max(Comparator.comparingLong(f -> f.toFile().lastModified())).orElse(null);
        }
    }

    // ---------------------------------------------------------------- framework previews

    static final int LIGHT = 0xD6DCEE, WHITE = 0xFFFFFF;

    static void page(String name, EventPage page, long showFor) throws Exception {
        MicrogameController c = new MicrogameController(new FakeServer());
        c.showPage(page, 0);
        snapshot(c, showFor, name, 427, 240, 3);
    }

    static EventPage superSteve(EventPage.Kind kind, String title, int number, List<EventPage.Line> lines) {
        return new EventPage(kind, "Super Steve", "GAME 4/8  •  2.0x POINTS", title, number, 0, 0, "", 0, lines);
    }

    /**
     * Super Steve's waiting screen and a few of its menu pages, drawn through the real controller
     * (the page designs themselves: previews/EventScreenPreview.java).
     */
    public static void main(String[] args) throws Exception {
        setup(args);
        snapshot(new MicrogameController(new FakeServer()), 0, "page_waiting", 427, 240, 3);
        page("page_title", superSteve(EventPage.Kind.TITLE, "", 0, List.of(
                EventPage.Line.text("Play 10 Minecraft arcade games, right here in this menu!", LIGHT))), 1500);
        page("page_rules", superSteve(EventPage.Kind.TEXT, "Super Steve:", 0, List.of(
                EventPage.Line.bullet("The first 3 games are team games: your team's average score counts.", WHITE),
                EventPage.Line.bullet("Then 7 solo games: everyone is ranked on their score.", WHITE),
                EventPage.Line.bullet("for more on scoring visit www.dansminigames.net", LIGHT))), 2000);
        page("page_countdown", superSteve(EventPage.Kind.COUNTDOWN, "", 3, List.of()), 800);
        page("page_gameover", superSteve(EventPage.Kind.GAME_OVER, "", 0, List.of()), 1000);
        page("page_results", superSteve(EventPage.Kind.LIST, "Top 5 players in Super Steve:", 0, List.of(
                EventPage.Line.row(1, 5, "Kxpow", WHITE, "412", false), EventPage.Line.row(2, 0, "Steve", WHITE, "398", true),
                EventPage.Line.row(3, 3, "Alex", WHITE, "371", false))), 2500);
        System.out.println("written to " + OUT);
    }
}
