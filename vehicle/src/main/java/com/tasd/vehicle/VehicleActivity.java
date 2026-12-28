package com.tasd.vehicle;

import android.app.Activity;
import android.app.Dialog;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.tasd.vehicle.VehicleData.*;

public final class VehicleActivity extends Activity {
    private static final int INK = 0xff143449, MUTED = 0xff476778, BLUE = 0xff086c81,
            PAPER = 0xffffffff, BG = 0xffeaf2f6;
    private int requestId;
    private final List<JSONObject> records = new ArrayList<>();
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
        LinearLayout root = box(this, false);
        root.setBackgroundColor(BG);
        pad(root, 12, 10);
        LinearLayout top = box(this, true);
        root.addView(top);
        top.addView(button(this, "‹  返回", v -> finish()));
        top.addView(label(this, "  车辆信息", 21, INK), weight(1));
        status = label(this, data.status, 13, MUTED);
        status.setMaxLines(1);
        top.addView(status, weight(1));
        LinearLayout content = box(this, true);
        root.addView(content, MATCH_PARENT, 0);
        ((LinearLayout.LayoutParams) content.getLayoutParams()).weight = 1;
        menu = column(content, 19);
        specs = column(content, 47);
        LinearLayout right = box(this, false);
        card(content, right, 34);
        right.addView(label(this, "胎压监测", 18, INK));
        start = button(this, "开始检测", v -> scan());
        right.addView(start);
        advice = button(this, "保养建议", v -> show(records.isEmpty() ? null : records.get(0), true));
        advice.setBackground(surface(BG));
        advice.setTextColor(BLUE);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        gap.topMargin = dp(6);
        right.addView(advice, gap);
        right.addView(label(this, "历史记录  /  bar", 13, MUTED));
        history = scroll(right);
        setContentView(root);
        select(0);
        start.setEnabled(false);
        start.setAlpha(.5f);
        new Thread(() -> {
            VehicleData loaded = VehicleData.load();
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                data = loaded;
                status.setText(data.status);
                select(section);
                refresh();
                start.setEnabled(true);
                start.setAlpha(1);
            });
        }).start();
    }

    private void select(int index) {
        section = index;
        menu.removeAllViews();
        for (int i = 0; i < SECTIONS.length; i++) {
            int target = i;
            TextView tab = button(this, SECTIONS[i], v -> select(target));
            if (i != index) {
                tab.setTextColor(MUTED);
                tab.setBackgroundColor(PAPER);
            }
            menu.addView(tab);
        }
        specs.removeAllViews();
        ((ScrollView) specs.getParent()).scrollTo(0, 0);
        specs.addView(label(this, SECTIONS[index], 18, INK));
        for (String[] field : FIELDS[index]) {
            LinearLayout row = box(this, true);
            String value = data.car.optString(field[0], "").trim();
            value = value.isEmpty() || value.equals("null") ? "—" : (value + " " + field[2]).trim();
            row.addView(label(this, field[1], 13, MUTED), weight(4));
            TextView display = label(this, value, 14, INK);
            display.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            row.addView(display, weight(6));
            row.setMinimumHeight(dp(38));
            specs.addView(row);
            View line = new View(this);
            line.setBackgroundColor(BG);
            specs.addView(line, MATCH_PARENT, dp(1));
        }
    }

    private void refresh() {
        records.clear();
        for (int i = 0; i < data.history.length(); i++) {
            JSONObject row = data.history.optJSONObject(i);
            if (row != null) records.add(row);
        }
        records.sort(Comparator.comparing(VehicleData::time).reversed());
        history.removeAllViews();
        if (records.isEmpty()) history.addView(label(this, data.emptyMessage, 13, MUTED));
        for (JSONObject row : records) {
            StringBuilder values = new StringBuilder();
            for (String key : KEYS) values.append("  ").append(row.optString(key, "—"));
            TextView item = label(this, time(row) + "\n" + values, 12, BLUE);
            pad(item, 4, 8);
            item.setOnClickListener(v -> show(row, false));
            history.addView(item);
        }
    }

    private void scan() {
        if (scanning) return;
        scanning = true;
        start.setText("取消检测");
        start.setOnClickListener(v -> closePanel());
        advice.setEnabled(false);
        show(null, false);
        int request = ++requestId;
        new Thread(() -> {
            VehicleData loaded = VehicleData.load();
            runOnUiThread(() -> {
                if (request != requestId || panel == null || !panel.isShowing()) return;
                scanning = false;
                resetControls();
                data = loaded;
                status.setText(data.status);
                select(section);
                refresh();
                show(records.isEmpty() ? null : records.get(0), false);
            });
        }).start();
    }

    private void resetControls() {
        start.setText("开始检测");
        start.setOnClickListener(v -> scan());
        advice.setEnabled(true);
    }

    private void closePanel() {
        requestId++;
        if (scanning) resetControls();
        scanning = false;
        Dialog old = panel;
        panel = null;
        if (old != null) old.dismiss();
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
        LinearLayout root = box(c, false);
        root.setBackgroundColor(BG);
        pad(root, 16, 10);
        LinearLayout header = box(c, true);
        header.addView(button(c, "×  关闭", v -> closePanel()));
        header.addView(label(c, tips ? "  保养建议" : "  胎压检测", 20, INK), weight(1));
        if (tips) header.addView(button(c, "确认", v -> closePanel()));
        root.addView(header);
        LinearLayout body = scroll(root);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        if (row != null) body.addView(label(c, "记录时间  " + time(row), 14, MUTED));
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
            car.setContentDescription("车辆示意图");
            LinearLayout wheels = box(c, true);
            if (row != null) wheels.addView(side(c, row, 0));
            int size = Math.round(104 * c.getResources().getDisplayMetrics().density);
            wheels.addView(car, size, size);
            if (row != null) wheels.addView(side(c, row, 1));
            body.addView(wheels, WRAP_CONTENT, WRAP_CONTENT);
            if (row == null) body.addView(label(c, scanning ? "Loading..." : data.emptyMessage, 20, BLUE));
            if (!scanning) body.addView(button(c, "查看保养建议  ›", v -> show(row, true)));
        }
        panel.setContentView(root);
    }

    private String reading(JSONObject row, int i) {
        return WHEELS[i] + "  " + (row.isNull(KEYS[i]) ? "—" : row.optString(KEYS[i]) + " bar");
    }

    private TextView side(Context c, JSONObject row, int i) {
        return label(c, reading(row, i) + "\n\n" + reading(row, i + 2), 17, INK);
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private void pad(View v, int x, int y) {
        float density = v.getResources().getDisplayMetrics().density;
        x = Math.round(x * density);
        y = Math.round(y * density);
        v.setPadding(x, y, x, y);
    }

    private LinearLayout box(Context c, boolean horizontal) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    private LinearLayout.LayoutParams weight(int w) {
        return new LinearLayout.LayoutParams(0, WRAP_CONTENT, w);
    }

    private GradientDrawable surface(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(color);
        return bg;
    }

    private void card(LinearLayout parent, LinearLayout child, int w) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MATCH_PARENT, w);
        params.setMargins(dp(4), dp(6), dp(4), 0);
        pad(child, 7, 6);
        child.setBackground(surface(PAPER));
        parent.addView(child, params);
    }

    private LinearLayout column(LinearLayout parent, int weight) {
        LinearLayout col = box(this, false);
        card(parent, col, weight);
        return scroll(col);
    }

    private LinearLayout scroll(LinearLayout parent) {
        Context c = parent.getContext();
        ScrollView scroller = new ScrollView(c);
        parent.addView(scroller, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout child = box(c, false);
        scroller.addView(child);
        return child;
    }

    private TextView label(Context c, String text, int size, int color) {
        TextView view = new TextView(c);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        if (size >= 18) view.setTypeface(Typeface.DEFAULT_BOLD);
        pad(view, 5, 5);
        return view;
    }

    private TextView button(Context c, String text, View.OnClickListener click) {
        TextView view = label(c, text, 14, PAPER);
        view.setBackground(surface(BLUE));
        view.setGravity(Gravity.CENTER);
        float density = c.getResources().getDisplayMetrics().density;
        view.setMinHeight(Math.round(44 * density));
        view.setMinWidth(Math.round(78 * density));
        view.setOnClickListener(click);
        return view;
    }
}
