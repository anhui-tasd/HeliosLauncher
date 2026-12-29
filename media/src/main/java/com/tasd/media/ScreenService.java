package com.tasd.media;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;
import com.tasd.media.VideoActivity.Clip;
import java.util.ArrayList;
import java.util.List;

public class ScreenService extends Service {
    static final String STOPPED = "com.tasd.media.STOPPED";
    static boolean active;
    private Playback playback;
    private int request;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent.getData() == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("video", "副屏播放", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, ScreenService.class), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "video")
                .setSmallIcon(R.drawable.video_icon).setContentTitle("副屏播放")
                .addAction(new Notification.Action.Builder(null, "停止播放", stop).build()).build());
        active = true;
        request = id;
        if (playback != null) playback.close();
        playback = null;
        Clip clip = new Clip(intent.getData(), intent.getStringExtra("name"));
        new Thread(() -> {
            List<Clip> items = new ArrayList<>();
            try {
                items.addAll(VideoActivity.videos(this));
            } catch (RuntimeException ignored) {
                // A document URI may be readable without library access.
            }
            if (items.stream().noneMatch(item -> item.uri.equals(clip.uri))) items.add(clip);
            getMainExecutor().execute(() -> {
                if (request != id) return;
                playback = new Playback(this, items, this::stopSelf);
                playback.start(clip);
            });
        }).start();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        request = 0;
        active = false;
        if (playback != null) playback.close();
        sendBroadcast(new Intent(STOPPED).setPackage(getPackageName()));
        super.onDestroy();
    }
}
