package caldoris.hearth.compat;

import org.lwjgl.input.Keyboard;

final class Keys {
    private static final int[] LETTERS = {
            Keyboard.KEY_A, Keyboard.KEY_B, Keyboard.KEY_C, Keyboard.KEY_D, Keyboard.KEY_E, Keyboard.KEY_F, Keyboard.KEY_G,
            Keyboard.KEY_H, Keyboard.KEY_I, Keyboard.KEY_J, Keyboard.KEY_K, Keyboard.KEY_L, Keyboard.KEY_M, Keyboard.KEY_N,
            Keyboard.KEY_O, Keyboard.KEY_P, Keyboard.KEY_Q, Keyboard.KEY_R, Keyboard.KEY_S, Keyboard.KEY_T, Keyboard.KEY_U,
            Keyboard.KEY_V, Keyboard.KEY_W, Keyboard.KEY_X, Keyboard.KEY_Y, Keyboard.KEY_Z};
    private static final int[] DIGITS = {
            Keyboard.KEY_0, Keyboard.KEY_1, Keyboard.KEY_2, Keyboard.KEY_3, Keyboard.KEY_4,
            Keyboard.KEY_5, Keyboard.KEY_6, Keyboard.KEY_7, Keyboard.KEY_8, Keyboard.KEY_9};

    private Keys() {
    }

    static int toGlfw(int lwjgl) {
        for (int i = 0; i < LETTERS.length; i++) {
            if (LETTERS[i] == lwjgl) {
                return 'A' + i;
            }
        }
        for (int i = 0; i < DIGITS.length; i++) {
            if (DIGITS[i] == lwjgl) {
                return '0' + i;
            }
        }
        switch (lwjgl) {
            case Keyboard.KEY_ESCAPE: return 256;
            case Keyboard.KEY_RETURN: return 257;
            case Keyboard.KEY_NUMPADENTER: return 335;
            case Keyboard.KEY_TAB: return 258;
            case Keyboard.KEY_BACK: return 259;
            case Keyboard.KEY_INSERT: return 260;
            case Keyboard.KEY_DELETE: return 261;
            case Keyboard.KEY_RIGHT: return 262;
            case Keyboard.KEY_LEFT: return 263;
            case Keyboard.KEY_DOWN: return 264;
            case Keyboard.KEY_UP: return 265;
            case Keyboard.KEY_PRIOR: return 266;
            case Keyboard.KEY_NEXT: return 267;
            case Keyboard.KEY_HOME: return 268;
            case Keyboard.KEY_END: return 269;
            case Keyboard.KEY_SPACE: return 32;
            case Keyboard.KEY_MINUS: return 45;
            case Keyboard.KEY_EQUALS: return 61;
            case Keyboard.KEY_COMMA: return 44;
            case Keyboard.KEY_PERIOD: return 46;
            case Keyboard.KEY_SLASH: return 47;
            case Keyboard.KEY_F1: return 290;
            case Keyboard.KEY_F2: return 291;
            case Keyboard.KEY_F3: return 292;
            case Keyboard.KEY_F4: return 293;
            case Keyboard.KEY_F5: return 294;
            default: return lwjgl + 1000;
        }
    }
}
