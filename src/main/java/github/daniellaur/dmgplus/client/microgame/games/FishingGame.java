package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Keys;
import github.daniellaur.dmgplus.client.microgame.Microgame;
import github.daniellaur.dmgplus.client.microgame.MicrogameInput;
import github.daniellaur.dmgplus.client.microgame.Painter;
import github.daniellaur.dmgplus.client.microgame.Particles;
import github.daniellaur.dmgplus.client.microgame.PlayerDoll;
import github.daniellaur.dmgplus.client.microgame.Sfx;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/**
 * Fishing Frenzy: as many casts as you can fit in, each one three small skill tests.
 * <ol>
 *   <li><b>Cast:</b> hold SPACE (or the mouse) and a power bar sweeps back and forth over the
 *   water; let go to cast that far. Farther water holds rarer fish, and every cast has a "hot
 *   spot" (bubbles and fish shadows, sometimes golden) where the bite comes faster and the catch
 *   is better.</li>
 *   <li><b>Bite:</b> wait while the bobber floats. Little nibbles are fake-outs; when bubbles race
 *   in and the bobber gets pulled under, press quickly. Too early or too late and the fish is gone.
 *   A lightning-fast hook ("Perfect!") gives the reel a head start.</li>
 *   <li><b>Reel:</b> keep the fish inside the green zone: hold to raise it, let go to let it sink.
 *   The catch bar fills while the fish is inside and drains outside. Rarer fish dart about more;
 *   the pufferfish is the wildest.</li>
 * </ol>
 * Score is the value of everything you land: cod 3, salmon 5, tropical fish 8, pufferfish 14,
 * treasure 18-28 (name tag, saddle, nautilus shell, enchanted book). The hot spots, bite timings,
 * fish rolls and fish movement come from the round seed and the cast number, so everyone fishes
 * the same sea. Doing nothing catches nothing.
 */
public final class FishingGame implements Microgame {

    // ---------------------------------------------------------------- layout

    public static final float WATER_Y = 100;
    private static final float DOCK_Y = WATER_Y - 6;
    private static final float DOCK_END = 60;
    private static final float PLAYER_X = 30;
    private static final float DOLL_SCALE = 1.15f;
    public static final float NEAR_X = 114;
    public static final float FAR_X = 304;
    private static final float SEABED_Y = 166;
    private static final float BAR_Y = WATER_Y - 22;

    // Reel panel (left, between you and the water).
    private static final float PANEL_X = 66;
    private static final float PANEL_Y = 8;
    private static final float PANEL_W = 36;
    /** Height of the reel track, in units; fish and zone positions are measured up from its bottom. */
    public static final float TRACK_H = 96;
    private static final float PANEL_H = TRACK_H + 12;

    // ---------------------------------------------------------------- tuning

    /** Half-width of a hot spot, in cast-distance units (0..1). */
    public static final float HOT_W = 0.07f;
    private static final int CATCH_TICKS = 14;
    private static final int FAIL_TICKS = 14;
    private static final int PERFECT_TICKS = 3;

    public enum Fish {
        COD("item/cod", "Cod", 3, false, 26, 40, 34, 0.06f),
        SALMON("item/salmon", "Salmon", 5, false, 18, 30, 52, 0.09f),
        TROPICAL("item/tropical_fish", "Tropical Fish", 8, false, 8, 16, 32, 0.16f),
        PUFFERFISH("item/pufferfish", "Pufferfish", 14, false, 6, 14, 72, 0.25f),
        NAME_TAG("item/name_tag", "Name Tag", 18, true, 28, 42, 60, 0.045f),
        SADDLE("item/saddle", "Saddle", 20, true, 28, 42, 60, 0.045f),
        NAUTILUS("item/nautilus_shell", "Nautilus Shell", 24, true, 26, 40, 64, 0.05f),
        BOOK("item/enchanted_book", "Enchanted Book", 28, true, 24, 38, 66, 0.055f);

        public final String texture;
        public final String label;
        public final int value;
        public final boolean treasure;
        /** Ticks between new swim targets (min, max). */
        final int moveMin, moveMax;
        /** How far a new target may be from the current position, in track units. */
        final float range;
        /** How quickly the fish moves toward its target (fraction per tick). */
        final float ease;

        Fish(String texture, String label, int value, boolean treasure, int moveMin, int moveMax, float range, float ease) {
            this.texture = texture;
            this.label = label;
            this.value = value;
            this.treasure = treasure;
            this.moveMin = moveMin;
            this.moveMax = moveMax;
            this.range = range;
            this.ease = ease;
        }
    }

    public enum Phase { READY, CHARGE, FLY, WAIT, BITE, REEL, CATCH, FAIL }

    private record Popup(String text, float x, float y, int color, int[] age, int life) {
    }

    private static final class Bubble {
        float x, y, prevX, prevY, vx, vy;
        int age, life;
    }

    // ---------------------------------------------------------------- state

    private final Particles particles = new Particles(0.25f);
    private final List<Bubble> bubbles = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private final List<Fish> catches = new ArrayList<>();
    private final Random fx = new Random();
    private Consumer<Sfx> sound;
    private long seed;
    private float speed;
    private int anim;

    private Phase phase = Phase.READY;
    private int phaseTick;
    private int castIndex;
    private boolean spaceHeld, mouseHeld;

