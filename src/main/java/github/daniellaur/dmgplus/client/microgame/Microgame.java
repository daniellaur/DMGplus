package github.daniellaur.dmgplus.client.microgame;

import java.util.function.Consumer;

/**
 * One Super Steve game: a short 2D arcade game played for a fixed time, scored by
 * {@link #score()}. Everything works in a fixed canvas of {@link MicrogameController#CANVAS_W} x
 * {@link MicrogameController#CANVAS_H} units; the screen scales that to fit the window, so games
 * never deal with GUI scale or resolution.
 *
 * Logic runs in {@link #tick} at 20 ticks per second. {@link #render} is called every frame
 * with a 0..1 partial tick for smooth interpolation between ticks. The controller shows the
 * score and timer, reports the score to the server while playing, and ends the round when time
 * runs out (or earlier if {@link #outcome()} stops being PENDING).
 *
 * Games must not use Minecraft classes, only {@link Painter}, so they can be tested headless.
 */
public interface Microgame {

    enum Outcome { PENDING, WON, LOST }

    /** Big instruction shown before the round, e.g. "DEFEND!". */
    String instruction();

    /** Key labels drawn as keycaps under the instruction, e.g. {"A", "D"} or {"MOUSE"}. */
    String[] controls();

    /** Two or three short lines explaining how to score, shown on the round intro. */
    default String[] howTo() {
        return new String[0];
    }

    /** Theme color used for the intro banner. */
    int accentColor();

    /**
     * Called once when the round's intro starts. The seed is shared by every player this
     * round (same level for everyone); durationMs is the play time; speed grows each round
     * (1.0 for the first game) and may be used to make later games a little harder.
     */
    void start(long seed, float speed, int durationMs, Consumer<Sfx> sound);

    /** Every tick from start on. {@code playing} is false during the intro and after the round. */
    void tick(MicrogameInput input, boolean playing);

    void render(Painter p, float partialTick);

    /** The player's score so far. Never goes down in a way that matters: the server keeps the best. */
    default int score() {
        return 0;
    }

    default void keyPressed(int key) {
    }

    default void keyReleased(int key) {
    }

    /** Left click, in canvas units. */
    default void mouseClicked(float x, float y) {
    }

    /** Any mouse button pressed, in canvas units; by default left clicks go to {@link #mouseClicked(float, float)}. */
    default void mousePressed(float x, float y, boolean right) {
        if (!right) mouseClicked(x, y);
    }

    /** Mouse button released, in canvas units. */
    default void mouseReleased(float x, float y, boolean right) {
    }

    /** Mouse position in canvas units, every frame (for aiming). */
    default void mouseMoved(float x, float y) {
    }

    /**
     * True for team games: every player plays their own copy, and the team's result is the
     * average of its players' scores. The live team averages come in through a {@link TeamLink}.
     */
    default boolean teamGame() {
        return false;
    }

    /** Called before {@link #start} for team games. */
    default void attachTeam(TeamLink link) {
    }

    /** PENDING while playing; anything else ends the round early (the score still counts). */
    default Outcome outcome() {
        return Outcome.PENDING;
    }

    /** Outcome when time runs out. */
    default Outcome onTimeUp() {
        return Outcome.WON;
    }
}
