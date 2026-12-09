package dev.bouncyshot;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import io.github.libxposed.service.XposedService;

public class SettingsActivity extends Activity implements App.Listener {
    private TextView status;
    private Switch enabled;
    private RadioButton droplet, spring, left, right, bottom, top;
    private SeekBar damping, speed;
    private TextView dampingLabel, speedLabel;
    private View[] controls;
    private SharedPreferences prefs;
    private boolean loading;

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private TextView label(String text, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(24));

        root.addView(label("BouncyShot", 26, true));
        status = new TextView(this);
        status.setText("Connecting to Vector…");
        root.addView(status);

        enabled = new Switch(this);
        enabled.setText("Bouncy animation");
        enabled.setTextSize(18);
        enabled.setPadding(0, dp(16), 0, dp(8));
        root.addView(enabled);

        root.addView(label("Animation style", 16, true));
        RadioGroup styleGroup = new RadioGroup(this);
        droplet = new RadioButton(this);
        droplet.setText("Droplet (falls to the bottom and smacks into place)");
        spring = new RadioButton(this);
        spring.setText("Spring (bouncy shrink)");
        styleGroup.addView(droplet);
        styleGroup.addView(spring);
        root.addView(styleGroup);

        root.addView(label("Thumbnail side", 16, true));
        RadioGroup sideGroup = new RadioGroup(this);
        left = new RadioButton(this);
        left.setText("Left");
        right = new RadioButton(this);
        right.setText("Right");
        sideGroup.addView(left);
        sideGroup.addView(right);
        root.addView(sideGroup);

        root.addView(label("Thumbnail position", 16, true));
        RadioGroup vertGroup = new RadioGroup(this);
        bottom = new RadioButton(this);
        bottom.setText("Bottom");
        top = new RadioButton(this);
        top.setText("Top (stock)");
        vertGroup.addView(bottom);
        vertGroup.addView(top);
        root.addView(vertGroup);

        dampingLabel = label("", 16, true);
        root.addView(dampingLabel);
        damping = new SeekBar(this);
        damping.setMax(Prefs.MAX_DAMPING - Prefs.MIN_DAMPING);
        root.addView(damping);
        TextView hint1 = new TextView(this);
        hint1.setText("Spring style only. Lower = bouncier");
        hint1.setAlpha(0.6f);
        root.addView(hint1);

        speedLabel = label("", 16, true);
        root.addView(speedLabel);
        speed = new SeekBar(this);
        speed.setMax(Prefs.MAX_SPEED - Prefs.MIN_SPEED);
        root.addView(speed);
        TextView hint2 = new TextView(this);
        hint2.setText("Higher = slower. Droplet takes about 0.9 s at 100%");
        hint2.setAlpha(0.6f);
        root.addView(hint2);

        TextView note = new TextView(this);
        note.setText("Changes apply on the next screenshot. Make sure this module is enabled in Vector for com.miui.screenshot.");
        note.setAlpha(0.6f);
        note.setPadding(0, dp(24), 0, 0);
        root.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);

        controls = new View[]{enabled, droplet, spring, left, right, bottom, top, damping, speed};
        setControlsEnabled(false);

        CompoundButton.OnCheckedChangeListener save = (b, checked) -> { if (!loading) save(); };
        enabled.setOnCheckedChangeListener(save);
        droplet.setOnCheckedChangeListener((b, c) -> { updateEnabled(); if (!loading) save(); });
        left.setOnCheckedChangeListener(save);
        bottom.setOnCheckedChangeListener(save);
        SeekBar.OnSeekBarChangeListener seek = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                updateLabels();
                if (fromUser && !loading) save();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
        damping.setOnSeekBarChangeListener(seek);
        speed.setOnSeekBarChangeListener(seek);
    }

    private void setControlsEnabled(boolean on) {
        for (View v : controls) v.setEnabled(on);
        if (on) updateEnabled();
    }

    /** The droplet always lands at the bottom and has its own physics, so those controls only matter for Spring. */
    private void updateEnabled() {
        boolean springMode = !droplet.isChecked();
        bottom.setEnabled(springMode);
        top.setEnabled(springMode);
        damping.setEnabled(springMode);
    }

    private void updateLabels() {
        dampingLabel.setText("Bounciness (damping " + (damping.getProgress() + Prefs.MIN_DAMPING) + "%)");
        speedLabel.setText("Duration (" + (speed.getProgress() + Prefs.MIN_SPEED) + "% of stock)");
    }

    private void save() {
        if (prefs == null) return;
        prefs.edit()
                .putBoolean(Prefs.ENABLED, enabled.isChecked())
                .putBoolean(Prefs.DROPLET, droplet.isChecked())
                .putBoolean(Prefs.LEFT, left.isChecked())
                .putBoolean(Prefs.BOTTOM, bottom.isChecked())
                .putInt(Prefs.DAMPING, damping.getProgress() + Prefs.MIN_DAMPING)
                .putInt(Prefs.SPEED, speed.getProgress() + Prefs.MIN_SPEED)
                .apply();
    }

    @Override
    protected void onStart() {
        super.onStart();
        App.addListener(this, true);
    }

    @Override
    protected void onStop() {
        App.removeListener(this);
        super.onStop();
    }

    @Override
    public void onServiceStateChanged(XposedService service) {
        runOnUiThread(() -> {
            if (service == null) {
                prefs = null;
                setControlsEnabled(false);
                status.setText("Not connected to Vector. Enable the module in Vector, then reopen this app.");
                return;
            }
            status.setText("Connected: " + service.getFrameworkName() + " (API " + service.getApiVersion() + ")");
            prefs = service.getRemotePreferences(Prefs.GROUP);
            loading = true;
            enabled.setChecked(prefs.getBoolean(Prefs.ENABLED, Prefs.DEF_ENABLED));
            boolean d = prefs.getBoolean(Prefs.DROPLET, Prefs.DEF_DROPLET);
            droplet.setChecked(d);
            spring.setChecked(!d);
            boolean l = prefs.getBoolean(Prefs.LEFT, Prefs.DEF_LEFT);
            left.setChecked(l);
            right.setChecked(!l);
            boolean b = prefs.getBoolean(Prefs.BOTTOM, Prefs.DEF_BOTTOM);
            bottom.setChecked(b);
            top.setChecked(!b);
            damping.setProgress(prefs.getInt(Prefs.DAMPING, Prefs.DEF_DAMPING) - Prefs.MIN_DAMPING);
            speed.setProgress(prefs.getInt(Prefs.SPEED, Prefs.DEF_SPEED) - Prefs.MIN_SPEED);
            updateLabels();
            loading = false;
            setControlsEnabled(true);
        });
    }
}
