package github.daniellaur.dmgplus.client.microgame;

/** GLFW key codes games care about (same values as org.lwjgl.glfw.GLFW, kept here so games stay Minecraft-free). */
public final class Keys {

    public static final int SPACE = 32;
    public static final int NUM_1 = 49;
    public static final int NUM_2 = 50;
    public static final int NUM_3 = 51;
    public static final int NUM_4 = 52;
    public static final int A = 65;
    public static final int D = 68;
    public static final int E = 69;
    public static final int F = 70;
    public static final int J = 74;
    public static final int K = 75;
    public static final int Q = 81;
    public static final int R = 82;
    public static final int S = 83;
    public static final int W = 87;
    public static final int RIGHT = 262;
    public static final int LEFT = 263;
    public static final int DOWN = 264;
    public static final int UP = 265;
    public static final int LEFT_SHIFT = 340;

    private Keys() {
    }

    public static boolean isJump(int key) {
        return key == SPACE || key == W || key == UP;
    }

    public static boolean isLeft(int key) {
        return key == A || key == LEFT;
    }

    public static boolean isRight(int key) {
        return key == D || key == RIGHT;
    }

    public static boolean isUp(int key) {
        return key == W || key == UP;
    }

    public static boolean isDown(int key) {
        return key == S || key == DOWN;
    }
}
