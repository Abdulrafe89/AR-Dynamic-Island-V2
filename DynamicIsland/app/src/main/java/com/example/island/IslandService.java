package com.example.island;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

public class IslandService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable collapse = () -> setExpanded(false);
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private TextView pill;
    private SharedPreferences prefs;
    private ValueAnimator animator;
    private PendingIntent action;
    private boolean expanded;

    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int level = getSystemService(BatteryManager.class)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            show("\u26A1 Charging  " + level + "%", null);
        }
    };

    @Override
    protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("island", MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);

        pill = new TextView(this);
        pill.setTextColor(Color.WHITE);
        pill.setTextSize(14);
        pill.setGravity(Gravity.CENTER);
        pill.setMaxLines(2);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(dp(40));
        pill.setBackground(bg);
        pill.setOnClickListener(v -> {
            if (expanded && action != null) {
                try { action.send(); } catch (PendingIntent.CanceledException ignored) {}
                setExpanded(false);
            } else if (expanded) {
                setExpanded(false);
            } else {
                String time = android.text.format.DateFormat.getTimeFormat(this)
                        .format(new java.util.Date());
                show(time, null);
            }
        });

        lp = new WindowManager.LayoutParams(
                dp(prefs.getInt("w", 120)), dp(32),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(prefs.getInt("y", 8));
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        wm.addView(pill, lp);
        registerReceiver(power, new IntentFilter(Intent.ACTION_POWER_CONNECTED));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (pill == null || !(event.getParcelableData() instanceof Notification)) return;
        Notification n = (Notification) event.getParcelableData();
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null && text == null) return;
        String message = (title == null ? "" : title.toString())
                + (text == null ? "" : "\n" + text);
        show(message.trim(), n.contentIntent);
    }

    private void show(String message, PendingIntent intent) {
        action = intent;
        pill.setText(message);
        setExpanded(true);
        handler.removeCallbacks(collapse);
        handler.postDelayed(collapse, 4000);
    }

    private void setExpanded(boolean open) {
        expanded = open;
        if (!open) pill.setText("");
        if (animator != null) animator.cancel();
        int startW = lp.width, startH = lp.height;
        int endW = open ? getResources().getDisplayMetrics().widthPixels - dp(32)
                : dp(prefs.getInt("w", 120));
        int endH = dp(open ? 76 : 32);
        pill.setPadding(dp(open ? 20 : 0), 0, dp(open ? 20 : 0), 0);
        animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(350);
        animator.setInterpolator(new OvershootInterpolator(0.8f));
        animator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            lp.width = (int) (startW + (endW - startW) * f);
            lp.height = (int) (startH + (endH - startH) * f);
            if (pill != null) wm.updateViewLayout(pill, lp);
        });
        animator.start();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        lp.y = dp(p.getInt("y", 8));
        if (!expanded) lp.width = dp(p.getInt("w", 120));
        wm.updateViewLayout(pill, lp);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onInterrupt() {}

    @Override
    public boolean onUnbind(Intent intent) {
        if (pill != null) {
            handler.removeCallbacks(collapse);
            if (animator != null) animator.cancel();
            unregisterReceiver(power);
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            wm.removeView(pill);
            pill = null;
        }
        return super.onUnbind(intent);
    }
}
