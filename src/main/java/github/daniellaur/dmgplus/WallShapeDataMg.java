package github.daniellaur.dmgplus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads the practice-server ("mg") wall shape geometry (shapes 1-36, a 4-row by
 * 7-column grid) from {@code dmgplus/mg_wallshapes.txt}, generated from
 * datapacks/Minigames/.../game/walls/summon/wall/*.mcfunction.
 */
public final class WallShapeDataMg {

    private static final WallShapeData.Cell[] CELLS;
    private static final Map<Integer, boolean[]> SHAPES = new HashMap<>();
    private static final Map<Integer, boolean[]> NEEDS_BLOCKER = new HashMap<>();

    static {
        try (InputStream in = WallShapeDataMg.class.getResourceAsStream("/dmgplus/mg_wallshapes.txt")) {
            if (in == null) throw new IllegalStateException("Missing dmgplus/mg_wallshapes.txt resource");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));

            String header = reader.readLine();
            if (header == null) throw new IllegalStateException("Empty mg_wallshapes.txt resource");
            String[] cellTokens = header.trim().split(" ");
            WallShapeData.Cell[] cells = new WallShapeData.Cell[cellTokens.length];
            for (int i = 0; i < cellTokens.length; i++) {
                String[] yz = cellTokens[i].split(",");
                cells[i] = new WallShapeData.Cell(Integer.parseInt(yz[0]), Integer.parseInt(yz[1]));
            }
            CELLS = cells;

            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                int colon = line.indexOf(':');
                int shapeIndex = Integer.parseInt(line.substring(0, colon));
                String bits = line.substring(colon + 1);
                boolean[] solid = new boolean[bits.length()];
                for (int i = 0; i < bits.length(); i++) {
                    solid[i] = bits.charAt(i) == '1';
                }
                SHAPES.put(shapeIndex, solid);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load mg wall shape data", e);
        }

        Map<Long, Integer> indexByCoord = new HashMap<>();
        for (int i = 0; i < CELLS.length; i++) {
            indexByCoord.put(coordKey(CELLS[i].y(), CELLS[i].z()), i);
        }
        for (Map.Entry<Integer, boolean[]> entry : SHAPES.entrySet()) {
            boolean[] solid = entry.getValue();
            boolean[] needsBlocker = new boolean[solid.length];
            for (int i = 0; i < CELLS.length; i++) {
                if (solid[i]) continue;
                Integer above = indexByCoord.get(coordKey(CELLS[i].y() + 1, CELLS[i].z()));
                Integer below = indexByCoord.get(coordKey(CELLS[i].y() - 1, CELLS[i].z()));
                needsBlocker[i] = above != null && below != null && solid[above] && solid[below];
            }
            NEEDS_BLOCKER.put(entry.getKey(), needsBlocker);
        }
    }

    private static long coordKey(int y, int z) {
        return ((long) y << 32) | (z & 0xFFFFFFFFL);
    }

    private WallShapeDataMg() {}

    public static WallShapeData.Cell[] cells() {
        return CELLS;
    }

    public static boolean[] solidCells(int shapeIndex) {
        return SHAPES.get(shapeIndex);
    }

    /** See {@link WallShapeData#needsBlocker(int)} — same crawl-prevention logic. */
    public static boolean[] needsBlocker(int shapeIndex) {
        return NEEDS_BLOCKER.get(shapeIndex);
    }
}
