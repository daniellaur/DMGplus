import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Dev tool: Minecraft's bitmap fonts, read from the resource pack (if given) over the vanilla
 * jar, so previews show the real Minecraft font, the dmg:title font and the pack's glyphs (team
 * icons, crown, coin ...). Supports "bitmap", "space" and "reference" providers (no unifont).
 */
final class PackFont {

    /** A glyph: its cell in the sheet, drawn {@code scale} units per texel, top at 7 - ascent. */
    record Glyph(BufferedImage sheet, int u, int v, int w, int h, float scale, int ascent, float advance) {
    }

    private final List<ZipFile> sources = new ArrayList<>();
    private final Map<String, List<Object>> providers = new HashMap<>();
    private final Map<String, BufferedImage> images = new HashMap<>();
    private final Map<String, Glyph> cache = new HashMap<>();
    private final Map<String, BufferedImage> tinted = new HashMap<>();

    /** @param sources zips to read from, highest priority first (resource pack, then the vanilla jar) */
    PackFont(List<ZipFile> sources) {
        this.sources.addAll(sources);
    }

    byte[] resource(String path) {
        for (ZipFile zip : sources) {
            ZipEntry e = zip.getEntry(path);
            if (e == null) continue;
            try (InputStream in = zip.getInputStream(e)) {
                return in.readAllBytes();
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
        }
        return null;
    }

    /** "dmg:font/title.png" -> assets/dmg/textures/font/title.png */
    BufferedImage image(String id) {
        return images.computeIfAbsent(id, k -> {
            String ns = k.contains(":") ? k.substring(0, k.indexOf(':')) : "minecraft";
            String path = k.contains(":") ? k.substring(k.indexOf(':') + 1) : k;
            byte[] data = resource("assets/" + ns + "/textures/" + path);
            if (data == null) return null;
            try {
                BufferedImage raw = ImageIO.read(new ByteArrayInputStream(data));
                BufferedImage img = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
                img.getGraphics().drawImage(raw, 0, 0, null);
                return img;
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    /** Providers of a font from every source, highest priority first (like resource pack stacking). */
    @SuppressWarnings("unchecked")
    private List<Object> providers(String font) {
        return providers.computeIfAbsent(font, f -> {
            String ns = f.contains(":") ? f.substring(0, f.indexOf(':')) : "minecraft";
            String path = "assets/" + ns + "/font/" + (f.contains(":") ? f.substring(f.indexOf(':') + 1) : f) + ".json";
            List<Object> all = new ArrayList<>();
            for (ZipFile zip : sources) {
                ZipEntry e = zip.getEntry(path);
                if (e == null) continue;
                try (InputStream in = zip.getInputStream(e)) {
                    Map<String, Object> json = (Map<String, Object>) Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    all.addAll((List<Object>) json.get("providers"));
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
            return all;
        });
    }

    Glyph glyph(String font, int cp) {
        String key = font + "#" + cp;
        if (cache.containsKey(key)) return cache.get(key);
        Glyph g = find(font, cp, 0);
        cache.put(key, g);
        return g;
    }

    @SuppressWarnings("unchecked")
    private Glyph find(String font, int cp, int depth) {
        if (depth > 8) return null;
        for (Object o : providers(font)) {
            Map<String, Object> p = (Map<String, Object>) o;
            switch ((String) p.get("type")) {
                case "reference" -> {
                    Glyph g = find((String) p.get("id"), cp, depth + 1);
                    if (g != null) return g;
                }
                case "space" -> {
                    Map<String, Object> adv = (Map<String, Object>) p.get("advances");
                    Object a = adv.get(new String(Character.toChars(cp)));
                    if (a != null) return new Glyph(null, 0, 0, 0, 0, 1, 0, ((Number) a).floatValue());
                }
                case "bitmap" -> {
                    List<Object> rows = (List<Object>) p.get("chars");
                    for (int r = 0; r < rows.size(); r++) {
                        int[] cps = ((String) rows.get(r)).codePoints().toArray();
                        for (int c = 0; c < cps.length; c++) {
                            if (cps[c] != cp || cp == 0) continue;
                            BufferedImage sheet = image((String) p.get("file"));
                            if (sheet == null) return null;
                            int cw = sheet.getWidth() / cps.length, ch = sheet.getHeight() / rows.size();
                            int height = p.containsKey("height") ? ((Number) p.get("height")).intValue() : 8;
                            int ascent = ((Number) p.get("ascent")).intValue();
                            float scale = height / (float) ch;
                            int u = c * cw, v = r * ch, w = 0;
                            for (int x = cw - 1; x >= 0 && w == 0; x--) {
                                for (int y = 0; y < ch; y++) {
                                    if ((sheet.getRGB(u + x, v + y) >>> 24) != 0) {
                                        w = x + 1;
                                        break;
                                    }
                                }
                            }
                            return new Glyph(sheet, u, v, w, ch, scale, ascent, (int) (0.5f + w * scale) + 1);
                        }
                    }
                }
                default -> {
                }
            }
        }
        return null;
    }

    float width(String font, String text, boolean bold) {
        float w = 0;
        for (int cp : text.codePoints().toArray()) {
            Glyph g = glyph(font, cp);
            w += (g == null ? 6 : g.advance()) + (bold && g != null && g.sheet() != null ? 1 : 0);
        }
        return w;
    }

    void draw(Graphics2D g2, String font, String text, float x, float y, int argb, boolean shadow, boolean bold) {
        if (shadow) {
            int a = argb >>> 24;
            int s = (a << 24) | ((((argb >> 16) & 255) / 4) << 16) | ((((argb >> 8) & 255) / 4) << 8) | ((argb & 255) / 4);
            run(g2, font, text, x + 1, y + 1, s, bold);
        }
        run(g2, font, text, x, y, argb, bold);
    }

    private void run(Graphics2D g2, String font, String text, float x, float y, int argb, boolean bold) {
        for (int cp : text.codePoints().toArray()) {
            Glyph g = glyph(font, cp);
            if (g == null) {
                g2.setColor(new java.awt.Color(argb, true));
                g2.drawRect(Math.round(x), Math.round(y), 4, 7);
                x += 6;
                continue;
            }
            if (g.sheet() != null && g.w() > 0) {
                BufferedImage img = tint(g, argb);
                AffineTransform t = g2.getTransform();
                g2.translate(x, y + 7 - g.ascent());
                g2.scale(g.scale(), g.scale());
                g2.drawImage(img, 0, 0, null);
                if (bold) g2.drawImage(img, Math.round(1 / g.scale()), 0, null);
                g2.setTransform(t);
            }
            x += g.advance() + (bold && g.sheet() != null ? 1 : 0);
        }
    }

    private BufferedImage tint(Glyph g, int argb) {
        String key = System.identityHashCode(g.sheet()) + ":" + g.u() + ":" + g.v() + ":" + argb;
        return tinted.computeIfAbsent(key, k -> {
            BufferedImage out = new BufferedImage(g.w(), g.h(), BufferedImage.TYPE_INT_ARGB);
            int ta = argb >>> 24, tr = (argb >> 16) & 255, tg = (argb >> 8) & 255, tb = argb & 255;
            for (int yy = 0; yy < g.h(); yy++) {
                for (int xx = 0; xx < g.w(); xx++) {
                    int c = g.sheet().getRGB(g.u() + xx, g.v() + yy);
                    int a = (c >>> 24) * ta / 255, r = ((c >> 16) & 255) * tr / 255, gg = ((c >> 8) & 255) * tg / 255, b = (c & 255) * tb / 255;
                    out.setRGB(xx, yy, (a << 24) | (r << 16) | (gg << 8) | b);
                }
            }
            return out;
        });
    }

    /** Just enough JSON for font definitions. */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        static Object parse(String s) {
            return new Json(s).value();
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    i++; // :
                    m.put(k, value());
                    ws();
                    if (s.charAt(i++) == '}') return m;
                }
            }
            if (c == '[') {
                List<Object> l = new ArrayList<>();
                i++;
                ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(value());
                    ws();
                    if (s.charAt(i++) == ']') return l;
                }
            }
            if (c == '"') return string();
            int start = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String word = s.substring(start, i);
            return switch (word) {
                case "true" -> true;
                case "false" -> false;
                case "null" -> null;
                default -> Double.parseDouble(word);
            };
        }

        private String string() {
            StringBuilder b = new StringBuilder();
            i++; // opening quote
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                        case 'n' -> b.append('\n');
                        case 't' -> b.append('\t');
                        default -> b.append(e);
                    }
                } else {
                    b.append(c);
                }
            }
        }
    }
}
