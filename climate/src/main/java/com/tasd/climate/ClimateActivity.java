package com.tasd.climate;

import android.app.Activity;
import android.app.Presentation;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

public class ClimateActivity extends Activity implements DisplayManager.DisplayListener {
    private final Handler timer = new Handler();
    private DisplayManager displays;
    private Presentation panel;
    private FrameLayout local;
    private TextView title, value;
    private CabinView cabin;
    private int temperature = 24;
    private boolean off, inside;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.climate);
        displays = getSystemService(DisplayManager.class);
        title = findViewById(R.id.title);
        value = findViewById(R.id.value);
        cabin = findViewById(R.id.cabin);
        local = findViewById(R.id.local);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        getLayoutInflater().inflate(R.layout.controls, local);
        controls(local);
        showTemperature();
    }

    private void controls(View root) {
        root.findViewById(R.id.off).setOnClickListener(v -> {
            if (off) return;
            off = true;
            showTemperature();
            timer.postDelayed(this::finish, 2000);
        });
        root.findViewById(R.id.up).setOnClickListener(v -> adjust(1));
        root.findViewById(R.id.down).setOnClickListener(v -> adjust(-1));
        for (int id : new int[]{R.id.inside, R.id.outside}) {
            Button button = root.findViewById(id);
            int icon = id == R.id.inside ? R.drawable.ic_car_b : R.drawable.ic_caron_b;
            android.graphics.drawable.Drawable image = button.getContext().getDrawable(icon);
            int size = (int) (40 * button.getResources().getDisplayMetrics().density);
            image.setBounds(0, 0, size, size);
            button.setCompoundDrawables(null, image, null, null);
            button.setSelected(inside == (id == R.id.inside));
            button.setOnClickListener(v -> circulate(id == R.id.inside));
        }
    }

    private void adjust(int delta) {
        if (off) return;
        temperature = Math.max(16, Math.min(32, temperature + delta));
        showTemperature();
    }

    private void showTemperature() {
        timer.removeCallbacksAndMessages(null);
        cabin.setVisibility(View.GONE);
        title.setText(off ? "" : "车内温度   ·   AUTO   ·   " + (inside ? "内循环" : "外循环"));
        value.setTextSize(off ? 30 : 88);
        value.setText(off ? "空调系统已关闭" : temperature + "°C");
        value.setVisibility(View.VISIBLE);
    }

    private void circulate(boolean internal) {
        if (off) return;
        timer.removeCallbacksAndMessages(null);
        inside = internal;
        local.findViewById(R.id.inside).setSelected(inside);
        local.findViewById(R.id.outside).setSelected(!inside);
        if (panel != null) {
            panel.findViewById(R.id.inside).setSelected(inside);
            panel.findViewById(R.id.outside).setSelected(!inside);
        }
        title.setText(inside ? "内循环" : "外循环");
        value.setVisibility(View.GONE);
        cabin.start(inside);
        timer.postDelayed(this::showTemperature, 2000);
    }

    @Override protected void onStart() {
        super.onStart();
        displays.registerDisplayListener(this, null);
        syncDisplay();
    }

    private void syncDisplay() {
        for (Display d : displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.getDisplayId() == getWindowManager().getDefaultDisplay().getDisplayId()) continue;
            if (panel != null && panel.isShowing() && panel.getDisplay().getDisplayId() == d.getDisplayId()) return;
            dismissPanel();
            Presentation next = new Presentation(this, d, R.style.CabinTheme);
            View keys = View.inflate(next.getContext(), R.layout.controls, null);
            controls(keys);
            next.setContentView(keys);
            try {
                next.show();
                panel = next;
                local.setVisibility(View.GONE);
                return;
            } catch (WindowManager.InvalidDisplayException | SecurityException e) {
                android.util.Log.w("Climate", "Display unavailable", e);
            }
        }
        dismissPanel();
        local.setVisibility(View.VISIBLE);
    }

    private void dismissPanel() {
        if (panel != null) panel.dismiss();
        panel = null;
    }

    @Override public void onDisplayAdded(int id) { syncDisplay(); }
    @Override public void onDisplayChanged(int id) { syncDisplay(); }
    @Override public void onDisplayRemoved(int id) { syncDisplay(); }

    @Override protected void onStop() {
        displays.unregisterDisplayListener(this);
        dismissPanel();
        timer.removeCallbacksAndMessages(null);
        if (off) finish();
        else showTemperature();
        super.onStop();
    }
}
