package com.qianlive.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.util.DisplayMetrics;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class OverlayService extends Service {
    public static final String ACTION_PLAY = "com.qianlive.app.PLAY";
    public static final String ACTION_STOP = "com.qianlive.app.STOP";
    public static final String ACTION_EDIT = "com.qianlive.app.EDIT";
    public static final String ACTION_NEXT_CYCLE = "com.qianlive.app.NEXT_CYCLE";
    public static final String ACTION_REFRESH_AREAS = "com.qianlive.app.REFRESH_AREAS";
    public static final String ACTION_STATUS = "com.qianlive.app.STATUS";

    private static final String CHANNEL_ID = "qianlive_overlay";
    private static final int NOTIFICATION_ID = 4201;
    private static volatile OverlayService instance;

    private static final int MODE_STOPPED = 0;
    private static final int MODE_PLOT_3 = 1;
    private static final int MODE_PLOT_2 = 2;
    private static final int MODE_PLOT_1 = 3;
    private static final int MODE_TIMER = 4;
    private static final int MODE_WAIT_10 = 5;
    private static final int MODE_ACTION_REQUIRED = 6;
    private static final int MODE_WAIT_NEXT = 7;

    private WindowManager windowManager;
    private final Map<String, ZoneView> zoneViews = new HashMap<>();
    private final Map<String, WindowManager.LayoutParams> zoneParams = new HashMap<>();
    private LinearLayout floatingBar;
    private WindowManager.LayoutParams barParams;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean editing = false;
    private boolean running = false;
    private int mode = MODE_STOPPED;
    private long stageDeadline = 0L;
    private long waitDeadline = 0L;
    private long lastCaptureAt = 0L;
    private String lastStatus = "Overlay siap.";

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (running) {
                long now = System.currentTimeMillis();
                if (mode == MODE_PLOT_3 || mode == MODE_PLOT_2 || mode == MODE_PLOT_1 || mode == MODE_TIMER) {
                    if (now - lastCaptureAt >= 1200L) {
                        lastCaptureAt = now;
                        TimerAccessibilityService.captureNow();
                    }
                }

                if ((mode == MODE_PLOT_3 || mode == MODE_PLOT_2 || mode == MODE_PLOT_1) && now >= stageDeadline) {
                    if (mode == MODE_PLOT_3) {
                        mode = MODE_PLOT_2;
                        stageDeadline = now + 5000L;
                        publishStatus("Belum ada timer. Sekarang periksa Chest Plot 2 (5 detik).", true);
                    } else if (mode == MODE_PLOT_2) {
                        mode = MODE_PLOT_1;
                        stageDeadline = now + 5000L;
                        publishStatus("Belum ada timer. Sekarang periksa Chest Plot 1 (5 detik).", true);
                    } else {
                        mode = MODE_WAIT_NEXT;
                        running = false;
                        publishStatus("Timer tidak terdeteksi pada ketiga area. Swipe ke LIVE berikutnya secara manual, lalu tekan PLAY.", true);
                    }
                } else if (mode == MODE_WAIT_10 && now >= waitDeadline) {
                    mode = MODE_ACTION_REQUIRED;
                    running = false;
                    publishStatus("Waktu tunggu 10 detik selesai. Lakukan aksi pada area Tap After Timer secara manual, gunakan Close UI bila perlu, lalu swipe LIVE berikutnya sendiri dan tekan PLAY.", true);
                }
            }
            if (running) handler.postDelayed(this, 1000L);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        showFloatingBar();
        showZones();
        publishStatus("Overlay siap. Tekan PLAY untuk mulai pemantauan lokal.", true);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            if (ACTION_PLAY.equals(action)) startCycle();
            else if (ACTION_STOP.equals(action)) stopCycle();
            else if (ACTION_EDIT.equals(action)) setEditing(!editing);
            else if (ACTION_NEXT_CYCLE.equals(action)) startCycle();
            else if (ACTION_REFRESH_AREAS.equals(action)) refreshAllZones();
        }
        return START_STICKY;
    }

    private void startAsForeground() {
        Intent openApp = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setContentTitle("QianLive aktif")
                .setContentText("Pemantauan timer lokal sedang berjalan")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(pending)
                .setOngoing(true);
        Notification notification = builder.build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "QianLive overlay", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Status floating overlay QianLive");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private void startCycle() {
        if (windowManager == null) return;
        if (zoneViews.isEmpty()) showZones();
        if (!TimerAccessibilityService.isReady()) {
            running = false;
            mode = MODE_STOPPED;
            publishStatus("Scan Timer belum aktif. Aktifkan layanan QianLive di Pengaturan > Aksesibilitas, lalu tekan PLAY lagi.", true);
            return;
        }
        running = true;
        mode = MODE_PLOT_3;
        stageDeadline = System.currentTimeMillis() + 5000L;
        waitDeadline = 0L;
        lastCaptureAt = 0L;
        publishStatus("Mulai. Periksa Chest Plot 3 sekarang; Scan Timer dipantau selama 5 detik.", true);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void stopCycle() {
        running = false;
        mode = MODE_STOPPED;
        handler.removeCallbacks(ticker);
        publishStatus("Dihentikan. Floating areas tetap tampil; tekan PLAY untuk memulai lagi.", true);
    }

    private void setEditing(boolean enabled) {
        editing = enabled;
        for (Map.Entry<String, ZoneView> entry : zoneViews.entrySet()) {
            WindowManager.LayoutParams lp = zoneParams.get(entry.getKey());
            if (lp == null) continue;
            lp.flags = baseFlags() | (editing ? 0 : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            try { windowManager.updateViewLayout(entry.getValue(), lp); } catch (Exception ignored) { }
            entry.getValue().invalidate();
        }
        publishStatus(editing ? "EDIT aktif: tarik area untuk memindahkan; tarik handle kanan-bawah untuk mengubah ukuran." : "EDIT selesai. Posisi dan ukuran area tersimpan.", true);
    }

    private int baseFlags() {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void showZones() {
        if (windowManager == null) return;
        List<PresetStore.Area> areas = PresetStore.load(this);
        DisplayMetrics dm = screenMetrics();
        for (PresetStore.Area area : areas) {
            if (zoneViews.containsKey(area.name)) continue;
            ZoneView view = new ZoneView(area.name);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.max(dp(96), Math.round(area.width * dm.widthPixels)),
                    Math.max(dp(54), Math.round(area.height * dm.heightPixels)),
                    overlayType(),
                    baseFlags() | (editing ? 0 : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = Math.round(area.x * dm.widthPixels);
            lp.y = Math.round(area.y * dm.heightPixels);
            lp.setTitle("QianLive: " + area.name);
            try {
                windowManager.addView(view, lp);
                zoneViews.put(area.name, view);
                zoneParams.put(area.name, lp);
            } catch (Exception e) {
                publishStatus("Gagal menampilkan area " + area.name + ": " + e.getMessage(), true);
            }
        }
    }

    private void refreshAllZones() {
        for (ZoneView view : zoneViews.values()) {
            try { windowManager.removeView(view); } catch (Exception ignored) { }
        }
        zoneViews.clear();
        zoneParams.clear();
        showZones();
    }

    private void showFloatingBar() {
        if (floatingBar != null || windowManager == null) return;
        floatingBar = new LinearLayout(this);
        floatingBar.setOrientation(LinearLayout.HORIZONTAL);
        floatingBar.setGravity(Gravity.CENTER_VERTICAL);
        floatingBar.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(27, 47, 82));
        bg.setCornerRadius(dp(18));
        floatingBar.setBackground(bg);
        addBarButton("STOP", Color.rgb(255, 235, 235), Color.rgb(180, 35, 45), this::stopCycle);
        addBarButton("PLAY", Color.WHITE, Color.rgb(37, 99, 235), this::startCycle);
        addBarButton("EDIT", Color.WHITE, Color.rgb(46, 125, 90), () -> setEditing(!editing));

        barParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                baseFlags(),
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        barParams.x = 0;
        barParams.y = dp(42);
        barParams.setTitle("QianLive Floating Controls");
        try { windowManager.addView(floatingBar, barParams); } catch (Exception ignored) { }
    }

    private void addBarButton(String label, int textColor, int fillColor, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(textColor);
        button.setTextSize(12);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable buttonBg = new GradientDrawable();
        buttonBg.setColor(fillColor);
        buttonBg.setCornerRadius(dp(13));
        button.setBackground(buttonBg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(3), 0, dp(3), 0);
        floatingBar.addView(button, lp);
        button.setOnClickListener(v -> action.run());
    }

    private class ZoneView extends View {
        private final String name;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float downRawX, downRawY;
        private int startX, startY, startWidth, startHeight;
        private boolean resizing;

        ZoneView(String name) {
            super(OverlayService.this);
            this.name = name;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setOnTouchListener((v, event) -> handleTouch(event));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(editing ? 0x332563EB : 0x1A2563EB);
            canvas.drawRoundRect(2, 2, w - 2, h - 2, dp(9), dp(9), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(editing ? 2 : 1.5f));
            paint.setColor(editing ? Color.rgb(37, 99, 235) : Color.rgb(110, 157, 235));
            canvas.drawRoundRect(2, 2, w - 2, h - 2, dp(9), dp(9), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            paint.setTextSize(dp(11));
            paint.setColor(Color.rgb(26, 63, 125));
            canvas.drawText(name, dp(8), Math.min(h - dp(8), dp(20)), paint);
            if (editing) {
                paint.setColor(Color.rgb(37, 99, 235));
                canvas.drawCircle(w - dp(10), h - dp(10), dp(6), paint);
                paint.setTextSize(dp(8));
                paint.setColor(Color.WHITE);
                canvas.drawText("↘", w - dp(15), h - dp(6), paint);
            }
        }

        private boolean handleTouch(MotionEvent event) {
            WindowManager.LayoutParams lp = zoneParams.get(name);
            if (lp == null || !editing) return false;
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    startWidth = lp.width;
                    startHeight = lp.height;
                    resizing = event.getX() >= getWidth() - dp(42) && event.getY() >= getHeight() - dp(42);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = Math.round(event.getRawX() - downRawX);
                    int dy = Math.round(event.getRawY() - downRawY);
                    DisplayMetrics dm = screenMetrics();
                    if (resizing) {
                        lp.width = Math.max(dp(96), Math.min(dm.widthPixels - lp.x, startWidth + dx));
                        lp.height = Math.max(dp(54), Math.min(dm.heightPixels - lp.y, startHeight + dy));
                    } else {
                        lp.x = Math.max(0, Math.min(dm.widthPixels - lp.width, startX + dx));
                        lp.y = Math.max(0, Math.min(dm.heightPixels - lp.height, startY + dy));
                    }
                    try { windowManager.updateViewLayout(this, lp); } catch (Exception ignored) { }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    saveAreaPositions();
                    return true;
            }
            return false;
        }
    }

    private void saveAreaPositions() {
        DisplayMetrics dm = screenMetrics();
        List<PresetStore.Area> current = PresetStore.load(this);
        for (PresetStore.Area area : current) {
            WindowManager.LayoutParams lp = zoneParams.get(area.name);
            if (lp == null) continue;
            area.x = PresetStore.clamp((float) lp.x / Math.max(1, dm.widthPixels), 0f, 0.95f);
            area.y = PresetStore.clamp((float) lp.y / Math.max(1, dm.heightPixels), 0f, 0.95f);
            area.width = PresetStore.clamp((float) lp.width / Math.max(1, dm.widthPixels), 0.06f, 1f);
            area.height = PresetStore.clamp((float) lp.height / Math.max(1, dm.heightPixels), 0.04f, 1f);
        }
        PresetStore.save(this, current);
    }

    private DisplayMetrics screenMetrics() {
        DisplayMetrics dm = new DisplayMetrics();
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowMetrics metrics = windowManager.getCurrentWindowMetrics();
            android.graphics.Rect bounds = metrics.getBounds();
            dm.widthPixels = bounds.width();
            dm.heightPixels = bounds.height();
            dm.density = getResources().getDisplayMetrics().density;
            dm.scaledDensity = getResources().getDisplayMetrics().scaledDensity;
            dm.xdpi = getResources().getDisplayMetrics().xdpi;
            dm.ydpi = getResources().getDisplayMetrics().ydpi;
        } else {
            windowManager.getDefaultDisplay().getMetrics(dm);
        }
        return dm;
    }

    private void publishStatus(String status, boolean broadcast) {
        lastStatus = status;
        PresetStore.saveStatus(this, status);
        if (broadcast) {
            Intent intent = new Intent(ACTION_STATUS).setPackage(getPackageName());
            intent.putExtra("status", status);
            sendBroadcast(intent);
        }
    }

    public static void reportTimerText(String text, int seconds) {
        OverlayService service = instance;
        if (service == null) return;
        service.handler.post(() -> service.onTimerText(text, seconds));
    }

    public static void reportScannerMessage(String message) {
        OverlayService service = instance;
        if (service == null) return;
        service.handler.post(() -> {
            if (service.running && service.mode != MODE_WAIT_10 && service.mode != MODE_ACTION_REQUIRED) {
                service.publishStatus(message, true);
            }
        });
    }

    private void onTimerText(String text, int seconds) {
        if (!running || seconds < 0) return;
        if (mode == MODE_PLOT_3 || mode == MODE_PLOT_2 || mode == MODE_PLOT_1) {
            mode = MODE_TIMER;
            publishStatus("Timer terdeteksi (" + text + "). Chest Plot 1–3 dihentikan; Scan Timer tetap memantau.", true);
        }
        if (mode == MODE_TIMER && seconds <= 3 && waitDeadline == 0L) {
            mode = MODE_WAIT_10;
            waitDeadline = System.currentTimeMillis() + 10000L;
            publishStatus("Timer mencapai 00:03. Menunggu 10 detik sebelum meminta aksi manual.", true);
        } else if (mode == MODE_TIMER) {
            publishStatus("Timer terdeteksi: " + text + ". Menunggu sampai 00:03.", true);
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(ticker);
        for (ZoneView view : zoneViews.values()) {
            try { windowManager.removeView(view); } catch (Exception ignored) { }
        }
        zoneViews.clear();
        zoneParams.clear();
        if (floatingBar != null) {
            try { windowManager.removeView(floatingBar); } catch (Exception ignored) { }
            floatingBar = null;
        }
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
