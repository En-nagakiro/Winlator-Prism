package com.winlator.cmod.widget;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.TextAttribute;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.xserver.XKeycode;

import java.util.ArrayDeque;

/**
 * Zero-layout-impact focusable IME bridge for XServerDisplayActivity.
 *
 * Exposes a real Android InputConnection so Chinese/CJK IMEs (Gboard, Sogou, Baidu,
 * WeChat IME, etc.) can compose and commit text directly into focused Wine windows:
 * - Pure ASCII commits dispatch regular X11 key events (with Shift as needed).
 * - Non-ASCII / CJK commits bridge via Android clipboard + synthetic Ctrl+V and
 *   safely restore the prior clipboard clip afterward (with single-BMP X11 Unicode
 *   KeySym fallback when clipboard sharing is disabled or unavailable).
 */
public class PrismImeBridgeView extends View {
    public static final String CLIP_LABEL = "PrismIME";
    public static final int X11_UNICODE_KEYSYM_BASE = 0x01000000;
    public static final XKeycode FALLBACK_UNICODE_KEYCODE = XKeycode.KEY_SCROLL_LOCK;

    private static final int MAX_DELETE_BURST = 64;
    private static final long DEFAULT_PASTE_LEAD_DELAY_MS = 25L;
    private static final long DEFAULT_PASTE_HOLD_DELAY_MS = 45L;
    private static final long DEFAULT_PASTE_SETTLE_DELAY_MS = 55L;
    private static final long DEFAULT_CLIPBOARD_RESTORE_DELAY_MS = 650L;
    private static final long SHOW_IME_RETRY_DELAY_MS = 140L;
    private static final long IME_OPEN_VISIBILITY_GRACE_MS = 650L;

    public enum CommitRoute {
        NONE,
        ASCII_KEYS,
        CLIPBOARD_PASTE,
        X11_KEYSYM_FALLBACK
    }

    public interface ClipboardBridge {
        @Nullable ClipData snapshot();
        boolean writeText(@NonNull String label, @NonNull String text);
        boolean isCurrentClip(@NonNull String label, @NonNull String expectedText);
        void restore(@Nullable ClipData previousClip);
    }

    private final AndroidDisplayInputSink inputSink;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SpannableStringBuilder composingEditable = new SpannableStringBuilder();
    private final ArrayDeque<String> pendingPasteQueue = new ArrayDeque<>();

    private ClipboardBridge clipboardBridge;
    private boolean clipboardSharingEnabled;
    private boolean preferClipboardPasteForCjk;
    private boolean clipboardDisabledHintShown;
    private long lastOpenImeUptimeMs;

    private long pasteLeadDelayMs = DEFAULT_PASTE_LEAD_DELAY_MS;
    private long pasteHoldDelayMs = DEFAULT_PASTE_HOLD_DELAY_MS;
    private long pasteSettleDelayMs = DEFAULT_PASTE_SETTLE_DELAY_MS;
    private long clipboardRestoreDelayMs = DEFAULT_CLIPBOARD_RESTORE_DELAY_MS;

    private boolean imeActive;
    private boolean closingIme;
    private boolean released;
    private boolean pasteInFlight;
    private boolean hasPendingRestore;
    @Nullable private ClipData savedClipboard;
    @Nullable private String lastBridgedText;
    @Nullable private Runnable focusReturnCallback;
    private int pasteGeneration;

    private final Runnable showImeRetryRunnable = new Runnable() {
        @Override
        public void run() {
            if (released || !imeActive) return;
            if (!hasFocus()) requestFocus();
            InputMethodManager imm = getInputMethodManager();
            if (imm == null) return;
            if (!imm.showSoftInput(PrismImeBridgeView.this, 0)) {
                imm.showSoftInput(PrismImeBridgeView.this, InputMethodManager.SHOW_FORCED);
            }
        }
    };