    // Current cast (rolled from the seed and the cast number).
    private float hotD;
    private boolean golden;
    private float castRoll;
    private int biteBase;
    private float[] nibbleFracs = new float[0];
    private int approachSide;
    private Random fishRng;
    private Fish treasurePick;

    private int chargeTicks;
    private float power;
    private float landD;
    private boolean onHotSpot;
    private Fish fish;
    private int biteAt;
    private int window;
    private int[] nibbles = new int[0];

    // Reel minigame (track units, measured up from the bottom of the track).
    private float zonePos, zoneVel, prevZonePos;
    private float zoneH;
    private float fishPos, prevFishPos, fishTarget;
    private int nextFishMove;
    private float progress, prevProgress;
    private boolean perfect;
    private int lastQuarter;

    private int score;
    private int perfectHooks;
    private int fails;

    @Override public String instruction() { return "FISHING FRENZY!"; }
    @Override public String[] controls() { return new String[]{"HOLD SPACE", "MOUSE"}; }
    @Override public String[] howTo() {
        return new String[]{"Hold & release to cast: far = rare fish.", "Hook it when the bobber dips!", "Keep the fish in the green zone."};
    }
    @Override public int accentColor() { return 0xFF2F6FD6; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.seed = seed;
        this.sound = sound;
        this.speed = Math.max(1f, Math.min(3f, speed));
        this.window = Math.max(7, Math.round(10 - 2.5f * (this.speed - 1.5f)));
        newCast();
    }

    /** Rolls the next cast's sea: hot spot, fish luck, bite timing, nibbles. */
    private void newCast() {
        Random r = new Random(seed * 7919L + castIndex * 104729L + 17);
        hotD = 0.2f + r.nextFloat() * 0.75f;
        golden = r.nextFloat() < 0.2f;
        castRoll = r.nextFloat();
        biteBase = 24 + r.nextInt(27);
        int n = r.nextInt(this.speed >= 2f ? 3 : 2) + (r.nextFloat() < 0.5f ? 1 : 0);
        nibbleFracs = new float[n];
        for (int i = 0; i < n; i++) nibbleFracs[i] = 0.15f + r.nextFloat() * 0.6f;
        approachSide = r.nextBoolean() ? 1 : -1;
        Fish[] treasures = {Fish.NAME_TAG, Fish.SADDLE, Fish.NAUTILUS, Fish.BOOK};
        treasurePick = treasures[r.nextInt(treasures.length)];
        fishRng = new Random(r.nextLong());
        castIndex++;
    }

    // ---------------------------------------------------------------- input

    @Override
    public void keyPressed(int key) {
        if (key != Keys.SPACE || spaceHeld) return;
        spaceHeld = true;
        press();
    }

    @Override
    public void keyReleased(int key) {
        if (key != Keys.SPACE) return;
        spaceHeld = false;
        release();
    }

    @Override
    public void mousePressed(float x, float y, boolean right) {
        if (mouseHeld) return;
        mouseHeld = true;
        press();
    }

    @Override
    public void mouseReleased(float x, float y, boolean right) {
        mouseHeld = false;
        release();
    }

    private boolean holding() {
        return spaceHeld || mouseHeld;
    }

    private void press() {
        switch (phase) {
            case READY -> {
                setPhase(Phase.CHARGE);
                chargeTicks = 0;
                power = 0;
            }
            case WAIT -> fail("Too early!");
            case BITE -> hook();
            default -> { }
        }
    }

    private void release() {
        if (phase == Phase.CHARGE && !holding()) cast();
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseTick = 0;
    }

    // ---------------------------------------------------------------- logic

    /** Ticks for the power bar to sweep from empty to full. */
    private float sweepTicks() {
        return 16 - 4 * (speed - 1.5f);
    }

    private static float triangle(float t) {
        float x = t % 2;
        return x <= 1 ? x : 2 - x;
    }

    private void cast() {
        landD = power;
        setPhase(Phase.FLY);
        sound.accept(Sfx.CAST);
    }

    private int flyTicks() {
        return 8 + Math.round(6 * landD);
    }

    public static float distToX(float d) {
        return NEAR_X + d * (FAR_X - NEAR_X);
    }

    private void land() {
        float x = distToX(landD);
        onHotSpot = Math.abs(landD - hotD) <= HOT_W;
        float q = 0.55f * landD + (onHotSpot ? 0.22f : 0) + (onHotSpot && golden ? 0.25f : 0) + castRoll * 0.4f;
        if (q < 0.3f) fish = Fish.COD;
        else if (q < 0.5f) fish = Fish.SALMON;
        else if (q < 0.68f) fish = Fish.TROPICAL;
        else if (q < 0.93f) fish = Fish.PUFFERFISH;
        else fish = treasurePick;

        float wait = biteBase * (onHotSpot ? 0.55f : 1f) / (1 + 0.2f * (speed - 1.5f));
        biteAt = Math.max(14, Math.round(wait));
        nibbles = new int[nibbleFracs.length];
        for (int i = 0; i < nibbles.length; i++) nibbles[i] = Math.round(nibbleFracs[i] * (biteAt - 18));

        particles.burst(x, WATER_Y, 10, 2.2f, new int[]{0xFFFFFFFF, 0xFFB8D8FF, 0xFF7FB0FF}, 2f, 10);
        if (onHotSpot) {
            popups.add(new Popup(golden ? "GOLDEN SPOT!" : "HOT SPOT!", x, WATER_Y - 28, golden ? 0xFFFFD040 : 0xFF80FFFF, new int[1], 26));
            sound.accept(Sfx.note(golden ? 9 : 7));
        }
        setPhase(Phase.WAIT);
    }

