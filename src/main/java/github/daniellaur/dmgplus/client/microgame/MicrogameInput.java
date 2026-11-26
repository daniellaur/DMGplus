package github.daniellaur.dmgplus.client.microgame;

/** Held-key state polled once per tick (WASD or arrow keys). */
public record MicrogameInput(boolean left, boolean right, boolean up, boolean down) {
}
