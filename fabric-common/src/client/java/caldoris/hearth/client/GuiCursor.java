package caldoris.hearth.client;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

public final class GuiCursor {
    private static long handCursor;

    private GuiCursor() {
    }

    private static long windowHandle() {
        try {
            Object window = Minecraft.getInstance().getWindow();
            for (String name : new String[]{"handle", "getWindow"}) {
                for (Method m : window.getClass().getMethods()) {
                    if (m.getName().equals(name) && m.getParameterCount() == 0 && m.getReturnType() == long.class) {
                        return (long) m.invoke(window);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return 0L;
    }

    private static long lastWantedMillis;
    private static int mode;
    private static long ibeamCursor;

    private static void apply(int wanted) {
        if (wanted != 0) {
            lastWantedMillis = System.currentTimeMillis();
        }
        if (wanted == 0 && mode == 0) {
            return;
        }
        long window = windowHandle();
        if (window == 0L) {
            return;
        }
        try {
            if (wanted == 1) {
                if (handCursor == 0L) {
                    handCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_HAND_CURSOR);
                }
                GLFW.glfwSetCursor(window, handCursor);
            } else if (wanted == 2) {
                if (ibeamCursor == 0L) {
                    ibeamCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_IBEAM_CURSOR);
                }
                GLFW.glfwSetCursor(window, ibeamCursor);
            } else {
                GLFW.glfwSetCursor(window, 0L);
            }
            mode = wanted;
        } catch (Throwable ignored) {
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
