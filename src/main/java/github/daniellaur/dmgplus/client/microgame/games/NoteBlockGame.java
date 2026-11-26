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
 * Solo rhythm game: note blocks slide down four redstone lanes toward a row of note blocks.
 * Press D / F / J / K as a block reaches the line and it plays its note, so a clean run plays
 * the song: an original melody generated from the round seed, built like a real tune (two-bar
 * phrases of call and answer, repeated with a new ending, chords on strong beats, held notes at
 * phrase ends). Every section gets busier, and higher round speeds start busier and play faster.
 *
 * Scoring: PERFECT (within ~50 ms) is 2 points, GOOD (~110 ms) 1 point, times the combo
 * multiplier (x1, x2 from 8 in a row, x3 from 16, x4 from 32). A held note pays 1 point per
 * eighth held, times the multiplier. A missed block or a press on an empty lane resets the combo,
 * so accuracy is worth far more than mashing.
 */
public final class NoteBlockGame implements Microgame {

    public static final int LANES = 4;
    public static final int[] KEYS = {Keys.D, Keys.F, Keys.J, Keys.K};
    private static final String[] KEY_NAMES = {"D", "F", "J", "K"};

    /** Judgement windows, in ms either side of the note. */
    public static final float PERFECT_MS = 50, GOOD_MS = 110, MISS_MS = 160;
    /** Hold notes count as completed when released this close to their end. */
    private static final float HOLD_GRACE_MS = 110;
    private static final int PERFECT_POINTS = 2, GOOD_POINTS = 1;

    // Layout (canvas units)
    private static final float LANE_W = 28;
    private static final float LANES_X = (CANVAS_W - LANE_W * LANES) / 2f;
    private static final float HIT_Y = 148;
    private static final float NOTE = 20;
    private static final float FLOOR_Y = 162;
    private static final int[] LANE_COLORS = {0xFFFF5D5D, 0xFFFFC23D, 0xFF5DE85D, 0xFF5DB4FF};

    public enum Judgement { PERFECT, GOOD, MISS }

    /** One note block. {@code endMs > ms} makes it a hold note. */
    public static final class Note {
        public final float ms, endMs;
        public final int lane, pitch;
        boolean judged, holding, holdDone;
        Judgement result;

        Note(float ms, float endMs, int lane, int pitch) {
            this.ms = ms;
            this.endMs = endMs;
            this.lane = lane;
            this.pitch = pitch;
        }

        public boolean hold() { return endMs > ms; }
        public boolean judged() { return judged; }
    }

    private record Popup(String text, float x, float y, int color, int[] age) {
    }

    /** Rising music-note sprite, like the particle a note block makes. */
    private static final class NoteSprite {
        float x, y, prevX, prevY, vy, phase;
        int age, life, color;
    }

    private final List<Note> notes = new ArrayList<>();
    private final Particles particles = new Particles(0.15f);
    private final List<NoteSprite> sprites = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private final Random cosmetic = new Random();
    private Consumer<Sfx> sound;

    private float leadMs;
    private float eighthMs;
    private float firstBeatMs;
    private int ticks;
    private float lastPartial;
    private boolean renderedSinceTick;
    private final boolean[] held = new boolean[LANES];
    private final int[] laneFlash = new int[LANES];
    private final int[] laneFlashColor = new int[LANES];
    private final int[] pressAnim = new int[LANES];
    private int nextUnjudged;

    private int score;
    private int combo, bestCombo;
    private int perfects, goods, misses;
    private Judgement lastJudgement;
    private int judgementAge = 99;
    private int multiplierPop = 99;
    private int wrongCooldown;
    private int armSwing = 10;

    @Override public String instruction() { return "PLAY THE SONG!"; }
    @Override public String[] controls() { return KEY_NAMES.clone(); }
    @Override public String[] howTo() {
        return new String[]{"Press a lane's key as its note block hits the line.", "Stay on beat for a big combo multiplier!"};
    }
    @Override public int accentColor() { return 0xFF8A4F2E; }

