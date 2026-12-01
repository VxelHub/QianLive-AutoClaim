package com.qianlive.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityService.ScreenshotResult;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import com.google.android.gms.tasks.Task;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TimerAccessibilityService extends AccessibilityService {
    private static volatile TimerAccessibilityService instance;
    private static final AtomicBoolean captureRequested = new AtomicBoolean(false);
    private static final Pattern TIMER_PATTERN = Pattern.compile("\\b([0-5]?\\d)\\s*[:.]\\s*([0-5]\\d)\\b");

    private TextRecognizer recognizer;
    private long lastCaptureMs = 0L;

    @Override public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        OverlayService.reportScannerMessage("Izin Scan Timer aktif. Pemindaian teks berjalan lokal di perangkat.");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // The service uses screenshots only when the user starts QianLive monitoring.
    }

    @Override public void onInterrupt() {
        OverlayService.reportScannerMessage("Scan Timer dijeda oleh sistem Android.");
    }

    static boolean isReady() {
        return instance != null;
    }

    static void captureNow() {
        TimerAccessibilityService service = instance;
        if (service != null) service.captureTimerArea();
    }

    private void captureTimerArea() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastCaptureMs < 1000L || !captureRequested.compareAndSet(false, true)) return;
        lastCaptureMs = now;

        if (Build.VERSION.SDK_INT < 34) {
            captureRequested.set(false);
            OverlayService.reportScannerMessage("Scan Timer memerlukan Android 14 atau lebih baru.");
            return;
        }

        int windowId = findForegroundApplicationWindowId();
        if (windowId < 0) {
            captureRequested.set(false);
            OverlayService.reportScannerMessage("Belum menemukan jendela aplikasi LIVE untuk dipindai.");
            return;
        }

        takeScreenshotOfWindow(windowId, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult result) {
                Bitmap screen = null;
                boolean handedToOcr = false;
                try {
                    HardwareBuffer buffer = result.getHardwareBuffer();
                    if (buffer == null) {
                        OverlayService.reportScannerMessage("Screenshot layar tidak tersedia.");
                        return;
                    }
                    try {
                        Bitmap hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hardwareBitmap != null) screen = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false);
                    } finally {
                        buffer.close();
                    }
                    if (screen == null) {
                        OverlayService.reportScannerMessage("Gagal menyiapkan gambar untuk Scan Timer.");
                        return;
                    }
                    Bitmap crop = cropTimerArea(screen);
                    if (crop == null) {
                        OverlayService.reportScannerMessage("Area Scan Timer berada di luar gambar. Atur ulang posisi area.");
                        return;
                    }
                    runOcr(crop);
                    handedToOcr = true;
                } catch (Exception e) {
                    OverlayService.reportScannerMessage("Scan Timer gagal: " + e.getMessage());
                } finally {
                    if (screen != null && !screen.isRecycled()) screen.recycle();
                    if (!handedToOcr) captureRequested.set(false);
                }
            }

            @Override public void onFailure(int errorCode) {
                captureRequested.set(false);
                OverlayService.reportScannerMessage("Screenshot tidak berhasil (kode " + errorCode + "). Periksa izin Aksesibilitas.");
            }
        });
    }

    private int findForegroundApplicationWindowId() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            for (AccessibilityWindowInfo window : windows) {
                if (window == null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                if (window.getRoot() != null) {
                    CharSequence packageName = window.getRoot().getPackageName();
                    if (packageName != null && !getPackageName().contentEquals(packageName)) return window.getId();
                }
            }
            if (getRootInActiveWindow() != null) {
                CharSequence packageName = getRootInActiveWindow().getPackageName();
                if (packageName != null && !getPackageName().contentEquals(packageName)) {
                    return getRootInActiveWindow().getWindowId();
                }
            }
        } catch (Exception ignored) { }
        return -1;
    }

    private Bitmap cropTimerArea(Bitmap source) {
        PresetStore.Area scanArea = null;
        for (PresetStore.Area area : PresetStore.load(this)) {
            if ("Scan Timer".equals(area.name)) {
                scanArea = area;
                break;
            }
        }
        if (scanArea == null) return null;
        int left = Math.max(0, Math.round(scanArea.x * source.getWidth()));
        int top = Math.max(0, Math.round(scanArea.y * source.getHeight()));
        int width = Math.min(source.getWidth() - left, Math.round(scanArea.width * source.getWidth()));
        int height = Math.min(source.getHeight() - top, Math.round(scanArea.height * source.getHeight()));
        if (width < 8 || height < 8) return null;
        return Bitmap.createBitmap(source, left, top, width, height);
    }

    private void runOcr(Bitmap crop) {
        if (recognizer == null) {
            crop.recycle();
            captureRequested.set(false);
            OverlayService.reportScannerMessage("Mesin OCR belum siap. Coba aktifkan ulang Scan Timer.");
            return;
        }
        InputImage image = InputImage.fromBitmap(crop, 0);
        Task<Text> task = recognizer.process(image);
        task.addOnSuccessListener(result -> {
            String text = result.getText();
            TimerMatch match = findTimer(text);
            if (match != null) {
                String display = String.format(Locale.US, "%02d:%02d", match.minutes, match.seconds);
                OverlayService.reportTimerText(display, match.totalSeconds);
            }
        }).addOnFailureListener(error -> {
            OverlayService.reportScannerMessage("OCR timer gagal: " + error.getMessage());
        }).addOnCompleteListener(taskResult -> {
            if (!crop.isRecycled()) crop.recycle();
            captureRequested.set(false);
        });
    }

    private TimerMatch findTimer(String rawText) {
        if (rawText == null || rawText.isEmpty()) return null;
        String normalized = rawText.toUpperCase(Locale.ROOT)
                .replace('O', '0')
                .replace('I', '1')
                .replace('L', '1');
        Matcher matcher = TIMER_PATTERN.matcher(normalized);
        if (!matcher.find()) return null;
        try {
            int minutes = Integer.parseInt(matcher.group(1));
            int seconds = Integer.parseInt(matcher.group(2));
            return new TimerMatch(minutes, seconds);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static final class TimerMatch {
        final int minutes;
        final int seconds;
        final int totalSeconds;

        TimerMatch(int minutes, int seconds) {
            this.minutes = minutes;
            this.seconds = seconds;
            this.totalSeconds = minutes * 60 + seconds;
        }
    }

    @Override public void onDestroy() {
        if (instance == this) instance = null;
        if (recognizer != null) recognizer.close();
        super.onDestroy();
    }
}
