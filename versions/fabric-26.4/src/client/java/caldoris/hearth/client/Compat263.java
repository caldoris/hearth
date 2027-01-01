package caldoris.hearth.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

public final class Compat263 {
    private Compat263() {
    }

    public static int button(MouseButtonEvent event) {
        return glfwButton(event.button());
    }

    static int glfwButton(int sdl) {
        switch (sdl) {
            case 1: return 0;
            case 3: return 1;
            case 2: return 2;
            case 4: return 3;
            case 5: return 4;
            default: return sdl;
        }
    }

    private static final Object[][] KEYS = {
            {256, 27, "KEY_ESCAPE"},
            {257, 13, "KEY_RETURN", "KEY_ENTER"},
            {258, 9, "KEY_TAB"},
            {259, 8, "KEY_BACKSPACE"},
            {261, 127, "KEY_DELETE"},
            {262, 0x4000004F, "KEY_RIGHT"},
            {263, 0x40000050, "KEY_LEFT"},
            {264, 0x40000051, "KEY_DOWN"},
            {265, 0x40000052, "KEY_UP"},
            {268, 0x4000004A, "KEY_HOME"},
            {269, 0x4000004D, "KEY_END"},
            {335, 0x40000058, "KEY_NUMPADENTER", "KEY_KP_ENTER"},
            {32, 32, "KEY_SPACE"},
    };

    private static Map<Integer, Integer> fromGame;
    private static boolean usingGameConstants;

    public static int key(KeyEvent event) {
        return glfwKey(event.key());
    }

    static synchronized int glfwKey(int raw) {
        if (fromGame == null) {
            buildTable();
        }
        Integer mapped = fromGame.get(raw);
        if (mapped != null) {
            return mapped;
        }
        if (!usingGameConstants && raw >= 'a' && raw <= 'z') {
            return raw - 'a' + 'A';
        }
        return raw;
    }

    private static void buildTable() {
        Map<Integer, Integer> table = new HashMap<Integer, Integer>();
        int found = 0;
        try {
            Class<?> constants = Class.forName("com.mojang.blaze3d.platform.InputConstants");
            for (Object[] key : KEYS) {
                int glfw = (Integer) key[0];
                for (int i = 2; i < key.length; i++) {
                    try {
                        Field f = constants.getField((String) key[i]);
                        table.put(f.getInt(null), glfw);
                        found++;
                        break;
                    } catch (NoSuchFieldException | IllegalAccessException ignored) {
                    }
                }
            }
            for (char c = 'A'; c <= 'Z'; c++) {
                try {
                    table.put(constants.getField("KEY_" + c).getInt(null), (int) c);
                    found++;
                } catch (NoSuchFieldException | IllegalAccessException ignored) {
                }
            }
        } catch (ClassNotFoundException | RuntimeException | LinkageError ignored) {
        }
        if (found >= 10) {
            usingGameConstants = true;
        } else {
            table.clear();
            for (Object[] key : KEYS) {
                table.put((Integer) key[1], (Integer) key[0]);
            }
        }
        fromGame = table;
    }

    public static int mods(Object event) {
        int mods = 0;
        Boolean shift = flag(event, "hasShiftDown");
        Boolean control = flag(event, "hasControlDown");
        Boolean alt = flag(event, "hasAltDown");
        if (shift != null && control != null) {
            if (shift) mods |= 1;
            if (control) mods |= 2;
            if (alt != null && alt) mods |= 4;
            return mods;
        }
        int raw = 0;
        try {
            raw = (Integer) event.getClass().getMethod("modifiers").invoke(event);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        if ((raw & 0x0003) != 0) mods |= 1;
        if ((raw & 0x00C0) != 0) mods |= 2;
        if ((raw & 0x0300) != 0) mods |= 4;
        if ((raw & 0x0C00) != 0) mods |= 8;
        return mods;
    }

    private static Boolean flag(Object event, String method) {
        try {
            Method m = event.getClass().getMethod(method);
            return (Boolean) m.invoke(event);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Method startTextInput;
    private static Method textInputActive;
    private static boolean textInputBroken;
    private static boolean textInputLogged;

    public static void startTextInput() {
        if (textInputBroken) {
            return;
        }
        try {
            if (startTextInput == null) {
                startTextInput = Class.forName("org.lwjgl.sdl.SDLKeyboard").getMethod("SDL_StartTextInput", long.class);
                textInputActive = Class.forName("org.lwjgl.sdl.SDLKeyboard").getMethod("SDL_TextInputActive", long.class);
            }
            long window = windowHandle();
            if (window == 0L || Boolean.TRUE.equals(textInputActive.invoke(null, window))) {
                return;
            }
            Object result = startTextInput.invoke(null, window);
            if (!textInputLogged) {
                textInputLogged = true;
                System.out.println("[Hearth] Asked SDL to start text input for the chat box (result: " + result + ")");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            textInputBroken = true;
            System.err.println("[Hearth] Couldn't turn SDL text input on, so the chat box may not receive typing: " + e);
        }
    }

    private static long windowHandle() throws ReflectiveOperationException {
        Object window = Minecraft.getInstance().getWindow();
        for (String name : new String[]{"handle", "getWindow"}) {
            for (Method m : window.getClass().getMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == 0 && m.getReturnType() == long.class) {
                    return (Long) m.invoke(window);
                }
            }
        }
        return 0L;
    }
}
