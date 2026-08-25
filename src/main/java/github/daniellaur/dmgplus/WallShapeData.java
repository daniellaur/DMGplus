package github.daniellaur.dmgplus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads the wall shape geometry (which grid cells are solid per shape 1-90) from
 * {@code dmgplus/wallshapes.txt}, a resource generated once from the datapack's
 * wall/XXX.mcfunction files. Each shape is a fixed 5-row (y=0..4) by 13-column
 * (z=6..-6) grid; cells absent from a given shape's source file (e.g. shapes
 * 76-85 have no y=4 row) default to not-solid.
 */
public final class WallShapeData {

    public record Cell(int y, int z) {}

    private static final Cell[] CELLS;
    private static final Map<Integer, boolean[]> SHAPES = new HashMap<>();
    private static final Map<Integer, boolean[]> NEEDS_BLOCKER = new HashMap<>();

    static {
        try (InputStream in = WallShapeData.class.getResourceAsStream("/dmgplus/wallshapes.txt")) {
            if (in == null) throw new IllegalStateException("Missing dmgplus/wallshapes.txt resource");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));

            String header = reader.readLine();
            if (header == null) throw new IllegalStateException("Empty wallshapes.txt resource");
            String[] cellTokens = header.trim().split(" ");
            Cell[] cells = new Cell[cellTokens.length];
            for (int i = 0; i < cellTokens.length; i++) {
                String[] yz = cellTokens[i].split(",");
                cells[i] = new Cell(Integer.parseInt(yz[0]), Integer.parseInt(yz[1]));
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
            throw new IllegalStateException("Failed to load wall shape data", e);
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

    private WallShapeData() {}

    /** Cell grid positions (y, z), fixed order shared by every shape's solid-cell array. */
    public static Cell[] cells() {
        return CELLS;
    }

    /** True/false per {@link #cells()} entry, in the same order. Null if the shape index is unknown. */
    public static boolean[] solidCells(int shapeIndex) {
        return SHAPES.get(shapeIndex);
    }

    /**
     * True for a non-solid cell that's exactly one block tall (solid directly above
     * *and* below it) — a gap just wide enough to look walkable but too short to stand
     * in, which lets a crouched/crawling player clip through it if nothing blocks the
     * space. These cells get a real (invisible) collider but no visible block, so the
     * gap still looks open while actually being blocked. Null if the shape index is
     * unknown; false (not just absent) for every solid or normal-height-gap cell.
     */
    public static boolean[] needsBlocker(int shapeIndex) {
        return NEEDS_BLOCKER.get(shapeIndex);
    }
}
