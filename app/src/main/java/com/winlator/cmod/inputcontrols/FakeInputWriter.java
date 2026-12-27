package com.winlator.cmod.inputcontrols;

import android.util.Log;

import java.io.File;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.HashMap;
import java.util.Map;

public class FakeInputWriter {
    private static final String TAG = "FakeInputWriter";
    private static final Map<String, Integer> ACTIVE_PATH_COUNTS = new HashMap<>();
    private static final int EVENT_SIZE = 24;
    private static final int MAX_EVENTS_PER_UPDATE = 36; // Up to 10 buttons (2 events each) + 8 axes + sync
    private static final int BUFFER_SIZE = EVENT_SIZE * MAX_EVENTS_PER_UPDATE;

    // Event types
    public static final short EV_SYN = 0x00;
    public static final short EV_KEY = 0x01;
    public static final short EV_ABS = 0x03;
    public static final short EV_MSC = 0x04;

    // Event codes
    public static final short MSC_SCAN = 0x04;
    public static final short SYN_REPORT = 0x00;

    // Xbox 360 controller button codes
    public static final short BTN_A = 0x130;
    public static final short BTN_B = 0x131;
    public static final short BTN_X = 0x133;
    public static final short BTN_Y = 0x134;
    public static final short BTN_TL = 0x136;
    public static final short BTN_TR = 0x137;
    public static final short BTN_SELECT = 0x13A;
    public static final short BTN_START = 0x13B;
    public static final short BTN_THUMBL = 0x13D;
    public static final short BTN_THUMBR = 0x13E;

    // Absolute axis codes
    public static final short ABS_X = 0x00;
    public static final short ABS_Y = 0x01;
    public static final short ABS_Z = 0x02;
    public static final short ABS_RX = 0x03;
    public static final short ABS_RY = 0x04;
    public static final short ABS_RZ = 0x05;
    public static final short ABS_HAT0X = 0x10;
    public static final short ABS_HAT0Y = 0x11;

    // Button mapping
    private static final short[] BUTTON_MAP = {
            BTN_A, BTN_B, BTN_X, BTN_Y, BTN_TL, BTN_TR,
            BTN_SELECT, BTN_START, BTN_THUMBL, BTN_THUMBR
    };

    private final File eventFile;
    private RandomAccessFile raf;
    private FileChannel channel;
    private final ByteBuffer buffer;
    private boolean isOpen = false;
    private volatile boolean destroyed = false;
    private boolean pathRegistered = false;

    private final boolean[] prevButtonStates = new boolean[12];
    private int prevThumbLX, prevThumbLY, prevThumbRX, prevThumbRY;
    private int prevTriggerL, prevTriggerR;
    private int prevHatX, prevHatY;
    private boolean hasChanges = false;

    public FakeInputWriter(String fakeInputPath, int slot) {
        this.eventFile = new File(fakeInputPath, "event" + slot);
        this.buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
        this.buffer.order(ByteOrder.LITTLE_ENDIAN);
    }

    public synchronized boolean open() {
        if (destroyed)
            return false;
        if (isOpen)
            return true;

        synchronized (FakeInputWriter.class) {
            try {
                File parent = eventFile.getParentFile();
                if (parent != null) parent.mkdirs();
                if (!eventFile.exists()) {
                    eventFile.createNewFile();
                }

                raf = new RandomAccessFile(eventFile, "rw");
                boolean emptyFile = raf.length() == 0L;
                raf.seek(raf.length());
                channel = raf.getChannel();
                isOpen = true;
                registerActivePathLocked();
                if (emptyFile) {
                    writeInitialNeutralState();
                }
                Log.i(TAG, "Opened fake input: " + eventFile.getAbsolutePath());
                return true;
            } catch (IOException e) {
                Log.e(TAG, "Failed to open: " + e.getMessage());
                return false;
            }
        }
    }

