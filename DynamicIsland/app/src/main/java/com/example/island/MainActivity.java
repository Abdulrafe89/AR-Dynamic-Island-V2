package com.example.island;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences prefs = getSharedPreferences("island", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(60, 200, 60, 60);

        Button enable = new Button(this);
        enable.setText("Turn island on / off");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(enable);

        Button access = new Button(this);
        access.setText("Allow notifications and music");
        access.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        root.addView(access);
        addSlider(root, prefs, "Vertical position", "y", 100, 6);
        addSlider(root, prefs, "Width", "w2", 320, 190);
        addSlider(root, prefs, "Height", "h", 70, 42);
        setContentView(root);
    }

    private void addSlider(LinearLayout root, SharedPreferences prefs,
                           String label, String key, int max, int def) {
        TextView text = new TextView(this);
        text.setText(label);
        text.setPadding(0, 60, 0, 10);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(prefs.getInt(key, def));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                prefs.edit().putInt(key, value).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        root.addView(text);
        root.addView(bar);
    }
}
