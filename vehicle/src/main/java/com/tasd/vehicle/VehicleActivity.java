package com.tasd.vehicle;

import android.app.Activity;
import android.app.Dialog;
import android.app.Presentation;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.tasd.vehicle.VehicleData.*;

public final class VehicleActivity extends Activity {
    private static final int INK = 0xff143449, MUTED = 0xff476778, BLUE = 0xff086c81,
            PAPER = 0xffffffff;
    private VehicleData data = new VehicleData();
    private LinearLayout menu, specs, history;
    private TextView status, start, advice;
    private Dialog panel;
    private boolean scanning;
    private int section;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(R.layout.activity_vehicle);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        status = findViewById(R.id.status);
        status.setText(data.status);
        menu = findViewById(R.id.menu);
        specs = findViewById(R.id.specs);
        history = findViewById(R.id.history);
        start = findViewById(R.id.start);
        advice = findViewById(R.id.advice);
        start.setOnClickListener(v -> {
            if (scanning) closePanel();
            else load(true);
        });
        advice.setOnClickListener(v -> show(latest(), true));
        for (int i = 0; i < SECTIONS.length; i++) {
            int target = i;
            menu.addView(button(this, SECTIONS[i], v -> select(target)));
        }
        select(0);
        load(false);
    }

    private JSONObject latest() {
        return data.records.isEmpty() ? null : data.records.get(0);
    }

    private void load(boolean scan) {
        scanning = scan;
        start.setEnabled(scan);
        advice.setEnabled(false);
        if (scan) {
            start.setText(R.string.cancel);
            show(null, false);
        }
        Dialog target = panel;
        new Thread(() -> {
            long started = android.os.SystemClock.elapsedRealtime();
            VehicleData loaded = VehicleData.load();
            if (scan && loaded.records.isEmpty())
                android.os.SystemClock.sleep(Math.max(0, 1100 - (android.os.SystemClock.elapsedRealtime() - started)));
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (scan && (panel != target || !target.isShowing())) return;
                if (scan && loaded.records.isEmpty()) {
                    if (loaded.car.optLong("carId") == data.car.optLong("carId"))
                        loaded.records.addAll(data.records);
                    if (loaded.records.isEmpty() || loaded.records.get(0).optBoolean("local"))
                        loaded.addLocalReading();
                }
                data = loaded;
                status.setText(data.status);
                select(section);
                refresh();
                resetControls();
                if (scan) show(latest(), false);
            });
        }).start();
    }

    private void select(int index) {
        section = index;
        for (int i = 0; i < menu.getChildCount(); i++) {
            TextView tab = (TextView) menu.getChildAt(i);
            tab.setTextColor(i == index ? PAPER : MUTED);
            tab.setBackgroundTintList(ColorStateList.valueOf(i == index ? BLUE : PAPER));
        }
        specs.removeAllViews();
        ((ScrollView) specs.getParent()).scrollTo(0, 0);
        specs.addView(label(this, SECTIONS[index], 18, INK));
        for (String[] field : FIELDS[index]) {
            View row = getLayoutInflater().inflate(R.layout.vehicle_field, specs, false);
            TextView name = row.findViewById(android.R.id.text1);
            TextView value = row.findViewById(android.R.id.text2);
            name.setText(field[1]);
            String raw = data.car.isNull(field[0]) ? "" : data.car.optString(field[0]).trim();
            if (raw.isEmpty() || "null".equalsIgnoreCase(raw)) raw = field[3];
            value.setText((raw + " " + field[2]).trim());
            specs.addView(row);
        }
    }

    private void refresh() {
        history.removeAllViews();
        if (data.records.isEmpty()) history.addView(label(this, data.emptyMessage, 13, MUTED));
        for (JSONObject row : data.records) {
            StringBuilder values = new StringBuilder();
            for (String key : KEYS) values.append("  ").append(row.optString(key, "—"));
            TextView item = label(this, time(row) + "\n" + values, 12, BLUE);
            item.setOnClickListener(v -> show(row, false));
            history.addView(item);
        }
    }

    private void resetControls() {
        scanning = false;
        start.setText(R.string.scan);
        start.setEnabled(true);
        advice.setEnabled(true);
    }

    private void closePanel() {
        if (scanning) resetControls();
        if (panel != null) panel.dismiss();
        panel = null;
    }

    @Override protected void onStop() {
        closePanel();
        super.onStop();
    }

    private Dialog createPanel() {
        Display[] screens = getSystemService(DisplayManager.class)
                .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        for (Display screen : screens) {
            try {
                Presentation p = new Presentation(this, screen);
                p.show();
                return p;
            } catch (WindowManager.InvalidDisplayException ignored) {
                // Another display or the local preview can still be used.
            }
        }
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
        dialog.show();
        return dialog;
    }

    private void show(JSONObject row, boolean tips) {
        if (scanning && row != null) return;
        if (panel == null) {
            panel = createPanel();
            panel.setOnDismissListener(d -> {
                if (panel == d) closePanel();
            });
        }
        Context c = panel.getContext();
        panel.setContentView(R.layout.pressure_panel);
        TextView title = panel.findViewById(R.id.title);
        title.setText(tips ? R.string.advice : R.string.check);
        panel.findViewById(R.id.close).setOnClickListener(v -> closePanel());
        panel.findViewById(R.id.confirm).setOnClickListener(v -> closePanel());
        panel.findViewById(R.id.confirm).setVisibility(tips ? View.VISIBLE : View.GONE);
        LinearLayout body = panel.findViewById(R.id.body);
        if (row != null) body.addView(label(c, "记录时间  " + time(row), 14, MUTED));
        if (row != null && row.optBoolean("local"))
            body.addView(label(c, "保养请以冷胎实测和车辆标牌为准", 13, MUTED));
        if (tips) {
            if (row == null) body.addView(label(c, data.emptyMessage, 15, BLUE));
            else for (int i = 0; i < 4; i++) body.addView(label(c, reading(row, i)
                    + "   " + data.advice(row, i), 15, BLUE));
            body.addView(label(c, "日常保养", 18, INK));
            body.addView(label(c, "定期检查冷胎气压，以车辆标牌为准。检查胎面磨损和裂纹。\n"
                    + "定期检查车轮定位与动平衡，清洁胎纹中的杂物。\n避免碰撞路缘和不必要的急刹车。", 15, MUTED));
        } else {
            ImageView car = new ImageView(c);
            car.setImageResource(R.drawable.vehicle);
            car.setContentDescription("车辆");
            LinearLayout wheels = new LinearLayout(c);
            wheels.setGravity(Gravity.CENTER_VERTICAL);
            if (row != null) wheels.addView(side(c, row, 0));
            int size = Math.round(104 * c.getResources().getDisplayMetrics().density);
            wheels.addView(car, size, size);
            if (row != null) wheels.addView(side(c, row, 1));
            body.addView(wheels, WRAP_CONTENT, WRAP_CONTENT);
            if (row == null) body.addView(label(c, scanning ? "Loading..." : data.emptyMessage, 20, BLUE));
            if (!scanning) body.addView(button(c, "查看保养建议  ›", v -> show(row, true)));
        }
    }

    private String reading(JSONObject row, int i) {
        return WHEELS[i] + "  " + (row.isNull(KEYS[i]) ? "—" : row.optString(KEYS[i]) + " bar");
    }

    private TextView side(Context c, JSONObject row, int i) {
        return label(c, reading(row, i) + "\n\n" + reading(row, i + 2), 17, INK);
    }

    private TextView label(Context c, String text, int size, int color) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        if (size >= 18) view.setTypeface(Typeface.DEFAULT_BOLD);
        int pad = Math.round(6 * c.getResources().getDisplayMetrics().density);
        view.setPadding(pad, pad, pad, pad);
        return view;
    }

    private TextView button(Context c, String text, View.OnClickListener click) {
        TextView view = label(c, text, 14, PAPER);
        view.setBackgroundResource(R.drawable.card);
        view.setBackgroundTintList(ColorStateList.valueOf(BLUE));
        view.setGravity(Gravity.CENTER);
        float density = c.getResources().getDisplayMetrics().density;
        view.setMinHeight(Math.round(44 * density));
        view.setMinWidth(Math.round(78 * density));
        view.setOnClickListener(click);
        return view;
    }
}
