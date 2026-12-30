package com.example.island;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.camera2.CameraManager;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.List;

public class IslandService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    static IslandService self;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable collapse = this::compact;
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private LinearLayout island, buttons;
    private ImageView icon;
    private TextView text, right;
    private Chronometer clock;
    private ValueAnimator animator;
    private PendingIntent open;
    private StatusBarNotification live;
    private MediaController media;
    private MediaSessionManager sessions;
    private boolean expanded, torch;
    private long started;

    private final MediaController.Callback mediaEvents = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { if (!expanded) compact(); }
        @Override public void onMetadataChanged(MediaMetadata m) { if (!expanded) compact(); }
        @Override public void onSessionDestroyed() { media = null; compact(); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionEvents = this::pick;

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (isInitialStickyBroadcast()) return;
            int level = getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            String a = i.getAction();
            if (Intent.ACTION_POWER_CONNECTED.equals(a)) toast("\u26A1 Charging " + level + "%");
            else if (Intent.ACTION_BATTERY_LOW.equals(a)) toast("\uD83E\uDEAB Low battery " + level + "%");
            else if (Intent.ACTION_USER_PRESENT.equals(a)) toast("\uD83D\uDD13 Unlocked");
            else {
                int mode = getSystemService(AudioManager.class).getRingerMode();
                toast(mode == AudioManager.RINGER_MODE_SILENT ? "\uD83D\uDD15 Silent"
                        : mode == AudioManager.RINGER_MODE_VIBRATE ? "\uD83D\uDCF3 Vibrate" : "\uD83D\uDD14 Ring");
            }
        }
    };
    private final AudioDeviceCallback devices = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            if (SystemClock.elapsedRealtime() - started < 2000) return;
            for (AudioDeviceInfo d : added) {
                if (d.isSink() && (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADPHONES)) {
                    toast("\uD83C\uDFA7 " + d.getProductName() + " connected");
                    return;
                }
            }
        }
    };
    private final CameraManager.TorchCallback torchEvents = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (on != torch) toast(on ? "\uD83D\uDD26 Flashlight on" : "Flashlight off");
            torch = on;
        }
    };

    @Override protected void onServiceConnected() {
        self = this;
        started = SystemClock.elapsedRealtime();
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("island", MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);

        island = new LinearLayout(this);
        island.setOrientation(LinearLayout.VERTICAL);
        island.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(dp(34));
        island.setBackground(bg);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        icon = new ImageView(this);
        text = label(15);
        text.setMaxLines(3);
        text.setEllipsize(TextUtils.TruncateAt.END);
        right = label(14);
        clock = new Chronometer(this);
        clock.setTextColor(Color.GREEN);
        row.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(right);
        row.addView(clock);
        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        island.addView(row);
        island.addView(buttons);
        island.setOnClickListener(v -> {
            if (expanded) {
                send(open);
                compact();
            } else if (live != null) showNotification(live);
            else if (media != null) showMedia();
            else toast(android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date()));
        });

        lp = new WindowManager.LayoutParams(dp(190), dp(42),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        wm.addView(island, lp);

        IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_BATTERY_LOW);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        registerReceiver(events, f);
        getSystemService(AudioManager.class).registerAudioDeviceCallback(devices, handler);
        getSystemService(CameraManager.class).registerTorchCallback(torchEvents, handler);
        compact();
        watchMedia();
    }

    void watchMedia() {
        if (Listener.self == null || island == null) return;
        ComponentName name = new ComponentName(this, Listener.class);
        sessions = getSystemService(MediaSessionManager.class);
        try {
            sessions.removeOnActiveSessionsChangedListener(sessionEvents);
            sessions.addOnActiveSessionsChangedListener(sessionEvents, name);
            pick(sessions.getActiveSessions(name));
        } catch (SecurityException ignored) {}
    }

    private void pick(List<MediaController> list) {
        if (media != null) media.unregisterCallback(mediaEvents);
        media = list == null || list.isEmpty() ? null : list.get(0);
        if (media != null) media.registerCallback(mediaEvents, handler);
        if (!expanded) compact();
    }

    void posted(StatusBarNotification s) {
        Notification n = s.getNotification();
        if (island == null || s.getPackageName().equals(getPackageName())
                || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        String c = n.category == null ? "" : n.category;
        boolean isLive = c.equals(Notification.CATEGORY_CALL) || c.equals(Notification.CATEGORY_NAVIGATION)
                || c.equals(Notification.CATEGORY_ALARM) || c.equals("stopwatch")
                || n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
                || n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0;
        if (isLive) {
            boolean fresh = live == null || !live.getKey().equals(s.getKey());
            live = s;
            if (fresh) showNotification(s);
            else if (!expanded) compact();
        } else if (s.isClearable()) showNotification(s);
    }

    void removed(StatusBarNotification s) {
        if (island != null && live != null && live.getKey().equals(s.getKey())) {
            live = null;
            compact();
        }
    }

    private void showNotification(StatusBarNotification s) {
        Notification n = s.getNotification();
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        expand((title == null ? "" : title) + (body == null ? "" : "\n" + body), n.contentIntent);
        try { icon.setImageDrawable(getPackageManager().getApplicationIcon(s.getPackageName())); }
        catch (Exception ignored) {}
        startClock(n);
        if (n.actions != null) for (Notification.Action a : n.actions)
            button(a.title, () -> send(a.actionIntent));
    }

    private void showMedia() {
        MediaMetadata m = media.getMetadata();
        String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        expand((title == null ? "Playing" : title) + (artist == null ? "" : "\n" + artist),
                media.getSessionActivity());
        art(m);
        MediaController.TransportControls t = media.getTransportControls();
        button("\u23EE", t::skipToPrevious);
        button("\u23EF", () -> { if (playing()) t.pause(); else t.play(); });
        button("\u23ED", t::skipToNext);
    }

    private void toast(String message) {
        if (island != null) expand(message, null);
    }

    private void expand(String message, PendingIntent intent) {
        expanded = true;
        open = intent;
        buttons.removeAllViews();
        icon.setVisibility(View.VISIBLE);
        icon.setImageDrawable(null);
        text.setText(message);
        right.setText("");
        clock.stop();
        clock.setVisibility(View.GONE);
        island.setPadding(dp(18), dp(14), dp(18), dp(14));
        resize(getResources().getDisplayMetrics().widthPixels - dp(20), -2);
        handler.removeCallbacks(collapse);
        handler.postDelayed(collapse, 5000);
    }

    private void compact() {
        if (island == null) return;
        expanded = false;
        handler.removeCallbacks(collapse);
        buttons.removeAllViews();
        text.setText("");
        right.setText("");
        clock.stop();
        clock.setVisibility(View.GONE);
        icon.setImageDrawable(null);
        if (live != null) {
            try { icon.setImageDrawable(getPackageManager().getApplicationIcon(live.getPackageName())); }
            catch (Exception ignored) {}
            startClock(live.getNotification());
            int max = live.getNotification().extras.getInt(Notification.EXTRA_PROGRESS_MAX);
            if (max > 0) right.setText(live.getNotification().extras
                    .getInt(Notification.EXTRA_PROGRESS) * 100L / max + "%");
        } else if (playing()) {
            art(media.getMetadata());
            right.setText("\u266B");
        }
        island.setPadding(dp(10), 0, dp(12), 0);
        resize(dp(prefs.getInt("w2", 190)), dp(prefs.getInt("h", 42)));
    }

    private void startClock(Notification n) {
        if (!n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) return;
        clock.setCountDown(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
        clock.setBase(SystemClock.elapsedRealtime() + n.when - System.currentTimeMillis());
        clock.setVisibility(View.VISIBLE);
        clock.start();
    }

    private void art(MediaMetadata m) {
        Bitmap b = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b != null) icon.setImageBitmap(b);
    }

    private boolean playing() {
        return media != null && media.getPlaybackState() != null
                && media.getPlaybackState().getState() == PlaybackState.STATE_PLAYING;
    }

    private void button(CharSequence name, Runnable run) {
        TextView b = label(16);
        b.setText(name);
        b.setPadding(dp(18), dp(10), dp(18), dp(4));
        b.setOnClickListener(v -> {
            run.run();
            handler.removeCallbacks(collapse);
            handler.postDelayed(collapse, 5000);
        });
        buttons.addView(b);
    }

    private TextView label(int size) {
        TextView v = new TextView(this);
        v.setTextColor(Color.WHITE);
        v.setTextSize(size);
        v.setPadding(dp(8), 0, 0, 0);
        return v;
    }

    private void send(PendingIntent p) {
        if (p != null) try { p.send(); } catch (PendingIntent.CanceledException ignored) {}
    }

    private void resize(int width, int height) {
        if (animator != null) animator.cancel();
        lp.y = dp(prefs.getInt("y", 6));
        lp.height = height;
        animator = ValueAnimator.ofInt(lp.width, width);
        animator.setDuration(300);
        animator.addUpdateListener(a -> {
            lp.width = (int) a.getAnimatedValue();
            if (island != null) wm.updateViewLayout(island, lp);
        });
        animator.start();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) { compact(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(Intent intent) {
        if (island != null) {
            handler.removeCallbacks(collapse);
            if (animator != null) animator.cancel();
            unregisterReceiver(events);
            getSystemService(AudioManager.class).unregisterAudioDeviceCallback(devices);
            getSystemService(CameraManager.class).unregisterTorchCallback(torchEvents);
            if (media != null) media.unregisterCallback(mediaEvents);
            if (sessions != null) sessions.removeOnActiveSessionsChangedListener(sessionEvents);
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            wm.removeView(island);
            island = null;
        }
        self = null;
        return super.onUnbind(intent);
    }
}
