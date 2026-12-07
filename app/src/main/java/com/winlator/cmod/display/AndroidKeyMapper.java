package com.winlator.cmod.display;

import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import androidx.collection.ArraySet;

import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.xserver.XKeycode;

import java.util.ArrayList;

/**
 * Android KeyEvent & Unicode keysym mapper independent of Java XServer/XClient.
 */
public final class AndroidKeyMapper {
    public static final byte KEYSYMS_PER_KEYCODE = 2;
    public static final short MAX_KEYCODE = 255;
    public static final short MIN_KEYCODE = 8;
    public static final short KEYS_COUNT = MAX_KEYCODE - MIN_KEYCODE + 1;

    public interface OnKeyListener {
        void onKeyPress(byte keycode, int keysym);

        void onKeyRelease(byte keycode);
    }

    public final int[] keysyms = new int[KEYS_COUNT * KEYSYMS_PER_KEYCODE];
    private final XKeycode[] keycodeMap = createKeycodeMap();
    private final ArraySet<Byte> pressedKeys = new ArraySet<>();
    private final ArrayList<OnKeyListener> listeners = new ArrayList<>();
    private final ArrayList<Byte> spareKeycodes = createSpareKeycodes();

    public void setKeysyms(byte keycode, int minKeysym, int majKeysym) {
        int index = (keycode & 0xff) - MIN_KEYCODE;
        if (index < 0 || index >= KEYS_COUNT) return;
        keysyms[index * KEYSYMS_PER_KEYCODE] = minKeysym;
        keysyms[index * KEYSYMS_PER_KEYCODE + 1] = majKeysym;
    }

    public boolean hasKeysym(byte keycode, int keysym) {
        int index = (keycode & 0xff) - MIN_KEYCODE;
        if (index < 0 || index >= KEYS_COUNT) return false;
        return keysyms[index * KEYSYMS_PER_KEYCODE] == keysym
                || keysyms[index * KEYSYMS_PER_KEYCODE + 1] == keysym;
    }

    public static int keysymForCodePoint(int codePoint) {
        if (codePoint == '\n') return 0xff0d;
        if (codePoint == '\t') return 0xff09;
        if (!Character.isValidCodePoint(codePoint)
                || Character.isISOControl(codePoint)
                || Character.getType(codePoint) == Character.SURROGATE) {
            return 0;
        }
        return codePoint <= 0xff ? codePoint : 0x01000000 | codePoint;
    }

    public XKeycode keyFor(int keysym) {
        for (XKeycode xKeycode : XKeycode.values()) {
            if ((xKeycode.id & 0xff) >= MIN_KEYCODE && hasKeysym(xKeycode.id, keysym)) return xKeycode;
        }
        return null;
    }

    public boolean isShifted(XKeycode xKeycode, int keysym) {
        int index = (xKeycode.id & 0xff) - MIN_KEYCODE;
        return keysyms[index * KEYSYMS_PER_KEYCODE] != keysym;
    }

    public synchronized byte lendKeycode(int keysym) {
        int index = 0;
        for (int i = spareKeycodes.size() - 1; i >= 0; i--) {
            if (hasKeysym(spareKeycodes.get(i), keysym)) {
                index = i;
                break;
            }
        }
        byte keycode = spareKeycodes.remove(index);
        spareKeycodes.add(keycode);
        return keycode;
    }

    private static ArrayList<Byte> createSpareKeycodes() {
        boolean[] onKeymap = new boolean[MAX_KEYCODE + 1];
        for (XKeycode xKeycode : XKeycode.values()) onKeymap[xKeycode.id & 0xff] = true;
        // Reserve Super_L (133) and Super_R (134), which X++ advertises as Mod4 modifiers.
        onKeymap[133] = true;
        onKeymap[134] = true;
        ArrayList<Byte> spares = new ArrayList<>();
        for (int keycode = MIN_KEYCODE; keycode <= MAX_KEYCODE; keycode++) {
            if (!onKeymap[keycode]) spares.add((byte) keycode);
        }
        return spares;
    }

