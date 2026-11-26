package github.daniellaur.dmgplus.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

public final class IntroCameraLock {

    // Set by /perspective lock, and implied whenever an intro is running:
    // pins the view to first person and blocks F5, but mouse-look still works.
    private static volatile boolean perspectiveLocked = false;
    // Set only while an intro cinematic is actually driving the camera:
    // additionally freezes mouse-look input entirely.
    private static volatile boolean lookLocked = false;

    private IntroCameraLock() {
    }

    public static boolean isPerspectiveLocked() {
        return perspectiveLocked;
    }

    public static boolean isLookLocked() {
        return lookLocked;
    }

    public static void setPerspectiveLocked(boolean value) {
        perspectiveLocked = value;
        if (value) {
            forceFirstPerson();
        }
    }

    public static void setIntroLocked(boolean value) {
        perspectiveLocked = value;
        lookLocked = value;
        if (value) {
            forceFirstPerson();
        }
    }

    private static void forceFirstPerson() {
        Minecraft client = Minecraft.getInstance();
        if (client.options.getCameraType() != CameraType.FIRST_PERSON) {
            client.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }
}
