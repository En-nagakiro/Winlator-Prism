package com.winlator.cmod.core;

import android.app.Activity;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public abstract class HttpUtils {
    private static void downloadAsync(String url, Callback<String> onDownloadComplete) {
        try {
            String content = GitHubMirrorManager.downloadStringWithFallback(
                    url,
                    GitHubMirrorManager.DEFAULT_STALL_TIMEOUT_MS,
                    15000
            );
            onDownloadComplete.call(content);
        }
        catch (Exception e) {
            onDownloadComplete.call(null);
        }
    }

    public static void download(final String url, final Callback<String> onDownloadComplete) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                downloadAsync(url, onDownloadComplete);
            } finally {
                executor.shutdown();
            }
        });
    }

    private static void downloadAsync(String url, File destination, AtomicBoolean interruptRef, Callback<Integer> onPublishProgress, Callback<Boolean> onDownloadComplete) {
        try {
            interruptRef.set(false);
            boolean ok = GitHubMirrorManager.downloadToFileWithFallback(
                    url,
                    destination,
                    interruptRef,
                    onPublishProgress,
                    GitHubMirrorManager.DEFAULT_STALL_TIMEOUT_MS,
                    15000
            );
            onDownloadComplete.call(ok && !interruptRef.get());
        }
        catch (Exception e) {
            onDownloadComplete.call(false);
        }
    }

    public static void download(final Activity activity, final String url, final File destination, final Callback<Boolean> onDownloadComplete) {
        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        final AtomicBoolean interruptRef = new AtomicBoolean();
        dialog.show(() -> interruptRef.set(true));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                downloadAsync(url, destination, interruptRef, (progress) -> {
                    activity.runOnUiThread(() -> {
                        dialog.setProgress(progress);
                    });
                }, (success) -> {
                    if (!success && destination.isFile()) destination.delete();
                    activity.runOnUiThread(() -> {
                        dialog.close();
                        onDownloadComplete.call(success);
                    });
                });
            } finally {
                executor.shutdown();
            }
        });
    }
}
