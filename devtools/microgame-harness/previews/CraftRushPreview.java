import github.daniellaur.dmgplus.client.microgame.*;
import github.daniellaur.dmgplus.client.microgame.games.*;

import java.util.*;

/** Preview + balance bots for CraftRushGame (bots use the real mouse handlers). */
public class CraftRushPreview {

    /**
     * @param interval  ticks between mouse actions
     * @param knows     chance the bot knows a recipe (otherwise it waits for the ghost hint)
     * @param drag      sweeps over slots with the button held instead of clicking each one
     * @param slip      chance a placement lands in a random wrong slot
     */
    static Harness.Driver bot(int interval, float knows, boolean drag, float slip, long botSeed) {
        Random rnd = new Random(botSeed);
        int[] state = {-1, 0, 0}; // recipe index seen, knows it?, dragging?
        int[] wait = {0};
        return (g, t) -> {
            CraftRushGame game = (CraftRushGame) g;
            if (state[0] != game.recipesCrafted()) {
                state[0] = game.recipesCrafted();
                state[1] = rnd.nextFloat() < knows ? 1 : 0;
                wait[0] = 6 + rnd.nextInt(6); // read the target
            }
            if (wait[0] > 0) { wait[0]--; return; }
            if (state[1] == 0 && game.recipeTicks() < 30) return;
            if (t % interval != 0) return;
            act(game, drag, slip, rnd, state);
        };
    }

    static void act(CraftRushGame g, boolean drag, float slip, Random rnd, int[] state) {
        int[] want = g.ghost();
        // Wrong items first: take them out.
        for (int i = 0; i < 9; i++) {
            if (g.gridItem(i) != -1 && g.gridItem(i) != want[i] && !g.ready()) {
                release(g, state);
                g.mousePressed(g.gridSlotX(i), g.gridSlotY(i), true);
                g.mouseReleased(g.gridSlotX(i), g.gridSlotY(i), true);
                return;
            }
        }
        if (g.ready()) {
            release(g, state);
            g.mousePressed(g.outputX(), g.outputY(), false);
            g.mouseReleased(g.outputX(), g.outputY(), false);
            return;
        }
        int held = g.cursor();
        for (int i = 0; i < 9; i++) {
            if (want[i] == -1 || g.gridItem(i) == want[i] || want[i] != held) continue;
            int slot = i;
            if (rnd.nextFloat() < slip) slot = rnd.nextInt(9);
            float x = g.gridSlotX(slot), y = g.gridSlotY(slot);
            if (drag && state[2] == 1) {
                g.mouseMoved(x, y);
            } else {
                g.mouseMoved(x, y);
                g.mousePressed(x, y, false);
                if (drag) state[2] = 1;
                else g.mouseReleased(x, y, false);
            }
            return;
        }
        // Need another ingredient.
        release(g, state);
        for (int i = 0; i < 9; i++) {
            if (want[i] == -1 || g.gridItem(i) == want[i]) continue;
            int[] inv = g.inventory();
            for (int s = 0; s < inv.length; s++) {
                if (inv[s] == want[i]) {
                    g.mouseMoved(g.invSlotX(s), g.invSlotY(s));
                    g.mousePressed(g.invSlotX(s), g.invSlotY(s), false);
                    g.mouseReleased(g.invSlotX(s), g.invSlotY(s), false);
                    return;
                }
            }
        }
    }

    static void release(CraftRushGame g, int[] state) {
        if (state[2] == 1) {
            g.mouseReleased(0, 0, false);
            state[2] = 0;
        }
    }

    public static void main(String[] args) throws Exception {
        Harness.setup(args);
        int s1 = Harness.play(new CraftRushGame(), 5, 1.6f, 50000, 42L, bot(3, 1f, true, 0, 1), "craft", 10, 45, 60, 180, 400, 800);
        int s2 = Harness.play(new CraftRushGame(), 8, 2.2f, 45000, 3L, bot(7, 0f, false, 0.15f, 2), "craft_hint", 75, 300);
        System.out.println("preview scores: " + s1 + " " + s2);
        // UI close-ups: a tooltip on hover, then an ingredient carried toward the grid.
        Harness.play(new CraftRushGame(), 5, 1.6f, 50000, 42L, (g, t) -> {
            CraftRushGame c = (CraftRushGame) g;
            if (t == 5) c.mouseMoved(c.invSlotX(3), c.invSlotY(3));
            if (t == 20) c.mousePressed(c.invSlotX(6), c.invSlotY(6), false);
            if (t > 20) {
                float k = Math.min(1, (t - 20) / 10f);
                c.mouseMoved(Draw.lerp(k, c.invSlotX(6), c.gridSlotX(4) + 14), Draw.lerp(k, c.invSlotY(6), c.gridSlotY(4) + 6));
            }
        }, "craft_ui", 45, 58);

        float[][] settings = {{1.5f, 38000}, {1.5f, 55000}, {2.5f, 38000}, {2.5f, 55000}};
        for (float[] st : settings) {
            int n = 6;
            int[] strong = new int[n], avg = new int[n], sloppy = new int[n], idle = new int[n];
            int crafts = 0;
            for (int i = 0; i < n; i++) {
                long seed = 300 + i * 13;
                CraftRushGame g = new CraftRushGame();
                strong[i] = Harness.simulate(g, st[0], (int) st[1], seed, bot(3, 1f, true, 0, i));
                crafts += g.recipesCrafted();
                avg[i] = Harness.simulate(new CraftRushGame(), st[0], (int) st[1], seed, bot(5, 0.6f, false, 0.05f, i));
                sloppy[i] = Harness.simulate(new CraftRushGame(), st[0], (int) st[1], seed, bot(8, 0.1f, false, 0.15f, i));
                idle[i] = Harness.simulate(new CraftRushGame(), st[0], (int) st[1], seed, (gg, t) -> {});
            }
            System.out.printf("speed %.1f %ds: strong %s (%.1f crafts) avg %s sloppy %s idle %s%n", st[0], (int) st[1] / 1000,
                    Arrays.toString(strong), crafts / (float) n, Arrays.toString(avg), Arrays.toString(sloppy), Arrays.toString(idle));
        }
    }
}