    private void hook() {
        perfect = phaseTick <= PERFECT_TICKS;
        if (perfect) {
            perfectHooks++;
            popups.add(new Popup("PERFECT!", distToX(landD), WATER_Y - 12, 0xFFFFFF55, new int[1], 22));
            sound.accept(Sfx.note(8));
        }
        sound.accept(Sfx.REEL);
        particles.burst(distToX(landD), WATER_Y, 12, 2.6f, new int[]{0xFFFFFFFF, 0xFFB8D8FF}, 2.2f, 12);
        // Reel setup: catch zone at the bottom, the fish somewhere above it.
        zoneH = (30 - 4 * (speed - 1.5f)) * (fish.treasure ? 0.85f : 1f);
        zonePos = prevZonePos = 0;
        zoneVel = 0;
        fishPos = prevFishPos = fishTarget = TRACK_H * (0.35f + fishRng.nextFloat() * 0.4f);
        nextFishMove = 6;
        progress = prevProgress = perfect ? 0.45f : 0.3f;
        lastQuarter = (int) (progress * 4);
        setPhase(Phase.REEL);
    }

    private void fail(String text) {
        fails++;
        sound.accept(Sfx.WRONG);
        popups.add(new Popup(text, phase == Phase.REEL || phase == Phase.WAIT || phase == Phase.BITE ? distToX(landD) : 160,
                BAR_Y - 12, 0xFFFF6060, new int[1], 24));
        setPhase(Phase.FAIL);
    }

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        anim++;
        tickBubbles();
        for (int i = popups.size() - 1; i >= 0; i--) {
            Popup pop = popups.get(i);
            if (++pop.age()[0] > pop.life()) popups.remove(i);
        }
        prevZonePos = zonePos;
        prevFishPos = fishPos;
        prevProgress = progress;
        ambientBubbles();
        if (!playing) return;

