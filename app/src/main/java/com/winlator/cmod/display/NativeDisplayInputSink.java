package com.winlator.cmod.display;

import android.view.KeyEvent;

import androidx.annotation.Nullable;

import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.ScreenInfo;
import com.winlator.cmod.xserver.XKeycode;

/**
 * Lightweight native X++ input adapter replacing the legacy NativeX11InputProxy extends XServer.
 * Maintains zero Java X11 server structures (no WindowManager, PixmapManager, or DrawableManager).
 */
public final class NativeDisplayInputSink implements AndroidDisplayInputSink {
    public final ScreenInfo screenInfo;
    public final AndroidKeyMapper keyMapper = AndroidKeyMapper.createDefault();

    private short pointerX;
    private short pointerY;
    private int pressedButtonMask;
    private boolean relativeMouseMovement;
    private boolean simulateTouchScreen;
    private boolean mouseDisabled;
    @Nullable private WinHandler winHandler;
    @Nullable private XServerRendererView rendererView;
    @Nullable private NativeX11View nativeView;

    private final AndroidKeyMapper.OnKeyListener nativeKeyForwarder = new AndroidKeyMapper.OnKeyListener() {
        @Override
        public void onKeyPress(byte keycode, int keysym) {
            NativeX11View view = nativeView;
            if (view != null) view.onKeyPress(keycode, keysym);
        }

        @Override
        public void onKeyRelease(byte keycode) {
            NativeX11View view = nativeView;
            if (view != null) view.onKeyRelease(keycode);
        }
    };

    public NativeDisplayInputSink(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
        this.keyMapper.addOnKeyListener(nativeKeyForwarder);
    }

    @Override
    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public short getPointerX() {
        return pointerX;
    }

    public short getPointerY() {
        return pointerY;
    }

    @Override
    public synchronized void injectPointerMove(int x, int y) {
        if (mouseDisabled) return;
        pointerX = (short) x;
        pointerY = (short) y;
        NativeX11View view = nativeView;
        if (view != null) view.onPointerMove(pointerX, pointerY);
    }

    @Override
    public synchronized void injectPointerWarp(int x, int y) {
        if (mouseDisabled) return;
        pointerX = (short) x;
        pointerY = (short) y;
        NativeX11View view = nativeView;
        if (view != null) view.warpPointer(x, y);
    }

    @Override
    public synchronized void injectPointerMoveDelta(int dx, int dy) {
        if (mouseDisabled) return;
        pointerX = (short) (pointerX + dx);
        pointerY = (short) (pointerY + dy);
        NativeX11View view = nativeView;
        if (view != null) view.moveRelative(dx, dy);
    }

    @Override
    public synchronized void injectPointerButtonPress(PointerButton button) {
        if (mouseDisabled || button == null) return;
        int flag = button.flag();
        if ((pressedButtonMask & flag) == 0) {
            pressedButtonMask |= flag;
            NativeX11View view = nativeView;
            if (view != null) view.onPointerButtonPress(button);
        }
    }

    @Override
    public synchronized void injectPointerButtonRelease(PointerButton button) {
        if (mouseDisabled || button == null) return;
        int flag = button.flag();
        if ((pressedButtonMask & flag) != 0) {
            pressedButtonMask &= ~flag;
            NativeX11View view = nativeView;
            if (view != null) view.onPointerButtonRelease(button);
        }
    }

    @Override
    public synchronized boolean isPointerButtonPressed(PointerButton button) {
        return button != null && (pressedButtonMask & button.flag()) != 0;
    }

    @Override
    public synchronized void syncPointerPositionFromGuest(short x, short y) {
        if (!mouseDisabled) {
            pointerX = x;
            pointerY = y;
        }
        XServerRendererView view = rendererView;
        if (view != null) view.onPointerMove(x, y);
    }

    @Override
    public void injectKeyPress(XKeycode keycode) {
        injectKeyPress(keycode, 0);
    }

    @Override
    public void injectKeyPress(XKeycode keycode, int keysym) {
        if (keycode != null) keyMapper.setKeyPress(keycode.id, keysym);
    }

    @Override
    public void injectKeyRelease(XKeycode keycode) {
        if (keycode != null) keyMapper.setKeyRelease(keycode.id);
    }

    @Override
    public boolean injectCharacter(int codePoint) {
        return keyMapper.injectCharacter(codePoint, this);
    }

    @Override
    public boolean dispatchAndroidKeyEvent(KeyEvent event) {
        return event != null && keyMapper.onKeyEvent(event, this);
    }

    @Override
    public boolean isRelativeMouseMovement() {
        return relativeMouseMovement;
    }

    @Override
    public void setRelativeMouseMovement(boolean enabled) {
        this.relativeMouseMovement = enabled;
        NativeX11View view = nativeView;
        if (view != null) view.setRawInputEnabled(!enabled);
    }

    @Override
    public boolean isSimulateTouchScreen() {
        return simulateTouchScreen;
    }

    @Override
    public void setSimulateTouchScreen(boolean enabled) {
        this.simulateTouchScreen = enabled;
    }

    @Override
    public boolean isMouseDisabled() {
        return mouseDisabled;
    }

    @Override
    public void setMouseDisabled(boolean disabled) {
        this.mouseDisabled = disabled;
        XServerRendererView view = rendererView;
        if (view != null) view.setCursorVisible(!disabled);
    }

    @Nullable
    @Override
    public WinHandler getWinHandler() {
        return winHandler;
    }

    @Override
    public void setWinHandler(@Nullable WinHandler winHandler) {
        this.winHandler = winHandler;
    }

    @Nullable
    @Override
    public XServerRendererView getRendererView() {
        return rendererView;
    }

    @Override
    public void setRendererView(@Nullable XServerRendererView view) {
        this.rendererView = view;
        this.nativeView = view instanceof NativeX11View ? (NativeX11View) view : null;
        if (this.nativeView != null) {
            this.nativeView.setRawInputEnabled(!relativeMouseMovement);
        }
    }

    public void detachNativeView(NativeX11View view) {
        if (this.nativeView == view) {
            this.nativeView = null;
        }
        if (this.rendererView == view) {
            this.rendererView = null;
        }
    }
}