    private final Runnable restoreClipboardRunnable = new Runnable() {
        @Override
        public void run() {
            if (released || pasteInFlight || !pendingPasteQueue.isEmpty()) return;
            if (!hasPendingRestore) return;
            ClipData previous = savedClipboard;
            String expected = lastBridgedText;
            savedClipboard = null;
            lastBridgedText = null;
            hasPendingRestore = false;
            if (expected != null && clipboardBridge != null
                    && clipboardBridge.isCurrentClip(CLIP_LABEL, expected)) {
                clipboardBridge.restore(previous);
            }
        }
    };

    public PrismImeBridgeView(@NonNull Context context, @NonNull AndroidDisplayInputSink inputSink) {
        this(context, inputSink, readClipboardSharingPreference(context));
    }

    public PrismImeBridgeView(@NonNull Context context, @NonNull AndroidDisplayInputSink inputSink,
                              boolean clipboardSharingEnabled) {
        super(context);
        this.inputSink = inputSink;
        this.clipboardSharingEnabled = clipboardSharingEnabled;
        this.clipboardBridge = new AndroidClipboardBridge(context.getApplicationContext());

        setLayoutParams(new FrameLayout.LayoutParams(1, 1));
        setVisibility(VISIBLE);
        setBackground(null);
        setClickable(false);
        setLongClickable(false);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static boolean readClipboardSharingPreference(@NonNull Context context) {
        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            return prefs.getBoolean("share_android_clipboard", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void setFocusReturnCallback(@Nullable Runnable callback) {
        this.focusReturnCallback = callback;
    }

    public void setClipboardSharingEnabled(boolean enabled) {
        this.clipboardSharingEnabled = enabled;
    }

    public boolean isClipboardSharingEnabled() {
        return clipboardSharingEnabled;
    }

    public void setPreferClipboardPasteForCjk(boolean preferClipboardPaste) {
        this.preferClipboardPasteForCjk = preferClipboardPaste;
    }

    public boolean isPreferClipboardPasteForCjk() {
        return preferClipboardPasteForCjk;
    }

    @VisibleForTesting
    public void setClipboardBridge(@NonNull ClipboardBridge bridge) {
        this.clipboardBridge = bridge;
    }

    @VisibleForTesting
    public void setPasteTimingsForTest(long leadDelayMs, long holdDelayMs,
                                       long settleDelayMs, long restoreDelayMs) {
        this.pasteLeadDelayMs = Math.max(0L, leadDelayMs);
        this.pasteHoldDelayMs = Math.max(0L, holdDelayMs);
        this.pasteSettleDelayMs = Math.max(0L, settleDelayMs);
        this.clipboardRestoreDelayMs = Math.max(0L, restoreDelayMs);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        // Keep full Pinyin/Wubi/CJK suggestion composition enabled across Sogou, Baidu, Xiaomi, and Gboard.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_FULLSCREEN
                | EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        outAttrs.initialSelStart = composingEditable.length();
        outAttrs.initialSelEnd = composingEditable.length();
        return new PrismInputConnection(this);
    }

    public boolean isImeActive() {
        return imeActive;
    }

    public void openIme() {
        if (released) return;
        runOnMainThread(() -> {
            if (released) return;
            closingIme = false;
            imeActive = true;
            lastOpenImeUptimeMs = SystemClock.uptimeMillis();
            clearComposingBuffer();
            requestFocus();
            InputMethodManager imm = getInputMethodManager();
            if (imm != null) {
                imm.restartInput(this);
                boolean shown = imm.showSoftInput(this, 0);
                mainHandler.removeCallbacks(showImeRetryRunnable);
                if (!shown) {
                    mainHandler.postDelayed(showImeRetryRunnable, SHOW_IME_RETRY_DELAY_MS);
                }
            }
        });
    }

    public void closeIme() {
        runOnMainThread(() -> {
            closingIme = true;
            imeActive = false;
            mainHandler.removeCallbacks(showImeRetryRunnable);
            clearComposingBuffer();
            InputMethodManager imm = getInputMethodManager();
            if (imm != null && getWindowToken() != null) {
                imm.hideSoftInputFromWindow(getWindowToken(), 0);
            }
            if (hasFocus()) {
                clearFocus();
            }
            closingIme = false;
            if (focusReturnCallback != null) {
                focusReturnCallback.run();
            }
        });
    }

    public void onImeVisibilityChanged(boolean visible) {
        if (released) return;
        if (visible) {
            imeActive = true;
            return;
        }
        if (imeActive && SystemClock.uptimeMillis() - lastOpenImeUptimeMs < IME_OPEN_VISIBILITY_GRACE_MS) {
            return;
        }
        boolean wasActive = imeActive || hasFocus();
        imeActive = false;
        closingIme = true;
        mainHandler.removeCallbacks(showImeRetryRunnable);
        clearComposingBuffer();
        if (hasFocus()) {
            clearFocus();
        }
        closingIme = false;
        if (wasActive && focusReturnCallback != null) {
            focusReturnCallback.run();
        }
    }

    public void release() {
        released = true;
        imeActive = false;
        closingIme = true;
        pasteGeneration++;
        pasteInFlight = false;
        pendingPasteQueue.clear();
        mainHandler.removeCallbacksAndMessages(null);
        clearComposingBuffer();
        if (hasPendingRestore && lastBridgedText != null && clipboardBridge != null) {
            final ClipData previous = savedClipboard;
            final String expected = lastBridgedText;
            savedClipboard = null;
            lastBridgedText = null;
            hasPendingRestore = false;
            runOnMainThread(() -> {
                if (clipboardBridge.isCurrentClip(CLIP_LABEL, expected)) {
                    clipboardBridge.restore(previous);
                }
            });
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    /**
     * Pure classifier for deciding how a committed string is delivered into Wine.
     */
    public static boolean isPureAsciiText(@Nullable CharSequence text) {
        if (text == null || text.length() == 0) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\t') continue;
            if (ch < 0x20 || ch > 0x7E) return false;
        }
        return true;
    }

    public static CommitRoute classifyRoute(@Nullable CharSequence text, boolean useClipboardPasteForCjk) {
        if (text == null || text.length() == 0) return CommitRoute.NONE;
        if (isPureAsciiText(text)) return CommitRoute.ASCII_KEYS;
        return useClipboardPasteForCjk ? CommitRoute.CLIPBOARD_PASTE : CommitRoute.X11_KEYSYM_FALLBACK;
    }

    /**
     * Commits text from the Android IME into the focused Wine window.
     * Direct X11 Unicode KeySym injection (`xServer.injectCharacter`) is the default route for
     * CJK/non-ASCII commits because PC games listen to WM_CHAR/WM_UNICHAR rather than Ctrl+V.
     */
    public CommitRoute commitText(@Nullable CharSequence text) {
        if (released || inputSink == null || text == null || text.length() == 0) {
            return CommitRoute.NONE;
        }
        boolean useClipboard = preferClipboardPasteForCjk && clipboardSharingEnabled && clipboardBridge != null;
        CommitRoute route = classifyRoute(text, useClipboard);
        if (route == CommitRoute.ASCII_KEYS) {
            dispatchAsciiText(text);
            return CommitRoute.ASCII_KEYS;
        }
        if (route == CommitRoute.CLIPBOARD_PASTE) {
            String value = text.toString();
            if (enqueueClipboardPaste(value)) {
                return CommitRoute.CLIPBOARD_PASTE;
            }
            dispatchUnicodeKeySymFallback(value);
            return CommitRoute.X11_KEYSYM_FALLBACK;
        }
        if (route == CommitRoute.X11_KEYSYM_FALLBACK) {
            if (preferClipboardPasteForCjk && !clipboardSharingEnabled) {
                notifyClipboardDisabledHintOnce();
            }
            dispatchUnicodeKeySymFallback(text);
            return CommitRoute.X11_KEYSYM_FALLBACK;
        }
        return CommitRoute.NONE;
    }

    /**
     * Activity-level hook for legacy IMEs that emit ACTION_MULTIPLE or direct non-ASCII KeyEvents
     * via dispatchKeyEvent instead of InputConnection.commitText.
     */
    public boolean onActivityKeyEvent(@Nullable KeyEvent event) {
        if (released || event == null || shouldIgnoreKeyEvent(event)) return false;
        int action = event.getAction();
        if (action == KeyEvent.ACTION_MULTIPLE) {
            String chars = event.getCharacters();
            if (chars != null && !chars.isEmpty()) {
                commitText(chars);
                return true;
            }
            return false;
        }
        if (action == KeyEvent.ACTION_DOWN) {
            int unicode = event.getUnicodeChar();
            if (unicode > 0x7E && (unicode & KeyCharacterMap.COMBINING_ACCENT) == 0) {
                commitText(new String(Character.toChars(unicode)));
                return true;
            }
        }
        return false;
    }

    /**
     * Handles KeyEvents sent through InputConnection.sendKeyEvent without swallowing
     * gamepad, sidebar, or system volume keys.
     */
    public boolean handleImeKeyEvent(@Nullable KeyEvent event) {
        if (released || inputSink == null || event == null) return false;
        if (shouldIgnoreKeyEvent(event)) return false;

        int action = event.getAction();
        int keyCode = event.getKeyCode();

        if (action == KeyEvent.ACTION_MULTIPLE) {
            String chars = event.getCharacters();
            if (chars != null && !chars.isEmpty()) {
                clearComposingBuffer();
                commitText(chars);
                return true;
            }
            return false;
        }

        if (keyCode == KeyEvent.KEYCODE_DEL) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (composingEditable.length() > 0) {
                    composingEditable.delete(composingEditable.length() - 1, composingEditable.length());
                } else {
                    inputSink.injectKeyPress(XKeycode.KEY_BKSP);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                inputSink.injectKeyRelease(XKeycode.KEY_BKSP);
            }
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
            if (action == KeyEvent.ACTION_DOWN) {
                inputSink.injectKeyPress(XKeycode.KEY_DEL);
            } else if (action == KeyEvent.ACTION_UP) {
                inputSink.injectKeyRelease(XKeycode.KEY_DEL);
            }
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (action == KeyEvent.ACTION_DOWN) {
                flushComposingBufferIfPresent();
                inputSink.injectKeyPress(XKeycode.KEY_ENTER);
            } else if (action == KeyEvent.ACTION_UP) {
                inputSink.injectKeyRelease(XKeycode.KEY_ENTER);
            }
            return true;
        }

        if (action == KeyEvent.ACTION_DOWN) {
            int unicode = event.getUnicodeChar();
            if (unicode > 0x7E && (unicode & KeyCharacterMap.COMBINING_ACCENT) == 0) {
                clearComposingBuffer();
                commitText(new String(Character.toChars(unicode)));
                return true;
            }
        }

        return inputSink.dispatchAndroidKeyEvent(event);
    }

    public static boolean shouldIgnoreKeyEvent(@Nullable KeyEvent event) {
        if (event == null) return true;
        if (ExternalController.isControllerKeyEvent(event)) return true;
        int code = event.getKeyCode();
        return code == KeyEvent.KEYCODE_BUTTON_MODE
                || code == KeyEvent.KEYCODE_HOME
                || code == KeyEvent.KEYCODE_BACK
                || code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE;
    }

    private void clearComposingBuffer() {
        BaseInputConnection.removeComposingSpans(composingEditable);
        composingEditable.clear();
    }

    private void flushComposingBufferIfPresent() {
        if (composingEditable.length() == 0) return;
        String pending = composingEditable.toString();
        clearComposingBuffer();
        commitText(pending);
    }

    private void dispatchAsciiText(@NonNull CharSequence text) {
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            if (ch == '\r') {
                if (i + 1 < len && text.charAt(i + 1) == '\n') i++;
                injectKeyTap(XKeycode.KEY_ENTER, false);
                continue;
            }
            dispatchAsciiChar(ch);
        }
    }

    private void dispatchAsciiChar(char ch) {
        if (ch == '\n') {
            injectKeyTap(XKeycode.KEY_ENTER, false);
            return;
        }
        if (ch == '\t') {
            injectKeyTap(XKeycode.KEY_TAB, false);
            return;
        }
        if (ch == ' ') {
            injectKeyTap(XKeycode.KEY_SPACE, false);
            return;
        }
        if (ch >= 'a' && ch <= 'z') {
            injectKeyTap(letterToKeycode(ch), false);
            return;
        }
        if (ch >= 'A' && ch <= 'Z') {
            injectKeyTap(letterToKeycode((char) (ch - 'A' + 'a')), true);
            return;
        }
        if (ch >= '0' && ch <= '9') {
            injectKeyTap(digitToKeycode(ch), false);
            return;
        }

        switch (ch) {
            case '!': injectKeyTap(XKeycode.KEY_1, true); break;
            case '@': injectKeyTap(XKeycode.KEY_2, true); break;
            case '#': injectKeyTap(XKeycode.KEY_3, true); break;
            case '$': injectKeyTap(XKeycode.KEY_4, true); break;
            case '%': injectKeyTap(XKeycode.KEY_5, true); break;
            case '^': injectKeyTap(XKeycode.KEY_6, true); break;
            case '&': injectKeyTap(XKeycode.KEY_7, true); break;
            case '*': injectKeyTap(XKeycode.KEY_8, true); break;
            case '(': injectKeyTap(XKeycode.KEY_9, true); break;
            case ')': injectKeyTap(XKeycode.KEY_0, true); break;
            case '-': injectKeyTap(XKeycode.KEY_MINUS, false); break;
            case '_': injectKeyTap(XKeycode.KEY_MINUS, true); break;
            case '=': injectKeyTap(XKeycode.KEY_EQUAL, false); break;
            case '+': injectKeyTap(XKeycode.KEY_EQUAL, true); break;
            case '[': injectKeyTap(XKeycode.KEY_BRACKET_LEFT, false); break;
            case '{': injectKeyTap(XKeycode.KEY_BRACKET_LEFT, true); break;
            case ']': injectKeyTap(XKeycode.KEY_BRACKET_RIGHT, false); break;
            case '}': injectKeyTap(XKeycode.KEY_BRACKET_RIGHT, true); break;
            case '\\': injectKeyTap(XKeycode.KEY_BACKSLASH, false); break;
            case '|': injectKeyTap(XKeycode.KEY_BACKSLASH, true); break;
            case ';': injectKeyTap(XKeycode.KEY_SEMICOLON, false); break;
            case ':': injectKeyTap(XKeycode.KEY_SEMICOLON, true); break;
            case '\'': injectKeyTap(XKeycode.KEY_APOSTROPHE, false); break;
            case '"': injectKeyTap(XKeycode.KEY_APOSTROPHE, true); break;
            case '`': injectKeyTap(XKeycode.KEY_GRAVE, false); break;
            case '~': injectKeyTap(XKeycode.KEY_GRAVE, true); break;
            case ',': injectKeyTap(XKeycode.KEY_COMMA, false); break;
            case '<': injectKeyTap(XKeycode.KEY_COMMA, true); break;
            case '.': injectKeyTap(XKeycode.KEY_PERIOD, false); break;
            case '>': injectKeyTap(XKeycode.KEY_PERIOD, true); break;
            case '/': injectKeyTap(XKeycode.KEY_SLASH, false); break;
            case '?': injectKeyTap(XKeycode.KEY_SLASH, true); break;
            default: break;
        }
    }

    private void injectKeyTap(@NonNull XKeycode keycode, boolean shifted) {
        if (inputSink == null) return;
        if (shifted) inputSink.injectKeyPress(XKeycode.KEY_SHIFT_L);
        inputSink.injectKeyPress(keycode);
        inputSink.injectKeyRelease(keycode);
        if (shifted) inputSink.injectKeyRelease(XKeycode.KEY_SHIFT_L);
    }

    private void dispatchUnicodeKeySymFallback(@NonNull CharSequence text) {
        if (inputSink == null) return;
        inputSink.injectKeyRelease(XKeycode.KEY_SHIFT_L);
        inputSink.injectKeyRelease(XKeycode.KEY_CTRL_L);
        inputSink.injectKeyRelease(XKeycode.KEY_ALT_L);
        for (int i = 0; i < text.length(); ) {
            int cp = Character.codePointAt(text, i);
            i += Character.charCount(cp);
            if (cp == '\r') {
                if (i < text.length() && text.charAt(i) == '\n') i++;
                injectKeyTap(XKeycode.KEY_ENTER, false);
            } else if (cp == '\n' || cp == '\t' || (cp >= 0x20 && cp <= 0x7E)) {
                dispatchAsciiChar((char) cp);
            } else {
                inputSink.injectCharacter(cp);
            }
        }
    }

    private boolean enqueueClipboardPaste(@NonNull String text) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return enqueueClipboardPasteOnMainThread(text);
        }
        mainHandler.post(() -> {
            if (!released && !enqueueClipboardPasteOnMainThread(text)) {
                dispatchUnicodeKeySymFallback(text);
            }
        });
        return true;
    }

