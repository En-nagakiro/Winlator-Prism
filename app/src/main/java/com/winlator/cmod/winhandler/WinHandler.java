package com.winlator.cmod.winhandler;

import android.content.SharedPreferences;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.core.StringUtils;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.FakeInputWriter;
import com.winlator.cmod.inputcontrols.GamepadState;
import com.winlator.cmod.widget.InputControlsView;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Iterator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class WinHandler {
    private static final short SERVER_PORT = 7947;
    private static final short CLIENT_PORT = 7946;
    public static final byte FLAG_INPUT_TYPE_XINPUT = 0x04;
    public static final byte FLAG_INPUT_TYPE_DINPUT = 0x08;
    public static final byte DEFAULT_INPUT_TYPE = FLAG_INPUT_TYPE_XINPUT;
    private volatile DatagramSocket socket;
    private final ByteBuffer sendData = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
    private final ByteBuffer receiveData = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
    private final DatagramPacket sendPacket = new DatagramPacket(sendData.array(), 64);
    private final DatagramPacket receivePacket = new DatagramPacket(receiveData.array(), 64);
    private final ArrayDeque<Runnable> actions = new ArrayDeque<>();
    private volatile boolean initReceived = false;
    private volatile boolean running = false;
    private volatile ExecutorService sendExecutor;
    private volatile ScheduledExecutorService delayedExecExecutor;
    private volatile Thread receiveThread;
    private final Object receiveLock = new Object();
    private final AtomicBoolean inputListenerRegistered = new AtomicBoolean(false);
    private OnGetProcessInfoListener onGetProcessInfoListener;
    private final Map<Integer, ExternalController> controllers = new HashMap<>();
    private InetAddress localhost;
    private byte inputType = DEFAULT_INPUT_TYPE;
    private final XServerDisplayActivity activity;
    private final List<Integer> gamepadClients = new CopyOnWriteArrayList<>();
    private SharedPreferences preferences;

    private static final int MAX_CONTROLLERS = 4;
    private static final int OSC_DEVICE_ID = -1;
    private static final long PHYSICAL_DISCONNECT_DEBOUNCE_MS = 400L;
    private FakeInputWriter[] writers = new FakeInputWriter[MAX_CONTROLLERS];
    private Map<Integer, Integer> deviceToSlot = new HashMap<>();
    private Map<String, Integer> descriptorToSlot = new HashMap<>();
    private Set<Integer> usedSlots = new HashSet<>();
    private String fakeInputBasePath;
    private final Handler inputHandler = new Handler(Looper.getMainLooper());
    private final Map<Integer, Runnable> pendingDeviceReleases = new HashMap<>();
    private LocalServerSocket vibrationServer;
    private volatile boolean vibrationRunning = false;
    private volatile Thread vibrationThread;
    private final Object vibrationLock = new Object();
    private final Object lifecycleLock = new Object();
    private boolean[] vibrationEnabledSlots = new boolean[MAX_CONTROLLERS];

    private boolean xinputDisabled;
    private boolean xinputDisabledInitialized = false;

    private int fallbackSlot = -1;
    private String lastVirtualGamepadDiag = "";

    private final InputManager inputManager;
    private final InputManager.InputDeviceListener inputDeviceListener;

    public WinHandler(XServerDisplayActivity activity) {
        this.activity = activity;
        this.inputManager = (InputManager) activity.getSystemService(Context.INPUT_SERVICE);
        this.inputDeviceListener = new InputManager.InputDeviceListener() {
            @Override
            public void onInputDeviceAdded(int deviceId) {
                cancelPendingDeviceRelease(deviceId);
                InputDevice device = InputDevice.getDevice(deviceId);
                if (device != null && ExternalController.isGameController(device)) {
                    prioritizePhysicalController(deviceId);
                    activity.onPhysicalControllerConnectionChanged(true);
                }
            }

            @Override
            public void onInputDeviceRemoved(int deviceId) {
                scheduleDeviceRelease(deviceId);
            }

            @Override
            public void onInputDeviceChanged(int deviceId) {
                // Some pads only expose their full gamepad capability on a later change event.
                cancelPendingDeviceRelease(deviceId);
                if (assignConnectedDeviceIfPossible(deviceId, "changed")) {
                    activity.onPhysicalControllerConnectionChanged(true);
                }
            }
        };
        if (inputManager != null) {
            inputManager.registerInputDeviceListener(inputDeviceListener, null);
            inputListenerRegistered.set(true);
        }

        preferences = PreferenceManager.getDefaultSharedPreferences(activity.getBaseContext());
        xinputDisabled = preferences.getBoolean("xinput_toggle", false);

        for (int i = 0; i < MAX_CONTROLLERS; i++) {
            vibrationEnabledSlots[i] = preferences.getBoolean("vibration_slot_" + i, true);
        }
    }

    private boolean sendPacket(int port) {
        DatagramSocket current = socket;
        if (current == null || localhost == null) return false;
        try {
            int size = sendData.position();
            if (size == 0)
                return false;
            sendPacket.setAddress(localhost);
            sendPacket.setPort(port);
            current.send(sendPacket);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public void exec(String command) {
        command = command.trim();
        if (command.isEmpty())
            return;

        // The `split` function here should be sensitive to paths with spaces.
        // Instead of splitting, let's assume that command is directly provided in two
        // parts: filename and parameters.
        // Adjust command splitting based on whether it contains quotes.

        String filename;
        String parameters;

        if (command.contains("\"")) {
            // If the command is quoted, extract the quoted part as the filename
            int firstQuote = command.indexOf("\"");
            int lastQuote = command.lastIndexOf("\"");
            filename = command.substring(firstQuote + 1, lastQuote);
            if (lastQuote + 1 < command.length()) {
                parameters = command.substring(lastQuote + 1).trim();
            } else {
                parameters = "";
            }
        } else {
            // Standard split when no quotes
            String[] cmdList = command.split(" ", 2);
            filename = cmdList[0];
            if (cmdList.length > 1) {
                parameters = cmdList[1];
            } else {
                parameters = "";
            }
        }

        addAction(() -> {
            byte[] filenameBytes = filename.getBytes();
            byte[] parametersBytes = parameters.getBytes();

            sendData.rewind();
            sendData.put(RequestCodes.EXEC);
            sendData.putInt(filenameBytes.length + parametersBytes.length + 8);
            sendData.putInt(filenameBytes.length);
            sendData.putInt(parametersBytes.length);
            sendData.put(filenameBytes);
            sendData.put(parametersBytes);
            sendPacket(CLIENT_PORT);
        });
    }

    public void killProcess(final String processName) {
        addAction(() -> {
            sendData.rewind();
            sendData.put(RequestCodes.KILL_PROCESS);
            byte[] bytes = processName.getBytes();
            sendData.putInt(bytes.length);
            sendData.put(bytes);
            sendPacket(CLIENT_PORT);
        });
    }

    public void listProcesses() {
        addAction(() -> {
            sendData.rewind();
            sendData.put(RequestCodes.LIST_PROCESSES);
            sendData.putInt(0);

            if (!sendPacket(CLIENT_PORT) && onGetProcessInfoListener != null) {
                onGetProcessInfoListener.onGetProcessInfo(0, 0, null);
            }
        });
    }

    public void setProcessAffinity(final String processName, final int affinityMask) {
        addAction(() -> {
            byte[] bytes = processName.getBytes();
            sendData.rewind();
            sendData.put(RequestCodes.SET_PROCESS_AFFINITY);
            sendData.putInt(9 + bytes.length);
            sendData.putInt(0);
            sendData.putInt(affinityMask);
            sendData.put((byte) bytes.length);
            sendData.put(bytes);
            sendPacket(CLIENT_PORT);
        });
    }

    public void setProcessAffinity(final int pid, final int affinityMask) {
        addAction(() -> {
            sendData.rewind();
            sendData.put(RequestCodes.SET_PROCESS_AFFINITY);
            sendData.putInt(9);
            sendData.putInt(pid);
            sendData.putInt(affinityMask);
            sendData.put((byte) 0);
            sendPacket(CLIENT_PORT);
        });
    }

    public void mouseEvent(int flags, int dx, int dy, int wheelDelta) {
        if (!initReceived)
            return;
        addAction(() -> {
            sendData.rewind();
            sendData.put(RequestCodes.MOUSE_EVENT);
            sendData.putInt(10);
            sendData.putInt(flags);
            sendData.putShort((short) dx);
            sendData.putShort((short) dy);
            sendData.putShort((short) wheelDelta);
            sendData.put((byte) ((flags & MouseEventFlags.MOVE) != 0 ? 1 : 0)); // cursor pos feedback
            sendPacket(CLIENT_PORT);
        });
    }

    public void keyboardEvent(byte vkey, int flags) {
        if (!initReceived)
            return;
        addAction(() -> {
            sendData.rewind();
            sendData.put(RequestCodes.KEYBOARD_EVENT);
            sendData.put(vkey);
            sendData.putInt(flags);
            sendPacket(CLIENT_PORT);
        });
    }

    public void bringToFront(final String processName) {
        bringToFront(processName, 0);
    }

    public void bringToFront(final String processName, final long handle) {
        addAction(() -> {
            sendData.rewind();
            try {
                sendData.put(RequestCodes.BRING_TO_FRONT);
                byte[] bytes = processName.getBytes();
                sendData.putInt(bytes.length);
                // FIXME: Chinese and Japanese got from winhandler.exe are broken, and they
                // cause overflow.
                sendData.put(bytes);
                sendData.putLong(handle);
            } catch (java.nio.BufferOverflowException e) {
                e.printStackTrace();
                sendData.rewind();
            }
            sendPacket(CLIENT_PORT);
        });
    }

    private void addAction(Runnable action) {
        synchronized (actions) {
            actions.add(action);
            actions.notify();
        }
    }

    public OnGetProcessInfoListener getOnGetProcessInfoListener() {
        return onGetProcessInfoListener;
    }

    public void setOnGetProcessInfoListener(OnGetProcessInfoListener onGetProcessInfoListener) {
        synchronized (actions) {
            this.onGetProcessInfoListener = onGetProcessInfoListener;
        }
    }

    private static Thread newDaemonThread(String name, Runnable runnable) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }

    private void startSendThread() {
        ExecutorService exec = Executors.newSingleThreadExecutor(r -> newDaemonThread("WinHandler-Send", r));
        sendExecutor = exec;
        exec.execute(() -> {
            while (running) {
                synchronized (actions) {
                    while (running && initReceived && !actions.isEmpty())
                        actions.poll().run();
                    if (!running) break;
                    try {
                        actions.wait();
                    } catch (InterruptedException e) {
                        if (!running) break;
                    }
                }
            }
        });
    }

    public void stop() {
        synchronized (lifecycleLock) {
            running = false;
        }
        closeFakeInputWriter();

        DatagramSocket s;
        Thread recv;
        synchronized (receiveLock) {
            s = socket;
            recv = receiveThread;
        }
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {}
        }
        if (recv != null && recv != Thread.currentThread()) {
            recv.interrupt();
            try {
                recv.join(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (receiveLock) {
            if (s != null && socket == s) socket = null;
            if (recv != null && receiveThread == recv && !recv.isAlive()) receiveThread = null;
        }

        synchronized (actions) {
            actions.notifyAll();
        }

        shutdownExecutor(sendExecutor);
        sendExecutor = null;
        shutdownExecutor(delayedExecExecutor);
        delayedExecExecutor = null;
    }

    private static void shutdownExecutor(ExecutorService executor) {
        if (executor != null) {
            try {
                executor.shutdownNow();
            } catch (Throwable ignored) {}
        }
    }

    public void startVibrationListener() {
        Thread listener;
        synchronized (vibrationLock) {
            if (vibrationRunning) return;
            vibrationRunning = true;
            listener = newDaemonThread("WinHandler-Vibration", this::runVibrationListener);
            vibrationThread = listener;
        }
        listener.start();
    }

    private void runVibrationListener() {
        LocalServerSocket server = null;
        try {
            synchronized (vibrationLock) {
                if (!vibrationRunning) return;
            }
            server = new LocalServerSocket("winlator_vibration");
            synchronized (vibrationLock) {
                if (!vibrationRunning) return;
                vibrationServer = server;
            }
            Log.d("WinHandler", "Vibration listener started on abstract socket: winlator_vibration");

            while (vibrationRunning) {
                LocalSocket client = server.accept();
                try {
                    java.io.InputStream is = client.getInputStream();
                    byte[] buf = new byte[8];
                    int read = is.read(buf);
                    if (read == 8) {
                        int strong = (buf[0] & 0xFF) | ((buf[1] & 0xFF) << 8);
                        int weak = (buf[2] & 0xFF) | ((buf[3] & 0xFF) << 8);
                        int durationMs = (buf[4] & 0xFF) | ((buf[5] & 0xFF) << 8);
                        int slot = (buf[6] & 0xFF) | ((buf[7] & 0xFF) << 8);
                        triggerVibration(strong, weak, durationMs, slot);
                    }
                } catch (IOException e) {
                    Log.e("WinHandler", "Vibration client error: " + e.getMessage());
                } catch (RuntimeException e) {
                    Log.w("WinHandler", "Vibration client failure: " + e.getMessage());
                } finally {
                    try {
                        client.close();
                    } catch (IOException ignored) {}
                }
            }
        } catch (IOException e) {
            boolean shouldLog = vibrationRunning;
            synchronized (vibrationLock) {
                vibrationRunning = false;
            }
            if (shouldLog) {
                Log.e("WinHandler", "Vibration listener error: " + e.getMessage());
            }
        } catch (RuntimeException e) {
            synchronized (vibrationLock) {
                vibrationRunning = false;
            }
            Log.w("WinHandler", "Vibration listener stopped: " + e.getMessage());
        } finally {
            synchronized (vibrationLock) {
                if (vibrationServer == server) vibrationServer = null;
                if (vibrationThread == Thread.currentThread()) vibrationThread = null;
            }
            if (server != null) {
                try {
                    server.close();
                } catch (IOException ignored) {}
            }
        }
    }

    private void stopVibrationListener() {
        LocalServerSocket server;
        Thread listener;
        synchronized (vibrationLock) {
            vibrationRunning = false;
            server = vibrationServer;
            vibrationServer = null;
            listener = vibrationThread;
        }
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) {}
        }
        if (listener != null && listener != Thread.currentThread()) {
            listener.interrupt();
            try {
                listener.join(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (vibrationLock) {
            if (listener != null && vibrationThread == listener && !listener.isAlive()) {
                vibrationThread = null;
            }
        }
    }

    private void triggerVibration(int strong, int weak, int durationMs, int slot) {
    if (!isValidSlot(slot) || !vibrationEnabledSlots[slot])
        return;

    boolean shouldCancel = (durationMs == 0 && strong == 0 && weak == 0);

    Vibrator vibrator = null;
    android.os.VibratorManager vibratorManager = null;
    boolean hasMultiMotor = false;

    Integer deviceId = null;
    for (Map.Entry<Integer, Integer> entry : deviceToSlot.entrySet()) {
        if (entry.getValue() == slot) {
            deviceId = entry.getKey();
            break;
        }
    }

    if (deviceId != null && deviceId.equals(OSC_DEVICE_ID)) {
        vibrator = (Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE);
    } else if (deviceId != null) {
        android.view.InputDevice device = android.view.InputDevice.getDevice(deviceId);
        if (device != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                vibratorManager = device.getVibratorManager();
                if (vibratorManager != null && vibratorManager.getVibratorIds().length > 1) {
                    hasMultiMotor = true;
                }
            }

            if (!hasMultiMotor) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                        && vibratorManager != null) {
                    int[] ids = vibratorManager.getVibratorIds();
                    if (ids.length > 0) {
                        vibrator = vibratorManager.getVibrator(ids[0]);
                    }
                } else {
                    vibrator = device.getVibrator();
                }

                if (vibrator == null || !vibrator.hasVibrator()) {
                    if (!deviceToSlot.containsKey(OSC_DEVICE_ID)
                            && (fallbackSlot == -1 || fallbackSlot == slot)) {
                        vibrator = (Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE);
                        fallbackSlot = slot;
                    } else {
                        vibrator = null;
                    }
                }
            }
        }
    }

    if (hasMultiMotor && vibratorManager != null
            && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        int[] vibratorIds = vibratorManager.getVibratorIds();

        if (vibratorIds.length >= 1) {
            Vibrator vStrong = vibratorManager.getVibrator(vibratorIds[0]);
            if (!shouldCancel && strong > 0) {
                int amplitude = clampAmplitude(strong);
                int duration = Math.max(1, durationMs);
                vStrong.vibrate(VibrationEffect.createOneShot(duration, amplitude));
            } else {
                vStrong.cancel();
            }
        }

        if (vibratorIds.length >= 2) {
            Vibrator vWeak = vibratorManager.getVibrator(vibratorIds[1]);
            if (!shouldCancel && weak > 0) {
                int amplitude = clampAmplitude(weak);
                int duration = Math.max(1, durationMs);
                vWeak.vibrate(VibrationEffect.createOneShot(duration, amplitude));
            } else {
                vWeak.cancel();
            }
        }
        return;
    }

    if (vibrator == null || !vibrator.hasVibrator())
        return;

    if (!shouldCancel && (strong > 0 || weak > 0)) {
        int intensity = Math.max(strong, weak);
        int amplitude = clampAmplitude(intensity);
        int duration = Math.max(1, durationMs);

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude));
        } else {
            vibrator.vibrate(duration);
        }
    } else {
        vibrator.cancel();
    }
}

