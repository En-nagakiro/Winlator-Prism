package com.winlator.cmod.core;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class WineRequestHandler {
    private static final String TAG = "WineRequestHandler";
    private static final int PORT = 20000;
    private static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;
    private static final int CF_UNICODETEXT = 13;

    abstract class RequestCodes {
        static final int OPEN_URL = 1;
        static final int GET_WINE_CLIPBOARD = 2;
        static final int SET_WINE_CLIPBAORD = 3;
    }

    private final Context context;
    private final int port;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile ServerSocket serverSocket;
    private volatile ExecutorService executor;
    private volatile boolean running = false;

    public WineRequestHandler(Context context) {
        this(context, PORT);
    }

    WineRequestHandler(Context context, int port) {
        this.context = context.getApplicationContext();
        this.port = port;
    }

    static ServerSocket createBoundServerSocket(int port) throws IOException {
        ServerSocket ss = new ServerSocket();
        try {
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
            return ss;
        } catch (IOException e) {
            try {
                ss.close();
            } catch (IOException ignored) {}
            throw e;
        }
    }

    public synchronized void start() {
        if (running) return;
        ServerSocket bound;
        try {
            bound = createBoundServerSocket(port);
        } catch (IOException e) {
            Log.w(TAG, "Unable to bind WineRequestHandler on port " + port + ": " + e.getMessage());
            return;
        }
        running = true;
        serverSocket = bound;
        executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "WineRequestHandler"));
        executor.execute(() -> serve(bound));
    }

    private void serve(ServerSocket ss) {
        try {
            while (running && !ss.isClosed()) {
                try (Socket socket = ss.accept();
                     DataInputStream inputStream = new DataInputStream(socket.getInputStream());
                     DataOutputStream outputStream = new DataOutputStream(socket.getOutputStream())) {
                    socket.setSoTimeout(3000);
                    int requestCode = inputStream.readInt();
                    handleRequest(inputStream, outputStream, requestCode);
                    outputStream.flush();
                } catch (IOException e) {
                    if (!running || ss.isClosed()) break;
                    Log.w(TAG, "Client request error: " + e.getMessage());
                } catch (Throwable t) {
                    Log.w(TAG, "Unexpected request failure", t);
                }
            }
        } finally {
            if (serverSocket == ss) serverSocket = null;
            try {
                ss.close();
            } catch (IOException ignored) {}
        }
    }

    public synchronized void stop() {
        running = false;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (IOException ignored) {}
        }
        ExecutorService exec = executor;
        executor = null;
        if (exec != null) {
            exec.shutdownNow();
            try {
                exec.awaitTermination(1500L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public void handleRequest(DataInputStream inputStream, DataOutputStream outputStream, int requestCode) throws IOException {
        switch (requestCode) {
            case RequestCodes.OPEN_URL:
                openURL(inputStream, outputStream);
                break;
            case RequestCodes.GET_WINE_CLIPBOARD:
                getWineClipboard(inputStream, outputStream);
                break;
            case RequestCodes.SET_WINE_CLIPBAORD:
                setWineClipboard(inputStream, outputStream);
                break;
        }
    }

    static boolean isAllowedOpenUrl(String rawUrl) {
        if (rawUrl == null) return false;
        String url = rawUrl.trim();
        if (url.isEmpty()) return false;
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) return false;
        }
        try {
            Uri uri = Uri.parse(url);
            if (uri == null) return false;
            String scheme = uri.getScheme();
            if (scheme == null
                    || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return false;
            }
            String authority = uri.getAuthority();
            return authority != null && !authority.trim().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private void openURL(DataInputStream inputStream, DataOutputStream outputStream) throws IOException {
        int messageLength = inputStream.readInt();
        if (messageLength <= 0 || messageLength > MAX_PAYLOAD_BYTES) return;
        byte[] data = new byte[messageLength];
        inputStream.readFully(data);
        String url = new String(data, StandardCharsets.UTF_8).trim();
        if (!isAllowedOpenUrl(url)) {
            Log.w(TAG, "Rejected OPEN_URL with disallowed scheme or malformed URL");
            return;
        }
        Log.d(TAG, "Received OPEN_URL: " + url);
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to open URL: " + url, t);
        }
    }

    private void getWineClipboard(DataInputStream inputStream, DataOutputStream outputStream) throws IOException {
        int format = inputStream.readInt();
        int size = inputStream.readInt();
        if (size < 0 || size > MAX_PAYLOAD_BYTES) return;
        byte[] data = new byte[size];
        if (size > 0) inputStream.readFully(data);
        if (format == CF_UNICODETEXT) {
            final String clipboardData = new String(data, StandardCharsets.UTF_16LE).replace("\0", "");
            runOnMainBlocking(() -> {
                ClipboardManager clpm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clpm != null) {
                    clpm.setPrimaryClip(ClipData.newPlainText("Wine", clipboardData));
                }
            });
        }
    }

    private void setWineClipboard(DataInputStream inputStream, DataOutputStream outputStream) throws IOException {
        final AtomicReference<String> clipRef = new AtomicReference<>("");
        runOnMainBlocking(() -> {
            ClipboardManager clipboardManager = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboardManager == null) return;
            ClipData clipData = clipboardManager.getPrimaryClip();
            if (clipData != null && clipData.getItemCount() > 0) {
                ClipData.Item item = clipData.getItemAt(0);
                if (item != null) {
                    CharSequence text = item.getText();
                    if (text == null) {
                        try {
                            text = item.coerceToText(context);
                        } catch (Throwable ignored) {}
                    }
                    if (text != null) clipRef.set(text.toString());
                }
            }
        });

        String clipText = clipRef.get();
        if (clipText == null) clipText = "";
        byte[] dataByte = (clipText + "\0").getBytes(StandardCharsets.UTF_16LE);
        outputStream.writeInt(CF_UNICODETEXT);
        outputStream.writeInt(dataByte.length);
        outputStream.write(dataByte);
    }

    private void runOnMainBlocking(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try { task.run(); } catch (Throwable t) { Log.w(TAG, "Clipboard op failed", t); }
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                Log.w(TAG, "Clipboard op failed on main thread", t);
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