    private boolean enqueueClipboardPasteOnMainThread(@NonNull String text) {
        if (released || clipboardBridge == null) return false;
        mainHandler.removeCallbacks(restoreClipboardRunnable);
        if (pasteInFlight) {
            pendingPasteQueue.addLast(text);
            return true;
        }
        return startClipboardPasteOnMainThread(text);
    }

    private boolean startClipboardPasteOnMainThread(@NonNull String text) {
        if (released || clipboardBridge == null || inputSink == null) return false;

        if (!hasPendingRestore) {
            savedClipboard = clipboardBridge.snapshot();
        }
        if (!clipboardBridge.writeText(CLIP_LABEL, text)) {
            if (!hasPendingRestore) savedClipboard = null;
            return false;
        }

        lastBridgedText = text;
        hasPendingRestore = true;
        pasteInFlight = true;
        final int generation = ++pasteGeneration;

        if (pasteLeadDelayMs <= 0L && pasteHoldDelayMs <= 0L) {
            sendSyntheticCtrlVDown();
            sendSyntheticCtrlVUp();
            finishCurrentPasteCycle(generation);
            return true;
        }

        Runnable pressPaste = () -> {
            if (released || generation != pasteGeneration) return;
            sendSyntheticCtrlVDown();
            Runnable releasePaste = () -> {
                if (released || generation != pasteGeneration) return;
                sendSyntheticCtrlVUp();
                finishCurrentPasteCycle(generation);
            };
            if (pasteHoldDelayMs <= 0L) {
                releasePaste.run();
            } else {
                mainHandler.postDelayed(releasePaste, pasteHoldDelayMs);
            }
        };

        if (pasteLeadDelayMs <= 0L) {
            pressPaste.run();
        } else {
            mainHandler.postDelayed(pressPaste, pasteLeadDelayMs);
        }
        return true;
    }