        phaseTick++;
        switch (phase) {
            case CHARGE -> {
                chargeTicks++;
                power = triangle(chargeTicks / sweepTicks());
                if (!holding()) cast(); // released between ticks
            }
            case FLY -> {
                if (phaseTick >= flyTicks()) land();
            }
            case WAIT -> tickWait();
            case BITE -> {
                if (phaseTick > window) fail("It got away!");
            }
            case REEL -> tickReel();
            case CATCH -> {
                if (phaseTick >= CATCH_TICKS) {
                    landCatch();
                    newCast();
                    setPhase(Phase.READY);
                }
            }
            case FAIL -> {
                if (phaseTick >= FAIL_TICKS) {
                    newCast();
                    setPhase(Phase.READY);
                }
            }
            default -> { }
        }
    }

    private void tickWait() {
        float bx = distToX(landD);
        for (int n : nibbles) {
            if (phaseTick == n) {
                particles.burst(bx, WATER_Y, 3, 1.2f, new int[]{0xFFFFFFFF, 0xFFB8D8FF}, 1.5f, 6);
            }
        }
        // The fish's bubble trail racing in just under the surface.
        int left = biteAt - phaseTick;
        if (left <= 18 && left > 0) {
            float x = bx + approachSide * left * 2.6f;
            spawnBubble(x + fx.nextFloat() * 2 - 1, WATER_Y + 2 + fx.nextFloat() * 3, 0, -0.15f, 10);
        }
        if (phaseTick >= biteAt) {
            setPhase(Phase.BITE);
            sound.accept(Sfx.BITE);
            particles.burst(bx, WATER_Y, 14, 2.8f, new int[]{0xFFFFFFFF, 0xFFB8D8FF, 0xFF6FA8FF}, 2.2f, 12);
        }
    }

    private void tickReel() {
        // Catch zone: rises while held, sinks when released, bounces off the bottom.
        zoneVel += holding() ? 0.36f : -0.30f;
        zoneVel *= 0.91f;
        zonePos += zoneVel;
        if (zonePos < 0) {
            zonePos = 0;
            zoneVel = -zoneVel * 0.35f;
        } else if (zonePos > TRACK_H - zoneH) {
            zonePos = TRACK_H - zoneH;
            zoneVel = 0;
        }

        // The fish picks new targets; harder fish change their mind often and dart far.
        float agility = 0.85f + 0.3f * (speed - 1.5f);
        if (--nextFishMove <= 0) {
            float range = fish.range;
            float to = fishPos + (fishRng.nextFloat() * 2 - 1) * range;
            if (fish.treasure) to -= range * 0.25f; // treasure is heavy and keeps sinking
            if (fish == Fish.SALMON && fishRng.nextFloat() < 0.25f) to = fishPos + Math.signum(to - fishPos) * range * 1.4f; // leap
            fishTarget = Math.max(5, Math.min(TRACK_H - 5, to));
            int gap = fish.moveMin + fishRng.nextInt(fish.moveMax - fish.moveMin + 1);
            if (fish == Fish.PUFFERFISH && fishRng.nextFloat() < 0.3f) gap += 12; // sudden pauses between darts
            nextFishMove = Math.max(4, Math.round(gap / agility));
        }
        fishPos += (fishTarget - fishPos) * Math.min(0.5f, fish.ease * agility);

        boolean inside = fishInside();
        float fill = (fish == Fish.PUFFERFISH || fish.treasure) ? 0.021f : 0.026f;
        progress += inside ? fill : -0.014f;
        if (inside && phaseTick % 6 == 0) sound.accept(Sfx.CLICK);
        int quarter = (int) (Math.max(0, progress) * 4);
        if (quarter > lastQuarter && quarter < 4) sound.accept(Sfx.note(2 + quarter * 2));
        lastQuarter = quarter;
        if (inside && anim % 3 == 0) {
            particles.burst(distToX(landD), WATER_Y, 1, 1.4f, new int[]{0xFFFFFFFF, 0xFFB8D8FF}, 1.5f, 6);
        }

        if (progress >= 1) {
            progress = 1;
            setPhase(Phase.CATCH);
            sound.accept(Sfx.REEL);
            particles.burst(distToX(landD), WATER_Y, 16, 3f, new int[]{0xFFFFFFFF, 0xFFB8D8FF, 0xFF6FA8FF}, 2.4f, 14);
        } else if (progress <= 0) {
            progress = 0;
            fail("It escaped!");
        }
    }

    private boolean fishInside() {
        return fishPos >= zonePos - 1 && fishPos <= zonePos + zoneH + 1;
    }

    private void landCatch() {
        score += fish.value;
        catches.add(fish);
        float x = PLAYER_X + 4, y = DOCK_Y - 46;
        popups.add(new Popup("+" + fish.value + " " + fish.label, Math.max(60, x + 30), y, fish.treasure ? 0xFFFFD040 : (fish.value >= 8 ? 0xFF55FFFF : 0xFFFFFFFF), new int[1], 30));
        particles.burst(x, y + 10, fish.treasure ? 18 : 10, 2.2f,
                fish.treasure ? new int[]{0xFFFFD040, 0xFFFFFFFF, 0xFFFF9AFF} : new int[]{0xFF7FFF7F, 0xFFFFFFFF}, 2f, 14);
        sound.accept(Sfx.CATCH);
        sound.accept(fish.treasure ? Sfx.CHEST : Sfx.XP);
        if (fish.treasure) sound.accept(Sfx.XP);
    }

    // ---------------------------------------------------------------- bubbles

    private void spawnBubble(float x, float y, float vx, float vy, int life) {
        Bubble b = new Bubble();
        b.x = b.prevX = x;
        b.y = b.prevY = y;
        b.vx = vx;
        b.vy = vy;
        b.life = life;
        bubbles.add(b);
    }

    private void tickBubbles() {
        for (int i = bubbles.size() - 1; i >= 0; i--) {
            Bubble b = bubbles.get(i);
            b.prevX = b.x;
            b.prevY = b.y;
            b.x += b.vx + (float) Math.sin((b.age + i) * 0.5f) * 0.15f;
            b.y += b.vy;
            if (++b.age >= b.life || b.y < WATER_Y + 1) bubbles.remove(i);
        }
    }

    /** Hot spot bubble column (visible while you can still aim at it). */
    private void ambientBubbles() {
        boolean aiming = phase == Phase.READY || phase == Phase.CHARGE || phase == Phase.FLY || phase == Phase.WAIT;
        if (aiming && anim % (golden ? 3 : 4) == 0) {
            float x = distToX(hotD) + (fx.nextFloat() * 2 - 1) * 9;
            spawnBubble(x, SEABED_Y - 4 - fx.nextFloat() * 20, 0, -0.9f - fx.nextFloat() * 0.5f, 80);
        }
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void render(Painter p, float partial) {
        float time = anim + partial;
        renderSky(p, time);
        renderWater(p, time);
        renderHotSpot(p, time);
        renderBubbles(p, partial);
        renderDock(p);
        renderAngler(p, partial, time);
        particles.render(p, partial);
        renderPowerBar(p, partial, time);
        if (phase == Phase.REEL || (phase == Phase.CATCH && phaseTick < 6)) renderReel(p, partial, time);
        renderCatches(p);
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            float rise = Draw.easeOutCubic(t / 10f) * 8;
            float half = p.textWidth(pop.text()) / 2f + 2;
            float x = Math.max(half, Math.min(CANVAS_W - half, pop.x()));
            Draw.outlinedText(p, pop.text(), x, pop.y() - rise, Draw.fade(pop.color(), (pop.life() - t) / 8f));
        }
    }

    private void renderSky(Painter p, float time) {
        Draw.gradient(p, 0, 0, CANVAS_W, WATER_Y * 0.55f, 0xFF2E2260, 0xFFB5507A);
        Draw.gradient(p, 0, WATER_Y * 0.55f, CANVAS_W, WATER_Y * 0.45f + 1, 0xFFB5507A, 0xFFFFB066);
        // A big square sun sinking into the sea.
        float sx = 232, sy = WATER_Y - 10;
        Draw.rect(p, sx - 26, sy - 26, 52, 52, 0x22FFE0A0);
        Draw.rect(p, sx - 20, sy - 20, 40, 40, 0x40FFD890);
        Draw.rect(p, sx - 14, sy - 14, 28, 28, 0xFFFFE070);
        Draw.rect(p, sx - 14, sy + 2, 28, 3, 0xFFFFC050);
        // Flat pink clouds.
        for (int i = 0; i < 4; i++) {
            float w = 40 + (i % 3) * 16;
            float span = CANVAS_W + 120;
            float x = ((i * 97 + time * (0.05f + i * 0.02f)) % span) - 60;
            float y = 10 + i * 13;
            Draw.rect(p, x, y, w, 6, 0xC0FFB6C8);
            Draw.rect(p, x + 8, y - 3, w * 0.5f, 3, 0xC0FFC8D6);
            Draw.rect(p, x, y + 5, w, 1, 0xC0E890B0);
        }
        // Far island silhouettes.
        int island = 0xFF4A2C5E;
        Draw.rect(p, 150, WATER_Y - 6, 48, 6, island);
        Draw.rect(p, 158, WATER_Y - 10, 26, 4, island);
        Draw.rect(p, 168, WATER_Y - 20, 4, 10, island);
        Draw.rect(p, 162, WATER_Y - 28, 16, 8, island);
        Draw.rect(p, 284, WATER_Y - 5, 36, 5, island);
        Draw.rect(p, 294, WATER_Y - 9, 20, 4, island);
    }

    private void renderWater(Painter p, float time) {
        int frame = (int) (time / 2) % 32;
        for (float x = 0; x < CANVAS_W; x += 16) {
            for (float y = WATER_Y; y < CANVAS_H; y += 16) {
                p.texture("block/water_still", x, y, 16, Math.min(16, CANVAS_H - y), 0, frame * 16, 16,
                        Math.round(Math.min(16, CANVAS_H - y)), 16, 512, 0xFF3F76E4);
            }
        }
        // Sunset glow on the surface, darker depths below.
        Draw.gradient(p, 0, WATER_Y, CANVAS_W, 22, 0x60FF9A60, 0x00FF9A60);
        Draw.gradient(p, 0, WATER_Y + 20, CANVAS_W, CANVAS_H - WATER_Y - 20, 0x00001030, 0x90001030);
        // Seabed.
        for (float x = 0; x < CANVAS_W; x += 12) {
            Draw.block(p, ((int) x / 12) % 3 == 0 ? "gravel" : "sand", x, SEABED_Y, 12, 0xFF7090B0);
        }
        Draw.rect(p, 0, SEABED_Y, CANVAS_W, CANVAS_H - SEABED_Y, 0x50001030);
        // Seagrass, kelp and coral (the plants are animated strips: 18 / 20 frames of 16x16).
        String[] corals = {"block/tube_coral", "block/brain_coral", "block/fire_coral_fan"};
        for (int i = 0; i < 10; i++) {
            float x = 70 + i * 26 + (i % 2) * 9;
            int kind = (i * 7) % 5;
            if (kind <= 1) {
                p.texture("block/seagrass", x, SEABED_Y - 12, 12, 12, 0, ((int) (time / 3) + i) % 18 * 16, 16, 16, 16, 288, 0xFF9FC0D0);
            } else if (kind == 2) {
                for (int k = 0; k < 2; k++) {
                    p.texture("block/kelp_plant", x, SEABED_Y - 12 - k * 12, 12, 12, 0, ((int) (time / 3) + i + k) % 20 * 16, 16, 16, 16, 320, 0xFF9FC0D0);
                }
            } else {
                Draw.icon(p, corals[i % 3], x, SEABED_Y - 11, 11, 0xFFB0B8D0);
            }
        }
        // Sun reflection: shimmering streaks under the sun.
        for (int i = 0; i < 6; i++) {
            float w = 30 - i * 4 + (float) Math.sin(time * 0.15f + i) * 4;
            Draw.rect(p, 232 - w / 2, WATER_Y + 2 + i * 4, w, 1.5f, Draw.withAlpha(0xFFFFE090, 150 - i * 20));
        }
        Draw.rect(p, 0, WATER_Y, CANVAS_W, 1, 0x90FFFFFF);
    }

    /** Fish shadows circling under the hot spot, and glints on a golden one. */
    private void renderHotSpot(Painter p, float time) {
        boolean show = phase == Phase.READY || phase == Phase.CHARGE || phase == Phase.FLY || phase == Phase.WAIT;
        if (!show) return;
        float hx = distToX(hotD);
        for (int i = 0; i < 3; i++) {
            double a = time * 0.06 + i * Math.PI * 2 / 3;
            float x = hx + (float) Math.cos(a) * 12;
            float y = WATER_Y + 18 + i * 5 + (float) Math.sin(a) * 3;
            boolean right = Math.sin(a) < 0;
            int shade = golden ? 0x90604000 : 0x80001830;
            // The cod item lies diagonally (head bottom-left): turn it level. Facing right is the same
            // turned upside down, which a silhouette doesn't show (no mirroring, so nothing gets culled).
            p.push();
            p.translate(x, y);
            p.rotate((float) Math.PI / 4 + (right ? (float) Math.PI : 0));
            p.texture("item/cod", -6, -6, 12, 12, 0, 0, 16, 16, 16, 16, shade);
            p.pop();
        }
        // Ripples on the surface.
        float ripple = (time * 0.5f) % 16;
        Draw.rect(p, hx - ripple, WATER_Y, ripple * 2, 1, Draw.withAlpha(0xFFFFFFFF, Math.round(160 * (1 - ripple / 16))));
        if (golden && anim % 6 < 3) {
            float gx = hx + (fx.nextFloat() * 2 - 1) * 12;
            Draw.rect(p, gx - 1, WATER_Y - 3, 3, 1, 0xFFFFF080);
            Draw.rect(p, gx, WATER_Y - 4, 1, 3, 0xFFFFF080);
        }
    }

    private void renderBubbles(Painter p, float partial) {
        for (Bubble b : bubbles) {
            float x = Draw.lerp(partial, b.prevX, b.x), y = Draw.lerp(partial, b.prevY, b.y);
            p.texture("particle/bubble", x - 1.5f, y - 1.5f, 3, 3, 0, 0, 8, 8, 8, 8, 0xE0FFFFFF);
        }
    }

    private void renderDock(Painter p) {
        // Posts down into the water, planks on top.
        for (float x : new float[]{6, DOCK_END - 14}) {
            for (float y = DOCK_Y + 4; y < SEABED_Y; y += 10) {
                Draw.block(p, "oak_log", x, y, 10, y > WATER_Y ? 0xFF8AA0C8 : Draw.WHITE);
            }
        }
        for (float x = 0; x < DOCK_END; x += 12) {
            float w = Math.min(12, DOCK_END - x);
            p.texture("block/oak_planks", x, DOCK_Y, w, 6, 0, 0, Math.round(16 * w / 12), 8, 16, 16, Draw.WHITE);
        }
        Draw.rect(p, 0, DOCK_Y, DOCK_END, 1, 0x60FFFFFF);
        Draw.rect(p, 0, DOCK_Y + 6, DOCK_END, 1, 0x80000000);
        // A barrel of catches next to you.
        Draw.block(p, "barrel_side", 2, DOCK_Y - 12, 12);
    }

    private void renderAngler(Painter p, float partial, float time) {
        // Arm and rod angles by phase.
        float rodAngle; // radians above horizontal, pointing right
        float arm;
        float charge = phase == Phase.CHARGE ? triangle((chargeTicks + partial) / sweepTicks()) : 0;
        switch (phase) {
            case CHARGE -> {
                rodAngle = 1.0f + charge * 1.1f; // pulled back over the shoulder as power builds
                arm = 2.2f + charge * 0.5f;
            }
            case FLY -> {
                float t = Draw.clamp01((phaseTick + partial) / 4f);
                rodAngle = Draw.lerp(Draw.easeOutCubic(t), 2.0f, 0.55f);
                arm = Draw.lerp(t, 2.6f, 1.4f);
            }
            case REEL -> {
                rodAngle = 0.75f + (float) Math.sin(time * 0.9f) * 0.06f - (holding() ? 0.12f : 0);
                arm = 1.6f + (holding() ? 0.15f : 0);
            }
            case CATCH -> {
                float t = Draw.clamp01((phaseTick + partial) / 5f);
                rodAngle = Draw.lerp(t, 0.75f, 1.35f);
                arm = 2.1f;
            }
            default -> {
                rodAngle = 0.62f;
                arm = 1.3f;
            }
        }
        boolean sad = phase == Phase.FAIL && phaseTick < 10;
        PlayerDoll.draw(p, PLAYER_X, DOCK_Y, DOLL_SCALE, true, 0, arm, 0.15f, null, sad ? 0xFFFFC0C0 : Draw.WHITE);

        float shoulderY = DOCK_Y - 22 * DOLL_SCALE;
        float handX = PLAYER_X + (float) Math.sin(arm) * 11 * DOLL_SCALE;
        float handY = shoulderY + (float) Math.cos(arm) * 11 * DOLL_SCALE;
        float len = 34;
        float tipX = handX + (float) Math.cos(rodAngle) * len;
        float tipY = handY - (float) Math.sin(rodAngle) * len;
        float bend = phase == Phase.REEL ? 7 : 0;
        rod(p, handX, handY, tipX, tipY + bend, bend);
        tipY += bend;

        // Line and bobber.
        float bx = distToX(landD);
        switch (phase) {
            case FLY -> {
                float t = Draw.clamp01((phaseTick + partial) / flyTicks());
                float x = Draw.lerp(t, tipX, bx);
                float y = Draw.lerp(t, tipY, WATER_Y - 1) - (float) Math.sin(t * Math.PI) * (24 + 36 * landD);
                line(p, tipX, tipY, x, y, 2, 0xB0FFFFFF);
                bobber(p, x, y);
            }
            case WAIT, BITE -> {
                float y = WATER_Y - 1 + (float) Math.sin(time * 0.25f) * 0.6f;
                if (phase == Phase.WAIT) {
                    for (int n : nibbles) {
                        if (phaseTick >= n && phaseTick < n + 3) y += 2;
                    }
                } else {
                    y += 5 + (float) Math.sin(time * 2.1f);
                    Draw.headline(p, "!", bx, WATER_Y - 22, 2f, 0xFFFFFF55);
                }
                line(p, tipX, tipY, bx, y, 8, 0xB0FFFFFF);
                bobber(p, bx, y);
            }
            case REEL -> {
                float shake = (float) Math.sin(time * 3.3f) * 1.2f;
                line(p, tipX, tipY, bx + shake, WATER_Y + 2, 0, 0xE0FFFFFF);
                // Your fish thrashing just under the surface.
                float ty = WATER_Y + 6 + (float) Math.sin(time * 1.7f) * 2;
                p.texture(fish.texture, bx - 5 + shake, ty - 4, 10, 10, 0, 0, 16, 16, 16, 16, 0x90203050);
            }
            case CATCH -> {
                float t = Draw.clamp01((phaseTick + partial) / CATCH_TICKS);
                float x = Draw.lerp(t, bx, PLAYER_X + 4);
                float y = Draw.lerp(t, WATER_Y, DOCK_Y - 40) - (float) Math.sin(t * Math.PI) * 46;
                line(p, tipX, tipY, x, y - 5, 0, 0xB0FFFFFF);
                p.push();
                p.translate(x, y);
                p.rotate(t * 6.3f);
                p.texture(fish.texture, -7, -7, 14, 14, 0, 0, 16, 16, 16, 16, Draw.WHITE);
                p.pop();
                if (fish.treasure && anim % 2 == 0) {
                    particles.burst(x, y, 1, 1f, new int[]{0xFFFFF080, 0xFFFF9AFF}, 1.5f, 8);
                }
            }
            case FAIL -> {
                // Empty line whipping back.
                float t = Draw.clamp01((phaseTick + partial) / 6f);
                float x = Draw.lerp(t, bx, tipX), y = Draw.lerp(t, WATER_Y, tipY + 6);
                if (t < 1) line(p, tipX, tipY, x, y, 0, 0x90FFFFFF);
            }
            default -> {
                line(p, tipX, tipY, tipX + 1, tipY + 10, 0, 0xB0FFFFFF);
                bobber(p, tipX + 1, tipY + 12);
            }
        }
    }

    private static void bobber(Painter p, float x, float y) {
        Draw.rect(p, x - 2.5f, y - 4.5f, 5, 6, 0xFF1A1A1A);
        Draw.rect(p, x - 2, y - 4, 4, 3, 0xFFE02020);
        Draw.rect(p, x - 2, y - 1, 4, 2, 0xFFF0F0F0);
        Draw.rect(p, x - 1.5f, y - 4, 1, 1, 0xFFFF8080);
    }

    /** Wooden rod from the hand to the tip, bending downward by {@code bend} at the tip. */
    private static void rod(Painter p, float x0, float y0, float x1, float y1, float bend) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) len);
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float x = Draw.lerp(t, x0, x1);
            float y = Draw.lerp(t, y0, y1 - bend) + bend * t * t;
            float w = t < 0.25f ? 1.2f : 0.9f;
            p.fill(x - w, y - w, x + w, y + w, 0xFF5A3A1E);
            p.fill(x - w, y - w, x, y, 0xFF8A6034);
        }
    }

    /** A line of small squares with a sag in the middle (the GUI has no line primitive). */
    private static void line(Painter p, float x0, float y0, float x1, float y1, float sag, int color) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) (len / 1.2f));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float x = Draw.lerp(t, x0, x1);
            float y = Draw.lerp(t, y0, y1) + (float) Math.sin(t * Math.PI) * sag;
            p.fill(x - 0.4f, y - 0.4f, x + 0.6f, y + 0.6f, color);
        }
    }

    /** The cast power bar along the water, showing exactly where the bobber will land. */
    private void renderPowerBar(Painter p, float partial, float time) {
        if (phase != Phase.READY && phase != Phase.CHARGE) return;
        boolean charging = phase == Phase.CHARGE;
        float x0 = NEAR_X, x1 = FAR_X, w = x1 - x0;
        float a = charging ? 1 : 0.7f;
        Draw.rect(p, x0 - 2, BAR_Y - 2, w + 4, 9, Draw.fade(0xFF1A1A2A, a));
        // Rarity gradient: common (near) to rare (far).
        int segs = 24;
        for (int i = 0; i < segs; i++) {
            float t = i / (float) (segs - 1);
            int c = t < 0.5f ? Draw.mix(0xFF4FA8FF, 0xFF4FE8C0, t * 2) : Draw.mix(0xFF4FE8C0, 0xFFFFC030, (t - 0.5f) * 2);
            Draw.rect(p, x0 + w * i / segs, BAR_Y, w / segs + 0.1f, 5, Draw.fade(Draw.mix(c, 0xFF000000, 0.55f), a));
        }
        // Hot spot marker.
        float hx = distToX(hotD), hw = HOT_W * w;
        int hc = golden ? 0xFFFFD040 : 0xFF80FFFF;
        Draw.rect(p, hx - hw, BAR_Y - 1, hw * 2, 7, Draw.fade(Draw.withAlpha(hc, 90), a));
        Draw.rect(p, hx - 0.5f, BAR_Y - 4, 1, 3, Draw.fade(hc, a));
        if (charging) {
            float pw = triangle((chargeTicks + partial) / sweepTicks());
            for (int i = 0; i < segs; i++) {
                float t = i / (float) (segs - 1);
                if (t > pw) break;
                int c = t < 0.5f ? Draw.mix(0xFF4FA8FF, 0xFF4FE8C0, t * 2) : Draw.mix(0xFF4FE8C0, 0xFFFFC030, (t - 0.5f) * 2);
                Draw.rect(p, x0 + w * i / segs, BAR_Y, Math.min(w / segs + 0.1f, w * pw - w * i / segs), 5, c);
            }
            float mx = x0 + w * pw;
            Draw.rect(p, mx - 1, BAR_Y - 3, 2, 11, 0xFFFFFFFF);
            Draw.rect(p, mx - 0.5f, BAR_Y + 8, 1, WATER_Y - BAR_Y - 9, 0x60FFFFFF); // drop line to the water
        } else {
            float pulse = 0.6f + 0.4f * (float) Math.sin(time * 0.3f);
            Draw.outlinedText(p, "Hold SPACE to cast", (x0 + x1) / 2, BAR_Y - 13, Draw.fade(0xFFFFFFFF, pulse));
        }
    }

    /** The reel minigame panel: track with catch zone and fish, plus the catch bar. */
    private void renderReel(Painter p, float partial, float time) {
        float zp = Draw.lerp(partial, prevZonePos, zonePos);
        float fp = Draw.lerp(partial, prevFishPos, fishPos);
        float pr = Draw.lerp(partial, prevProgress, progress);
        Draw.panel(p, PANEL_X, PANEL_Y, PANEL_W, PANEL_H);
        float tx = PANEL_X + 5, ty = PANEL_Y + 6, tw = 16;
        float bottom = ty + TRACK_H;
        // Track: deep water.
        int frame = (int) (time / 2) % 32;
        for (float y = ty; y < bottom - 0.01f; y += 16) {
            float h = Math.min(16, bottom - y);
            p.texture("block/water_still", tx, y, tw, h, 0, frame * 16, 16, Math.round(h), 16, 512, 0xFF2A4FA8);
        }
        Draw.rect(p, tx, ty, tw, 1, 0x80000000);
        // Catch zone.
        boolean inside = fishInside();
        float zy = bottom - zp - zoneH;
        int zc = inside ? 0xFF5CFF5C : 0xFF3CC03C;
        Draw.rect(p, tx, zy, tw, zoneH, Draw.withAlpha(zc, 110));
        Draw.rect(p, tx, zy, tw, 1.5f, zc);
        Draw.rect(p, tx, zy + zoneH - 1.5f, tw, 1.5f, zc);
        // Fish.
        float wobble = inside ? (float) Math.sin(time * 1.5f) * 0.8f : (float) Math.sin(time * 3f) * 1.6f;
        float size = fish == Fish.PUFFERFISH ? 12 + (float) Math.abs(Math.sin(time * 0.4f)) * 3 : 12;
        p.texture(fish.texture, tx + tw / 2 - size / 2 + wobble, bottom - fp - size / 2, size, size, 0, 0, 16, 16, 16, 16, Draw.WHITE);
        // Catch bar.
        float bx = PANEL_X + PANEL_W - 11;
        Draw.rect(p, bx, ty, 6, TRACK_H, 0xFF373737);
        int pc = pr < 0.33f ? Draw.mix(0xFFFF4040, 0xFFFFC040, pr / 0.33f) : Draw.mix(0xFFFFC040, 0xFF50FF50, (pr - 0.33f) / 0.67f);
        Draw.rect(p, bx + 1, bottom - (TRACK_H - 1) * pr, 4, (TRACK_H - 1) * pr, pc);
        if (!inside && anim % 6 < 3) Draw.rect(p, bx, ty, 6, TRACK_H, 0x30FF0000);
    }

    /** Your haul so far, as a row of slots in the top right. */
    private void renderCatches(Painter p) {
        int show = Math.min(8, catches.size());
        float size = 14;
        float x = CANVAS_W - 4 - show * (size + 1);
        for (int i = 0; i < show; i++) {
            Fish f = catches.get(catches.size() - show + i);
            float sx = x + i * (size + 1);
            Draw.slot(p, sx, 4, size);
            Draw.icon(p, f.texture, sx + 1, 5, size - 2);
        }
        if (catches.size() > 8) {
            String more = "+" + (catches.size() - 8);
            Draw.outlinedText(p, more, x - p.textWidth(more) / 2f - 4, 7, 0xFFFFFFFF);
        }
    }

    // ---------------------------------------------------------------- bot / harness access

    public Phase phase() { return phase; }
    public int phaseTick() { return phaseTick; }
    public float power() { return power; }
    public float sweep() { return sweepTicks(); }
    public float hotSpot() { return hotD; }
    public boolean golden() { return golden; }
    public float zoneBottom() { return zonePos; }
    public float zoneHeight() { return zoneH; }
    public float zoneVelocity() { return zoneVel; }
    public float fishPos() { return fishPos; }
    public float fishVelocity() { return fishPos - prevFishPos; }
    public float progress() { return progress; }
    public Fish hooked() { return fish; }
    public List<Fish> catches() { return catches; }
    public int perfectHooks() { return perfectHooks; }
    public int fails() { return fails; }

    @Override public int score() { return score; }
}
