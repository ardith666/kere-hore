package com.klikdash.app;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pemutar audio dzikir pagi & petang yang tetap jalan di latar, mendukung unduh offline per item
 * maupun unduh semua sekaligus. File audio: <external files>/dzikir/audio/<period>_<idx>.mp3.
 */
public class DzikirService extends Service
        implements MediaPlayer.OnCompletionListener, AudioManager.OnAudioFocusChangeListener {

    static final String ACTION_PLAY = "com.klikdash.app.dzikir.PLAY",
            ACTION_TOGGLE = "com.klikdash.app.dzikir.TOGGLE",
            ACTION_STOP = "com.klikdash.app.dzikir.STOP",
            ACTION_DOWNLOAD = "com.klikdash.app.dzikir.DOWNLOAD",
            ACTION_DOWNLOAD_ALL = "com.klikdash.app.dzikir.DOWNLOAD_ALL";
    static final String CH = "dzikir";
    static final int NOTIF_ID = 42;

    static volatile boolean playing;
    static volatile String curPeriod = "pagi";
    static volatile int curIdx = -1;
    static volatile String dlLabel = "";
    static volatile int dlDone, dlTotal;
    static volatile Runnable onChange;

    MediaPlayer mp;
    AudioManager am;
    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService dlPool = Executors.newSingleThreadExecutor();
    int gen;

    static void notifyUi() {
        Runnable r = onChange;
        if (r != null) new Handler(Looper.getMainLooper()).post(r);
    }

    static File audioDir(Context c) {
        File root = c.getExternalFilesDir(null);
        if (root == null) root = c.getFilesDir();
        return new File(root, "dzikir/audio");
    }

    static File audioFile(Context c, String period, int idx) {
        return new File(audioDir(c), period + "_" + idx + ".mp3");
    }

    static boolean isDownloaded(Context c, String period, int idx) {
        File f = audioFile(c, period, idx);
        return f.isFile() && f.length() > 1024;
    }

    static int downloadedCount(Context c, String period, int total) {
        int n = 0;
        for (int i = 0; i < total; i++) if (isDownloaded(c, period, i)) n++;
        return n;
    }

    static void play(Context c, String period, int idx, String title, String url) {
        Intent i = new Intent(c, DzikirService.class).setAction(ACTION_PLAY)
                .putExtra("period", period).putExtra("idx", idx)
                .putExtra("title", title).putExtra("url", url);
        start(c, i);
    }

    static void toggle(Context c) {
        start(c, new Intent(c, DzikirService.class).setAction(ACTION_TOGGLE));
    }

    static void stop(Context c) {
        c.startService(new Intent(c, DzikirService.class).setAction(ACTION_STOP));
    }

    static void downloadOne(Context c, String period, int idx, String title, String url) {
        Intent i = new Intent(c, DzikirService.class).setAction(ACTION_DOWNLOAD)
                .putExtra("period", period).putExtra("idx", idx)
                .putExtra("title", title).putExtra("url", url);
        start(c, i);
    }

    static void downloadAll(Context c, String[] periods, int[] idxs, String[] urls) {
        Intent i = new Intent(c, DzikirService.class).setAction(ACTION_DOWNLOAD_ALL)
                .putExtra("periods", periods).putExtra("idxs", idxs).putExtra("urls", urls);
        start(c, i);
    }

    static void start(Context c, Intent i) {
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(new android.app.NotificationChannel(
                    CH, "Dzikir Audio", android.app.NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null) return START_NOT_STICKY;
        String a = i.getAction();
        if (ACTION_PLAY.equals(a)) {
            String p = i.getStringExtra("period");
            int idx = i.getIntExtra("idx", 0);
            String title = i.getStringExtra("title");
            String url = i.getStringExtra("url");
            playItem(p, idx, title, url);
        } else if (ACTION_TOGGLE.equals(a)) {
            if (mp != null) {
                if (playing) { mp.pause(); playing = false; }
                else if (focus()) { mp.start(); playing = true; }
                updateNotif(curPeriod + " #" + (curIdx + 1));
                notifyUi();
            }
        } else if (ACTION_STOP.equals(a)) {
            stopPlayback();
            stopForeground(true);
            stopSelf();
        } else if (ACTION_DOWNLOAD.equals(a)) {
            String p = i.getStringExtra("period");
            int idx = i.getIntExtra("idx", 0);
            String title = i.getStringExtra("title");
            String url = i.getStringExtra("url");
            dlPool.execute(() -> {
                dlLabel = title != null ? title : "";
                dlDone = 0; dlTotal = 1;
                notifyUi();
                fetchFile(url, audioFile(this, p, idx));
                dlDone = 1; dlTotal = 0; dlLabel = "";
                notifyUi();
            });
        } else if (ACTION_DOWNLOAD_ALL.equals(a)) {
            String[] periods = i.getStringArrayExtra("periods");
            int[] idxs = i.getIntArrayExtra("idxs");
            String[] urls = i.getStringArrayExtra("urls");
            if (periods != null && idxs != null && urls != null) {
                dlPool.execute(() -> {
                    dlTotal = periods.length;
                    dlDone = 0;
                    for (int k = 0; k < periods.length; k++) {
                        dlLabel = (k + 1) + "/" + dlTotal;
                        notifyUi();
                        File f = audioFile(this, periods[k], idxs[k]);
                        if (!isDownloaded(this, periods[k], idxs[k])) fetchFile(urls[k], f);
                        dlDone = k + 1;
                    }
                    dlTotal = 0; dlLabel = "";
                    notifyUi();
                });
            }
        }
        return START_NOT_STICKY;
    }

    void playItem(String period, int idx, String title, String url) {
        curPeriod = period;
        curIdx = idx;
        final int g = ++gen;
        stopPlayback();
        updateNotif(title != null ? title : "Dzikir");
        if (!focus()) return;

        File local = audioFile(this, period, idx);
        String src = isDownloaded(this, period, idx) ? local.getAbsolutePath() : url;
        if (src == null || src.isEmpty()) return;

        try {
            mp = new MediaPlayer();
            if (Build.VERSION.SDK_INT >= 21) {
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            } else {
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            mp.setDataSource(src);
            mp.setOnPreparedListener(m -> {
                if (g != gen) return;
                m.start();
                playing = true;
                notifyUi();
            });
            mp.setOnCompletionListener(this);
            mp.setOnErrorListener((m, w, e) -> {
                playing = false;
                notifyUi();
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            playing = false;
            notifyUi();
        }
    }

    void stopPlayback() {
        playing = false;
        if (mp != null) {
            try { mp.stop(); } catch (Exception ignored) { }
            try { mp.release(); } catch (Exception ignored) { }
            mp = null;
        }
        notifyUi();
    }

    boolean focus() {
        return am != null && am.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    @Override public void onCompletion(MediaPlayer m) {
        playing = false;
        notifyUi();
    }

    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (mp != null && playing) { mp.pause(); playing = false; notifyUi(); }
        }
    }

    void updateNotif(String title) {
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, DzikirActivity.class),
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        nb.setSmallIcon(R.drawable.ic_dzikir)
                .setContentTitle("Dzikir")
                .setContentText(title)
                .setContentIntent(pi)
                .setOngoing(playing);
        startForeground(NOTIF_ID, nb.build());
    }

    boolean fetchFile(String urlStr, File dst) {
        if (urlStr == null || urlStr.isEmpty()) return false;
        File dir = dst.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        File tmp = new File(dst.getAbsolutePath() + ".tmp");
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.connect();
            if (c.getResponseCode() != 200) return false;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            return tmp.renameTo(dst);
        } catch (Exception e) {
            tmp.delete();
            return false;
        }
    }

    @Override public void onDestroy() {
        stopPlayback();
        dlPool.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
