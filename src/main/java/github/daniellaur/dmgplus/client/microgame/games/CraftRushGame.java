package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.Sfx;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Solo game "Craft Rush": craft the item shown at the top as fast as you can, with the mouse, in
 * a real crafting table GUI. Click an ingredient in the inventory to pick it up (the stacks never
 * run out), click grid slots to put one down (hold the button and sweep over slots to fill a row),
 * right click a grid slot to take an item back out, then click the output slot. Recipes are the
 * real vanilla ones, shaped (anywhere in the grid, mirrored too) or shapeless; a wrong pattern gives
 * no output. If you don't know a recipe, its ghost shows up in the grid after a moment.
 *
 * Recipes come from the round seed (same for everyone) and get bigger as you go. Scoring: each
 * craft is worth its number of ingredients, plus up to that much again as a speed bonus (full
 * bonus within the par time, gone at twice the par time).
 */
public final class CraftRushGame implements Microgame {

    // ---------------------------------------------------------------- items & recipes

    /** Ingredients: legend char, texture, name. Inventory order follows this table. */
    private static final Object[][] INGREDIENTS = {
            {'O', "block/oak_log", "Oak Log"},
            {'P', "block/oak_planks", "Oak Planks"},
            {'S', "item/stick", "Stick"},
            {'C', "block/cobblestone", "Cobblestone"},
            {'s', "block/sand", "Sand"},
            {'g', "block/glass", "Glass"},
            {'c', "item/coal", "Coal"},
            {'I', "item/iron_ingot", "Iron Ingot"},
            {'n', "item/iron_nugget", "Iron Nugget"},
            {'G', "item/gold_ingot", "Gold Ingot"},
            {'N', "item/gold_nugget", "Gold Nugget"},
            {'D', "item/diamond", "Diamond"},
            {'R', "item/redstone", "Redstone Dust"},
            {'F', "item/flint", "Flint"},
            {'t', "block/torch", "Torch"},
            {'T', "item/string", "String"},
            {'W', "block/white_wool", "White Wool"},
            {'L', "item/leather", "Leather"},
            {'f', "item/feather", "Feather"},
            {'l', "item/slime_ball", "Slimeball"},
            {'X', "item/gunpowder", "Gunpowder"},
            {'z', "item/blaze_powder", "Blaze Powder"},
            {'e', "item/ender_pearl", "Ender Pearl"},
            {'y', "item/spider_eye", "Spider Eye"},
            {'k', "item/sugar_cane", "Sugar Cane"},
            {'p', "item/paper", "Paper"},
            {'B', "item/book", "Book"},
            {'w', "item/wheat", "Wheat"},
            {'u', "item/sugar", "Sugar"},
            {'E', "item/egg", "Egg"},
            {'M', "item/milk_bucket", "Milk Bucket"},
            {'A', "item/apple", "Apple"},
            {'r', "item/carrot", "Carrot"},
            {'m', "item/melon_slice", "Melon Slice"},
            {'K', "block/pumpkin_side", "Pumpkin"},
            {'o', "item/cocoa_beans", "Cocoa Beans"},
            {'b', "item/bowl", "Bowl"},
            {'1', "block/red_mushroom", "Red Mushroom"},
            {'2', "block/brown_mushroom", "Brown Mushroom"},
    };

    /**
     * A vanilla recipe. Shaped patterns are rows separated by '|' (spaces are empty slots) and may
     * sit anywhere in the grid, mirrored too; shapeless ones just list their ingredients.
     */
    public record Recipe(String name, String texture, String pattern, boolean shapeless) {
        int slots() {
            int n = 0;
            for (char ch : pattern.toCharArray()) if (ch != ' ' && ch != '|') n++;
            return n;
        }
    }

    private static Recipe shaped(String name, String texture, String pattern) {
        return new Recipe(name, texture, pattern, false);
    }

    private static Recipe shapeless(String name, String texture, String items) {
        return new Recipe(name, texture, items, true);
    }

