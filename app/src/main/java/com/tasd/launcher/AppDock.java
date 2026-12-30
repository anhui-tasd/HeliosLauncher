package com.tasd.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Installed-app picker, persistent shortcut slots and display-specific launching.
 */
final class AppDock {
    interface Picked {
        void onPick(ComponentName name);
    }

    private final Activity activity;
    private final LinearLayout dock;
    private final PackageManager pm;
    private final SharedPreferences preferences;

    AppDock(Activity activity, LinearLayout dock) {
        this.activity = activity;
        this.dock = dock;
        pm = activity.getPackageManager();
        preferences = activity.getSharedPreferences("launcher", Activity.MODE_PRIVATE);
    }

    private ComponentName saved(String key) {
        return ComponentName.unflattenFromString(preferences.getString(key, ""));
    }

    private void save(String key, ComponentName component) {
        preferences.edit().putString(key, component.flattenToString()).apply();
    }

    private Intent launchIntent(ComponentName name) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private static final String VEHICLE = "com.tasd.vehicle";

    private static final String MEDIA = "com.tasd.media";
    private static final String WEATHER = "com.tasd.weather";

    void openVehicle() {
        openApp(VEHICLE, "车辆信息");
    }

    void openWeather() {
        openApp(WEATHER, "天气");
    }

    private void openApp(String packageName, String label) {
        Intent intent = pm.getLaunchIntentForPackage(packageName);
        if (intent == null) {
            toast("请先安装" + label + "应用");
            return;
        }
        start(intent, Display.DEFAULT_DISPLAY);
    }

    void render() {
        dock.removeAllViews();
        List<ComponentName> defaults = new ArrayList<>();
        for (String pkg : new String[]{VEHICLE, WEATHER, MEDIA, "com.tasd.climate"}) {
            Intent intent = pm.getLaunchIntentForPackage(pkg);
            if (intent != null) defaults.add(intent.getComponent());
        }
        for (int i = 0; i < 5; i++) defaults.remove(saved("slot_" + i));
        for (int i = 0; i < 5; i++) {
            String key = "slot_" + i;
            ComponentName bound = saved(key);
            ComponentName name = bound == null && !defaults.isEmpty() ? defaults.remove(0) : bound;
            ResolveInfo info = name == null ? null : pm.resolveActivity(launchIntent(name), 0);
            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            item.setBackgroundResource(android.R.color.transparent);
            ImageView icon = new ImageView(activity);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
            if (info == null) icon.setImageResource(R.drawable.launcher_plus);
            else icon.setImageDrawable(info.loadIcon(pm));
            TextView label = new TextView(activity);
            label.setTextColor(Color.parseColor("#16384B"));
            label.setTextSize(11);
            label.setSingleLine(true);
            label.setGravity(Gravity.CENTER);
            label.setText(info == null ? "添加应用" : info.loadLabel(pm));
            item.addView(icon);
            item.addView(label);
            item.setContentDescription(label.getText());
            item.setOnClickListener(v -> {
                if (info == null) pickSlot(key);
                else if (VEHICLE.equals(name.getPackageName())) openVehicle();
                else if (WEATHER.equals(name.getPackageName())) openWeather();
                else launch(name, false);
            });
            if (info != null) item.setOnLongClickListener(v -> {
                new AlertDialog.Builder(activity, R.style.LauncherDialog).setItems(new String[]{"替换其他App", "副屏启动"},
                        (dialog, position) -> {
                            if (position == 0) pickSlot(key);
                            else launch(name, true);
                        }).show();
                return true;
            });
            dock.addView(item);
        }
    }

    private void pickSlot(String key) {
        chooseApp("选择应用", name -> {
            save(key, name);
            render();
        });
    }

    void openBoundApp(String key, String title) {
        ComponentName name = saved(key);
        if (name != null && pm.resolveActivity(launchIntent(name), 0) != null) {
            launch(name, false);
        } else {
            if ("media_app".equals(key) && openPackage(MEDIA)) return;
            chooseApp(title, selected -> {
                save(key, selected);
                launch(selected, false);
            });
        }
    }

    boolean openPackage(String packageName) {
        Intent intent = pm.getLaunchIntentForPackage(packageName);
        if (intent == null) return false;
        return start(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Display.DEFAULT_DISPLAY);
    }

    private void chooseApp(String title, Picked listener) {
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = new ArrayList<>(pm.queryIntentActivities(query, 0));
        apps.removeIf(info -> activity.getPackageName().equals(info.activityInfo.packageName));
        apps.sort(new ResolveInfo.DisplayNameComparator(pm));
        if (apps.isEmpty()) {
            toast("没有可启动的应用");
            return;
        }
        ArrayAdapter<ResolveInfo> adapter = new ArrayAdapter<ResolveInfo>(activity, android.R.layout.activity_list_item, apps) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView == null ? activity.getLayoutInflater()
                        .inflate(android.R.layout.activity_list_item, parent, false) : convertView;
                ResolveInfo info = getItem(position);
                row.setBackgroundResource(R.drawable.cabin_control);
                TextView label = row.findViewById(android.R.id.text1);
                label.setTextColor(activity.getColor(R.color.ink));
                label.setText(info.loadLabel(pm));
                ((ImageView) row.findViewById(android.R.id.icon)).setImageDrawable(info.loadIcon(pm));
                return row;
            }
        };
        new AlertDialog.Builder(activity, R.style.LauncherDialog).setTitle(title).setAdapter(adapter, (dialog, position) -> {
            ResolveInfo info = adapter.getItem(position);
            listener.onPick(new ComponentName(info.activityInfo.packageName, info.activityInfo.name));
        }).setNegativeButton("取消", null).show();
    }

    private void launch(ComponentName name, boolean secondary) {
        Intent intent = launchIntent(name);
        if (!secondary) {
            start(intent, Display.DEFAULT_DISPLAY);
            return;
        }
        if (!pm.hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)) {
            toast("当前设备不支持副屏启动");
            return;
        }
        DisplayManager manager = activity.getSystemService(DisplayManager.class);
        ActivityManager am = activity.getSystemService(ActivityManager.class);
        for (Display display : manager.getDisplays()) {
            int id = display.getDisplayId();
            if (id != Display.DEFAULT_DISPLAY && display.isValid()
                    && am.isActivityStartAllowedOnDisplay(activity, id, intent)) {
                start(intent, id);
                return;
            }
        }
        toast("未找到可启动应用的副屏");
    }

    private boolean start(Intent intent, int displayId) {
        try {
            activity.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle());
            return true;
        } catch (RuntimeException ex) {
            toast("无法在指定屏幕启动该应用");
            return false;
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }
}