    @Override
    public void start(long seed, float speed, int durationMs, Consumer<Sfx> sound) {
        this.sound = sound;
        float s = Math.max(1f, Math.min(2.5f, speed));
        float bpm = 108 + 20 * (s - 1.5f);
        eighthMs = 30000f / bpm;
        leadMs = 1250 - 250 * (s - 1.5f);
        firstBeatMs = 1800;
        compose(new Random(seed), s, durationMs);
    }

    // ---------------------------------------------------------------- composing

    /** Rhythm of one bar in eighths: 0 rest, 1 note, 2 two sixteenths. Grouped by difficulty level. */
    private static final int[][][] RHYTHMS = {
            {{1, 0, 1, 0, 1, 0, 1, 0}, {1, 0, 0, 0, 1, 0, 1, 0}, {1, 0, 1, 0, 1, 0, 0, 0}, {1, 0, 1, 0, 0, 0, 1, 0}},
            {{1, 0, 1, 1, 1, 0, 1, 0}, {1, 1, 1, 0, 1, 0, 1, 0}, {1, 0, 1, 0, 1, 1, 1, 0}, {1, 0, 0, 1, 1, 0, 1, 0}},
            {{1, 1, 1, 0, 1, 1, 1, 0}, {1, 1, 1, 1, 1, 0, 1, 0}, {1, 0, 1, 1, 0, 1, 1, 0}, {1, 1, 0, 1, 1, 1, 1, 0}},
            {{1, 1, 1, 1, 1, 1, 1, 0}, {2, 0, 1, 1, 2, 0, 1, 1}, {1, 1, 2, 0, 1, 1, 2, 0}, {1, 0, 1, 1, 2, 1, 1, 1}},
    };
    /** Endings (bar 2 of a phrase): notes up to slot 4, where the phrase lands. */
    private static final int[][][] ENDINGS = {
            {{1, 0, 1, 0, 1, 0, 0, 0}, {1, 0, 0, 0, 1, 0, 0, 0}},
            {{1, 1, 1, 0, 1, 0, 0, 0}, {1, 0, 1, 1, 1, 0, 0, 0}},
            {{1, 1, 1, 1, 1, 0, 0, 0}, {1, 1, 0, 1, 1, 0, 0, 0}},
            {{2, 1, 1, 1, 1, 0, 0, 0}, {1, 1, 2, 1, 1, 0, 0, 0}},
    };
    private static final int[] TONICS = {0, 5};
    private static final int[] RESTING = {3, 5, 8};

    /** A note before lanes are assigned: start/end in eighths from the phrase start. */
    private record Tone(float at, float until, int pitch, boolean chord) {
    }

    private void compose(Random random, float speed, int durationMs) {
        float barMs = eighthMs * 8;
        float phraseMs = barMs * 2;
        float lastMs = durationMs - 500;
        float boost = 0.4f + (speed - 1.5f) * 1.2f;
        int phrases = (int) Math.floor((lastMs - firstBeatMs) / phraseMs) + 1;

        List<Tone> callBar = null;
        int level = 0;
        for (int p = 0; p < phrases; p++) {
            int section = p / 2;
            boolean answer = p % 2 == 1;
            if (!answer) {
                level = Math.min(3, (int) Math.floor(section * 0.75f + boost));
                int[] rhythm = RHYTHMS[level][random.nextInt(RHYTHMS[level].length)];
                callBar = melody(random, rhythm, 0, 2 + random.nextInt(5), level);
            }
            // The answer phrase repeats the call bar note for note, then lands somewhere else.
            int[] ending = ENDINGS[level][random.nextInt(ENDINGS[level].length)];
            int startPitch = callBar.get(callBar.size() - 1).pitch() + random.nextInt(3) - 1;
            List<Tone> endBar = melody(random, ending, 8, startPitch, level);
            Tone last = endBar.remove(endBar.size() - 1);
            int land = answer ? nearest(TONICS, last.pitch()) : nearest(RESTING, last.pitch());
            boolean hold = answer || level == 0;
            endBar.add(new Tone(last.at(), hold ? last.at() + 3 : last.at(), land, false));

            List<Tone> phrase = new ArrayList<>(callBar);
            phrase.addAll(endBar);
            float phraseStart = firstBeatMs + p * phraseMs;
            place(random, phrase, phraseStart, level, lastMs);
        }
        notes.sort((a, b) -> Float.compare(a.ms, b.ms));
    }

