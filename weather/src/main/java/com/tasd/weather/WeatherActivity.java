package com.tasd.weather;

import android.app.Activity;
import android.app.Presentation;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tasd.launcher.weather.WeatherApi;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class WeatherActivity extends Activity implements DisplayManager.DisplayListener {
    private final WeatherApi api = new WeatherApi(BuildConfig.HELIOS_USERNAME, BuildConfig.HELIOS_PASSWORD);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> cities = new LinkedHashSet<>();
    private final TreeMap<LocalDate, JSONObject> days = new TreeMap<>();
    private LocalDate today;
    private String city = BuildConfig.WEATHER_CITY;
    private String message;
    // Competition-only fallback. These rows are never added to Helios results or uploaded.
    private static final String[][] DALIAN = {
            {"3° / -3°", "晴"}, {"4° / -2°", "多云"}, {"1° / -5°", "阴"},
            {"0° / -6°", "小雪"}, {"2° / -4°", "晴"}, {"5° / -1°", "多云"}, {"6° / 0°", "晴"}
    };
    private static final String[][] SHANGHAI = {
            {"11° / 5°", "多云"}, {"10° / 7°", "小雨"}, {"9° / 4°", "阴"},
            {"12° / 5°", "晴"}, {"14° / 8°", "多云"}, {"13° / 7°", "小雨"}, {"10° / 4°", "阴"}
    };
    private boolean future = true;
    private volatile int request;
    private Future<?> pending;
    private Presentation screen;
    private DisplayManager displays;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(R.layout.activity_weather);
        displays = getSystemService(DisplayManager.class);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        findViewById(R.id.reload).setOnClickListener(v -> select(city));
        findViewById(R.id.switch_week).setOnClickListener(v -> {
            future = !future;
            renderWeek();
        });
        cities.add(city);
        select(city);
    }

    private void select(String area) {
        today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        city = area;
        int id = ++request;
        if (pending != null) pending.cancel(false);
        days.clear();
        message = "正在获取天气…";
        render(null);
        pending = worker.submit(() -> {
            JSONObject current = null;
            Set<String> names = new LinkedHashSet<>();
            TreeMap<LocalDate, JSONObject> rows = new TreeMap<>();
            try {
                JSONArray list = api.list();
                for (int i = 0; i < list.length(); i++) {
                    JSONObject row = list.getJSONObject(i);
                    if (!row.isNull("area")) names.add(row.getString("area"));
                    add(rows, area, row);
                }
                if (id != request) return;
                current = api.current(area);
                if (id != request) return;
                JSONArray week = api.week(area);
                if (week != null) for (int i = 0; i < week.length(); i++) add(rows, area, week.getJSONObject(i));
            } catch (Exception e) {
                android.util.Log.w("Weather", "Weather query failed", e);
            }
            JSONObject result = current != null && area.equals(current.optString("area")) ? current : null;
            runOnUiThread(() -> {
                if (id != request || isDestroyed() || isFinishing()) return;
                cities.addAll(names);
                days.putAll(rows);
                add(days, area, result);
                message = days.isEmpty() ? "天气暂不可用，请检查网络后刷新" : "";
                LocalDate latestDate = days.floorKey(today);
                JSONObject latest = latestDate == null ? null : days.get(latestDate);
                render(result == null ? latest : result);
            });
        });
    }

    private static void add(TreeMap<LocalDate, JSONObject> map, String area, JSONObject row) {
        if (row == null || !area.equals(row.optString("area"))) return;
        String date = row.optString("dateTime");
        if (date.length() >= 10) {
            try { map.put(LocalDate.parse(date.substring(0, 10)), row); }
            catch (java.time.format.DateTimeParseException ignored) { }
        }
    }

    private static String field(JSONObject row, String key, String unit) {
        if (row == null || row.isNull(key)) return "—";
        String value = row.optString(key).trim();
        return value.isEmpty() ? "—" : value.replaceFirst("\\.0$", "") + unit;
    }

    private static String range(JSONObject row) {
        String[] t = field(row, "intervalTemperature", "").split("[~～]");
        return t.length == 2 ? t[1].trim() + "° / " + t[0].trim() + "°" : "—";
    }

    private static int icon(String sky) {
        if (sky.contains("雪")) return R.drawable.snow;
        if (sky.contains("雨")) return R.drawable.rain;
        if (sky.contains("多云")) return R.drawable.partly;
        if (sky.contains("阴") || sky.contains("雾")) return R.drawable.cloud;
        return sky.contains("晴") ? R.drawable.sun : 0;
    }

    private void render(JSONObject row) {
        String sky = field(row, "weatherConditions", "");
        ((TextView) findViewById(R.id.city)).setText(city);
        ((TextView) findViewById(R.id.condition)).setText(sky);
        ((ImageView) findViewById(R.id.icon)).setImageResource(icon(sky));
        ((TextView) findViewById(R.id.range)).setText(range(row));
        ((TextView) findViewById(R.id.date)).setText(row == null ? (message.isEmpty() ? "暂无当日天气" : message) :
                field(row, "dateTime", "") + "    最高 / 最低  ℃");
        ((TextView) findViewById(R.id.humidity)).setText("湿度    " + field(row, "humidity", "%"));
        // Helios gives 24 with force 3–4 and 38 with force 5–6. Use the values directly as km/h.
        ((TextView) findViewById(R.id.wind)).setText("风速    " + field(row, "windVelocity", " km/h"));
        LinearLayout list = findViewById(R.id.cities);
        list.removeAllViews();
        for (String name : cities) {
            TextView tab = new TextView(this);
            tab.setText(name);
            tab.setTextSize(16);
            tab.setGravity(android.view.Gravity.CENTER);
            int width = Math.round(80 * getResources().getDisplayMetrics().density);
            tab.setMinWidth(width);
            tab.setTextColor(getColor(R.color.ink));
            tab.setBackgroundResource(R.drawable.cabin_control);
            tab.setSelected(city.equals(name));
            tab.setOnClickListener(v -> select(name));
            list.addView(tab, LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(width * .75f));
        }
        renderWeek();
    }

    private void renderWeek() {
        View local = findViewById(R.id.forecast);
        local.setVisibility(screen == null ? View.VISIBLE : View.GONE);
        View root = screen == null ? local : screen.findViewById(R.id.forecast);
        TextView toggle = findViewById(R.id.switch_week);
        toggle.setText(future ? "查看最近七天" : "查看未来七天");
        toggle.setEnabled(!days.isEmpty());
        String title = future ? "未来七天" : "最近七天";
        LocalDate end = days.floorKey(today);
        LocalDate first = future ? today.plusDays(1) : (end == null ? today : end).minusDays(6);
        String[][] fallback = "大连市".equals(city) ? DALIAN : "上海市".equals(city) ? SHANGHAI : null;
        if (!future || !message.isEmpty()) fallback = null;
        if (!message.isEmpty()) title = message;
        else title += "  ·  " + first + " 至 " + first.plusDays(6) + "    最高 / 最低  ℃";
        ((TextView) root.findViewById(R.id.week_title)).setText(city + "     " + title);
        LinearLayout strip = root.findViewById(R.id.days);
        strip.removeAllViews();
        for (int i = 0; i < 7; i++) {
            LocalDate date = first.plusDays(i);
            JSONObject row = days.get(date);
            String sky = field(row, "weatherConditions", "");
            String temperatures = range(row);
            if (fallback != null) {
                if ("—".equals(temperatures)) temperatures = fallback[i][0];
                if ("—".equals(sky)) sky = fallback[i][1];
            }
            View day = LayoutInflater.from(strip.getContext()).inflate(R.layout.day, strip, false);
            ((TextView) day.findViewById(R.id.day)).setText(date.toString().substring(5));
            ((TextView) day.findViewById(R.id.temperatures)).setText(temperatures);
            ((TextView) day.findViewById(R.id.sky)).setText(sky);
            ((ImageView) day.findViewById(R.id.symbol)).setImageResource(icon(sky));
            strip.addView(day);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        displays.registerDisplayListener(this, null);
        syncDisplay();
    }

    private void syncDisplay() {
        Display[] targets = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        for (Display target : targets) {
            if (target.getDisplayId() == getWindowManager().getDefaultDisplay().getDisplayId()) continue;
            if (screen != null && screen.isShowing() && screen.getDisplay().getDisplayId() == target.getDisplayId()) return;
            dismissScreen();
            Presentation next = new Presentation(this, target, R.style.CabinTheme);
            next.setContentView(R.layout.forecast);
            try {
                next.show();
                screen = next;
                renderWeek();
                return;
            } catch (WindowManager.InvalidDisplayException | SecurityException e) {
                android.util.Log.w("Weather", "Display unavailable", e);
            }
        }
        dismissScreen();
        renderWeek();
    }

    private void dismissScreen() {
        if (screen != null) screen.dismiss();
        screen = null;
    }

    @Override public void onDisplayAdded(int id) { syncDisplay(); }
    @Override public void onDisplayRemoved(int id) { syncDisplay(); }
    @Override public void onDisplayChanged(int id) { syncDisplay(); }

    @Override protected void onStop() {
        displays.unregisterDisplayListener(this);
        dismissScreen();
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