    /**
     * Eagerly truncates a stale evdev file (unless an active writer already owns it) and
     * writes an initial neutral evdev frame at container boot so Wine DInput initializes
     * resting triggers (ABS_Z / ABS_RZ) and sticks to 0 before the first controller input.
     */
    private static boolean isPathActiveLocked(String path) {
        Integer count = ACTIVE_PATH_COUNTS.get(path);
        return count != null && count > 0;
    }

    private void registerActivePathLocked() {
        if (pathRegistered || eventFile == null) return;
        String path = eventFile.getAbsolutePath();
        Integer count = ACTIVE_PATH_COUNTS.get(path);
        ACTIVE_PATH_COUNTS.put(path, count == null ? 1 : count + 1);
        pathRegistered = true;
    }

    private void unregisterActivePathLocked() {
        if (!pathRegistered || eventFile == null) return;
        String path = eventFile.getAbsolutePath();
        Integer count = ACTIVE_PATH_COUNTS.get(path);
        if (count == null || count <= 1) ACTIVE_PATH_COUNTS.remove(path);
        else ACTIVE_PATH_COUNTS.put(path, count - 1);
        pathRegistered = false;
    }

    public static boolean prepareNeutralEventFile(File eventFile) {
        if (eventFile == null) return false;
        synchronized (FakeInputWriter.class) {
            if (isPathActiveLocked(eventFile.getAbsolutePath())) {
                return true;
            }
            try {
                File parent = eventFile.getParentFile();
                if (parent != null) parent.mkdirs();
                try (RandomAccessFile raf = new RandomAccessFile(eventFile, "rw");
                     FileChannel ch = raf.getChannel()) {
                    raf.setLength(0L);
                    ByteBuffer neutral = ByteBuffer.allocateDirect(EVENT_SIZE * 9);
                    neutral.order(ByteOrder.LITTLE_ENDIAN);
                    long timeMs = System.currentTimeMillis();
                    long sec = timeMs / 1000L;
                    long usec = (timeMs % 1000L) * 1000L;
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_X, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_Y, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_Z, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_RX, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_RY, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_RZ, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_HAT0X, 0);
                    putStaticEvent(neutral, sec, usec, EV_ABS, ABS_HAT0Y, 0);
                    putStaticEvent(neutral, sec, usec, EV_SYN, SYN_REPORT, 0);
                    neutral.flip();
                    while (neutral.hasRemaining()) {
                        ch.write(neutral);
                    }
                }
                return true;
            } catch (IOException e) {
                Log.e(TAG, "Failed to initialize neutral evdev file " + eventFile.getAbsolutePath() + ": " + e.getMessage());
                return false;
            }
        }
    }

    private static void putStaticEvent(ByteBuffer buf, long sec, long usec, short type, short code, int value) {
        buf.putLong(sec);
        buf.putLong(usec);
        buf.putShort(type);
        buf.putShort(code);
        buf.putInt(value);
    }

    /**
     * Emits an explicit neutral frame on freshly created evdev files so Wine's DInput/XInput
     * layers initialize resting triggers (ABS_Z / ABS_RZ) and sticks to 0 instead of
     * treating uninitialized axes as half-pressed.
     */
    private void writeInitialNeutralState() {
        if (channel == null) return;
        buffer.clear();
        hasChanges = false;
        prevThumbLX = 0;
        prevThumbLY = 0;
        prevThumbRX = 0;
        prevThumbRY = 0;
        prevTriggerL = 0;
        prevTriggerR = 0;
        prevHatX = 0;
        prevHatY = 0;
        writeEvent(EV_ABS, ABS_X, 0);
        writeEvent(EV_ABS, ABS_Y, 0);
        writeEvent(EV_ABS, ABS_Z, 0);
        writeEvent(EV_ABS, ABS_RX, 0);
        writeEvent(EV_ABS, ABS_RY, 0);
        writeEvent(EV_ABS, ABS_RZ, 0);
        writeEvent(EV_ABS, ABS_HAT0X, 0);
        writeEvent(EV_ABS, ABS_HAT0Y, 0);
        writeEvent(EV_SYN, SYN_REPORT, 0);
        buffer.flip();
        try {
            channel.write(buffer);
        } catch (IOException e) {
            Log.e(TAG, "Initial neutral write error: " + e.getMessage());
        }
    }

    public static int stickToEvdev(float value) {
        if (!Float.isFinite(value)) return 0;
        float clamped = Math.max(-1.0f, Math.min(1.0f, value));
        return Math.round(clamped * 32767.0f);
    }

    public static int triggerToEvdev(float value) {
        if (!Float.isFinite(value) || value <= 0.0f) return 0;
        float clamped = Math.min(1.0f, value);
        return Math.round(clamped * 255.0f);
    }

    public synchronized void close() {
        synchronized (FakeInputWriter.class) {
            unregisterActivePathLocked();
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException e) {
            }
            channel = null;
        }
        if (raf != null) {
            try {
                raf.close();
            } catch (IOException e) {
            }
            raf = null;
        }
        isOpen = false;
    }

    /**
     * Reset all input state to neutral (all buttons released, axes zeroed).
     * This keeps the file open so games that cache the file descriptor can still
     * reconnect.
     */
    public synchronized void reset() {
        if (!isOpen && !open())
            return;
        if (channel == null)
            return;

        buffer.clear();
        hasChanges = false;

        // Release all buttons
        for (int i = 0; i < BUTTON_MAP.length; i++) {
            if (prevButtonStates[i]) {
                prevButtonStates[i] = false;
                writeEvent(EV_MSC, MSC_SCAN, BUTTON_MAP[i]);
                writeEvent(EV_KEY, BUTTON_MAP[i], 0);
            }
        }

        // Zero all axes
        if (prevThumbLX != 0) {
            prevThumbLX = 0;
            writeEvent(EV_ABS, ABS_X, 0);
        }
        if (prevThumbLY != 0) {
            prevThumbLY = 0;
            writeEvent(EV_ABS, ABS_Y, 0);
        }
        if (prevThumbRX != 0) {
            prevThumbRX = 0;
            writeEvent(EV_ABS, ABS_RX, 0);
        }
        if (prevThumbRY != 0) {
            prevThumbRY = 0;
            writeEvent(EV_ABS, ABS_RY, 0);
        }
        if (prevTriggerL != 0) {
            prevTriggerL = 0;
            writeEvent(EV_ABS, ABS_Z, 0);
        }
        if (prevTriggerR != 0) {
            prevTriggerR = 0;
            writeEvent(EV_ABS, ABS_RZ, 0);
        }
        if (prevHatX != 0) {
            prevHatX = 0;
            writeEvent(EV_ABS, ABS_HAT0X, 0);
        }
        if (prevHatY != 0) {
            prevHatY = 0;
            writeEvent(EV_ABS, ABS_HAT0Y, 0);
        }

        if (hasChanges) {
            writeEvent(EV_SYN, SYN_REPORT, 0);
            buffer.flip();
            try {
                channel.write(buffer);
            } catch (IOException e) {
                Log.e(TAG, "Reset write error: " + e.getMessage());
            }
        }
        Log.i(TAG, "Reset fake input to neutral state: " + eventFile.getAbsolutePath());
    }



    /**
     * Full destroy - reset, close, and delete the file.
     */
    public synchronized void destroy() {
        destroyed = true;
        reset();
        close();
        if (eventFile != null) {
            synchronized (FakeInputWriter.class) {
                if (isPathActiveLocked(eventFile.getAbsolutePath())) {
                    Log.i(TAG, "Kept shared fake input: " + eventFile.getAbsolutePath());
                    return;
                }
                if (eventFile.exists()) {
                    boolean deleted = eventFile.delete();
                    Log.i(TAG, "Deleted fake input: " + eventFile.getAbsolutePath() + " (" + deleted + ")");
                }
            }
        }
    }

    private void writeEvent(short type, short code, int value) {
        long timeMs = System.currentTimeMillis();
        buffer.putLong(timeMs / 1000);
        buffer.putLong((timeMs % 1000) * 1000);
        buffer.putShort(type);
        buffer.putShort(code);
        buffer.putInt(value);
        hasChanges = true;
    }

    private void writeButton(int idx, boolean pressed) {
        if (idx < 0 || idx >= BUTTON_MAP.length)
            return;
        if (prevButtonStates[idx] == pressed)
            return;
        prevButtonStates[idx] = pressed;
        writeEvent(EV_MSC, MSC_SCAN, BUTTON_MAP[idx]);
        writeEvent(EV_KEY, BUTTON_MAP[idx], pressed ? 1 : 0);
    }

    private int currentButtonMask() {
        int mask = 0;
        for (int i = 0; i < prevButtonStates.length; i++) {
            if (prevButtonStates[i]) mask |= (1 << i);
        }
        return mask;
    }

    private void writeAxis(short code, int value, int[] prevRef, int index) {
        if (prevRef[index] == value)
            return;
        prevRef[index] = value;
        writeEvent(EV_ABS, code, value);
    }

    public synchronized void writeGamepadState(GamepadState state) {
        if (destroyed || state == null)
            return;
        if (!isOpen && !open())
            return;
        if (channel == null)
            return;

        buffer.clear();
        hasChanges = false;
        final int oldButtonMask = currentButtonMask();
        final int oldHatX = prevHatX;
        final int oldHatY = prevHatY;

        // Buttons
        for (int i = 0; i < 10; i++) {
            writeButton(i, state.isPressed((byte) i));
        }

        // Sticks
        int lx = stickToEvdev(state.thumbLX);
        int ly = stickToEvdev(state.thumbLY);
        int rx = stickToEvdev(state.thumbRX);
        int ry = stickToEvdev(state.thumbRY);

        if (lx != prevThumbLX) {
            prevThumbLX = lx;
            writeEvent(EV_ABS, ABS_X, lx);
        }
        if (ly != prevThumbLY) {
            prevThumbLY = ly;
            writeEvent(EV_ABS, ABS_Y, ly);
        }
        if (rx != prevThumbRX) {
            prevThumbRX = rx;
            writeEvent(EV_ABS, ABS_RX, rx);
        }
        if (ry != prevThumbRY) {
            prevThumbRY = ry;
            writeEvent(EV_ABS, ABS_RY, ry);
        }

        // Standard Xbox evdev trigger axes: Z (L2) and RZ (R2).
        // Wine maps the first six advertised axes as X, Y, Z, RX, RY, RZ.
        int tl = triggerToEvdev(state.triggerL);
        int tr = triggerToEvdev(state.triggerR);
        if (tl != prevTriggerL) {
            prevTriggerL = tl;
            writeEvent(EV_ABS, ABS_Z, tl);
        }
        if (tr != prevTriggerR) {
            prevTriggerR = tr;
            writeEvent(EV_ABS, ABS_RZ, tr);
        }

        // D-pad
        int hatX = state.dpad[3] ? -1 : (state.dpad[1] ? 1 : 0);
        int hatY = state.dpad[0] ? -1 : (state.dpad[2] ? 1 : 0);
        if (hatX != prevHatX) {
            prevHatX = hatX;
            writeEvent(EV_ABS, ABS_HAT0X, hatX);
        }
        if (hatY != prevHatY) {
            prevHatY = hatY;
            writeEvent(EV_ABS, ABS_HAT0Y, hatY);
        }

        // Detect Change else no need to write
        if (hasChanges) {
            writeEvent(EV_SYN, SYN_REPORT, 0);
            buffer.flip();
            try {
                channel.write(buffer);
                int newButtonMask = currentButtonMask();
                if (newButtonMask != oldButtonMask || hatX != oldHatX || hatY != oldHatY) {
                    Log.d(TAG, eventFile.getName() + " buttons=0x" + Integer.toHexString(newButtonMask)
                            + " dpad=" + hatX + "," + hatY + " bytes=" + buffer.limit());
                }
            } catch (IOException e) {
                Log.e(TAG, "Write error: " + e.getMessage());
            }
        }
    }

    public boolean isOpen() {
        return isOpen;
    }
}
