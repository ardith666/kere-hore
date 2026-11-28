package com.klikdash.app;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.StatFs;
import android.widget.TextView;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Selisih Android 7 (API 24–25) dengan Android 8+ (API 26). Semua pemanggilan API 26 lewat sini, selalu di balik
 * {@link #O}, supaya kelas lain tetap jalan di headunit Android 7.
 */
final class Compat {
    static final boolean O = Build.VERSION.SDK_INT >= 26;
    /** Lollipop (API 21): MediaSession, AudioAttributes, TextView/Paint.setLetterSpacing, PackageInstaller. */
    static final boolean L = Build.VERSION.SDK_INT >= 21;
    /** Marshmallow (API 23): runtime permission, AndroidKeyStore. */
    static final boolean M = Build.VERSION.SDK_INT >= 23;
    /** Nougat (API 24): penyimpanan device-protected. */
    static final boolean N = Build.VERSION.SDK_INT >= 24;

    private Compat() { }

    /** java.nio.charset.StandardCharsets baru ada di API 19; Charset.forName ada sejak API 1. */
    static final java.nio.charset.Charset UTF8 = java.nio.charset.Charset.forName("UTF-8");

    /**
     * Headunit Android 4.x sering lapor density tinggi (mis. 240dpi) di layar 1024×600, sehingga area dp jadi
     * ~682×400 dan seluruh UI tampak kegedean dibanding desain 1280×720 (mdpi). Samakan density ke mdpi (1.0)
     * khusus API < 21 agar proporsi persis seperti proyek asli; fontScale pengguna dipertahankan.
     */
    @SuppressWarnings("deprecation")
    static void legacyDensity(android.content.res.Resources r) {
        if (L) return;
        try {
            android.util.DisplayMetrics dm = r.getDisplayMetrics();
            if (dm.density <= 1.0f) return;
            float fontScale = dm.scaledDensity / dm.density;
            dm.density = 1f;
            dm.scaledDensity = Math.max(0.85f, Math.min(fontScale, 1.3f));
            dm.densityDpi = android.util.DisplayMetrics.DENSITY_MEDIUM;
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- API 17 (Jelly Bean) kompatibilitas

    /** android:letterSpacing baru ada di Android 5 (API 21); di 4.2.2 diabaikan. */
    static void spacing(TextView t, float v) { if (L) t.setLetterSpacing(v); }
    static void spacing(Paint p, float v) { if (L) p.setLetterSpacing(v); }

    /** StatFs.getTotalBytes()/getAvailableBytes() baru ada di API 18. */
    static long totalBytes(StatFs s) {
        return Build.VERSION.SDK_INT >= 18 ? s.getTotalBytes() : s.getBlockCount() * (long) s.getBlockSize();
    }
    static long availBytes(StatFs s) {
        return Build.VERSION.SDK_INT >= 18 ? s.getAvailableBytes() : s.getAvailableBlocks() * (long) s.getBlockSize();
    }

    /** Izin runtime baru dipakai Android 6 (API 23); di bawahnya izin otomatis diberikan saat pasang. */
    static boolean hasPerm(android.app.Activity a, String p) {
        return !M || a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }
    static void askPerms(android.app.Activity a, String[] p, int code) {
        if (M) a.requestPermissions(p, code);
    }

    /** Build.SUPPORTED_ABIS baru ada di API 21; 4.2.2 pakai CPU_ABI. */
    @SuppressWarnings("deprecation")
    static String abi() {
        if (L) {
            try { if (Build.SUPPORTED_ABIS.length > 0) return Build.SUPPORTED_ABIS[0]; } catch (Throwable ignored) { }
        }
        return Build.CPU_ABI;
    }

    /** User terkunci (butuh konfirmasi layar kunci) hanya relevan di Android 7+ (direct boot). */
    static boolean userLocked(Context c) {
        if (!N) return false;
        try {
            android.os.UserManager um = (android.os.UserManager) c.getSystemService(Context.USER_SERVICE);
            return um != null && !um.isUserUnlocked();
        } catch (Throwable t) {
            return false;
        }
    }

    /** SharedPreferences; di Android 7+ disimpan di penyimpanan device-protected agar terbaca sebelum unlock. */
    static SharedPreferences prefs(Context c, String name) {
        if (N) {
            try {
                Context de = c.createDeviceProtectedStorageContext();
                if (userLocked(c)) return de.getSharedPreferences(name, Context.MODE_PRIVATE);
                de.moveSharedPreferencesFrom(c, name);
                return de.getSharedPreferences(name, Context.MODE_PRIVATE);
            } catch (Throwable ignored) { }
        }
        return c.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    private static final Pattern AXIS = Pattern.compile("'(\\w{4})'\\s*(\\d+)");

    /**
     * Font dari assets dengan sumbu variabel {@code axes} (mis. {@code "'opsz' 36, 'wght' 700"}). Android 7 belum bisa
     * mengatur sumbu, dan Android 8.x mengaturnya tanpa menyesuaikan lebar huruf (spasi jadi berantakan), jadi sebelum
     * Android 9 dipakai instans statis {@code static/display-opsz36-wght700.ttf} buatan tools/build_static_fonts.py;
     * bila tidak ada, instans bawaan file (ditebalkan bila wght ≥ 600).
     */
    static Typeface font(AssetManager am, String file, String axes, Typeface fallback) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                Typeface.Builder b = new Typeface.Builder(am, file);
                if (axes != null) b.setFontVariationSettings(axes);
                Typeface t = b.build();
                if (t != null) return t;
            } else if (axes == null) {
                return Typeface.createFromAsset(am, file);
            } else {
                java.util.TreeMap<String, Integer> v = new java.util.TreeMap<>();
                for (Matcher m = AXIS.matcher(axes); m.find(); ) v.put(m.group(1), Integer.parseInt(m.group(2)));
                StringBuilder name = new StringBuilder("static/").append(file, 0, file.length() - 4);
                for (java.util.Map.Entry<String, Integer> e : v.entrySet()) name.append('-').append(e.getKey()).append(e.getValue());
                try {
                    return Typeface.createFromAsset(am, name.append(".ttf").toString());
                } catch (RuntimeException missing) {
                    Typeface t = Typeface.createFromAsset(am, file);
                    Integer w = v.get("wght");
                    return w != null && w >= 600 ? Typeface.create(t, Typeface.BOLD) : t;
                }
            }
        } catch (Exception ignored) { }
        return fallback;
    }

    /** Android 8+ melarang startService dari latar untuk layanan yang akan foreground; Android 7 belum mengenalnya. */
    static void startForegroundService(Context c, Intent i) {
        if (O) c.startForegroundService(i);
        else c.startService(i);
    }

    /** Notification.Builder dengan channel (dibuat bila perlu); Android 7 belum punya channel. */
    static Notification.Builder notification(Context c, String channel, String name) {
        if (!O) return new Notification.Builder(c);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(channel) == null)
            nm.createNotificationChannel(new NotificationChannel(channel, name, NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(c, channel);
    }

    /** Izin "pasang aplikasi tak dikenal" per aplikasi baru ada di Android 8; di Android 7 penginstal sistem yang bertanya. */
    static boolean canRequestPackageInstalls(Activity a) {
        return !O || a.getPackageManager().canRequestPackageInstalls();
    }

    /** Audio focus: AudioFocusRequest di Android 8+, API lama berbasis listener di Android 7. */
    static final class Focus {
        final AudioManager am;
        final int gain;
        final AudioManager.OnAudioFocusChangeListener listener;
        final Object request; // AudioFocusRequest; bertipe Object supaya kelas ini tetap termuat di Android 7

        Focus(Context c, int gain, AudioAttributes attrs, AudioManager.OnAudioFocusChangeListener listener) {
            am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            this.gain = gain;
            this.listener = listener != null ? listener : change -> { };
            request = O ? new AudioFocusRequest.Builder(gain).setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(this.listener).build() : null;
        }

        int request() {
            return O ? am.requestAudioFocus((AudioFocusRequest) request)
                    : am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, gain);
        }

        void abandon() {
            if (O) am.abandonAudioFocusRequest((AudioFocusRequest) request);
            else am.abandonAudioFocus(listener);
        }
    }
}
