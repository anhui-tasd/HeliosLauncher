package com.tasd.media;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

import com.tasd.media.VideoActivity.Clip;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Playback implements SeekBar.OnSeekBarChangeListener {
    private final Context owner;
    private final List<Clip> clips;
    private final Runnable exit;
    private final SharedPreferences progress;
    private final Handler handler = new Handler();
    private final List<View> screens = new ArrayList<>();
    private final List<MediaPlayer> players = new ArrayList<>();
    private Presentation secondary;
    private Clip current;
    private boolean playing, dragging, closed;
    private int duration;
    private long lastSeek, lastSave;

    Playback(Context owner, List<Clip> clips, Runnable exit) {
        this.owner = owner;
        this.clips = clips;
        this.exit = exit;
        progress = owner.getSharedPreferences("progress", Context.MODE_PRIVATE);
    }

    static Display display(Context context) {
        for (Display d : context.getSystemService(DisplayManager.class)
                .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.isValid() && d.getDisplayId() != Display.DEFAULT_DISPLAY) return d;
        }
        return null;
    }

    void start(Clip clip) {
        if (owner instanceof Activity) ((Activity) owner).setContentView(screen(owner));
        Display target = display(owner);
        if (target != null) {
            try {
                secondary = new Presentation(owner, target, android.R.style.Theme_Material_NoActionBar_Fullscreen);
                if (!(owner instanceof Activity)) {
                    secondary.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                }
                secondary.setContentView(screen(secondary.getContext()));
                secondary.setOnDismissListener(d -> { if (!closed) exit.run(); });
                secondary.show();
            } catch (WindowManager.InvalidDisplayException | WindowManager.BadTokenException | SecurityException e) {
                fail("无法打开副屏");
                return;
            }
        }
        if (screens.isEmpty()) fail("未连接副屏");
        else select(clip);
    }

    private View screen(Context context) {
        View root = View.inflate(context, R.layout.player, null);
        screens.add(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        ListView list = root.findViewById(R.id.playlist);
        list.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, clips));
        list.setOnItemClickListener((p, v, i, id) -> select(clips.get(i)));
        root.findViewById(R.id.others).setOnClickListener(v -> {
            handler.removeCallbacks(hide);
            list.setVisibility(View.VISIBLE);
        });
        root.findViewById(R.id.touch).setOnClickListener(v ->
                controls(root.findViewById(R.id.controls).getVisibility() != View.VISIBLE));
        root.findViewById(R.id.back).setOnClickListener(v -> exit.run());
        root.findViewById(R.id.rewind).setOnClickListener(v -> seek(position() - 10000));
        root.findViewById(R.id.forward).setOnClickListener(v -> seek(position() + 10000));
        root.findViewById(R.id.toggle).setOnClickListener(v -> {
            if (duration == 0 || !attached()) return;
            playing = !playing;
            for (MediaPlayer player : players) {
                if (playing) player.start();
                else player.pause();
            }
            save();
            controls(true);
        });
        ((SeekBar) root.findViewById(R.id.seek)).setOnSeekBarChangeListener(this);
        return root;
    }

    private final Runnable hide = () -> controls(false);

    private void controls(boolean visible) {
        handler.removeCallbacks(hide);
        for (View root : screens) {
            root.findViewById(R.id.controls).setVisibility(visible ? View.VISIBLE : View.GONE);
            root.findViewById(R.id.playlist).setVisibility(View.GONE);
            ((TextView) root.findViewById(R.id.toggle)).setText(playing ? "暂停" : "继续播放");
        }
        if (visible && playing) handler.postDelayed(hide, 4500);
    }

    private void select(Clip clip) {
        release();
        current = clip;
        controls(false);
        for (View root : screens) {
            boolean mirror = root != screens.get(0);
            ((TextView) root.findViewById(R.id.name)).setText(clip.name);
            VideoView video = root.findViewById(R.id.video);
            if (mirror) video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
            video.setOnErrorListener((mp, what, extra) -> {
                fail("无法播放该视频");
                return true;
            });
            video.setOnCompletionListener(mp -> {
                if (!mirror && current == clip && !closed) {
                    duration = 0;
                    store(0);
                    exit.run();
                }
            });
            video.setOnPreparedListener(mp -> {
                if (closed || clip != current) return;
                if (mirror) mp.setVolume(0, 0);
                players.add(mirror ? players.size() : 0, mp);
                if (players.size() == screens.size()) ready();
            });
            video.setVideoURI(clip.uri);
        }
    }

    private void ready() {
        duration = players.get(0).getDuration();
        if (duration <= 0) {
            duration = 0;
            fail("无法读取视频时长");
            return;
        }
        for (View root : screens) {
            ((SeekBar) root.findViewById(R.id.seek)).setMax(duration);
            ((TextView) root.findViewById(R.id.duration)).setText(time(duration));
        }
        int resume = progress.getInt(current.uri.toString(), 0);
        if (resume > 0 && resume < duration) seek(resume);
        playing = true;
        for (MediaPlayer player : players) player.start();
        controls(false);
        tick();
    }

    private int position() {
        return duration == 0 ? 0 : video(0).getCurrentPosition();
    }

    private VideoView video(int index) {
        return screens.get(index).findViewById(R.id.video);
    }

    private void tick() {
        if (duration == 0 || !attached()) return;
        int pos = position();
        long now = SystemClock.elapsedRealtime();
        if (players.size() == 2 && now - lastSeek > 1000
                && Math.abs(video(1).getCurrentPosition() - pos) > 250) {
            players.get(1).seekTo(pos, MediaPlayer.SEEK_CLOSEST);
            lastSeek = now;
        }
        if (!dragging) {
            for (View root : screens) {
                ((SeekBar) root.findViewById(R.id.seek)).setProgress(pos);
                ((TextView) root.findViewById(R.id.position)).setText(time(pos));
            }
        }
        if (playing && now - lastSave > 2000) save();
        handler.postDelayed(this::tick, 300);
    }

    private static String time(int ms) {
        return String.format(Locale.ROOT, "%02d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private void seek(int ms) {
        if (duration == 0 || !attached()) return;
        int pos = Math.max(0, Math.min(ms, duration - 1));
        for (MediaPlayer player : players) player.seekTo(pos, MediaPlayer.SEEK_CLOSEST);
        lastSeek = SystemClock.elapsedRealtime();
        store(pos);
        controls(true);
    }

    @Override public void onStartTrackingTouch(SeekBar bar) {
        dragging = true;
        handler.removeCallbacks(hide);
    }

    @Override public void onProgressChanged(SeekBar bar, int pos, boolean user) {
        if (user) for (View root : screens)
            ((TextView) root.findViewById(R.id.position)).setText(time(pos));
    }

    @Override public void onStopTrackingTouch(SeekBar bar) {
        dragging = false;
        seek(bar.getProgress());
    }

    private void store(int pos) {
        progress.edit().putInt(current.uri.toString(), pos).apply();
        lastSave = SystemClock.elapsedRealtime();
    }

    // VideoView releases its MediaPlayer before a detached Presentation notifies us.
    private boolean attached() {
        for (View root : screens) {
            if (!root.isAttachedToWindow()) return false;
        }
        return true;
    }

    private void save() {
        if (duration > 0 && attached() && video(0).getDuration() > 0) store(position());
    }

    private void fail(String message) {
        duration = 0;
        Toast.makeText(owner, message, Toast.LENGTH_SHORT).show();
        handler.post(() -> { if (!closed) exit.run(); });
    }

    private void release() {
        save();
        handler.removeCallbacksAndMessages(null);
        duration = 0;
        dragging = playing = false;
        players.clear();
        for (View root : screens) ((VideoView) root.findViewById(R.id.video)).stopPlayback();
    }

    void close() {
        if (closed) return;
        closed = true;
        release();
        if (secondary != null) secondary.dismiss();
    }
}
