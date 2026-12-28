package caldoris.hearth.client;

import org.lwjgl.BufferUtils;
import org.lwjgl.input.Cursor;
import org.lwjgl.input.Mouse;

import java.lang.reflect.Method;
import java.nio.IntBuffer;

public final class GuiCursor {
    private static final int WANTED_SIZE = 32;
    private static final long IDC_ARROW = 32512;
    private static final long IDC_IBEAM = 32513;
    private static final long IDC_HAND = 32649;

    private static int mode;
    private static long lastWantedMillis;

    private static boolean systemTried;
    private static boolean systemWorks;
    private static Method invokePointer;
    private static Object setCursorFunction;
    private static Object arrowHandle;
    private static Object handHandle;
    private static Object ibeamHandle;

    private static Cursor handCursor;
    private static Cursor ibeamCursor;
    private static boolean drawnUnavailable;

    private GuiCursor() {
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().startsWith("windows");
    }

    private static Object call(Object function, Object... args) throws ReflectiveOperationException {
        return invokePointer.invoke(function, new Object[]{args});
    }

    private static void initSystemCursors() {
        systemTried = true;
        if (!isWindows()) {
            return;
        }
        try {
            Class<?> libraryClass = Class.forName("com.sun.jna.NativeLibrary");
            Class<?> functionClass = Class.forName("com.sun.jna.Function");
            Class<?> pointerClass = Class.forName("com.sun.jna.Pointer");
            Object user32 = libraryClass.getMethod("getInstance", String.class).invoke(null, "user32");
            Method getFunction = libraryClass.getMethod("getFunction", String.class);
            Object loadCursor = getFunction.invoke(user32, "LoadCursorW");
            setCursorFunction = getFunction.invoke(user32, "SetCursor");
            invokePointer = functionClass.getMethod("invokePointer", Object[].class);
            Method constant = pointerClass.getMethod("createConstant", long.class);
            arrowHandle = call(loadCursor, null, constant.invoke(null, IDC_ARROW));
            handHandle = call(loadCursor, null, constant.invoke(null, IDC_HAND));
            ibeamHandle = call(loadCursor, null, constant.invoke(null, IDC_IBEAM));
            systemWorks = arrowHandle != null && handHandle != null && ibeamHandle != null;
        } catch (Throwable t) {
            systemWorks = false;
        }
    }

    private static boolean applySystem(int wanted) {
        if (!systemTried) {
            initSystemCursors();
        }
        if (!systemWorks) {
            return false;
        }
        try {
            if (wanted == 0) {
                Mouse.setNativeCursor(null);
            }
            call(setCursorFunction, wanted == 1 ? handHandle : wanted == 2 ? ibeamHandle : arrowHandle);
            mode = wanted;
            return true;
        } catch (Throwable t) {
            systemWorks = false;
            return false;
        }
    }

    private static Cursor make(int[] topDown, int size, double hotX, double hotY) throws Exception {
        IntBuffer image = BufferUtils.createIntBuffer(size * size);
        for (int row = size - 1; row >= 0; row--) {
            image.put(topDown, row * size, size);
        }
        image.flip();
        int x = (int) Math.round(hotX * size);
        int y = size - 1 - (int) Math.round(hotY * size);
        return new Cursor(size, size, Math.max(0, Math.min(size - 1, x)), Math.max(0, Math.min(size - 1, y)), 1, image, null);
    }

    private static int pointerSize() {
        return Math.max(Cursor.getMinCursorSize(), Math.min(WANTED_SIZE, Cursor.getMaxCursorSize()));
    }

    private static Cursor drawnCursor(int wanted) throws Exception {
        if (wanted == 1) {
            if (handCursor == null) {
                int size = pointerSize();
                handCursor = make(CursorArt.hand(size), size, CursorArt.HAND_HOT_X, CursorArt.HAND_HOT_Y);
            }
            return handCursor;
        }
        if (ibeamCursor == null) {
            int size = pointerSize();
            ibeamCursor = make(CursorArt.ibeam(size), size, CursorArt.IBEAM_HOT_X, CursorArt.IBEAM_HOT_Y);
        }
        return ibeamCursor;
    }

    private static void applyDrawn(int wanted) {
        if (drawnUnavailable || (wanted == 0 && mode == 0)) {
            return;
        }
        try {
            if (!Mouse.isCreated()) {
                return;
            }
            if (wanted != 0 && (Cursor.getCapabilities() & Cursor.CURSOR_ONE_BIT_TRANSPARENCY) == 0) {
                drawnUnavailable = true;
                return;
            }
            Mouse.setNativeCursor(wanted == 0 ? null : drawnCursor(wanted));
            mode = wanted;
        } catch (Throwable t) {
            drawnUnavailable = true;
            try {
                Mouse.setNativeCursor(null);
            } catch (Throwable ignored) {
            }
            mode = 0;
        }
    }

    private static void apply(int wanted) {
        if (wanted != 0) {
            lastWantedMillis = System.currentTimeMillis();
        }
        if (wanted == 0 && mode == 0) {
            return;
        }
        if (!applySystem(wanted)) {
            applyDrawn(wanted);
        }
    }

    public static void setHand(boolean wantHand) {
        if (wantHand) {
            if (mode != 1 || systemWorks) {
                apply(1);
            } else {
                lastWantedMillis = System.currentTimeMillis();
            }
        } else if (mode == 1) {
            apply(0);
        }
    }

    public static void setIBeam(boolean wantIBeam) {
        if (wantIBeam) {
            if (mode != 2 || systemWorks) {
                apply(2);
            } else {
                lastWantedMillis = System.currentTimeMillis();
            }
        } else if (mode == 2) {
            apply(0);
        }
    }

    public static void tick() {
        if (mode != 0 && System.currentTimeMillis() - lastWantedMillis > 300L) {
            apply(0);
        }
    }
}