    public synchronized void setKeyPress(byte keycode, int keysym) {
        if (keysym >= 0x20 && (keysym & 0x80000000) == 0 && !hasKeysym(keycode, keysym)) {
            setKeysyms(keycode, keysym, keysym);
        }
        if (isModifierSticky(keycode)) {
            if (pressedKeys.contains(keycode)) {
                pressedKeys.remove(keycode);
                triggerOnKeyRelease(keycode);
            } else {
                pressedKeys.add(keycode);
                triggerOnKeyPress(keycode, keysym);
            }
        } else if (!pressedKeys.contains(keycode)) {
            pressedKeys.add(keycode);
            triggerOnKeyPress(keycode, keysym);
        }
    }

    public synchronized void setKeyRelease(byte keycode) {
        if (!isModifierSticky(keycode) && pressedKeys.contains(keycode)) {
            pressedKeys.remove(keycode);
            triggerOnKeyRelease(keycode);
        }
    }

    public synchronized boolean injectCharacter(int codePoint, DisplayInputSink sink) {
        int keysym = keysymForCodePoint(codePoint);
        if (keysym == 0) return false;

        XKeycode xKeycode = keyFor(keysym);
        if (xKeycode != null) {
            boolean shift = isShifted(xKeycode, keysym);
            if (shift) sink.injectKeyPress(XKeycode.KEY_SHIFT_L);
            sink.injectKeyPress(xKeycode);
            sink.injectKeyRelease(xKeycode);
            if (shift) sink.injectKeyRelease(XKeycode.KEY_SHIFT_L);
            return true;
        }

        byte keycode = lendKeycode(keysym);
        setKeyPress(keycode, keysym);
        setKeyRelease(keycode);
        return true;
    }

    public boolean onKeyEvent(KeyEvent event, DisplayInputSink sink) {
        if (ExternalController.isControllerKeyEvent(event)) return false;

        int action = event.getAction();
        int keyCode = event.getKeyCode();
        if (action == KeyEvent.ACTION_MULTIPLE && keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            String characters = event.getCharacters();
            if (characters == null) return false;
            characters.codePoints().forEach(sink::injectCharacter);
            return true;
        }
        if (keyCode < 0 || keyCode >= keycodeMap.length) return false;

        if (keyCode == KeyEvent.KEYCODE_TAB || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (action == KeyEvent.ACTION_DOWN) {
                sink.injectKeyPress(keycodeMap[keyCode]);
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                sink.injectKeyRelease(keycodeMap[keyCode]);
                return true;
            }
        } else if (action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP) {
            XKeycode xKeycode = keycodeMap[keyCode];
            if (xKeycode == null) return false;

            if (action == KeyEvent.ACTION_DOWN) {
                int unicode = xKeycode != XKeycode.KEY_ENTER ? event.getUnicodeChar() : 0;
                if ((unicode & KeyCharacterMap.COMBINING_ACCENT) != 0 || unicode < 0x20) {
                    unicode = 0;
                } else if (unicode > 0xFF) {
                    sink.injectCharacter(unicode);
                    return true;
                }
                boolean shiftPressed = event.isShiftPressed()
                        || keyCode == KeyEvent.KEYCODE_AT
                        || keyCode == KeyEvent.KEYCODE_STAR
                        || keyCode == KeyEvent.KEYCODE_POUND
                        || keyCode == KeyEvent.KEYCODE_PLUS;
                if (shiftPressed) sink.injectKeyPress(XKeycode.KEY_SHIFT_L);
                sink.injectKeyPress(xKeycode, unicode);
            } else if (action == KeyEvent.ACTION_UP) {
                sink.injectKeyRelease(XKeycode.KEY_SHIFT_L);
                sink.injectKeyRelease(xKeycode);
            }
        }
        return true;
    }