    private void finishCurrentPasteCycle(int generation) {
        if (released || generation != pasteGeneration) return;
        if (!pendingPasteQueue.isEmpty()) {
            StringBuilder merged = new StringBuilder();
            while (!pendingPasteQueue.isEmpty()) {
                merged.append(pendingPasteQueue.removeFirst());
            }
            final String nextBatch = merged.toString();
            Runnable runNext = () -> {
                if (released || generation != pasteGeneration) return;
                pasteInFlight = false;
                if (!startClipboardPasteOnMainThread(nextBatch)) {
                    dispatchUnicodeKeySymFallback(nextBatch);
                    scheduleClipboardRestore();
                }
            };
            if (pasteSettleDelayMs <= 0L) {
                runNext.run();
            } else {
                mainHandler.postDelayed(runNext, pasteSettleDelayMs);
            }
            return;
        }

        pasteInFlight = false;
        scheduleClipboardRestore();
    }

    private void scheduleClipboardRestore() {
        mainHandler.removeCallbacks(restoreClipboardRunnable);
        if (!hasPendingRestore) return;
        if (clipboardRestoreDelayMs <= 0L) {
            restoreClipboardRunnable.run();
        } else {
            mainHandler.postDelayed(restoreClipboardRunnable, clipboardRestoreDelayMs);
        }
    }

