package caldoris.hearth.client;

import java.lang.reflect.Method;

public final class GuiCursor {
    private static final int SDL_SYSTEM_CURSOR_DEFAULT = 0;
    private static final int SDL_SYSTEM_CURSOR_TEXT = 1;
    private static final int SDL_SYSTEM_CURSOR_POINTER = 11;

    private static long handCursor;
    private static long ibeamCursor;
    private static long arrowCursor;
    private static long lastWantedMillis;
    private static int mode;
    private static boolean unavailable;
    private static Method create;
    private static Method set;

    private GuiCursor() {
    }

    private static boolean ready() {
        if (unavailable) {
            return false;
        }
        if (create == null) {
            try {
                Class<?> mouse = Class.forName("org.lwjgl.sdl.SDLMouse");
                create = mouse.getMethod("SDL_CreateSystemCursor", int.class);
                set = mouse.getMethod("SDL_SetCursor", long.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                unavailable = true;
                return false;
            }
        }
        return true;
    }

    private static long cursor(int type) throws ReflectiveOperationException {
        return (Long) create.invoke(null, type);
    }

    private static void apply(int wanted) {
        if (wanted != 0) {
            lastWantedMillis = System.currentTimeMillis();
        }
        if (wanted == 0 && mode == 0) {
            return;
        }
        if (!ready()) {
            return;
        }
        try {
            long chosen;
            if (wanted == 1) {
                if (handCursor == 0L) {
                    handCursor = cursor(SDL_SYSTEM_CURSOR_POINTER);
                }
                chosen = handCursor;
            } else if (wanted == 2) {
                if (ibeamCursor == 0L) {
                    ibeamCursor = cursor(SDL_SYSTEM_CURSOR_TEXT);
                }
                chosen = ibeamCursor;
            } else {
                if (arrowCursor == 0L) {
                    arrowCursor = cursor(SDL_SYSTEM_CURSOR_DEFAULT);
                }
                chosen = arrowCursor;
            }
            if (chosen != 0L) {
                set.invoke(null, chosen);
            }
            mode = wanted;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            unavailable = true;
        }
    }

    public static void setHand(boolean wantHand) {
        if (wantHand) {
            apply(1);
        } else if (mode == 1) {
            apply(0);
        }
    }

    public static void setIBeam(boolean wantIBeam) {
        if (wantIBeam) {
            apply(2);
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