    public synchronized void addOnKeyListener(OnKeyListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public synchronized void removeOnKeyListener(OnKeyListener listener) {
        listeners.remove(listener);
    }

    private void triggerOnKeyPress(byte keycode, int keysym) {
        for (int i = listeners.size() - 1; i >= 0; i--) {
            listeners.get(i).onKeyPress(keycode, keysym);
        }
    }

    private void triggerOnKeyRelease(byte keycode) {
        for (int i = listeners.size() - 1; i >= 0; i--) {
            listeners.get(i).onKeyRelease(keycode);
        }
    }

    public static boolean isModifierSticky(byte keycode) {
        return keycode == XKeycode.KEY_CAPS_LOCK.id || keycode == XKeycode.KEY_NUM_LOCK.id;
    }

    private static XKeycode[] createKeycodeMap() {
        XKeycode[] map = new XKeycode[(KeyEvent.getMaxKeyCode() + 1)];
        map[KeyEvent.KEYCODE_ESCAPE] = XKeycode.KEY_ESC;
        map[KeyEvent.KEYCODE_ENTER] = XKeycode.KEY_ENTER;
        map[KeyEvent.KEYCODE_DPAD_LEFT] = XKeycode.KEY_LEFT;
        map[KeyEvent.KEYCODE_DPAD_RIGHT] = XKeycode.KEY_RIGHT;
        map[KeyEvent.KEYCODE_DPAD_UP] = XKeycode.KEY_UP;
        map[KeyEvent.KEYCODE_DPAD_DOWN] = XKeycode.KEY_DOWN;
        map[KeyEvent.KEYCODE_DEL] = XKeycode.KEY_BKSP;
        map[KeyEvent.KEYCODE_INSERT] = XKeycode.KEY_INSERT;
        map[KeyEvent.KEYCODE_FORWARD_DEL] = XKeycode.KEY_DEL;
        map[KeyEvent.KEYCODE_MOVE_HOME] = XKeycode.KEY_HOME;
        map[KeyEvent.KEYCODE_MOVE_END] = XKeycode.KEY_END;
        map[KeyEvent.KEYCODE_PAGE_UP] = XKeycode.KEY_PRIOR;
        map[KeyEvent.KEYCODE_PAGE_DOWN] = XKeycode.KEY_NEXT;
        map[KeyEvent.KEYCODE_SHIFT_LEFT] = XKeycode.KEY_SHIFT_L;
        map[KeyEvent.KEYCODE_SHIFT_RIGHT] = XKeycode.KEY_SHIFT_R;
        map[KeyEvent.KEYCODE_CTRL_LEFT] = XKeycode.KEY_CTRL_L;
        map[KeyEvent.KEYCODE_CTRL_RIGHT] = XKeycode.KEY_CTRL_R;
        map[KeyEvent.KEYCODE_ALT_LEFT] = XKeycode.KEY_ALT_L;
        map[KeyEvent.KEYCODE_ALT_RIGHT] = XKeycode.KEY_ALT_R;
        map[KeyEvent.KEYCODE_TAB] = XKeycode.KEY_TAB;
        map[KeyEvent.KEYCODE_SPACE] = XKeycode.KEY_SPACE;
        map[KeyEvent.KEYCODE_A] = XKeycode.KEY_A;
        map[KeyEvent.KEYCODE_B] = XKeycode.KEY_B;
        map[KeyEvent.KEYCODE_C] = XKeycode.KEY_C;
        map[KeyEvent.KEYCODE_D] = XKeycode.KEY_D;
        map[KeyEvent.KEYCODE_E] = XKeycode.KEY_E;
        map[KeyEvent.KEYCODE_F] = XKeycode.KEY_F;
        map[KeyEvent.KEYCODE_G] = XKeycode.KEY_G;
        map[KeyEvent.KEYCODE_H] = XKeycode.KEY_H;
        map[KeyEvent.KEYCODE_I] = XKeycode.KEY_I;
        map[KeyEvent.KEYCODE_J] = XKeycode.KEY_J;
        map[KeyEvent.KEYCODE_K] = XKeycode.KEY_K;
        map[KeyEvent.KEYCODE_L] = XKeycode.KEY_L;
        map[KeyEvent.KEYCODE_M] = XKeycode.KEY_M;
        map[KeyEvent.KEYCODE_N] = XKeycode.KEY_N;
        map[KeyEvent.KEYCODE_O] = XKeycode.KEY_O;
        map[KeyEvent.KEYCODE_P] = XKeycode.KEY_P;
        map[KeyEvent.KEYCODE_Q] = XKeycode.KEY_Q;
        map[KeyEvent.KEYCODE_R] = XKeycode.KEY_R;
        map[KeyEvent.KEYCODE_S] = XKeycode.KEY_S;
        map[KeyEvent.KEYCODE_T] = XKeycode.KEY_T;
        map[KeyEvent.KEYCODE_U] = XKeycode.KEY_U;
        map[KeyEvent.KEYCODE_V] = XKeycode.KEY_V;
        map[KeyEvent.KEYCODE_W] = XKeycode.KEY_W;
        map[KeyEvent.KEYCODE_X] = XKeycode.KEY_X;
        map[KeyEvent.KEYCODE_Y] = XKeycode.KEY_Y;
        map[KeyEvent.KEYCODE_Z] = XKeycode.KEY_Z;
        map[KeyEvent.KEYCODE_0] = XKeycode.KEY_0;
        map[KeyEvent.KEYCODE_1] = XKeycode.KEY_1;
        map[KeyEvent.KEYCODE_2] = XKeycode.KEY_2;
        map[KeyEvent.KEYCODE_3] = XKeycode.KEY_3;
        map[KeyEvent.KEYCODE_4] = XKeycode.KEY_4;
        map[KeyEvent.KEYCODE_5] = XKeycode.KEY_5;
        map[KeyEvent.KEYCODE_6] = XKeycode.KEY_6;
        map[KeyEvent.KEYCODE_7] = XKeycode.KEY_7;
        map[KeyEvent.KEYCODE_8] = XKeycode.KEY_8;
        map[KeyEvent.KEYCODE_9] = XKeycode.KEY_9;
        map[KeyEvent.KEYCODE_STAR] = XKeycode.KEY_8;
        map[KeyEvent.KEYCODE_POUND] = XKeycode.KEY_3;
        map[KeyEvent.KEYCODE_COMMA] = XKeycode.KEY_COMMA;
        map[KeyEvent.KEYCODE_PERIOD] = XKeycode.KEY_PERIOD;
        map[KeyEvent.KEYCODE_SEMICOLON] = XKeycode.KEY_SEMICOLON;
        map[KeyEvent.KEYCODE_APOSTROPHE] = XKeycode.KEY_APOSTROPHE;
        map[KeyEvent.KEYCODE_LEFT_BRACKET] = XKeycode.KEY_BRACKET_LEFT;
        map[KeyEvent.KEYCODE_RIGHT_BRACKET] = XKeycode.KEY_BRACKET_RIGHT;
        map[KeyEvent.KEYCODE_GRAVE] = XKeycode.KEY_GRAVE;
        map[KeyEvent.KEYCODE_MINUS] = XKeycode.KEY_MINUS;
        map[KeyEvent.KEYCODE_PLUS] = XKeycode.KEY_EQUAL;
        map[KeyEvent.KEYCODE_EQUALS] = XKeycode.KEY_EQUAL;
        map[KeyEvent.KEYCODE_SLASH] = XKeycode.KEY_SLASH;
        map[KeyEvent.KEYCODE_AT] = XKeycode.KEY_2;
        map[KeyEvent.KEYCODE_BACKSLASH] = XKeycode.KEY_BACKSLASH;
        map[KeyEvent.KEYCODE_NUMPAD_DIVIDE] = XKeycode.KEY_KP_DIVIDE;
        map[KeyEvent.KEYCODE_NUMPAD_MULTIPLY] = XKeycode.KEY_KP_MULTIPLY;
        map[KeyEvent.KEYCODE_NUMPAD_SUBTRACT] = XKeycode.KEY_KP_SUBTRACT;
        map[KeyEvent.KEYCODE_NUMPAD_ADD] = XKeycode.KEY_KP_ADD;
        map[KeyEvent.KEYCODE_NUMPAD_DOT] = XKeycode.KEY_KP_DEL;
        map[KeyEvent.KEYCODE_NUMPAD_0] = XKeycode.KEY_KP_0;
        map[KeyEvent.KEYCODE_NUMPAD_1] = XKeycode.KEY_KP_1;
        map[KeyEvent.KEYCODE_NUMPAD_2] = XKeycode.KEY_KP_2;
        map[KeyEvent.KEYCODE_NUMPAD_3] = XKeycode.KEY_KP_3;
        map[KeyEvent.KEYCODE_NUMPAD_4] = XKeycode.KEY_KP_4;
        map[KeyEvent.KEYCODE_NUMPAD_5] = XKeycode.KEY_KP_5;
        map[KeyEvent.KEYCODE_NUMPAD_6] = XKeycode.KEY_KP_6;
        map[KeyEvent.KEYCODE_NUMPAD_7] = XKeycode.KEY_KP_7;
        map[KeyEvent.KEYCODE_NUMPAD_8] = XKeycode.KEY_KP_8;
        map[KeyEvent.KEYCODE_NUMPAD_9] = XKeycode.KEY_KP_9;
        map[KeyEvent.KEYCODE_F1] = XKeycode.KEY_F1;
        map[KeyEvent.KEYCODE_F2] = XKeycode.KEY_F2;
        map[KeyEvent.KEYCODE_F3] = XKeycode.KEY_F3;
        map[KeyEvent.KEYCODE_F4] = XKeycode.KEY_F4;
        map[KeyEvent.KEYCODE_F5] = XKeycode.KEY_F5;
        map[KeyEvent.KEYCODE_F6] = XKeycode.KEY_F6;
        map[KeyEvent.KEYCODE_F7] = XKeycode.KEY_F7;
        map[KeyEvent.KEYCODE_F8] = XKeycode.KEY_F8;
        map[KeyEvent.KEYCODE_F9] = XKeycode.KEY_F9;
        map[KeyEvent.KEYCODE_F10] = XKeycode.KEY_F10;
        map[KeyEvent.KEYCODE_F11] = XKeycode.KEY_F11;
        map[KeyEvent.KEYCODE_F12] = XKeycode.KEY_F12;
        map[KeyEvent.KEYCODE_NUM_LOCK] = XKeycode.KEY_NUM_LOCK;
        map[KeyEvent.KEYCODE_CAPS_LOCK] = XKeycode.KEY_CAPS_LOCK;
        return map;
    }

    public static AndroidKeyMapper createDefault() {
        AndroidKeyMapper mapper = new AndroidKeyMapper();
        mapper.setKeysyms(XKeycode.KEY_ESC.id, 65307, 0);
        mapper.setKeysyms(XKeycode.KEY_ENTER.id, 65293, 0);
        mapper.setKeysyms(XKeycode.KEY_RIGHT.id, 65363, 0);
        mapper.setKeysyms(XKeycode.KEY_UP.id, 65362, 0);
        mapper.setKeysyms(XKeycode.KEY_LEFT.id, 65361, 0);
        mapper.setKeysyms(XKeycode.KEY_DOWN.id, 65364, 0);
        mapper.setKeysyms(XKeycode.KEY_DEL.id, 65535, 0);
        mapper.setKeysyms(XKeycode.KEY_BKSP.id, 65288, 0);
        mapper.setKeysyms(XKeycode.KEY_INSERT.id, 65379, 0);
        mapper.setKeysyms(XKeycode.KEY_PRIOR.id, 65365, 0);
        mapper.setKeysyms(XKeycode.KEY_NEXT.id, 65366, 0);
        mapper.setKeysyms(XKeycode.KEY_HOME.id, 65360, 0);
        mapper.setKeysyms(XKeycode.KEY_END.id, 65367, 0);
        mapper.setKeysyms(XKeycode.KEY_SHIFT_L.id, 65505, 0);
        mapper.setKeysyms(XKeycode.KEY_SHIFT_R.id, 65506, 0);
        mapper.setKeysyms(XKeycode.KEY_CTRL_L.id, 65507, 0);
        mapper.setKeysyms(XKeycode.KEY_CTRL_R.id, 65508, 0);
        mapper.setKeysyms(XKeycode.KEY_ALT_L.id, 65511, 0);
        mapper.setKeysyms(XKeycode.KEY_ALT_R.id, 65512, 0);
        mapper.setKeysyms(XKeycode.KEY_TAB.id, 65289, 0);
        mapper.setKeysyms(XKeycode.KEY_SPACE.id, 32, 32);
        mapper.setKeysyms(XKeycode.KEY_A.id, 97, 65);
        mapper.setKeysyms(XKeycode.KEY_B.id, 98, 66);
        mapper.setKeysyms(XKeycode.KEY_C.id, 99, 67);
        mapper.setKeysyms(XKeycode.KEY_D.id, 100, 68);
        mapper.setKeysyms(XKeycode.KEY_E.id, 101, 69);
        mapper.setKeysyms(XKeycode.KEY_F.id, 102, 70);
        mapper.setKeysyms(XKeycode.KEY_G.id, 103, 71);
        mapper.setKeysyms(XKeycode.KEY_H.id, 104, 72);
        mapper.setKeysyms(XKeycode.KEY_I.id, 105, 73);
        mapper.setKeysyms(XKeycode.KEY_J.id, 106, 74);
        mapper.setKeysyms(XKeycode.KEY_K.id, 107, 75);
        mapper.setKeysyms(XKeycode.KEY_L.id, 108, 76);
        mapper.setKeysyms(XKeycode.KEY_M.id, 109, 77);
        mapper.setKeysyms(XKeycode.KEY_N.id, 110, 78);
        mapper.setKeysyms(XKeycode.KEY_O.id, 111, 79);
        mapper.setKeysyms(XKeycode.KEY_P.id, 112, 80);
        mapper.setKeysyms(XKeycode.KEY_Q.id, 113, 81);
        mapper.setKeysyms(XKeycode.KEY_R.id, 114, 82);
        mapper.setKeysyms(XKeycode.KEY_S.id, 115, 83);
        mapper.setKeysyms(XKeycode.KEY_T.id, 116, 84);
        mapper.setKeysyms(XKeycode.KEY_U.id, 117, 85);
        mapper.setKeysyms(XKeycode.KEY_V.id, 118, 86);
        mapper.setKeysyms(XKeycode.KEY_W.id, 119, 87);
        mapper.setKeysyms(XKeycode.KEY_X.id, 120, 88);
        mapper.setKeysyms(XKeycode.KEY_Y.id, 121, 89);
        mapper.setKeysyms(XKeycode.KEY_Z.id, 122, 90);
        mapper.setKeysyms(XKeycode.KEY_1.id, 49, 33);
        mapper.setKeysyms(XKeycode.KEY_2.id, 50, 64);
        mapper.setKeysyms(XKeycode.KEY_3.id, 51, 35);
        mapper.setKeysyms(XKeycode.KEY_4.id, 52, 36);
        mapper.setKeysyms(XKeycode.KEY_5.id, 53, 37);
        mapper.setKeysyms(XKeycode.KEY_6.id, 54, 94);
        mapper.setKeysyms(XKeycode.KEY_7.id, 55, 38);
        mapper.setKeysyms(XKeycode.KEY_8.id, 56, 42);
        mapper.setKeysyms(XKeycode.KEY_9.id, 57, 40);
        mapper.setKeysyms(XKeycode.KEY_0.id, 48, 41);
        mapper.setKeysyms(XKeycode.KEY_COMMA.id, 44, 60);
        mapper.setKeysyms(XKeycode.KEY_PERIOD.id, 46, 62);
        mapper.setKeysyms(XKeycode.KEY_SEMICOLON.id, 59, 58);
        mapper.setKeysyms(XKeycode.KEY_APOSTROPHE.id, 39, 34);
        mapper.setKeysyms(XKeycode.KEY_BRACKET_LEFT.id, 91, 123);
        mapper.setKeysyms(XKeycode.KEY_BRACKET_RIGHT.id, 93, 125);
        mapper.setKeysyms(XKeycode.KEY_GRAVE.id, 96, 126);
        mapper.setKeysyms(XKeycode.KEY_MINUS.id, 45, 95);
        mapper.setKeysyms(XKeycode.KEY_EQUAL.id, 61, 43);
        mapper.setKeysyms(XKeycode.KEY_SLASH.id, 47, 63);
        mapper.setKeysyms(XKeycode.KEY_BACKSLASH.id, 92, 124);
        mapper.setKeysyms(XKeycode.KEY_KP_DIVIDE.id, 65455, 65455);
        mapper.setKeysyms(XKeycode.KEY_KP_MULTIPLY.id, 65450, 65450);
        mapper.setKeysyms(XKeycode.KEY_KP_SUBTRACT.id, 65453, 65453);
        mapper.setKeysyms(XKeycode.KEY_KP_ADD.id, 65451, 65451);
        mapper.setKeysyms(XKeycode.KEY_KP_0.id, 65456, 65438);
        mapper.setKeysyms(XKeycode.KEY_KP_1.id, 65457, 65436);
        mapper.setKeysyms(XKeycode.KEY_KP_2.id, 65458, 65433);
        mapper.setKeysyms(XKeycode.KEY_KP_3.id, 65459, 65459);
        mapper.setKeysyms(XKeycode.KEY_KP_4.id, 65460, 65430);
        mapper.setKeysyms(XKeycode.KEY_KP_5.id, 65461, 65461);
        mapper.setKeysyms(XKeycode.KEY_KP_6.id, 65462, 65432);
        mapper.setKeysyms(XKeycode.KEY_KP_7.id, 65463, 65429);
        mapper.setKeysyms(XKeycode.KEY_KP_8.id, 65464, 65431);
        mapper.setKeysyms(XKeycode.KEY_KP_9.id, 65465, 65465);
        mapper.setKeysyms(XKeycode.KEY_KP_DEL.id, 65439, 0);
        mapper.setKeysyms(XKeycode.KEY_F1.id, 65470, 0);
        mapper.setKeysyms(XKeycode.KEY_F2.id, 65471, 0);
        mapper.setKeysyms(XKeycode.KEY_F3.id, 65472, 0);
        mapper.setKeysyms(XKeycode.KEY_F4.id, 65473, 0);
        mapper.setKeysyms(XKeycode.KEY_F5.id, 65474, 0);
        mapper.setKeysyms(XKeycode.KEY_F6.id, 65475, 0);
        mapper.setKeysyms(XKeycode.KEY_F7.id, 65476, 0);
        mapper.setKeysyms(XKeycode.KEY_F8.id, 65477, 0);
        mapper.setKeysyms(XKeycode.KEY_F9.id, 65478, 0);
        mapper.setKeysyms(XKeycode.KEY_F10.id, 65479, 0);
        mapper.setKeysyms(XKeycode.KEY_F11.id, 65480, 0);
        mapper.setKeysyms(XKeycode.KEY_F12.id, 65481, 0);
        return mapper;
    }
}