    private static final Recipe[] RECIPES = {
            // Small (1-3 ingredients)
            shaped("Stick", "item/stick", "P|P"),
            shaped("Torch", "block/torch", "c|S"),
            shaped("Shears", "item/shears", " I|I "),
            shapeless("Flint and Steel", "item/flint_and_steel", "IF"),
            shaped("Bowl", "item/bowl", "P P| P "),
            shaped("Paper", "item/paper", "kkk"),
            shaped("Bread", "item/bread", "www"),
            shapeless("Mushroom Stew", "item/mushroom_stew", "b12"),
            shapeless("Pumpkin Pie", "item/pumpkin_pie", "KuE"),
            shaped("Cookie", "item/cookie", "wow"),
            shapeless("Fire Charge", "item/fire_charge", "Xzc"),
            shapeless("Eye of Ender", "item/ender_eye", "ez"),
            shapeless("Fermented Spider Eye", "item/fermented_spider_eye", "y2u"),
            shaped("Iron Shovel", "item/iron_shovel", "I|S|S"),
            shaped("Iron Sword", "item/iron_sword", "I|I|S"),
            shaped("Diamond Sword", "item/diamond_sword", "D|D|S"),
            shaped("Lever", "block/lever", "S|C"),
            shaped("Redstone Torch", "block/redstone_torch", "R|S"),
            shaped("Arrow", "item/arrow", "F|S|f"),
            shaped("Bucket", "item/bucket", "I I| I "),
            shaped("Glass Bottle", "item/glass_bottle", "g g| g "),
            // Medium (4-6)
            shapeless("Book", "item/book", "pppL"),
            shaped("Crafting Table", "block/crafting_table_front", "PP|PP"),
            shaped("White Wool", "block/white_wool", "TT|TT"),
            shaped("Iron Hoe", "item/iron_hoe", "II| S| S"),
            shaped("Iron Axe", "item/iron_axe", "II|IS| S"),
            shaped("Iron Pickaxe", "item/iron_pickaxe", "III| S | S "),
            shaped("Stone Pickaxe", "item/stone_pickaxe", "CCC| S | S "),
            shaped("Diamond Pickaxe", "item/diamond_pickaxe", "DDD| S | S "),
            shaped("Iron Helmet", "item/iron_helmet", "III|I I"),
            shaped("Diamond Helmet", "item/diamond_helmet", "DDD|D D"),
            shaped("Iron Boots", "item/iron_boots", "I I|I I"),
            shaped("Bow", "item/bow", " ST|S T| ST"),
            shaped("Fishing Rod", "item/fishing_rod", "  S| ST|S T"),
            shaped("Clock", "item/clock_00", " G |GRG| G "),
            shaped("Minecart", "item/minecart", "I I|III"),
            shaped("Lead", "item/lead", "TT |Tl |  T"),
            shaped("Oak Door", "item/oak_door", "PP|PP|PP"),
            // Big (7-9)
            shaped("Ladder", "block/ladder", "S S|SSS|S S"),
            shaped("Rail", "block/rail", "I I|ISI|I I"),
            shaped("Cauldron", "item/cauldron", "I I|I I|III"),
            shaped("Campfire", "item/campfire", " S |ScS|OOO"),
            shaped("Oak Sign", "item/oak_sign", "PPP|PPP| S "),
            shaped("Furnace", "block/furnace_front", "CCC|C C|CCC"),
            shaped("TNT", "block/tnt_side", "XsX|sXs|XsX"),
            shaped("Golden Apple", "item/golden_apple", "GGG|GAG|GGG"),
            shaped("Cake", "item/cake", "MMM|uEu|www"),
            shaped("Lantern", "item/lantern", "nnn|ntn|nnn"),
            shaped("Golden Carrot", "item/golden_carrot", "NNN|NrN|NNN"),
            shaped("Glistering Melon", "item/glistering_melon_slice", "NNN|NmN|NNN"),
            shaped("Jukebox", "block/jukebox_side", "PPP|PDP|PPP"),
            shaped("Note Block", "block/note_block", "PPP|PRP|PPP"),
            shaped("Bookshelf", "block/bookshelf", "PPP|BBB|PPP"),
            shaped("Painting", "item/painting", "SSS|SWS|SSS"),
            shaped("Item Frame", "item/item_frame", "SSS|SLS|SSS"),
            shaped("Iron Chestplate", "item/iron_chestplate", "I I|III|III"),
            shaped("Diamond Chestplate", "item/diamond_chestplate", "D D|DDD|DDD"),
            shaped("Piston", "block/piston_side", "PPP|CIC|CRC"),
    };

