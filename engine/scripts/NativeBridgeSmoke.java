package studio.mubilabs.mre;

import java.nio.ByteBuffer;
import java.util.Arrays;

// Match the Kotlin object's instance-method ABI without loading the Android runtime.
final class NativeBridge {
    static { System.loadLibrary("mre_phase01"); }
    native int capacity();
    native void initialize(ByteBuffer storage, int tab, float value);
    native boolean advance(ByteBuffer storage, float dt, int kind, float target,
                           int phase, boolean reduced, float[] result);
}

public final class NativeBridgeSmoke {
    private static final NativeBridge jni = new NativeBridge();
    private static final int NAV = 0, SLIDER = 1, RELEASE = 0, HOLD = 1, CANCEL = 3;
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
        jni.initialize(nav, 1, .65f);
        jni.initialize(slider, 0, .65f);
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
        System.out.println("PASS NativeBridge JNI smoke (" + size + " bytes per engine)");
    }
}
