package com.tasd.launcher;

import android.app.Presentation;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.icu.util.Calendar;
import android.icu.util.ChineseCalendar;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AppDock dock;
    private MediaController media;
    private boolean weatherLoading;
    private long weatherId;
    private Bitmap artwork;
    private String weatherInfo = "";
    private Presentation presentation;
    private View detail;
    private int selectedCard;
    private final Runnable update = new Runnable() {
        @Override
        public void run() {
            updateClock();
            updateMedia();
            renderDetail();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemBars();
        setContentView(R.layout.activity_launcher);
        dock = new AppDock(this, findViewById(R.id.dock));
        findViewById(R.id.album_cover).setOnClickListener(v -> {
            if (media == null || !dock.openPackage(media.getPackageName()))
                dock.openBoundApp("media_app", "选择音视频 App");
        });
        findViewById(R.id.previous).setOnClickListener(v -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        findViewById(R.id.toggle_play).setOnClickListener(v -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        findViewById(R.id.next).setOnClickListener(v -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT));
        for (int id : new int[]{R.id.media_card, R.id.weather_card, R.id.clock_card, R.id.car_card}) {
            findViewById(id).setOnClickListener(v -> showCard(v.getId()));
        }
        findViewById(R.id.close_detail).setOnClickListener(v -> closeDetail());
        findViewById(R.id.open_car).setOnClickListener(v -> openCar());
        findViewById(R.id.car_card).setOnLongClickListener(v -> {
            openCar();
            return true;
        });
        findViewById(R.id.media_access).setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        findViewById(R.id.set_home).setOnClickListener(v -> requestHomeRole());
        showData();
        text(R.id.weather_city, BuildConfig.WEATHER_CITY);
        text(R.id.weather_summary, "正在获取天气");
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onResume() {
        super.onResume();
        dock.render();
        handler.removeCallbacks(update);
        handler.post(update);
        loadWeather(false);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(update);
        super.onPause();
    }

    private void requestHomeRole() {
        RoleManager manager = getSystemService(RoleManager.class);
        if (manager.isRoleAvailable(RoleManager.ROLE_HOME) && !manager.isRoleHeld(RoleManager.ROLE_HOME))
            startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), 1);
    }

    private void openCar() {
        dock.openBoundApp("car_app", "选择汽车信息 App");
    }

    @Override
    protected void onStop() {
        closeDetail();
        super.onStop();
    }

    private void closeDetail() {
        detail = null;
        if (presentation != null) presentation.dismiss();
        presentation = null;
        findViewById(R.id.detail_panel).setVisibility(View.GONE);
        findViewById(R.id.welcome_panel).setVisibility(View.VISIBLE);
    }

    private void showCard(int id) {
        selectedCard = id;
        if (id == R.id.weather_card) loadWeather(true);
        if (presentation == null) {
            Display[] screens = getSystemService(DisplayManager.class)
                    .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
            if (screens.length > 0) {
                closeDetail();
                Presentation screen = new Presentation(this, screens[0]);
                screen.setContentView(R.layout.card_detail);
                screen.findViewById(R.id.close_detail).setVisibility(View.GONE);
                screen.setOnDismissListener(dialog -> {
                    if (presentation == dialog) closeDetail();
                });
                try {
                    screen.show();
                    presentation = screen;
                    detail = screen.findViewById(R.id.detail_panel);
                } catch (WindowManager.InvalidDisplayException ignored) {
                    // Display disconnected between discovery and show().
                }
            }
        }
        if (presentation == null) {
            detail = findViewById(R.id.detail_panel);
            detail.setVisibility(View.VISIBLE);
            findViewById(R.id.welcome_panel).setVisibility(View.GONE);
        }
        detail.scrollTo(0, 0);
        renderDetail();
    }

    private CharSequence label(int id) {
        return ((TextView) findViewById(id)).getText();
    }

    private void renderDetail() {
        if (detail == null) return;
        ImageView image = detail.findViewById(R.id.detail_image);
        TextView title = detail.findViewById(R.id.detail_title);
        TextView info = detail.findViewById(R.id.detail_info);
        image.setVisibility(selectedCard == R.id.clock_card ? View.GONE : View.VISIBLE);
        detail.findViewById(R.id.open_car).setVisibility(
                selectedCard == R.id.car_card && presentation == null ? View.VISIBLE : View.GONE);
        if (selectedCard == R.id.media_card) {
            if (artwork != null) image.setImageBitmap(artwork);
            else image.setImageResource(R.drawable.launcher_music);
            title.setText(label(R.id.media_title));
            info.setText(label(R.id.media_artist));
        } else if (selectedCard == R.id.weather_card) {
            image.setImageResource(R.drawable.launcher_sun);
            title.setText(label(R.id.weather_summary));
            info.setText(weatherInfo);
        } else if (selectedCard == R.id.clock_card) {
            title.setText(label(R.id.clock));
            info.setText(label(R.id.date) + "\n" + label(R.id.lunar));
        } else {
            image.setImageResource(R.drawable.launcher_car);
            title.setText("汽车信息");
            info.setText(label(R.id.car_mileage) + "\n" + label(R.id.car_temperature));
        }
    }

    private void showData() {
        text(R.id.car_mileage, "行驶 " + LauncherData.MILEAGE + " km · 出行 " + LauncherData.TRIPS + " 次");
        text(R.id.car_temperature, "车内 " + LauncherData.INSIDE + "℃ · 车外 " + LauncherData.OUTSIDE + "℃");
    }

    private void loadWeather(boolean detail) {
        if (weatherLoading) return;
        weatherLoading = true;
        long id = weatherId;
        new Thread(() -> {
            try {
                JSONObject data = detail && id > 0 ? WeatherApi.detail(id) : WeatherApi.current();
                runOnUiThread(() -> {
                    weatherLoading = false;
                    if (!isDestroyed()) showWeatherData(data);
                });
            } catch (Exception e) {
                android.util.Log.w("HeliosApi", "Weather request failed", e);
                runOnUiThread(() -> {
                    weatherLoading = false;
                    if (!isDestroyed() && weatherId == 0) {
                        text(R.id.weather_summary, "天气暂不可用");
                        weatherInfo = "请检查网络或天气服务";
                        renderDetail();
                    }
                });
            }
        }).start();
    }

    private void showWeatherData(JSONObject data) {
        weatherId = data.optLong("weatherId");
        String summary = data.optString("currentTemperature", "--") + "℃  "
                + data.optString("weatherConditions", "");
        text(R.id.weather_summary, summary);
        text(R.id.weather_city, data.optString("area", BuildConfig.WEATHER_CITY));
        weatherInfo = data.optString("area") + "  " + data.optString("dateTime")
                + "\n气温 " + data.optString("intervalTemperature") + "℃"
                + " · 湿度 " + data.optString("humidity") + "%"
                + "\n" + data.optString("descriptionOfTheCurrentWindDirection")
                + "\n" + data.optString("weatherDescription");
        renderDetail();
    }

    private void updateClock() {
        Date now = new Date();
        text(R.id.clock, new SimpleDateFormat("HH:mm", Locale.CHINA).format(now));
        text(R.id.date, new SimpleDateFormat("yyyy年MM月dd日 EEEE", Locale.CHINA).format(now));
        ChineseCalendar lunar = new ChineseCalendar(now);
        String[] months = {"正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊"};
        String[] days = {"初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
                "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
                "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"};
        text(R.id.lunar, "农历 " + (lunar.get(Calendar.IS_LEAP_MONTH) == 1 ? "闰" : "")
                + months[lunar.get(Calendar.MONTH)] + "月" + days[lunar.get(Calendar.DAY_OF_MONTH) - 1]);
    }

    private void updateMedia() {
        media = null;
        try {
            MediaSessionManager manager = getSystemService(MediaSessionManager.class);
            List<MediaController> sessions = manager.getActiveSessions(new ComponentName(this, MediaAccessService.class));
            if (!sessions.isEmpty()) {
                media = sessions.get(0);
                for (MediaController controller : sessions) {
                    PlaybackState state = controller.getPlaybackState();
                    if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                        media = controller;
                        break;
                    }
                }
            }
        } catch (SecurityException ignored) { /* Permission is optional; media keys still work. */ }

        MediaMetadata data = media == null ? null : media.getMetadata();
        text(R.id.media_title, data == null ? "暂无播放" : value(java.util.Objects.toString(data.getDescription().getTitle(), ""), "正在播放"));
        text(R.id.media_artist, data == null ? "音视频" : value(data.getString(MediaMetadata.METADATA_KEY_ARTIST), "音视频"));
        ImageView cover = findViewById(R.id.album_cover);
        Bitmap art = data == null ? null : data.getDescription().getIconBitmap();
        artwork = art;
        if (art != null) cover.setImageBitmap(art);
        else cover.setImageResource(R.drawable.launcher_music);
        boolean playing = isPlaying();
        ImageButton toggle = findViewById(R.id.toggle_play);
        toggle.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        toggle.setContentDescription(playing ? "暂停" : "播放");
    }

    private boolean isPlaying() {
        PlaybackState state = media == null ? null : media.getPlaybackState();
        return state != null && state.getState() == PlaybackState.STATE_PLAYING;
    }

    private void mediaKey(int key) {
        if (media != null) {
            MediaController.TransportControls controls = media.getTransportControls();
            if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) controls.skipToPrevious();
            else if (key == KeyEvent.KEYCODE_MEDIA_NEXT) controls.skipToNext();
            else if (isPlaying()) controls.pause();
            else controls.play();
        } else {
            AudioManager audio = getSystemService(AudioManager.class);
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        }
    }

    private void text(int id, String value) {
        ((TextView) findViewById(id)).setText(value);
    }

    private String value(String value, String fallback) {
        return value == null || value.isEmpty() ? fallback : value;
    }
}