    /** Pitches for a bar's rhythm: a gentle random walk on the pentatonic scale. */
    private static List<Tone> melody(Random random, int[] rhythm, int offset, int pitch, int level) {
        List<Tone> out = new ArrayList<>();
        int[] steps = {-2, -1, -1, 1, 1, 2, 0};
        pitch = clampPitch(pitch);
        for (int slot = 0; slot < 8; slot++) {
            if (rhythm[slot] == 0) continue;
            boolean strong = slot == 0 || (slot == 4 && level >= 2);
            boolean chord = strong && level >= 1 && random.nextFloat() < (level >= 2 ? 0.55f : 0.35f);
            out.add(new Tone(offset + slot, offset + slot, pitch, chord));
            pitch = clampPitch(pitch + steps[random.nextInt(steps.length)]);
            if (rhythm[slot] == 2) {
                out.add(new Tone(offset + slot + 0.5f, offset + slot + 0.5f, pitch, false));
                pitch = clampPitch(pitch + (random.nextBoolean() ? 1 : -1));
            }
        }
        return out;
    }

    /** Turns a phrase into note blocks: higher notes go to lanes further right. */
    private void place(Random random, List<Tone> phrase, float startMs, int level, float lastMs) {
        int lo = 9, hi = 0;
        for (Tone t : phrase) {
            lo = Math.min(lo, t.pitch());
            hi = Math.max(hi, t.pitch());
        }
        while (hi - lo < 3) {
            if (lo > 0) lo--;
            if (hi - lo < 3 && hi < 9) hi++;
        }
        for (Tone t : phrase) {
            float ms = startMs + t.at() * eighthMs;
            float end = startMs + t.until() * eighthMs;
            if (end > lastMs) continue;
            int lane = Math.round((t.pitch() - lo) * 3f / (hi - lo));
            notes.add(new Note(ms, end, lane, t.pitch()));
            if (t.chord()) {
                // Harmony a third or so below (or above near the bottom), in another lane.
                int hp = t.pitch() >= 2 ? t.pitch() - 2 : t.pitch() + 2;
                int hl = hp < t.pitch() ? lane - 1 - random.nextInt(2) : lane + 1 + random.nextInt(2);
                if (hl < 0 || hl >= LANES) hl = lane + (hp < t.pitch() ? 2 : -2);
                hl = Math.max(0, Math.min(LANES - 1, hl));
                if (hl == lane) hl = lane == 0 ? 1 : lane - 1;
                notes.add(new Note(ms, ms, hl, hp));
            }
        }
    }

    private static int nearest(int[] options, int pitch) {
        int best = options[0];
        for (int o : options) if (Math.abs(o - pitch) < Math.abs(best - pitch)) best = o;
        return best;
    }

    private static int clampPitch(int p) {
        return Math.max(0, Math.min(9, p));
    }

    // ---------------------------------------------------------------- logic

    /** Song time right now, in ms since play started (sub-tick precise using the last frame). */
    private float nowMs() {
        return (ticks + (renderedSinceTick ? lastPartial : 0)) * 50f;
    }

    @Override
    public void tick(MicrogameInput input, boolean playing) {
        particles.tick();
        for (int i = sprites.size() - 1; i >= 0; i--) {
            NoteSprite s = sprites.get(i);
            s.prevX = s.x;
            s.prevY = s.y;
            s.y += s.vy;
            s.vy *= 0.96f;
            s.phase += 0.35f;
            s.x += (float) Math.sin(s.phase) * 0.6f;
            if (++s.age >= s.life) sprites.remove(i);
        }
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (++popups.get(i).age()[0] > 20) popups.remove(i);
        }
        for (int l = 0; l < LANES; l++) {
            if (laneFlash[l] > 0) laneFlash[l]--;
            if (pressAnim[l] > 0) pressAnim[l]--;
        }
        judgementAge++;
        multiplierPop++;
        if (wrongCooldown > 0) wrongCooldown--;
        if (armSwing < 10) armSwing++;
        renderedSinceTick = false;
        if (!playing) return;

