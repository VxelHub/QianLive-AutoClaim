package com.qianlive.app;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_OVERLAY = 100;
    private static final int REQ_EXPORT = 101;
    private static final int REQ_IMPORT = 102;
    private TextView statusText;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (OverlayService.ACTION_STATUS.equals(intent.getAction())) {
                String status = intent.getStringExtra("status");
                if (status != null) setStatus(status);
            }
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        refreshStatus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter(OverlayService.ACTION_STATUS);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(statusReceiver, filter);
            receiverRegistered = true;
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (receiverRegistered) {
            try { unregisterReceiver(statusReceiver); } catch (Exception ignored) { }
            receiverRegistered = false;
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(24), dp(22), dp(28));
        root.setBackgroundColor(Color.rgb(247, 249, 253));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("QianLive");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(Color.rgb(20, 35, 65));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Local Timer Assistant");
        subtitle.setTextSize(14);
        subtitle.setTextColor(Color.rgb(95, 111, 136));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.bottomMargin = dp(20);
        root.addView(subtitle, subLp);

        LinearLayout statusCard = card();
        TextView statusLabel = new TextView(this);
        statusLabel.setText("STATUS");
        statusLabel.setTextSize(11);
        statusLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        statusLabel.setTextColor(Color.rgb(37, 99, 235));
        statusCard.addView(statusLabel);
        statusText = new TextView(this);
        statusText.setTextSize(15);
        statusText.setTextColor(Color.rgb(35, 48, 72));
        statusText.setPadding(0, dp(8), 0, 0);
        statusText.setText(PresetStore.loadStatus(this));
        statusCard.addView(statusText);
        addBlock(root, statusCard, 0, 16);

        TextView flowTitle = sectionTitle("AREA YANG TERSEDIA");
        root.addView(flowTitle);
        LinearLayout areas = card();
        for (String name : PresetStore.NAMES) {
            TextView item = new TextView(this);
            item.setText("•  " + name + "   ·   bisa digeser & diubah ukuran");
            item.setTextSize(13);
            item.setTextColor(Color.rgb(55, 70, 98));
            item.setPadding(0, dp(7), 0, dp(7));
            areas.addView(item);
        }
        addBlock(root, areas, 0, 18);

        root.addView(sectionTitle("KONTROL"));
        addButton(root, "PLAY — Tampilkan Floating Button", true, v -> startOverlay(OverlayService.ACTION_PLAY));
        addButton(root, "STOP", false, v -> sendServiceAction(OverlayService.ACTION_STOP));
        addButton(root, "EDIT — Atur posisi & ukuran area", false, v -> startOverlay(OverlayService.ACTION_EDIT));
        addButton(root, "Saya sudah pindah LIVE", false, v -> sendServiceAction(OverlayService.ACTION_NEXT_CYCLE));

        root.addView(sectionTitle("IZIN & KEAMANAN"));
        addButton(root, "Izinkan tampil di atas aplikasi lain", false, v -> requestOverlayPermission());
        addButton(root, "Aktifkan aksesibilitas untuk Scan Timer", false, v -> openAccessibilitySettings());

        root.addView(sectionTitle("PRESET"));
        addButton(root, "Share Preset", false, v -> exportPreset());
        addButton(root, "Import Preset", false, v -> importPreset());

        TextView note = new TextView(this);
        note.setText("Catatan: OCR timer berjalan di perangkat dengan ML Kit. QianLive tidak mengirim screenshot ke server dan tidak melakukan tap klaim atau swipe LIVE otomatis. Pengguna tetap mengendalikan interaksi di LIVE.");
        note.setTextSize(12);
        note.setTextColor(Color.rgb(105, 117, 139));
        note.setPadding(dp(4), dp(14), dp(4), 0);
        root.addView(note);

        setContentView(scroll);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), Color.rgb(229, 235, 245));
        box.setBackground(bg);
        return box;
    }

    private void addBlock(LinearLayout parent, View child, int top, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        lp.bottomMargin = dp(bottom);
        parent.addView(child, lp);
    }

    private TextView sectionTitle(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(11);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setTextColor(Color.rgb(99, 116, 145));
        view.setPadding(dp(3), dp(8), 0, dp(8));
        return view;
    }

    private void addButton(LinearLayout parent, String label, boolean primary, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(primary ? Color.WHITE : Color.rgb(37, 72, 130));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? Color.rgb(37, 99, 235) : Color.WHITE);
        bg.setCornerRadius(dp(12));
        if (!primary) bg.setStroke(dp(1), Color.rgb(218, 228, 243));
        button.setBackground(bg);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.bottomMargin = dp(8);
        parent.addView(button, lp);
    }

    private void startOverlay(String action) {
        if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission();
            return;
        }
        Intent intent = new Intent(this, OverlayService.class).setAction(action);
        startServiceCompat(intent);
        if (!TimerAccessibilityService.isReady()) {
            setStatus("Overlay aktif. Aktifkan Izin Aksesibilitas agar Scan Timer dapat membaca layar.");
        }
    }

    private void sendServiceAction(String action) {
        Intent intent = new Intent(this, OverlayService.class).setAction(action);
        startServiceCompat(intent);
    }

    private void startServiceCompat(Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
    }

    private void requestOverlayPermission() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivityForResult(intent, REQ_OVERLAY);
    }

    private void openAccessibilitySettings() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void exportPreset() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "QianLive-Preset.json");
        startActivityForResult(intent, REQ_EXPORT);
    }

    private void importPreset() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        startActivityForResult(intent, REQ_IMPORT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_EXPORT) {
                List<PresetStore.Area> areas = PresetStore.load(this);
                JSONObject json = PresetStore.toJson(areas);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IllegalStateException("Tidak bisa membuka file tujuan");
                    out.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "Preset berhasil disimpan", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT) {
                StringBuilder content = new StringBuilder();
                try (InputStream in = getContentResolver().openInputStream(uri);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) content.append(line);
                }
                List<PresetStore.Area> imported = PresetStore.fromJson(new JSONObject(content.toString()));
                PresetStore.save(this, imported);
                sendServiceAction(OverlayService.ACTION_REFRESH_AREAS);
                Toast.makeText(this, "Preset berhasil diimpor", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Preset gagal diproses: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshStatus() {
        if (statusText != null) setStatus(PresetStore.loadStatus(this));
    }

    private void setStatus(String status) {
        if (statusText != null) statusText.setText(status);
        PresetStore.saveStatus(this, status);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