private int clampAmplitude(int value) {
    return Math.min(255, Math.max(1, (int) ((value / 65535.0f) * 255)));
}

private boolean isValidSlot(int slot) {
    return slot >= 0 && slot < MAX_CONTROLLERS;
}

public boolean isVibrationEnabledForSlot(int slot) {
    return isValidSlot(slot) && vibrationEnabledSlots[slot];
}

public void setVibrationEnabledForSlot(int slot, boolean enabled) {
    if (isValidSlot(slot)) {
        vibrationEnabledSlots[slot] = enabled;
        preferences.edit().putBoolean("vibration_slot_" + slot, enabled).apply();
    }
}

    public int getMaxControllers() {
        return MAX_CONTROLLERS;
    }

    private void handleRequest(byte requestCode, final int port) {
        switch (requestCode) {
            case RequestCodes.INIT: {
                initReceived = true;

                preferences = PreferenceManager.getDefaultSharedPreferences(activity.getBaseContext());

                if (!xinputDisabledInitialized) {
                    xinputDisabled = preferences.getBoolean("xinput_toggle", false);
                }
                synchronized (actions) {
                    actions.notify();
                }
                break;
            }

            case RequestCodes.GET_PROCESS: {
                if (onGetProcessInfoListener == null)
                    return;
                receiveData.position(receiveData.position() + 4);
                int numProcesses = receiveData.getShort();
                int index = receiveData.getShort();
                int pid = receiveData.getInt();
                long memoryUsage = receiveData.getLong();
                int affinityMask = receiveData.getInt();
                boolean wow64Process = receiveData.get() == 1;

                byte[] bytes = new byte[32];
                receiveData.get(bytes);
                String name = StringUtils.fromANSIString(bytes);

                onGetProcessInfoListener.onGetProcessInfo(index, numProcesses,
                        new ProcessInfo(pid, name, memoryUsage, affinityMask, wow64Process));
                break;
            }
            case RequestCodes.GET_GAMEPAD: {
                break;
            }
            case RequestCodes.GET_GAMEPAD_STATE: {
                break;
            }
            case RequestCodes.RELEASE_GAMEPAD: {
                // currentController = null; // No longer needed
                // Maybe clear all controllers or reset mapping?
                // For now, doing nothing is safest as mapping is sticky.
            }
            case RequestCodes.CURSOR_POS_FEEDBACK: {
                short x = receiveData.getShort();
                short y = receiveData.getShort();
                AndroidDisplayInputSink inputSink = activity.getInputSink();
                if (inputSink != null) {
                    inputSink.syncPointerPositionFromGuest(x, y);
                }
                break;
            }
            default: {
                // Handle any other request codes if needed
                break;
            }
        }
    }

    public void start() {
        try {
            localhost = InetAddress.getLocalHost();
        } catch (UnknownHostException e) {
            try {
                localhost = InetAddress.getByName("127.0.0.1");
            } catch (UnknownHostException ex) {
            }
        }

        Thread receiver;
        synchronized (lifecycleLock) {
            if (running) return;
            running = true;
            startSendThread();
            receiver = newDaemonThread("WinHandler-Recv", this::runReceiveLoop);
            receiveThread = receiver;
        }
        receiver.start();
    }

    private void runReceiveLoop() {
        DatagramSocket localSocket = null;
        try {
            synchronized (receiveLock) {
                if (!running) return;
                localSocket = new DatagramSocket(null);
                localSocket.setReuseAddress(true);
                socket = localSocket;
            }
            localSocket.bind(new InetSocketAddress((InetAddress) null, SERVER_PORT));

            while (running) {
                localSocket.receive(receivePacket);

                synchronized (actions) {
                    receiveData.rewind();
                    byte requestCode = receiveData.get();
                    handleRequest(requestCode, receivePacket.getPort());
                }
            }
        } catch (IOException ignored) {
        } catch (RuntimeException e) {
            Log.w("WinHandler", "Receive loop failure: " + e.getMessage());
        } finally {
            if (localSocket != null) {
                try {
                    localSocket.close();
                } catch (Throwable ignored) {}
            }
            synchronized (receiveLock) {
                if (socket == localSocket) socket = null;
                if (receiveThread == Thread.currentThread()) receiveThread = null;
            }
        }
    }

    public boolean hasConnectedPhysicalController() {
        try {
            int[] ids = InputDevice.getDeviceIds();
            if (ids == null) return false;
            for (int id : ids) {
                InputDevice dev = InputDevice.getDevice(id);
                if (dev != null && ExternalController.isGameController(dev)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public synchronized void prioritizePhysicalController(int deviceId) {
        Integer oscSlot = deviceToSlot.get(OSC_DEVICE_ID);
        if (oscSlot != null && oscSlot == 0 && !deviceToSlot.containsKey(deviceId)) {
            releaseSlot(OSC_DEVICE_ID);
        }
        if (deviceId > 0) {
            assignSlot(deviceId);
        }
    }

    /**
     * Assigns every already-connected gamepad to a slot before Wine boots so the guest sees
     * controllers present at launch from its first device enumeration (and physical pads keep
     * Player 1 over the on-screen virtual pad). Slots are ordered by stable device descriptor.
     */
    public synchronized int preAssignConnectedControllers() {
        if (fakeInputBasePath == null || fakeInputBasePath.isEmpty()) return 0;
        ArrayList<Integer> ids = new ArrayList<>();
        for (int deviceId : InputDevice.getDeviceIds()) ids.add(deviceId);
        ids.sort((a, b) -> {
            InputDevice da = InputDevice.getDevice(a);
            InputDevice db = InputDevice.getDevice(b);
            String ka = da != null ? ExternalController.getDeviceDescriptor(da) : "";
            String kb = db != null ? ExternalController.getDeviceDescriptor(db) : "";
            int cmp = ka.compareTo(kb);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        int assignedCount = 0;
        for (int deviceId : ids) {
            if (usedSlots.size() >= MAX_CONTROLLERS) break;
            if (assignConnectedDeviceIfPossible(deviceId, "startup-scan")) assignedCount++;
        }
        if (assignedCount > 0) {
            Log.d("WinHandler", "Pre-assigned " + assignedCount + " controller(s) before Wine startup.");
        }
        return assignedCount;
    }

    private synchronized boolean assignConnectedDeviceIfPossible(int deviceId, String source) {
        if (deviceToSlot.containsKey(deviceId)) return false;
        InputDevice device = InputDevice.getDevice(deviceId);
        if (device == null || !ExternalController.isGameController(device)) return false;
        if (usedSlots.size() >= MAX_CONTROLLERS) {
            String descriptor = ExternalController.getDeviceDescriptor(device);
            Integer shared = descriptorToSlot.get(descriptor);
            if (shared == null || !usedSlots.contains(shared)) return false;
        }
        prioritizePhysicalController(deviceId);
        if (!deviceToSlot.containsKey(deviceId)) return false;
        Log.d("WinHandler", "Auto-assigned device " + deviceId + " to slot " + deviceToSlot.get(deviceId) + " via " + source);
        return true;
    }

    private void scheduleDeviceRelease(final int deviceId) {
        if (deviceId == OSC_DEVICE_ID) {
            releaseSlot(deviceId);
            return;
        }
        cancelPendingDeviceRelease(deviceId);
        Runnable release = () -> {
            pendingDeviceReleases.remove(deviceId);
            boolean wasTracked;
            synchronized (WinHandler.this) {
                wasTracked = deviceToSlot.containsKey(deviceId) || controllers.containsKey(deviceId);
                releaseSlot(deviceId);
            }
            boolean hasPhysical = hasConnectedPhysicalController();
            if (wasTracked || !hasPhysical) {
                activity.onPhysicalControllerConnectionChanged(hasPhysical);
            }
        };
        pendingDeviceReleases.put(deviceId, release);
        inputHandler.postDelayed(release, PHYSICAL_DISCONNECT_DEBOUNCE_MS);
        Log.d("WinHandler", "Device " + deviceId + " removed; releasing slot in "
                + PHYSICAL_DISCONNECT_DEBOUNCE_MS + "ms unless it reconnects first.");
    }

    private void cancelPendingDeviceRelease(int deviceId) {
        Runnable pending = pendingDeviceReleases.remove(deviceId);
        if (pending != null) inputHandler.removeCallbacks(pending);
    }

    private void cancelAllPendingDeviceReleases() {
        for (Runnable pending : pendingDeviceReleases.values()) {
            inputHandler.removeCallbacks(pending);
        }
        pendingDeviceReleases.clear();
    }

    private void logVirtualGamepadDiag(String diag) {
        if (diag.equals(lastVirtualGamepadDiag)) return;
        lastVirtualGamepadDiag = diag;
        Log.d("WinHandler", "Virtual gamepad path: " + diag);
    }

    public void sendGamepadState() {
        if (xinputDisabled) {
            logVirtualGamepadDiag("dropped reason=xinput_disabled");
            releaseSlot(OSC_DEVICE_ID);
            return;
        }
        InputControlsView inputControlsView = activity.getInputControlsView();
        final ControlsProfile profile = inputControlsView != null ? inputControlsView.getProfile() : null;
        if (profile == null) {
            logVirtualGamepadDiag("dropped reason=profile_null");
            releaseSlot(OSC_DEVICE_ID);
            return;
        }

        final GamepadState gamepadState = profile.getGamepadState();
        final boolean virtualGamepad = profile.isVirtualGamepad();
        final boolean showControls = inputControlsView.isShowTouchscreenControls();
        final boolean useVirtualGamepad = virtualGamepad && showControls;

        if (useVirtualGamepad) {
            int slot = assignSlot(OSC_DEVICE_ID);
            if (slot >= 0 && writers[slot] != null) {
                writers[slot].writeGamepadState(gamepadState);
                logVirtualGamepadDiag("active profileId=" + profile.id + " slot=" + slot
                        + " showControls=" + showControls);
            } else {
                logVirtualGamepadDiag("dropped reason=no_slot profileId=" + profile.id);
            }
        } else {
            logVirtualGamepadDiag("dropped reason="
                    + (virtualGamepad ? "controls_hidden" : "profile_not_virtual_gamepad")
                    + " profileId=" + profile.id + " showControls=" + showControls);
            releaseSlot(OSC_DEVICE_ID);
        }

    }

    public void sendGamepadState(ExternalController controller) {
        if (controller == null)
            return;
        if (xinputDisabled) {
            releaseSlot(controller.getDeviceId());
            return;
        }

        int devId = controller.getDeviceId();
        synchronized (this) {
            Integer oscSlot = deviceToSlot.get(OSC_DEVICE_ID);
            if (oscSlot != null && oscSlot == 0 && !deviceToSlot.containsKey(devId)) {
                // Physical controller always takes Player 1 (Slot 0) over virtual controls.
                releaseSlot(OSC_DEVICE_ID);
            }
        }

        int slot = assignSlot(devId);
        if (slot >= 0 && writers[slot] != null) {
            writers[slot].writeGamepadState(mergeControllerState(controller));
        }
    }

    /**
     * Raw controller state plus only the controls explicitly remapped to gamepad
     * bindings. Unbound buttons (including Start/Select) and axes must survive
     * when a profile carries any custom controller binding.
     */
    static GamepadState mergeControllerState(ExternalController controller) {
        GamepadState merged = new GamepadState();
        if (controller == null) return merged;
        merged.copy(controller.state);
        if (controller.getControllerBindingCount() == 0) return merged;
        GamepadState remapped = controller.remappedState;
        for (int i = 0; i < controller.getControllerBindingCount(); i++) {
            Binding binding = controller.getControllerBindingAt(i).getBinding();
            if (binding == null || !binding.isGamepad()) continue;
            int buttonIdx = binding.ordinal() - Binding.GAMEPAD_BUTTON_A.ordinal();
            if (buttonIdx >= 0 && buttonIdx <= ExternalController.IDX_BUTTON_R2) {
                if (buttonIdx == ExternalController.IDX_BUTTON_L2) {
                    merged.triggerL = remapped.triggerL;
                } else if (buttonIdx == ExternalController.IDX_BUTTON_R2) {
                    merged.triggerR = remapped.triggerR;
                } else {
                    merged.setPressed(buttonIdx, remapped.isPressed(buttonIdx));
                }
            } else if (binding == Binding.GAMEPAD_LEFT_THUMB_UP || binding == Binding.GAMEPAD_LEFT_THUMB_DOWN) {
                merged.thumbLY = remapped.thumbLY;
            } else if (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT || binding == Binding.GAMEPAD_LEFT_THUMB_RIGHT) {
                merged.thumbLX = remapped.thumbLX;
            } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_UP || binding == Binding.GAMEPAD_RIGHT_THUMB_DOWN) {
                merged.thumbRY = remapped.thumbRY;
            } else if (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT || binding == Binding.GAMEPAD_RIGHT_THUMB_RIGHT) {
                merged.thumbRX = remapped.thumbRX;
            } else if (binding == Binding.GAMEPAD_DPAD_UP || binding == Binding.GAMEPAD_DPAD_RIGHT
                    || binding == Binding.GAMEPAD_DPAD_DOWN || binding == Binding.GAMEPAD_DPAD_LEFT) {
                int dpadIndex = binding.ordinal() - Binding.GAMEPAD_DPAD_UP.ordinal();
                if (dpadIndex >= 0 && dpadIndex < merged.dpad.length) {
                    merged.dpad[dpadIndex] = remapped.dpad[dpadIndex];
                }
            }
        }
        return merged;
    }

    static boolean shouldKeepSlotAliveOnRelease(int slot) {
        return slot == 0;
    }

    private static String resolveDeviceDescriptor(int deviceId) {
        if (deviceId <= 0) return null;
        InputDevice device = InputDevice.getDevice(deviceId);
        if (device == null) return null;
        String desc = ExternalController.getDeviceDescriptor(device);
        return (desc != null && !desc.isEmpty()) ? desc : null;
    }

    private synchronized int assignSlot(int deviceId) {
        Integer existing = deviceToSlot.get(deviceId);
        if (existing != null) {
            ensureWriterForSlot(existing, false);
            return existing;
        }

        String descriptor = resolveDeviceDescriptor(deviceId);
        if (descriptor != null) {
            Integer sharedSlot = descriptorToSlot.get(descriptor);
            if (sharedSlot != null && usedSlots.contains(sharedSlot)) {
                deviceToSlot.put(deviceId, sharedSlot);
                ensureWriterForSlot(sharedSlot, false);
                Log.d("WinHandler", "Reused slot " + sharedSlot + " for composite device " + deviceId);
                return sharedSlot;
            }
        }

        for (int slot = 0; slot < MAX_CONTROLLERS; slot++) {
            if (!usedSlots.contains(slot)) {
                usedSlots.add(slot);
                deviceToSlot.put(deviceId, slot);
                if (descriptor != null) descriptorToSlot.put(descriptor, slot);
                if (fakeInputBasePath != null) {
                    ensureWriterForSlot(slot, true);
                    Log.d("WinHandler", "Assigned device " + deviceId + " to slot " + slot);
                }
                return slot;
            }
        }
        Log.w("WinHandler", "No slots available for device " + deviceId);
        return -1;
    }

    private void ensureWriterForSlot(int slot, boolean resetIfOpen) {
        if (slot < 0 || slot >= MAX_CONTROLLERS || fakeInputBasePath == null) return;
        if (writers[slot] == null || !writers[slot].isOpen()) {
            writers[slot] = new FakeInputWriter(fakeInputBasePath, slot);
            writers[slot].open();
        } else if (resetIfOpen) {
            // Reuse persistent open writer (e.g. Slot 0) without unlinking event0.
            writers[slot].reset();
        }
    }

    private synchronized void releaseSlot(int deviceId) {
        Integer slot = deviceToSlot.remove(deviceId);
        controllers.remove(deviceId);
        if (slot != null) {
            boolean stillShared = deviceToSlot.containsValue(slot);
            if (stillShared) {
                Log.d("WinHandler", "Composite node " + deviceId + " disconnected; slot " + slot + " still active.");
                return;
            }
            Iterator<Map.Entry<String, Integer>> it = descriptorToSlot.entrySet().iterator();
            while (it.hasNext()) {
                if (slot.equals(it.next().getValue())) it.remove();
            }
            if (fallbackSlot == slot) fallbackSlot = -1;
            if (writers[slot] != null) {
                if (shouldKeepSlotAliveOnRelease(slot)) {
                    // Keep Slot 0 (event0) open and neutral mid-session so Wine/winebus never
                    // sees ENODEV/POLLHUP and disconnects Player 1 in games like Sekiro.
                    writers[slot].reset();
                } else {
                    writers[slot].destroy();
                    writers[slot] = null;
                }
            }
            usedSlots.remove(slot);
            Log.d("WinHandler", "Device " + deviceId + " disconnected (or OSC disabled). Slot released: " + slot);
        }
    }

    public void setXInputDisabled(boolean disabled) {
        this.xinputDisabled = disabled;
        this.xinputDisabledInitialized = true;
        Log.d("WinHandler", "XInput Disabled set to: " + xinputDisabled);
    }

    public void setFakeInputPath(String fakeInputPath) {
        if (fakeInputPath != null && !fakeInputPath.isEmpty()) {
            this.fakeInputBasePath = fakeInputPath;
            FakeInputWriter.prepareNeutralEventFile(new java.io.File(fakeInputPath, "event0"));
            Log.d("WinHandler", "FakeInputWriter base path set: " + fakeInputPath);
            startVibrationListener();
        }
    }

    public void closeFakeInputWriter() {
        cancelAllPendingDeviceReleases();
        if (inputManager != null && inputDeviceListener != null && inputListenerRegistered.compareAndSet(true, false)) {
            try {
                inputManager.unregisterInputDeviceListener(inputDeviceListener);
            } catch (Throwable ignored) {}
        }
        for (int i = 0; i < MAX_CONTROLLERS; i++) {
            if (writers[i] != null) {
                writers[i].destroy();
                writers[i] = null;
            }
        }
        deviceToSlot.clear();
        descriptorToSlot.clear();
        usedSlots.clear();
        controllers.clear();
        fallbackSlot = -1;
        lastVirtualGamepadDiag = "";

        stopVibrationListener();
    }

    private ExternalController getController(int deviceId) {
        InputControlsView inputControlsView = activity.getInputControlsView();
        ControlsProfile profile = inputControlsView != null ? inputControlsView.getProfile() : null;
        ExternalController profileController = profile != null ? profile.getController(deviceId) : null;
        if (profileController != null) {
            if (ExternalController.isBlocked(profileController.getId())) {
                releaseSlot(deviceId);
                return null;
            }
            return profileController;
        }
        if (controllers.containsKey(deviceId)) {
            ExternalController cached = controllers.get(deviceId);
            if (cached != null && ExternalController.isBlocked(cached.getId())) {
                releaseSlot(deviceId);
                controllers.remove(deviceId);
                return null;
            }
            return cached;
        }
        ExternalController controller = ExternalController.getController(deviceId);
        if (controller != null) {
            controllers.put(deviceId, controller);
        }
        return controller;
    }

    public boolean onGenericMotionEvent(MotionEvent event) {
        android.view.InputDevice sourceDevice = event != null ? event.getDevice() : null;
        if (sourceDevice != null && ExternalController.isBlocked(ExternalController.getDeviceDescriptor(sourceDevice))) {
            releaseSlot(event.getDeviceId());
            controllers.remove(event.getDeviceId());
            return false;
        }
        boolean handled = false;
        ExternalController controller = getController(event.getDeviceId());

        if (controller != null) {
            handled = controller.updateStateFromMotionEvent(event);
            if (handled)
                sendGamepadState(controller);
        }
        return handled;
    }

    public boolean onKeyEvent(KeyEvent event) {
        if (!ExternalController.isControllerKeyEvent(event)) return false;
        boolean handled = false;
        ExternalController controller = getController(event.getDeviceId());

        if (controller != null && event.getRepeatCount() == 0) {
            int action = event.getAction();

            if (action == KeyEvent.ACTION_DOWN) {
                handled = controller.updateStateFromKeyEvent(event);
            } else if (action == KeyEvent.ACTION_UP) {
                handled = controller.updateStateFromKeyEvent(event);
            }

            if (handled)
                sendGamepadState(controller);
        }
        return handled;
    }

    public byte getInputType() {
        return inputType;
    }

    public void setInputType(byte inputType) {
        this.inputType = inputType;
    }

    public void execWithDelay(String command, int delaySeconds) {
        if (command == null || command.trim().isEmpty() || delaySeconds < 0)
            return;

        ScheduledExecutorService scheduler = delayedExecExecutor;
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> newDaemonThread("WinHandler-Delayed", r));
            delayedExecExecutor = scheduler;
        }
        scheduler.schedule(() -> {
            if (running) exec(command);
        }, delaySeconds, TimeUnit.SECONDS);
    }

}