        ticks++;
        float now = ticks * 50f;
        // Blocks that slid past the line unplayed.
        for (int i = nextUnjudged; i < notes.size(); i++) {
            Note n = notes.get(i);
            if (n.ms - MISS_MS > now) break;
            if (!n.judged && now > n.ms + MISS_MS) miss(n);
        }
        while (nextUnjudged < notes.size() && notes.get(nextUnjudged).judged) nextUnjudged++;
        // Held notes: finished when their end goes by while still held.
        for (Note n : notes) {
            if (n.holding && now >= n.endMs) finishHold(n);
        }
    }

    @Override
    public void keyPressed(int key) {
        int lane = laneOf(key);
        if (lane < 0 || held[lane]) return; // ignore key repeat
        held[lane] = true;
        pressAnim[lane] = 4;
        float now = nowMs();

        Note best = null;
        for (int i = nextUnjudged; i < notes.size(); i++) {
            Note n = notes.get(i);
            if (n.ms - MISS_MS > now) break;
            if (n.judged || n.lane != lane) continue;
            if (best == null || Math.abs(n.ms - now) < Math.abs(best.ms - now)) best = n;
        }
        if (best == null) {
            emptyPress(lane);
            return;
        }
        float error = Math.abs(best.ms - now);
        if (error <= GOOD_MS) hit(best, error <= PERFECT_MS ? Judgement.PERFECT : Judgement.GOOD);
        else miss(best);
    }

    @Override
    public void keyReleased(int key) {
        int lane = laneOf(key);
        if (lane < 0) return;
        held[lane] = false;
        float now = nowMs();
        for (Note n : notes) {
            if (!n.holding || n.lane != lane) continue;
            if (now >= n.endMs - HOLD_GRACE_MS) {
                finishHold(n);
            } else {
                n.holding = false; // let go too early: no hold bonus
                laneFlash(lane, 0xFF808080, 4);
            }
        }
    }

    private static int laneOf(int key) {
        for (int i = 0; i < LANES; i++) if (KEYS[i] == key) return i;
        return -1;
    }

    private void hit(Note n, Judgement j) {
        n.judged = true;
        n.result = j;
        if (j == Judgement.PERFECT) perfects++;
        else goods++;
        int before = multiplier();
        combo++;
        bestCombo = Math.max(bestCombo, combo);
        if (multiplier() > before) {
            multiplierPop = 0;
            sound.accept(Sfx.XP);
        }
        int points = (j == Judgement.PERFECT ? PERFECT_POINTS : GOOD_POINTS) * multiplier();
        score += points;
        if (n.hold()) n.holding = true;
        judge(j);
        sound.accept(Sfx.note(n.pitch));

        float cx = laneX(n.lane) + LANE_W / 2;
        int color = LANE_COLORS[n.lane];
        laneFlash(n.lane, color, j == Judgement.PERFECT ? 8 : 6);
        particles.burst(cx, HIT_Y, j == Judgement.PERFECT ? 10 : 6, 2.4f,
                new int[]{color, Draw.mix(color, 0xFFFFFFFF, 0.6f), 0xFFFFFFFF}, 2f, 10);
        spawnNote(cx, HIT_Y - 8, n.pitch);
        if (j == Judgement.PERFECT) spawnNote(cx + cosmetic.nextFloat() * 8 - 4, HIT_Y - 14, n.pitch);
        // The jukebox sings along.
        spawnNote(31 + cosmetic.nextFloat() * 6, FLOOR_Y - 42, n.pitch);
        popups.add(new Popup("+" + points, cx, HIT_Y - 22, j == Judgement.PERFECT ? 0xFFFFE860 : 0xFFB0FFB0, new int[1]));
        armSwing = 0;
    }

    private void miss(Note n) {
        n.judged = true;
        n.result = Judgement.MISS;
        misses++;
        breakCombo();
        judge(Judgement.MISS);
        laneFlash(n.lane, 0xFFFF3030, 6);
        clunk();
    }

    private void emptyPress(int lane) {
        laneFlash(lane, 0xFF9A9A9A, 4);
        if (combo > 0) {
            breakCombo();
            judge(Judgement.MISS);
            float cx = laneX(lane) + LANE_W / 2;
            popups.add(new Popup("x", cx, HIT_Y - 18, 0xFFFF5555, new int[1]));
        }
        clunk();
    }

    private void finishHold(Note n) {
        n.holding = false;
        n.holdDone = true;
        int eighths = Math.max(1, Math.round((n.endMs - n.ms) / eighthMs));
        int points = eighths * multiplier();
        score += points;
        float cx = laneX(n.lane) + LANE_W / 2;
        popups.add(new Popup("+" + points, cx, HIT_Y - 22, 0xFF7FF0FF, new int[1]));
        particles.burst(cx, HIT_Y, 8, 2f, new int[]{0xFF7FF0FF, 0xFFFFFFFF}, 2f, 10);
        spawnNote(cx, HIT_Y - 10, n.pitch);
        sound.accept(Sfx.note(Math.min(9, n.pitch + 5)));
    }

    private void breakCombo() {
        combo = 0;
    }

    private void judge(Judgement j) {
        lastJudgement = j;
        judgementAge = 0;
    }

    private void clunk() {
        if (wrongCooldown == 0) {
            sound.accept(Sfx.WRONG);
            wrongCooldown = 3;
        }
    }

    private void laneFlash(int lane, int color, int ticks) {
        laneFlash[lane] = ticks;
        laneFlashColor[lane] = color;
    }

    private void spawnNote(float x, float y, int pitch) {
        NoteSprite s = new NoteSprite();
        s.x = s.prevX = x;
        s.y = s.prevY = y;
        s.vy = -1.6f - cosmetic.nextFloat() * 0.8f;
        s.phase = cosmetic.nextFloat() * 6;
        s.life = 18 + cosmetic.nextInt(8);
        s.color = noteColor(pitch);
        sprites.add(s);
    }

    /** Note particle color by pitch, like the rainbow of the real note block particle. */
    private static int noteColor(int pitch) {
        float hue = pitch / 10f;
        float r = (float) Math.max(0, Math.sin((hue + 0.33f) * Math.PI * 2) * 0.65f + 0.35f);
        float g = (float) Math.max(0, Math.sin(hue * Math.PI * 2) * 0.65f + 0.35f);
        float b = (float) Math.max(0, Math.sin((hue - 0.33f) * Math.PI * 2) * 0.65f + 0.35f);
        return 0xFF000000 | (Math.round(Math.min(1, r) * 255) << 16) | (Math.round(Math.min(1, g) * 255) << 8) | Math.round(Math.min(1, b) * 255);
    }

    public int multiplier() {
        if (combo >= 32) return 4;
        if (combo >= 16) return 3;
        if (combo >= 8) return 2;
        return 1;
    }

    // ---------------------------------------------------------------- rendering

    private static float laneX(int lane) {
        return LANES_X + lane * LANE_W;
    }

    @Override
    public void render(Painter p, float partial) {
        lastPartial = partial;
        renderedSinceTick = true;
        float now = (ticks + partial) * 50f;
        float beat = (now - firstBeatMs) / (eighthMs * 2);
        float beatPhase = beat - (float) Math.floor(beat);
        float pulse = beat >= -1 ? (float) Math.pow(1 - beatPhase, 3) : 0;

        renderRoom(p);
        renderStage(p, partial, beat, pulse);
        renderLanes(p, now, partial);
        renderLamps(p, beat, pulse);
        renderSide(p, partial);
        particles.render(p, partial);
        for (NoteSprite s : sprites) {
            float x = Draw.lerp(partial, s.prevX, s.x), y = Draw.lerp(partial, s.prevY, s.y);
            float t = (s.age + partial) / s.life;
            p.texture("particle/note", x - 4, y - 4, 8, 8, 0, 0, 8, 8, 8, 8, Draw.fade(s.color, 1.6f - t * 1.6f));
        }
        for (Popup pop : popups) {
            float t = pop.age()[0] + partial;
            Draw.outlinedText(p, pop.text(), pop.x(), pop.y() - t * 0.7f, Draw.fade(pop.color(), 1.6f - t / 13f));
        }
    }

    /** Dark oak music room with a spruce floor. */
    private void renderRoom(Painter p) {
        Draw.tile(p, "block/dark_oak_planks", 0, 0, CANVAS_W, FLOOR_Y, 16, 0xFF6A6A6A);
        Draw.tile(p, "block/spruce_planks", 0, FLOOR_Y, CANVAS_W, CANVAS_H - FLOOR_Y, 16, 0xFFB0B0B0);
        Draw.rect(p, 0, FLOOR_Y, CANVAS_W, 1, 0x60FFFFFF);
    }

    /** A row of redstone lamps along the ceiling that flash on the beat (drawn over the lanes' top). */
    private void renderLamps(Painter p, float beat, float pulse) {
        int lit = (int) Math.floor(beat);
        for (int i = 0; i < CANVAS_W / 16; i++) {
            float x = i * 16;
            boolean on = beat >= 0 && (i + lit) % 2 == 0;
            Draw.block(p, on ? "redstone_lamp_on" : "redstone_lamp", x, 0, 16, on ? Draw.WHITE : 0xFFB0B0B0);
            if (on) Draw.rect(p, x, 16, 16, 3, Draw.withAlpha(0xFFFFB050, Math.round(70 * pulse)));
        }
        Draw.rect(p, 0, 16, CANVAS_W, 1, 0x80000000);
    }

    /** Left: a jukebox spinning a disc and the player grooving to the beat. */
    private void renderStage(Painter p, float partial, float beat, float pulse) {
        // A wall of bookshelves behind the jukebox.
        for (int r = 1; r <= 3; r++) {
            for (float x = 0; x < LANES_X - 3; x += 16) {
                float w = Math.min(16, LANES_X - 3 - x);
                p.texture("block/bookshelf", x, FLOOR_Y - r * 16, w, 16, 0, 0, Math.round(w), 16, 16, 16, 0xFF8A8A8A);
            }
        }
        Draw.rect(p, 0, FLOOR_Y - 49, LANES_X - 3, 1, 0x70000000);

        float jx = 20, size = 28, jy = FLOOR_Y - size;
        Draw.block(p, "jukebox_side", jx, jy, size);
        p.texture("block/jukebox_top", jx, jy - 4, size, 4, 0, 0, 16, 3, 16, 16, 0xFFD0D0D0);
        // The disc, spinning just above the slot.
        float spin = (ticks + partial) * 0.25f;
        p.push();
        p.translate(jx + size / 2, jy - 9 - pulse * 1.5f);
        p.rotate(spin);
        Draw.icon(p, "item/music_disc_cat", -8, -8, 16);
        p.pop();

        // The player bobbing on the beat.
        float bob = pulse * 1.5f;
        int step = (int) Math.floor(Math.max(0, beat));
        float legs = beat >= 0 ? (step % 2 == 0 ? 0.25f : -0.25f) * (1 - pulse * 0.5f) : 0;
        float t = Math.min(1, (armSwing + partial) / 5f);
        float arm = armSwing < 5 ? Draw.lerp(Draw.easeOutCubic(t), 2.6f, 0.4f) : 0.4f + pulse * 0.3f;
        PlayerDoll.draw(p, 72, FLOOR_Y - bob, 1.1f, false, legs, arm, -0.3f + pulse * 0.4f, null, Draw.WHITE);
    }

    private void renderLanes(Painter p, float now, float partial) {
        float top = 17, bottom = FLOOR_Y + 14;
        float w = LANE_W * LANES;
        // Frame and lane floors.
        Draw.rect(p, LANES_X - 3, top, w + 6, bottom - top, 0xFF1A1A1A);
        Draw.tile(p, "block/polished_blackstone", LANES_X, top, w, bottom - top, 14, 0xFF555555);
        for (int l = 0; l < LANES; l++) {
            float x = laneX(l);
            // Redstone dust down the middle, glowing while the key is held.
            int dust = held[l] ? 0xFFFF2A2A : 0xFF6E0F0F;
            Draw.tile(p, "block/redstone_dust_line0", x + LANE_W / 2 - 7, top, 14, bottom - top, 14, dust);
            if (laneFlash[l] > 0) {
                float a = laneFlash[l] / 8f;
                Draw.gradient(p, x, top, LANE_W, HIT_Y - top + 12, Draw.withAlpha(laneFlashColor[l], 0),
                        Draw.withAlpha(laneFlashColor[l], Math.round(110 * a)));
            }
            if (l > 0) Draw.rect(p, x - 0.5f, top, 1, bottom - top, 0x60000000);
        }
        Draw.rect(p, LANES_X - 3, top, 1, bottom - top, 0xFF3A3A3A);
        Draw.rect(p, LANES_X + w + 2, top, 1, bottom - top, 0xFF3A3A3A);

        // Hit line: a glowing redstone strip under the receptors.
        Draw.rect(p, LANES_X, HIT_Y - 1, w, 2, 0x90FF5050);

        // Receptors: note blocks with the key on them, pressed in while held.
        for (int l = 0; l < LANES; l++) {
            float cx = laneX(l) + LANE_W / 2;
            float press = held[l] ? 1.5f : 0;
            float s = NOTE + 2;
            int tint = held[l] ? Draw.WHITE : 0xFF8A8A8A;
            Draw.rect(p, cx - s / 2 - 1, HIT_Y - s / 2 - 1 + press, s + 2, s + 2, Draw.mix(LANE_COLORS[l], 0xFF000000, held[l] ? 0f : 0.45f));
            Draw.block(p, "note_block", cx - s / 2, HIT_Y - s / 2 + press, s, tint);
            Draw.outlinedText(p, KEY_NAMES[l], cx, HIT_Y - 4 + press, held[l] ? 0xFFFFFFFF : 0xFFCFCFCF);
        }

        // Falling note blocks (holds draw their redstone tail first).
        float pxPerMs = (HIT_Y - top + NOTE) / leadMs;
        for (int i = nextUnjudged; i < notes.size(); i++) {
            Note n = notes.get(i);
            if (n.ms - now > leadMs + 100) break;
            renderNote(p, n, now, pxPerMs, top);
        }
        // Holds being held stay on the line, so keep drawing those too.
        for (int i = Math.max(0, nextUnjudged - 40); i < nextUnjudged; i++) {
            Note n = notes.get(i);
            if (n.holding) renderNote(p, n, now, pxPerMs, top);
        }

        // Judgement and combo, in the middle of the lanes.
        float mid = LANES_X + w / 2;
        if (combo >= 4) {
            Draw.headline(p, String.valueOf(combo), mid, 62, 2.2f, 0x60FFFFFF);
            Draw.centeredText(p, "COMBO", mid, 76, 0x70FFFFFF);
        }
        if (lastJudgement != null && judgementAge < 14) {
            float t = (judgementAge + partial);
            float pop = Draw.easeOutBack(t / 4f);
            int color = switch (lastJudgement) {
                case PERFECT -> 0xFFFFE860;
                case GOOD -> 0xFF7CFF6B;
                case MISS -> 0xFFFF5555;
            };
            Draw.headline(p, lastJudgement.name(), mid, 104, 1.3f * pop, Draw.fade(color, (14 - t) / 5f));
        }
    }

    private void renderNote(Painter p, Note n, float now, float pxPerMs, float top) {
        float cx = laneX(n.lane) + LANE_W / 2;
        int color = LANE_COLORS[n.lane];
        float y = HIT_Y - (n.ms - now) * pxPerMs;
        if (n.hold() && !n.holdDone) {
            float yEnd = HIT_Y - (n.endMs - now) * pxPerMs;
            float yHead = n.holding ? HIT_Y : y;
            if (n.judged && !n.holding) yHead = y; // dropped holds keep sliding, dimmed
            float y0 = Math.max(top, yEnd), y1 = yHead;
            if (y1 > y0) {
                int tail = n.holding ? Draw.mix(color, 0xFFFFFFFF, 0.35f) : (n.judged ? 0xFF555555 : color);
                Draw.rect(p, cx - 4, y0, 8, y1 - y0, Draw.withAlpha(Draw.mix(tail, 0xFF000000, 0.55f), 230));
                Draw.rect(p, cx - 1.5f, y0, 3, y1 - y0, Draw.withAlpha(tail, 200));
                Draw.block(p, "note_block", cx - 5, y0 - 5, 10, n.judged && !n.holding ? 0xFF707070 : Draw.WHITE);
            }
            if (n.holding) return;
        }
        if (n.judged) return;
        if (y < top - NOTE) return;
        float s = NOTE;
        float x0 = cx - s / 2, y0 = y - s / 2;
        Draw.rect(p, x0 - 1.5f, y0 - 1.5f, s + 3, s + 3, 0xFF000000);
        Draw.rect(p, x0 - 1, y0 - 1, s + 2, s + 2, color);
        Draw.block(p, "note_block", x0, y0, s);
        Draw.rect(p, x0, y0, s, 2, color);
        Draw.rect(p, x0, y0 + s - 1, s, 1, Draw.mix(color, 0xFF000000, 0.5f));
        p.texture("particle/note", cx - 5, y - 4, 10, 10, 0, 0, 8, 8, 8, 8, 0xFF000000);
        p.texture("particle/note", cx - 5.5f, y - 4.5f, 10, 10, 0, 0, 8, 8, 8, 8, noteColor(n.pitch));
    }

    /** Right: multiplier badge, combo bar and hit counts. */
    private void renderSide(Painter p, float partial) {
        float x = LANES_X + LANE_W * LANES + 14;
        float w = CANVAS_W - x - 8;
        float cx = x + w / 2;
        Draw.panel(p, x, 26, w, 74);
        int mult = multiplier();
        float pop = multiplierPop < 8 ? 1 + 0.5f * (1 - Draw.easeOutCubic((multiplierPop + partial) / 8f)) : 1;
        int[] multColors = {0xFFFFFFFF, 0xFF7CFF6B, 0xFF55FFFF, 0xFFFFAA00};
        Draw.headline(p, "x" + mult, cx, 46, 2.4f * pop, multColors[mult - 1]);
        // Progress to the next multiplier, like an XP bar.
        int lo = mult == 1 ? 0 : mult == 2 ? 8 : mult == 3 ? 16 : 32;
        int hi = mult == 1 ? 8 : mult == 2 ? 16 : 32;
        float fill = mult == 4 ? 1 : (combo - lo) / (float) (hi - lo);
        float bx = x + 8, bw = w - 16, by = 64;
        Draw.rect(p, bx, by, bw, 5, 0xFF3A3A3A);
        Draw.rect(p, bx, by, bw * fill, 5, mult == 4 ? 0xFFFFAA00 : 0xFF80FF20);
        Draw.rect(p, bx, by, bw * fill, 1, 0x80FFFFFF);
        String c = combo + " combo";
        p.text(c, cx - p.textWidth(c) / 2f, 74, 0xFF404040, false);
        String best = "best " + bestCombo;
        p.text(best, cx - p.textWidth(best) / 2f, 85, 0xFF707070, false);

        float sy = 108;
        Draw.outlinedText(p, perfects + " PERFECT", cx, sy, 0xFFFFE860);
        Draw.outlinedText(p, goods + " GOOD", cx, sy + 12, 0xFF7CFF6B);
        Draw.outlinedText(p, misses + " MISS", cx, sy + 24, 0xFFFF7070);
    }

    // ---------------------------------------------------------------- bot / test access

    public List<Note> notes() { return notes; }
    /** Ms of song time at the start of the next tick's input (what a press now would be judged at). */
    public float songMs() { return ticks * 50f; }
    public int combo() { return combo; }
    public int bestCombo() { return bestCombo; }
    public int perfects() { return perfects; }
    public int goods() { return goods; }
    public int misses() { return misses; }

    @Override public int score() { return score; }
}
