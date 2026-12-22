package studio.mubilabs.mre;

import java.nio.ByteBuffer;
import java.util.Arrays;

// Match the Kotlin object's instance-method ABI without loading the Android runtime.
final class NativeBridge {
    static { System.loadLibrary("mre_phase02"); }
    native int capacity();
    native void initialize(ByteBuffer storage, int tab, float value);
    native boolean advance(ByteBuffer storage, float dt, int kind, float target,
                           int phase, boolean reduced, float[] result);
}

public final class NativeBridgeSmoke {
    private static final NativeBridge jni = new NativeBridge();
    private static final int NAV = 0, SLIDER = 1, SWITCH = 2, BUTTON = 3, MENU = 4;
    private static final int RELEASE = 0, HOLD = 1, TAP = 2, CANCEL = 3;
    private static final float[] frame = new float[32];

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void rejected(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("JNI accepted invalid input");
    }

    private static boolean step(ByteBuffer memory, int kind, float target, int phase) {
        Arrays.fill(frame, Float.NaN);
        boolean active = jni.advance(memory, 1f / 120f, kind, target, phase, false, frame);
        for (int i = 0; i < frame.length; ++i)
            check(Float.isFinite(frame[i]), "Missing or nonfinite field " + i);
        check(frame[9] == 4f, "Expected four layers");
        for (int i = 0; i < 4; ++i) check(frame[11 + 5*i] == i, "Unexpected layer order");
        return active;
    }

    private static void settle(ByteBuffer memory, int kind, float target, int phase) {
        for (int i = 0; i < 240; ++i) {
            if (!step(memory, kind, target, phase)) {
                check(frame[0] == target, "Incorrect settled position");
                check(!step(memory, kind, target, phase) && frame[10] == 0, "Idle scene redrew");
                return;
            }
            if (phase == CANCEL) phase = RELEASE;
        }
        throw new AssertionError("Scene did not settle");
    }

    public static void main(String[] args) {
        int size = jni.capacity();
        check(size > 0, "Invalid engine capacity");
        rejected(() -> jni.initialize(ByteBuffer.allocate(size), 1, .65f));
        rejected(() -> jni.initialize(ByteBuffer.allocateDirect(size - 1), 1, .65f));
        ByteBuffer nav = ByteBuffer.allocateDirect(size);
        ByteBuffer slider = ByteBuffer.allocateDirect(size);
        ByteBuffer toggle = ByteBuffer.allocateDirect(size);
        ByteBuffer button = ByteBuffer.allocateDirect(size);
        ByteBuffer menu = ByteBuffer.allocateDirect(size);
        jni.initialize(nav, 1, .65f);
        jni.initialize(slider, 0, .65f);
        jni.initialize(toggle, 0, 0f);
        jni.initialize(button, 0, .87f);
        jni.initialize(menu, 0, 0f);
        rejected(() -> jni.advance(button, 0f, MENU + 1, 1f, RELEASE, false, frame));
        rejected(() -> jni.advance(toggle, 0f, SWITCH, 1f, 4, false, frame));
        rejected(() -> jni.advance(nav, 0f, NAV, 1f, RELEASE, false, new float[31]));
        rejected(() -> jni.advance(nav, 0f, NAV, 1f, RELEASE, false, null));
        settle(nav, NAV, 1f, RELEASE);
        float width = frame[24], height = frame[25];
        settle(nav, NAV, 1.75f, HOLD);
        check(frame[24] > width && frame[25] > height, "Dragging did not enlarge lens");
        settle(slider, SLIDER, .65f, RELEASE);
        settle(nav, NAV, 2f, RELEASE);
        check(frame[24] == width && frame[25] == height, "Lens stayed enlarged");
        settle(slider, SLIDER, .12f, HOLD);
        settle(slider, SLIDER, .65f, CANCEL);
        check(frame[19] == .65f && frame[2] == 0f, "Slider cancellation left stale layers");
        settle(toggle, SWITCH, 0f, RELEASE);
        check(step(toggle, SWITCH, 1f, TAP) && frame[0] > 0f && frame[0] < 1f,
            "Switch tap did not animate");
        settle(toggle, SWITCH, 1f, RELEASE);
        settle(toggle, SWITCH, .375f, HOLD);
        check(frame[22] == .375f && frame[24] > 1f && frame[25] > 1f, "Switch hold failed");
        settle(toggle, SWITCH, 1f, CANCEL);
        check(!jni.advance(toggle, 0f, SWITCH, .375f, RELEASE, true, frame)
            && frame[0] == 0f && frame[8] == 0f && frame[24] == 1f, "Switch snap failed");
        check(!step(button, BUTTON, .87f, RELEASE) && frame[0] == .5f,
            "Button must start centered");
        check(step(button, BUTTON, .5f, TAP) && frame[8] > 0f && frame[24] == frame[25],
            "Centered tap did not drive radial motion");
        settle(button, BUTTON, .5f, RELEASE);
        settle(button, BUTTON, .85f, HOLD);
        check(frame[24] > 1f && frame[8] == 0f, "Held button left stale prism");
        settle(button, BUTTON, .5f, CANCEL);
        check(frame[24] == 1f && frame[31] == 0f, "Cancelled button did not return");
        check(!jni.advance(button, 0f, BUTTON, .15f, HOLD, true, frame) &&
            frame[0] == .5f && frame[8] == 0f && frame[24] == 1f, "Reduced button still moving");
        check(step(menu, MENU, 1f, TAP) && frame[0] > 0f && frame[0] < 1f &&
            frame[24] > 1f && frame[3] > 0f && frame[31] > 0f, "Menu did not open");
        settle(menu, MENU, 1f, RELEASE);
        check(frame[24] == 1f && frame[25] == 1f && frame[8] == 0f, "Open menu still moving");
        check(step(menu, MENU, 0f, TAP) && frame[3] < 0f && frame[8] > 0f &&
            frame[25] > 1f && frame[31] < 0f, "Menu did not close");
        settle(menu, MENU, 0f, RELEASE);
        check(!jni.advance(menu, 0f, MENU, 1f, TAP, true, frame) && frame[0] == 1f &&
            frame[8] == 0f && frame[24] == 1f && frame[31] == 0f, "Reduced menu still moving");
        System.out.println("PASS NativeBridge JNI smoke (" + size + " bytes per engine)");
    }
}
