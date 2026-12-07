package com.winlator.cmod.display;

import com.winlator.cmod.xserver.ScreenInfo;
import com.winlator.cmod.xserver.XKeycode;

public interface DisplayInputSink {
    ScreenInfo getScreenInfo();

    void injectPointerMove(int x, int y);
    void injectPointerWarp(int x, int y);
    void injectPointerMoveDelta(int dx, int dy);
    void injectPointerButtonPress(PointerButton button);
    void injectPointerButtonRelease(PointerButton button);
    boolean isPointerButtonPressed(PointerButton button);
    void syncPointerPositionFromGuest(short x, short y);

    void injectKeyPress(XKeycode keycode);
    void injectKeyPress(XKeycode keycode, int keysym);
    void injectKeyRelease(XKeycode keycode);
    boolean injectCharacter(int codePoint);

    boolean isRelativeMouseMovement();
    void setRelativeMouseMovement(boolean enabled);
    boolean isSimulateTouchScreen();
    void setSimulateTouchScreen(boolean enabled);
    boolean isMouseDisabled();
    void setMouseDisabled(boolean disabled);
}