    private void sendSyntheticCtrlVDown() {
        if (inputSink == null) return;
        inputSink.injectKeyRelease(XKeycode.KEY_SHIFT_L);
        inputSink.injectKeyRelease(XKeycode.KEY_ALT_L);
        inputSink.injectKeyPress(XKeycode.KEY_CTRL_L);
        inputSink.injectKeyPress(XKeycode.KEY_V);
    }

    private void sendSyntheticCtrlVUp() {
        if (inputSink == null) return;
        inputSink.injectKeyRelease(XKeycode.KEY_V);
        inputSink.injectKeyRelease(XKeycode.KEY_CTRL_L);
    }

    private void notifyClipboardDisabledHintOnce() {
        if (clipboardDisabledHintShown) return;
        clipboardDisabledHintShown = true;
        runOnMainThread(() -> {
            if (released) return;
            try {
                AppUtils.showToast(getContext(), R.string.prism_ime_clipboard_disabled_hint);
            } catch (Throwable ignored) {
            }
        });
    }

    @Nullable
    private InputMethodManager getInputMethodManager() {
        return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private void runOnMainThread(@NonNull Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    private static XKeycode letterToKeycode(char ch) {
        switch (ch) {
            case 'a': return XKeycode.KEY_A;
            case 'b': return XKeycode.KEY_B;
            case 'c': return XKeycode.KEY_C;
            case 'd': return XKeycode.KEY_D;
            case 'e': return XKeycode.KEY_E;
            case 'f': return XKeycode.KEY_F;
            case 'g': return XKeycode.KEY_G;
            case 'h': return XKeycode.KEY_H;
            case 'i': return XKeycode.KEY_I;
            case 'j': return XKeycode.KEY_J;
            case 'k': return XKeycode.KEY_K;
            case 'l': return XKeycode.KEY_L;
            case 'm': return XKeycode.KEY_M;
            case 'n': return XKeycode.KEY_N;
            case 'o': return XKeycode.KEY_O;
            case 'p': return XKeycode.KEY_P;
            case 'q': return XKeycode.KEY_Q;
            case 'r': return XKeycode.KEY_R;
            case 's': return XKeycode.KEY_S;
            case 't': return XKeycode.KEY_T;
            case 'u': return XKeycode.KEY_U;
            case 'v': return XKeycode.KEY_V;
            case 'w': return XKeycode.KEY_W;
            case 'x': return XKeycode.KEY_X;
            case 'y': return XKeycode.KEY_Y;
            case 'z': return XKeycode.KEY_Z;
            default: return XKeycode.KEY_SPACE;
        }
    }

    private static XKeycode digitToKeycode(char ch) {
        switch (ch) {
            case '0': return XKeycode.KEY_0;
            case '1': return XKeycode.KEY_1;
            case '2': return XKeycode.KEY_2;
            case '3': return XKeycode.KEY_3;
            case '4': return XKeycode.KEY_4;
            case '5': return XKeycode.KEY_5;
            case '6': return XKeycode.KEY_6;
            case '7': return XKeycode.KEY_7;
            case '8': return XKeycode.KEY_8;
            case '9': return XKeycode.KEY_9;
            default: return XKeycode.KEY_0;
        }
    }

    private final class PrismInputConnection extends BaseInputConnection {
        PrismInputConnection(@NonNull View targetView) {
            super(targetView, true);
        }

        @Override
        public Editable getEditable() {
            return composingEditable;
        }

        private void syncClearedSelectionToIme() {
            InputMethodManager imm = getInputMethodManager();
            if (imm != null) {
                imm.updateSelection(PrismImeBridgeView.this, 0, 0, -1, -1);
            }
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            clearComposingBuffer();
            syncClearedSelectionToIme();
            PrismImeBridgeView.this.commitText(text);
            return true;
        }

        @Override
        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        public boolean replaceText(int start, int end, @NonNull CharSequence text,
                                   int newCursorPosition, @Nullable TextAttribute textAttribute) {
            clearComposingBuffer();
            syncClearedSelectionToIme();
            PrismImeBridgeView.this.commitText(text);
            return true;
        }

        @Override
        public boolean finishComposingText() {
            if (closingIme) {
                clearComposingBuffer();
                syncClearedSelectionToIme();
                return true;
            }
            if (composingEditable.length() > 0) {
                String pending = composingEditable.toString();
                clearComposingBuffer();
                syncClearedSelectionToIme();
                PrismImeBridgeView.this.commitText(pending);
                return true;
            }
            return super.finishComposingText();
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            int remainingBefore = Math.max(0, beforeLength);
            if (remainingBefore > 0 && composingEditable.length() > 0) {
                int removeFromEditable = Math.min(remainingBefore, composingEditable.length());
                composingEditable.delete(composingEditable.length() - removeFromEditable,
                        composingEditable.length());
                remainingBefore -= removeFromEditable;
            }

            int backspaces = Math.min(remainingBefore, MAX_DELETE_BURST);
            for (int i = 0; i < backspaces; i++) {
                injectKeyTap(XKeycode.KEY_BKSP, false);
            }

            int forwardDeletes = Math.min(Math.max(0, afterLength), MAX_DELETE_BURST);
            for (int i = 0; i < forwardDeletes; i++) {
                injectKeyTap(XKeycode.KEY_DEL, false);
            }
            return true;
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
            return deleteSurroundingText(beforeLength, afterLength);
        }

        @Override
        public boolean performEditorAction(int editorAction) {
            flushComposingBufferIfPresent();
            injectKeyTap(XKeycode.KEY_ENTER, false);
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            return handleImeKeyEvent(event);
        }
    }

    private static final class AndroidClipboardBridge implements ClipboardBridge {
        @Nullable private final ClipboardManager clipboardManager;

        AndroidClipboardBridge(@NonNull Context appContext) {
            this.clipboardManager = (ClipboardManager) appContext.getSystemService(Context.CLIPBOARD_SERVICE);
        }

        @Override
        @Nullable
        public ClipData snapshot() {
            if (clipboardManager == null) return null;
            try {
                if (!clipboardManager.hasPrimaryClip()) return null;
                ClipData clip = clipboardManager.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return null;
                ClipDescription desc = clip.getDescription();
                CharSequence label = desc != null && desc.getLabel() != null ? desc.getLabel() : "";
                ClipData.Item first = clip.getItemAt(0);
                if (first.getText() != null) {
                    return ClipData.newPlainText(label, first.getText());
                }
                return clip;
            } catch (Throwable ignored) {
                return null;
            }
        }

        @Override
        public boolean writeText(@NonNull String label, @NonNull String text) {
            if (clipboardManager == null) return false;
            try {
                clipboardManager.setPrimaryClip(ClipData.newPlainText(label, text));
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        @Override
        public boolean isCurrentClip(@NonNull String label, @NonNull String expectedText) {
            if (clipboardManager == null) return false;
            try {
                if (!clipboardManager.hasPrimaryClip()) return false;
                ClipData clip = clipboardManager.getPrimaryClip();
                if (clip == null || clip.getItemCount() == 0) return false;
                ClipDescription desc = clip.getDescription();
                if (desc == null || desc.getLabel() == null || !label.contentEquals(desc.getLabel())) {
                    return false;
                }
                CharSequence current = clip.getItemAt(0).getText();
                return current != null && expectedText.contentEquals(current);
            } catch (Throwable ignored) {
                return false;
            }
        }

        @Override
        public void restore(@Nullable ClipData previousClip) {
            if (clipboardManager == null) return;
            try {
                if (previousClip != null) {
                    clipboardManager.setPrimaryClip(previousClip);
                } else {
                    clipboardManager.clearPrimaryClip();
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
