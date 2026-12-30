package com.tasd.media;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VideoActivity extends Activity {
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LruCache<Uri, Bitmap> cache = new LruCache<>(16);
    private final List<Clip> clips = new ArrayList<>();
    private final Cards cards = new Cards();
    private TextView empty;
    private SharedPreferences progress;
    private Playback playback;
    private int queryId;
    private final BroadcastReceiver stopped = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (playback == null) {
                updateStop();
                cards.notifyDataSetChanged();
            }
        }
    };

    static final class Clip {
        final Uri uri;
        final String name;

        Clip(Uri uri, String name) {
            this.uri = uri;
            this.name = name;
        }

        @Override public String toString() { return name; }
    }

    static List<Clip> videos(Context context) {
        List<Clip> items = new ArrayList<>();
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        try (Cursor c = context.getContentResolver().query(collection,
                new String[]{"_id", OpenableColumns.DISPLAY_NAME}, null, null, "date_added DESC, _id DESC")) {
            if (c == null) throw new IllegalStateException("MediaStore unavailable");
            while (c.moveToNext()) {
                items.add(new Clip(ContentUris.withAppendedId(collection, c.getLong(0)), c.getString(1)));
            }
        }
        return items;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        progress = getSharedPreferences("progress", MODE_PRIVATE);
        registerReceiver(stopped, new IntentFilter(ScreenService.STOPPED));
        library();
        if (!allowed()) requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void library() {
        if (playback != null) playback.close();
        playback = null;
        setContentView(R.layout.library);
        empty = findViewById(R.id.empty);
        empty.setText("点击授权读取本地视频，或选择「打开文件」");
        GridView grid = findViewById(R.id.grid);
        grid.setEmptyView(empty);
        grid.setAdapter(cards);
        grid.setOnItemClickListener((parent, view, i, id) -> choose(clips.get(i)));
        findViewById(R.id.exit).setOnClickListener(v -> finish());
        findViewById(R.id.refresh).setOnClickListener(v -> load());
        findViewById(R.id.stop).setOnClickListener(v -> {
            stopService(new Intent(this, ScreenService.class));
            v.setVisibility(View.GONE);
        });
        findViewById(R.id.open).setOnClickListener(v -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("video/*"), 2));
        empty.setOnClickListener(v -> {
            if (allowed()) load();
            else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        });
        updateStop();
    }

    private void updateStop() {
        findViewById(R.id.stop).setVisibility(ScreenService.active ? View.VISIBLE : View.GONE);
    }

    @Override protected void onResume() {
        super.onResume();
        if (playback == null) load();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        if (request == 1) load();
    }

    private void load() {
        updateStop();
        int ticket = ++queryId;
        if (!allowed()) {
            clips.clear();
            cards.notifyDataSetChanged();
            empty.setText("点击授权读取本地视频，或选择「打开文件」");
            return;
        }
        empty.setText("正在读取本地视频…");
        io.execute(() -> {
            try {
                List<Clip> items = videos(this);
                runOnUiThread(() -> {
                    if (isDestroyed() || ticket != queryId || playback != null) return;
                    clips.clear();
                    clips.addAll(items);
                    empty.setText("未找到视频，请将视频放入 Download 后刷新，或选择「打开文件」");
                    cards.notifyDataSetChanged();
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (ticket == queryId) empty.setText("无法读取视频，请检查权限后重试");
                });
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request, result, intent);
        if (request != 2 || result != RESULT_OK || intent == null || intent.getData() == null) return;
        Uri uri = intent.getData();
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) choose(new Clip(uri, c.getString(0)));
            else toast("视频不可用");
        } catch (RuntimeException e) {
            toast("无法读取所选视频");
        }
    }

    private void choose(Clip clip) {
        String[] modes = {"主屏、副屏同时播放", "仅副屏播放"};
        new AlertDialog.Builder(this).setTitle(clip.name).setSingleChoiceItems(modes, 0, null)
                .setNegativeButton("取消", null)
                .setPositiveButton("确认", (d, which) -> {
                    boolean only = ((AlertDialog) d).getListView().getCheckedItemPosition() == 1;
                    if (Playback.display(this) == null) {
                        if (only) toast("未连接副屏，请先连接副屏");
                        else new AlertDialog.Builder(this).setMessage("未连接副屏，是否仅在主屏播放？")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("主屏播放", (dialog, i) -> play(clip, false)).show();
                    } else play(clip, only);
                }).show();
    }

    private void play(Clip clip, boolean only) {
        Intent service = new Intent(this, ScreenService.class);
        if (only) {
            startForegroundService(service.setData(clip.uri).putExtra("name", clip.name)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            findViewById(R.id.stop).setVisibility(View.VISIBLE);
            toast("正在副屏播放，可退出主页");
            return;
        }
        stopService(service);
        if (clips.stream().noneMatch(item -> item.uri.equals(clip.uri))) clips.add(clip);
        playback = new Playback(this, clips, this::library);
        playback.start(clip);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override public void onBackPressed() {
        if (playback != null) library();
        else super.onBackPressed();
    }

    @Override protected void onStop() {
        if (playback != null) library();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (playback != null) playback.close();
        unregisterReceiver(stopped);
        io.shutdownNow();
        super.onDestroy();
    }

    private final class Cards extends BaseAdapter {
        @Override public int getCount() { return clips.size(); }
        @Override public Clip getItem(int i) { return clips.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            if (view == null) {
                view = getLayoutInflater().inflate(R.layout.video_card, parent, false);
                view.setClipToOutline(true);
            }
            Clip clip = getItem(i);
            ((TextView) view.findViewById(R.id.name)).setText(clip.name);
            int seconds = progress.getInt(clip.uri.toString(), 0) / 1000;
            ((TextView) view.findViewById(R.id.progress)).setText("上次看到 " + seconds / 60 + " 分 " + seconds % 60 + " 秒");
            ImageView image = view.findViewById(R.id.preview);
            image.setTag(clip.uri);
            Bitmap cached = cache.get(clip.uri);
            if (cached != null) image.setImageBitmap(cached);
            else {
                image.setImageResource(R.drawable.video_icon);
                io.execute(() -> {
                    try {
                        Bitmap preview = getContentResolver().loadThumbnail(clip.uri, new Size(480, 270), null);
                        cache.put(clip.uri, preview);
                        runOnUiThread(() -> {
                            if (clip.uri.equals(image.getTag())) image.setImageBitmap(preview);
                        });
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // Keep the video icon when the provider has no preview.
                    }
                });
            }
            return view;
        }
    }
}
