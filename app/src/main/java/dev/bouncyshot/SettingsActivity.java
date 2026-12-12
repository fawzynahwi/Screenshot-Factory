package dev.bouncyshot;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

import io.github.libxposed.service.XposedService;

public class SettingsActivity extends Activity implements App.Listener {
    private static final int ACCENT = 0xFFEB0013;
    private static final int BG = 0xFF0D0D0F;
    private static final int CARD = 0xFF1A1A1D;
    private static final int TEXT = 0xFFF2F2F3;
    private static final int SUBTEXT = 0xFF9A9AA0;
    private static final int OK_GREEN = 0xFF3DDC84;

    private static final String TARGET = "com.miui.screenshot";

    private TextView status;
    private Switch enabled, icons;
    private RadioButton liquid, droplet, polaroid, spring, left, right, bottom, top;
    private SeekBar damping, speed, morph, dots;
    private TextView dampingLabel, speedLabel, morphLabel, dotsLabel;
    private Button restart;
    private TextView restartStatus;
    private View[] controls;
    private SharedPreferences prefs;
    private boolean loading;

    // ---- small UI helpers -----------------------------------------------------------------

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private static ColorStateList accentStates() {
        return new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{ACCENT, 0xFF6B6B70});
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        return t;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(14), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        parent.addView(c, lp);
        if (title != null) {
            TextView t = text(title.toUpperCase(), 12, ACCENT, true);
            t.setLetterSpacing(0.1f);
            t.setPadding(0, 0, 0, dp(6));
            c.addView(t);
        }
        return c;
    }

    private RadioButton radio(RadioGroup g, String label) {
        RadioButton r = new RadioButton(this);
        r.setText(label);
        r.setTextColor(TEXT);
        r.setTextSize(15);
        r.setButtonTintList(accentStates());
        r.setPadding(dp(6), dp(8), 0, dp(8));
        g.addView(r);
        return r;
    }

    private SeekBar seek(int max) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        return s;
    }

    private void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ---- screen ---------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(8), dp(18), dp(28));

        // header
        TextView title = text("BouncyShot", 30, TEXT, true);
        title.setPadding(dp(4), dp(16), 0, 0);
        root.addView(title);
        status = text("Connecting to Vector…", 13, SUBTEXT, false);
        status.setPadding(dp(4), dp(2), 0, 0);
        root.addView(status);

        // master switch
        LinearLayout main = card(root, null);
        enabled = new Switch(this);
        enabled.setText("Custom screenshot animation");
        enabled.setTextColor(TEXT);
        enabled.setTextSize(16);
        enabled.setThumbTintList(accentStates());
        enabled.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0x66EB0013, 0x44FFFFFF}));
        main.addView(enabled);

        // style
        LinearLayout styleCard = card(root, "Animation style");
        RadioGroup styleGroup = new RadioGroup(this);
        liquid = radio(styleGroup, "Liquid morph: pours into the corner, content ripples");
        droplet = radio(styleGroup, "Droplet: falls to the bottom, smacks, reforms");
        polaroid = radio(styleGroup, "Polaroid: flash, tilted instant photo that develops");
        spring = radio(styleGroup, "Spring: bouncy shrink");
        styleCard.addView(styleGroup);

        // placement
        LinearLayout place = card(root, "Placement");
        RadioGroup sideGroup = new RadioGroup(this);
        sideGroup.setOrientation(LinearLayout.HORIZONTAL);
        left = radio(sideGroup, "Left");
        right = radio(sideGroup, "Right");
        place.addView(sideGroup);
        RadioGroup vertGroup = new RadioGroup(this);
        vertGroup.setOrientation(LinearLayout.HORIZONTAL);
        bottom = radio(vertGroup, "Bottom");
        top = radio(vertGroup, "Top (stock)");
        place.addView(vertGroup);
        TextView placeHint = text("Liquid, Droplet and Polaroid always land at the bottom.", 12, SUBTEXT, false);
        place.addView(placeHint);

        // feel
        LinearLayout feel = card(root, "Feel");
        dampingLabel = text("", 15, TEXT, true);
        feel.addView(dampingLabel);
        damping = seek(Prefs.MAX_DAMPING - Prefs.MIN_DAMPING);
        feel.addView(damping);
        feel.addView(text("Spring style only. Lower = bouncier.", 12, SUBTEXT, false));
        speedLabel = text("", 15, TEXT, true);
        speedLabel.setPadding(0, dp(14), 0, 0);
        feel.addView(speedLabel);
        speed = seek(Prefs.MAX_SPEED - Prefs.MIN_SPEED);
        feel.addView(speed);
        feel.addView(text("Higher = slower. About 0.9 s (Droplet), 1.2 s (Polaroid) or 1.3 s (Liquid) at 100%.", 12, SUBTEXT, false));

        // buttons
        LinearLayout btns = card(root, "Buttons");
        icons = new Switch(this);
        icons.setText("Round icon buttons, side by side");
        icons.setTextColor(TEXT);
        icons.setTextSize(16);
        icons.setThumbTintList(accentStates());
        icons.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0x66EB0013, 0x44FFFFFF}));
        btns.addView(icons);
        btns.addView(text("Replaces the stacked Scroll and Send text buttons.", 12, SUBTEXT, false));

        // liquid morph
        LinearLayout liq = card(root, "Liquid morph");
        morphLabel = text("", 15, TEXT, true);
        liq.addView(morphLabel);
        morph = seek(Prefs.MAX_MORPH - Prefs.MIN_MORPH);
        liq.addView(morph);
        liq.addView(text("How strongly the content bends and ripples.", 12, SUBTEXT, false));
        dotsLabel = text("", 15, TEXT, true);
        dotsLabel.setPadding(0, dp(14), 0, 0);
        liq.addView(dotsLabel);
        dots = seek(Prefs.MAX_DOTS - Prefs.MIN_DOTS);
        liq.addView(dots);
        liq.addView(text(android.os.Build.VERSION.SDK_INT >= 33
                ? "Space between the tiny dots in the gradient."
                : "Needs Android 13 or newer; falls back to Polaroid on this device.", 12, SUBTEXT, false));

        // apply
        LinearLayout apply = card(root, "Apply changes");
        apply.addView(text("After installing an update the old version stays loaded until the "
                + "screenshot app restarts. Setting changes apply on the next screenshot.", 13, SUBTEXT, false));
        restart = new Button(this);
        restart.setText("Restart screenshot app");
        restart.setAllCaps(false);
        restart.setTextColor(0xFFFFFFFF);
        restart.setTextSize(15);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(ACCENT);
        btnBg.setCornerRadius(dp(14));
        restart.setBackground(btnBg);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        blp.topMargin = dp(12);
        apply.addView(restart, blp);
        restartStatus = text("", 13, SUBTEXT, false);
        restartStatus.setGravity(Gravity.START);
        restartStatus.setPadding(0, dp(8), 0, 0);
        apply.addView(restartStatus);
        restart.setOnClickListener(v -> restartScreenshotApp());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);

        controls = new View[]{enabled, icons, liquid, droplet, polaroid, spring, morph, dots, left, right, bottom, top, damping, speed};
        setControlsEnabled(false);

        CompoundButton.OnCheckedChangeListener save = (b, checked) -> { if (!loading) save(); };
        enabled.setOnCheckedChangeListener(save);
        icons.setOnCheckedChangeListener(save);
        CompoundButton.OnCheckedChangeListener styleChanged = (b, c) -> { updateEnabled(); if (!loading) save(); };
        liquid.setOnCheckedChangeListener(styleChanged);
        droplet.setOnCheckedChangeListener(styleChanged);
        polaroid.setOnCheckedChangeListener(styleChanged);
        spring.setOnCheckedChangeListener(styleChanged);
        left.setOnCheckedChangeListener(save);
        bottom.setOnCheckedChangeListener(save);
        SeekBar.OnSeekBarChangeListener seekListener = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                updateLabels();
                if (fromUser && !loading) save();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        };
        damping.setOnSeekBarChangeListener(seekListener);
        speed.setOnSeekBarChangeListener(seekListener);
        morph.setOnSeekBarChangeListener(seekListener);
        dots.setOnSeekBarChangeListener(seekListener);
    }

    // ---- behaviour ------------------------------------------------------------------------

    private void setControlsEnabled(boolean on) {
        for (View v : controls) enable(v, on);
        if (on) updateEnabled();
    }

    /** The droplet always lands at the bottom and has its own physics, so those only matter for Spring. */
    private void updateEnabled() {
        boolean springMode = spring.isChecked();
        enable(bottom, springMode);
        enable(top, springMode);
        enable(damping, springMode);
        boolean liquidMode = liquid.isChecked();
        enable(morph, liquidMode);
        enable(dots, liquidMode);
        if (android.os.Build.VERSION.SDK_INT < 33) enable(liquid, false);
    }

    private void updateLabels() {
        dampingLabel.setText("Bounciness: " + (damping.getProgress() + Prefs.MIN_DAMPING) + "%");
        speedLabel.setText("Duration: " + (speed.getProgress() + Prefs.MIN_SPEED) + "% of stock");
        morphLabel.setText("Morph strength: " + (morph.getProgress() + Prefs.MIN_MORPH) + "%");
        dotsLabel.setText("Dot spacing: " + (dots.getProgress() + Prefs.MIN_DOTS) + "%");
    }

    private void save() {
        if (prefs == null) return;
        prefs.edit()
                .putBoolean(Prefs.ENABLED, enabled.isChecked())
                .putBoolean(Prefs.ICONS, icons.isChecked())
                .putInt(Prefs.STYLE, liquid.isChecked() ? Prefs.STYLE_LIQUID : spring.isChecked() ? Prefs.STYLE_SPRING : polaroid.isChecked() ? Prefs.STYLE_POLAROID : Prefs.STYLE_DROPLET)
                .putInt(Prefs.MORPH, morph.getProgress() + Prefs.MIN_MORPH)
                .putInt(Prefs.DOTS, dots.getProgress() + Prefs.MIN_DOTS)
                .putBoolean(Prefs.LEFT, left.isChecked())
                .putBoolean(Prefs.BOTTOM, bottom.isChecked())
                .putInt(Prefs.DAMPING, damping.getProgress() + Prefs.MIN_DAMPING)
                .putInt(Prefs.SPEED, speed.getProgress() + Prefs.MIN_SPEED)
                .apply();
    }

    /** Force-stops the screenshot app through root so it reloads the module. */
    private void restartScreenshotApp() {
        enable(restart, false);
        restartStatus.setTextColor(SUBTEXT);
        restartStatus.setText("Requesting root…");
        new Thread(() -> {
            boolean ok = false;
            String detail = "";
            try {
                Process p = new ProcessBuilder("su", "-c", "am force-stop " + TARGET)
                        .redirectErrorStream(true).start();
                StringBuilder out = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) out.append(line).append('\n');
                }
                boolean finished = p.waitFor(20, TimeUnit.SECONDS);
                if (!finished) {
                    p.destroyForcibly();
                    detail = "Timed out waiting for root.";
                } else {
                    ok = p.exitValue() == 0;
                    detail = out.toString().trim();
                }
            } catch (Exception e) {
                detail = String.valueOf(e.getMessage());
            }
            final boolean success = ok;
            final String msg = detail;
            runOnUiThread(() -> {
                enable(restart, true);
                if (success) {
                    restartStatus.setTextColor(OK_GREEN);
                    restartStatus.setText("Screenshot app restarted. Take a screenshot to try it.");
                } else {
                    restartStatus.setTextColor(ACCENT);
                    restartStatus.setText("Couldn't run it as root. Allow BouncyShot in KernelSU Next "
                            + "(Superuser) and try again." + (msg.isEmpty() ? "" : "\n" + msg));
                }
            });
        }).start();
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
                status.setTextColor(ACCENT);
                status.setText("● Not connected to Vector. Enable the module there, then reopen this app.");
                return;
            }
            status.setTextColor(OK_GREEN);
            status.setText("● Connected: " + service.getFrameworkName() + " (API " + service.getApiVersion()
                    + ")   ·   v" + version());
            prefs = service.getRemotePreferences(Prefs.GROUP);
            loading = true;
            enabled.setChecked(prefs.getBoolean(Prefs.ENABLED, Prefs.DEF_ENABLED));
            icons.setChecked(prefs.getBoolean(Prefs.ICONS, Prefs.DEF_ICONS));
            int st = Prefs.readStyle(prefs);
            liquid.setChecked(st == Prefs.STYLE_LIQUID);
            droplet.setChecked(st == Prefs.STYLE_DROPLET);
            polaroid.setChecked(st == Prefs.STYLE_POLAROID);
            spring.setChecked(st == Prefs.STYLE_SPRING);
            boolean l = prefs.getBoolean(Prefs.LEFT, Prefs.DEF_LEFT);
            left.setChecked(l);
            right.setChecked(!l);
            boolean b = prefs.getBoolean(Prefs.BOTTOM, Prefs.DEF_BOTTOM);
            bottom.setChecked(b);
            top.setChecked(!b);
            damping.setProgress(prefs.getInt(Prefs.DAMPING, Prefs.DEF_DAMPING) - Prefs.MIN_DAMPING);
            speed.setProgress(prefs.getInt(Prefs.SPEED, Prefs.DEF_SPEED) - Prefs.MIN_SPEED);
            morph.setProgress(prefs.getInt(Prefs.MORPH, Prefs.DEF_MORPH) - Prefs.MIN_MORPH);
            dots.setProgress(prefs.getInt(Prefs.DOTS, Prefs.DEF_DOTS) - Prefs.MIN_DOTS);
            updateLabels();
            loading = false;
            setControlsEnabled(true);
        });
    }
}
