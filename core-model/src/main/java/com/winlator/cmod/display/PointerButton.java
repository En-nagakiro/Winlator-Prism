package com.winlator.cmod.display;

public enum PointerButton {
    BUTTON_LEFT,
    BUTTON_MIDDLE,
    BUTTON_RIGHT,
    BUTTON_SCROLL_UP,
    BUTTON_SCROLL_DOWN,
    BUTTON_SCROLL_CLICK_LEFT,
    BUTTON_SCROLL_CLICK_RIGHT;

    public static final byte MAX_BUTTONS = 7;

    public byte code() {
        return (byte) (ordinal() + 1);
    }

    public int flag() {
        return 1 << (code() + MAX_BUTTONS);
    }
}