    private static final int MAX_INVENTORY = 18;
    private static final int HINT_TICKS = 30;
    private static final int EMPTY = -1;

    // ---------------------------------------------------------------- layout (canvas units)

    private static final float PANEL_X = 28, PANEL_Y = 4, PANEL_W = CANVAS_W - 56, PANEL_H = CANVAS_H - 8;
    private static final float SLOT = 20;
    private static final float GRID_X = 64, GRID_Y = 30;
    private static final float OUT_SIZE = 28;
    private static final float OUT_X = 166, OUT_Y = GRID_Y + SLOT * 1.5f - OUT_SIZE / 2;
    private static final float TARGET_X = 222, TARGET_Y = 34, TARGET_SIZE = 34;
    private static final float INV_X = (CANVAS_W - 9 * SLOT) / 2f, INV_Y = 108;
    private static final float SHELF_Y = 156;

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    private record Flyer(String texture, float x0, float y0, float x1, float y1, int[] age) {
    }

    private Consumer<Sfx> sound;
    private final Particles particles = new Particles(0.2f);
    private final List<Popup> popups = new ArrayList<>();
    private final List<Flyer> flyers = new ArrayList<>();
    private final List<String> crafted = new ArrayList<>();

    private final List<Recipe> sequence = new ArrayList<>();
    /** Ingredient index (into INGREDIENTS) per inventory slot. */
    private int[] inventory;
    private final int[] grid = new int[9];
    private int cursor = EMPTY;
    private boolean painting;
    private boolean paintClears;
    private float mouseX = -50, mouseY = -50;

    private int recipeIndex;
    private int recipeTicks;
    private int ticks;
    private int score;
    private int wrongShake;
    private int targetPop;
    private int lastPlaceSoundTick = -1;

    @Override public String instruction() { return "CRAFT RUSH!"; }
    @Override public String[] controls() { return new String[]{"MOUSE"}; }
    @Override public String[] howTo() {
        return new String[]{"Pick up ingredients, place them in the grid,", "then grab the item. Faster crafts score more!"};
    }
    @Override public int accentColor() { return 0xFF9C6B30; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        Arrays.fill(grid, EMPTY);
        buildSequence(new Random(seed), Math.max(1f, Math.min(2.5f, speed)));
    }

    /** Recipes for the round, bigger over time, using at most {@link #MAX_INVENTORY} ingredient kinds. */
    private void buildSequence(Random random, float speed) {
        Set<Character> used = new HashSet<>();
        float boost = (speed - 1.5f) * 1.5f;
        Recipe previous = null;
        for (int k = 0; k < 40; k++) {
            int tier = Math.min(3, 1 + (int) ((k + boost) / 2.5f));
            List<Recipe> pool = new ArrayList<>();
            for (Recipe r : RECIPES) {
                if (tierOf(r) != tier || r == previous || sequence.contains(r) && sequence.size() < 25) continue;
                Set<Character> union = new HashSet<>(used);
                for (char ch : r.pattern().toCharArray()) if (ch != ' ' && ch != '|') union.add(ch);
                if (union.size() <= MAX_INVENTORY) pool.add(r);
            }
            if (pool.isEmpty()) {
                for (Recipe r : sequence) if (tierOf(r) == tier && r != previous) pool.add(r);
                if (pool.isEmpty()) pool.addAll(sequence);
            }
            Recipe pick = pool.get(random.nextInt(pool.size()));
            for (char ch : pick.pattern().toCharArray()) if (ch != ' ' && ch != '|') used.add(ch);
            sequence.add(pick);
            previous = pick;
        }
        List<Integer> inv = new ArrayList<>();
        for (int i = 0; i < INGREDIENTS.length; i++) if (used.contains((Character) INGREDIENTS[i][0])) inv.add(i);
        inventory = inv.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int tierOf(Recipe r) {
        int n = r.slots();
        return n <= 3 ? 1 : n <= 6 ? 2 : 3;
    }

    private static int ingredient(char ch) {
        for (int i = 0; i < INGREDIENTS.length; i++) if ((Character) INGREDIENTS[i][0] == ch) return i;
        throw new IllegalArgumentException("unknown ingredient " + ch);
    }

    private static String texture(int ingredient) {
        return (String) INGREDIENTS[ingredient][1];
    }

    private static String name(int ingredient) {
        return (String) INGREDIENTS[ingredient][2];
    }

    public Recipe target() {
        return sequence.get(Math.min(recipeIndex, sequence.size() - 1));
    }

    // ---------------------------------------------------------------- matching

    /** True if the grid holds exactly the target recipe. */
    private boolean matches() {
        Recipe r = target();
        if (r.shapeless()) return sameItems(r);
        String[] rows = r.pattern().split("\\|", -1);
        int h = rows.length, w = 0;
        for (String row : rows) w = Math.max(w, row.length());
        // Bounding box of what's in the grid.
        int minC = 3, minR = 3, maxC = -1, maxR = -1;
        for (int i = 0; i < 9; i++) {
            if (grid[i] == EMPTY) continue;
            minC = Math.min(minC, i % 3);
            maxC = Math.max(maxC, i % 3);
            minR = Math.min(minR, i / 3);
            maxR = Math.max(maxR, i / 3);
        }
        if (maxC < 0 || maxC - minC + 1 != w || maxR - minR + 1 != h) return false;
        return fits(rows, w, h, minC, minR, false) || fits(rows, w, h, minC, minR, true);
    }

    private boolean fits(String[] rows, int w, int h, int minC, int minR, boolean mirror) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int px = mirror ? w - 1 - x : x;
                char ch = px < rows[y].length() ? rows[y].charAt(px) : ' ';
                int want = ch == ' ' ? EMPTY : ingredient(ch);
                if (grid[(minR + y) * 3 + minC + x] != want) return false;
            }
        }
        return true;
    }

    /** True if the grid holds the recipe's ingredients in any arrangement. */
    private boolean sameItems(Recipe r) {
        int[] counts = new int[INGREDIENTS.length];
        for (char ch : r.pattern().toCharArray()) if (ch != ' ' && ch != '|') counts[ingredient(ch)]++;
        for (int g : grid) if (g != EMPTY) counts[g]--;
        for (int c : counts) if (c != 0) return false;
        return true;
    }

    /** The recipe laid out in the grid the way the recipe book shows it (centered), EMPTY elsewhere. */
    public int[] ghost() {
        int[] out = new int[9];
        Arrays.fill(out, EMPTY);
        Recipe r = target();
        if (r.shapeless()) {
            String items = r.pattern();
            for (int i = 0; i < items.length(); i++) out[i < 3 ? 3 + i : i < 6 ? i - 3 : i] = ingredient(items.charAt(i));
            return out;
        }
        String[] rows = r.pattern().split("\\|", -1);
        int w = 0;
        for (String row : rows) w = Math.max(w, row.length());
        int ox = (3 - w) / 2, oy = (3 - rows.length) / 2;
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                char ch = rows[y].charAt(x);
                if (ch != ' ') out[(oy + y) * 3 + ox + x] = ingredient(ch);
            }
        }
        return out;
    }

    private float par() {
        return 1.2f + 0.5f * target().slots();
    }

    // ---------------------------------------------------------------- logic

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 22) popups.remove(i);
        }
        for (int i = flyers.size() - 1; i >= 0; i--) {
            if (++flyers.get(i).age()[0] > 10) flyers.remove(i);
        }
        if (wrongShake > 0) wrongShake--;
        targetPop++;
        if (!playing) return;
        ticks++;
        recipeTicks++;
    }

    @Override
    public void mouseMoved(float x, float y) {
        mouseX = x;
        mouseY = y;
        if (painting) {
            int g = gridSlotAt(x, y);
            if (g >= 0) paint(g);
        }
    }

    @Override
    public void mousePressed(float x, float y, boolean right) {
        mouseX = x;
        mouseY = y;
        int g = gridSlotAt(x, y);
        if (g >= 0) {
            pressGrid(g, right);
            return;
        }
        int inv = inventorySlotAt(x, y);
        if (inv >= 0) {
            int item = inventory[inv];
            cursor = cursor == item ? EMPTY : item;
            sound.accept(Sfx.CLICK);
            return;
        }
        if (inside(x, y, OUT_X, OUT_Y, OUT_SIZE)) {
            craft();
            return;
        }
        if (!inside(x, y, PANEL_X, PANEL_Y, PANEL_W, PANEL_H) || cursor != EMPTY) {
            cursor = EMPTY; // clicking empty space puts the held item back
        }
    }

    @Override
    public void mouseReleased(float x, float y, boolean right) {
        painting = false;
    }

    private void pressGrid(int g, boolean right) {
        if (right) {
            // Right click: take an item out, or place one if the slot is empty.
            paintClears = grid[g] != EMPTY || cursor == EMPTY;
        } else if (cursor == EMPTY) {
            // Empty hand: pick the item up out of the grid.
            if (grid[g] != EMPTY) {
                cursor = grid[g];
                grid[g] = EMPTY;
                sound.accept(Sfx.CLICK);
            }
            return;
        } else {
            paintClears = false;
        }
        painting = true;
        paint(g);
    }

    /** Places the held item in (or clears) a grid slot; sweeping with the button held paints several. */
    private void paint(int g) {
        if (paintClears) {
            if (grid[g] == EMPTY) return;
            grid[g] = EMPTY;
        } else {
            if (cursor == EMPTY || grid[g] == cursor) return;
            grid[g] = cursor;
            float cx = GRID_X + (g % 3 + 0.5f) * SLOT, cy = GRID_Y + (g / 3 + 0.5f) * SLOT;
            particles.burstTexture(cx, cy, 3, 1.2f, texture(cursor), 2f, 6);
        }
        if (lastPlaceSoundTick != ticks) {
            sound.accept(paintClears ? Sfx.CLICK : Sfx.BUTTON);
            lastPlaceSoundTick = ticks;
        }
    }

    private void craft() {
        if (!matches()) {
            wrongShake = 8;
            sound.accept(Sfx.WRONG);
            return;
        }
        Recipe r = target();
        float seconds = recipeTicks / 20f;
        float par = par();
        int base = r.slots();
        int bonus = Math.round(base * Draw.clamp01((2 * par - seconds) / par));
        score += base + bonus;
        Arrays.fill(grid, EMPTY);
        painting = false;

        float cx = OUT_X + OUT_SIZE / 2, cy = OUT_Y + OUT_SIZE / 2;
        particles.burst(cx, cy, 16, 3f, new int[]{0xFFFFFF55, 0xFFFFFFFF, 0xFF80FF20}, 2.2f, 14);
        popups.add(new Popup("+" + base, cx, OUT_Y - 10, 0xFFFFFF55, new int[1]));
        if (bonus > 0) {
            String label = bonus == base ? "FAST! +" + bonus : "+" + bonus;
            popups.add(new Popup(label, cx, OUT_Y + OUT_SIZE + 6, 0xFF55FFFF, new int[]{-4}));
        }
        sound.accept(Sfx.CRAFT);
        if (bonus == base) sound.accept(Sfx.XP);
        int shelfSlot = Math.min(crafted.size(), shelfCapacity() - 1);
        flyers.add(new Flyer(r.texture(), cx, cy, shelfX(shelfSlot) + 6, SHELF_Y + 6, new int[1]));
        crafted.add(r.texture());

        recipeIndex++;
        recipeTicks = 0;
        targetPop = 0;
    }

    // ---------------------------------------------------------------- hit testing

    private static boolean inside(float x, float y, float rx, float ry, float size) {
        return inside(x, y, rx, ry, size, size);
    }

    private static boolean inside(float x, float y, float rx, float ry, float w, float h) {
        return x >= rx && y >= ry && x < rx + w && y < ry + h;
    }

    private static int gridSlotAt(float x, float y) {
        if (!inside(x, y, GRID_X, GRID_Y, SLOT * 3)) return -1;
        return (int) ((y - GRID_Y) / SLOT) * 3 + (int) ((x - GRID_X) / SLOT);
    }

    private int inventorySlotAt(float x, float y) {
        for (int i = 0; i < inventory.length; i++) {
            if (inside(x, y, invX(i), invY(i), SLOT)) return i;
        }
        return -1;
    }

    private static float invX(int i) {
        return INV_X + (i % 9) * SLOT;
    }

    private static float invY(int i) {
        return INV_Y + (i / 9) * SLOT;
    }

    private static int shelfCapacity() {
        return 15;
    }

    private static float shelfX(int i) {
        return PANEL_X + 54 + i * 13;
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        Draw.tile(p, "block/oak_planks", 0, 0, CANVAS_W, CANVAS_H, 16, 0xFF5A5A5A);
        Draw.panel(p, PANEL_X, PANEL_Y, PANEL_W, PANEL_H);
        renderTarget(p, partial);

        // Grid.
        boolean hint = recipeTicks >= HINT_TICKS;
        int[] ghost = hint ? ghost() : null;
        int hover = gridSlotAt(mouseX, mouseY);
        for (int i = 0; i < 9; i++) {
            float sx = GRID_X + (i % 3) * SLOT, sy = GRID_Y + (i / 3) * SLOT;
            Draw.slot(p, sx, sy, SLOT);
            if (grid[i] != EMPTY) {
                item(p, texture(grid[i]), sx, sy, SLOT, Draw.WHITE);
            } else if (ghost != null && ghost[i] != EMPTY) {
                item(p, texture(ghost[i]), sx, sy, SLOT, 0x70FFFFFF);
                Draw.rect(p, sx + 1, sy + 1, SLOT - 2, SLOT - 2, 0x30FF4040);
            }
            if (i == hover) Draw.rect(p, sx + 1, sy + 1, SLOT - 2, SLOT - 2, 0x60FFFFFF);
        }

        // Arrow and output.
        boolean ready = matches();
        float ax = GRID_X + SLOT * 3 + 9;
        arrow(p, ax, GRID_Y + SLOT * 1.5f, ready ? 0xFFFFFFFF : 0xFF8B8B8B);
        float shake = wrongShake > 0 ? (float) Math.sin(wrongShake * 2.2f) * wrongShake * 0.4f : 0;
        Draw.slot(p, OUT_X + shake, OUT_Y, OUT_SIZE);
        if (ready) {
            float pulse = 0.5f + 0.5f * (float) Math.sin((ticks + partial) * 0.5f);
            Draw.rect(p, OUT_X + 1, OUT_Y + 1, OUT_SIZE - 2, OUT_SIZE - 2, Draw.withAlpha(0xFFFFFF80, Math.round(40 + 50 * pulse)));
            item(p, target().texture(), OUT_X, OUT_Y, OUT_SIZE, Draw.WHITE);
        } else if (wrongShake > 0) {
            Draw.rect(p, OUT_X + shake + 1, OUT_Y + 1, OUT_SIZE - 2, OUT_SIZE - 2, 0x80FF4040);
        } else if (sameItems(target()) && !target().shapeless()) {
            // Right ingredients, wrong shape.
            Draw.bigText(p, "?", OUT_X + OUT_SIZE / 2, OUT_Y + OUT_SIZE / 2, 1.6f, 0xFFB04040);
        }
        if (inside(mouseX, mouseY, OUT_X, OUT_Y, OUT_SIZE)) {
            Draw.rect(p, OUT_X + 1, OUT_Y + 1, OUT_SIZE - 2, OUT_SIZE - 2, 0x50FFFFFF);
        }

        // Inventory.
        Draw.rect(p, PANEL_X + 8, INV_Y - 12, PANEL_W - 16, 1, 0xFF8B8B8B);
        Draw.rect(p, PANEL_X + 8, INV_Y - 11, PANEL_W - 16, 1, 0xFFFFFFFF);
        p.text("Inventory", INV_X, INV_Y - 9, 0xFF404040, false);
        int invHover = inventorySlotAt(mouseX, mouseY);
        for (int i = 0; i < 18; i++) {
            float sx = invX(i), sy = invY(i);
            Draw.slot(p, sx, sy, SLOT);
            if (i >= inventory.length) continue;
            boolean held = inventory[i] == cursor;
            item(p, texture(inventory[i]), sx, sy, SLOT, held ? 0x80FFFFFF : Draw.WHITE);
            if (!held) countLabel(p, "64", sx + SLOT, sy + SLOT);
            if (i == invHover) Draw.rect(p, sx + 1, sy + 1, SLOT - 2, SLOT - 2, 0x60FFFFFF);
        }

        renderShelf(p, partial);
        particles.render(p, partial);
        for (Flyer f : flyers) {
            float t = Draw.easeOutCubic((f.age()[0] + partial) / 10f);
            float x = Draw.lerp(t, f.x0(), f.x1()), y = Draw.lerp(t, f.y0(), f.y1()) - (float) Math.sin(t * Math.PI) * 18;
            float s = Draw.lerp(t, 20, 12);
            Draw.icon(p, f.texture(), x - s / 2, y - s / 2, s);
        }
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            if (t < 0) continue;
            Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.6f, Draw.fade(pop.color(), 1.8f - t / 12f));
        }

        // Tooltip for whatever is under the mouse when the hand is empty.
        if (cursor == EMPTY && invHover >= 0 && invHover < inventory.length) tooltip(p, name(inventory[invHover]));
        else if (cursor == EMPTY && hover >= 0 && grid[hover] != EMPTY) tooltip(p, name(grid[hover]));

        // The held stack follows the mouse.
        if (cursor != EMPTY) {
            Draw.icon(p, texture(cursor), mouseX - 8, mouseY - 8, 16);
        }
    }

    private void renderTarget(Painter p, float partial) {
        Recipe r = target();
        String title = "Craft: " + r.name();
        p.text(title, PANEL_X + PANEL_W / 2f - p.textWidth(title) / 2f, PANEL_Y + 8, 0xFF404040, false);

        Draw.slot(p, TARGET_X, TARGET_Y, TARGET_SIZE);
        float pop = targetPop < 8 ? Draw.easeOutBack((targetPop + partial) / 8f) : 1;
        float s = 26 * pop;
        Draw.icon(p, r.texture(), TARGET_X + TARGET_SIZE / 2 - s / 2, TARGET_Y + TARGET_SIZE / 2 - s / 2, s);
        String n = r.slots() + " items";
        p.text(n, TARGET_X + TARGET_SIZE / 2f - p.textWidth(n) / 2f, TARGET_Y - 10, 0xFF606060, false);

        // Speed bonus meter: full until par, empties by twice par.
        float par = par();
        float left = Draw.clamp01((2 * par - recipeTicks / 20f) / par);
        float bx = TARGET_X - 3, by = TARGET_Y + TARGET_SIZE + 6, bw = TARGET_SIZE + 6;
        Draw.rect(p, bx, by, bw, 5, 0xFF373737);
        int color = left >= 1 ? 0xFF55FFFF : Draw.mix(0xFFFF5555, 0xFFFFFF55, left);
        Draw.rect(p, bx + 1, by + 1, (bw - 2) * left, 3, color);
        String label = left > 0 ? "BONUS" : "";
        p.text(label, bx + bw / 2f - p.textWidth(label) / 2f, by + 8, 0xFF606060, false);
    }

    private void renderShelf(Painter p, float partial) {
        p.text("Made:", PANEL_X + 10, SHELF_Y + 3, 0xFF404040, false);
        int cap = shelfCapacity();
        int start = Math.max(0, crafted.size() - cap);
        int flying = flyers.size();
        for (int i = start; i < crafted.size() - flying; i++) {
            Draw.icon(p, crafted.get(i), shelfX(i - start), SHELF_Y, 12);
        }
    }

    private static void item(Painter p, String texture, float slotX, float slotY, float slotSize, int tint) {
        float size = slotSize > SLOT ? 22 : 16;
        Draw.icon(p, texture, slotX + (slotSize - size) / 2, slotY + (slotSize - size) / 2, size, tint);
    }

    private static void countLabel(Painter p, String text, float right, float bottom) {
        p.push();
        p.translate(right - 1, bottom - 1);
        p.scale(0.6f, 0.6f);
        p.text(text, -p.textWidth(text), -p.lineHeight() + 1, 0xFFFFFFFF, true);
        p.pop();
    }

    /** Minecraft-style tooltip next to the mouse. */
    private void tooltip(Painter p, String text) {
        float w = p.textWidth(text) + 6, h = p.lineHeight() + 4;
        float x = Math.min(mouseX + 8, CANVAS_W - w - 2), y = Math.max(2, mouseY - h - 4);
        Draw.rect(p, x, y, w, h, 0xF0100010);
        Draw.rect(p, x, y, w, 1, 0xFF5000FF);
        Draw.rect(p, x, y + h - 1, w, 1, 0xFF28007F);
        Draw.rect(p, x, y, 1, h, 0xFF5000FF);
        Draw.rect(p, x + w - 1, y, 1, h, 0xFF28007F);
        p.text(text, x + 3, y + 2, 0xFFFFFFFF, true);
    }

    /** The gray crafting arrow. */
    private static void arrow(Painter p, float x, float cy, int color) {
        Draw.rect(p, x, cy - 2.5f, 12, 5, color);
        for (int i = 0; i < 7; i++) {
            float h = 14 - i * 2;
            Draw.rect(p, x + 12 + i, cy - h / 2, 1, h, color);
        }
    }

    // ---------------------------------------------------------------- bot / test access

    public int cursor() { return cursor; }
    public int gridItem(int i) { return grid[i]; }
    public int[] inventory() { return inventory; }
    public int recipesCrafted() { return recipeIndex; }
    public int recipeTicks() { return recipeTicks; }
    public boolean ready() { return matches(); }
    public float gridSlotX(int i) { return GRID_X + (i % 3 + 0.5f) * SLOT; }
    public float gridSlotY(int i) { return GRID_Y + (i / 3 + 0.5f) * SLOT; }
    public float invSlotX(int i) { return invX(i) + SLOT / 2; }
    public float invSlotY(int i) { return invY(i) + SLOT / 2; }
    public float outputX() { return OUT_X + OUT_SIZE / 2; }
    public float outputY() { return OUT_Y + OUT_SIZE / 2; }

    @Override public int score() { return score; }
}
