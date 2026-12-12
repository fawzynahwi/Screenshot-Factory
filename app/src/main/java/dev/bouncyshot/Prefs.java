package dev.bouncyshot;

import android.content.SharedPreferences;

/** Keys and defaults shared by the settings app and the hook. */
public final class Prefs {
    private Prefs() {}

    public static final String GROUP = "settings";

    public static final String ENABLED = "enabled";
    public static final String DROPLET = "droplet"; // legacy (0.2/0.3): true = droplet, false = spring
    public static final String STYLE = "style";     // one of the STYLE_* values
    public static final String LEFT = "left";       // true = left side, false = right side
    public static final String BOTTOM = "bottom";   // true = bottom, false = top (stock)
    public static final String DAMPING = "damping"; // percent, lower = bouncier
    public static final String SPEED = "speed";     // percent of the stock duration
    public static final String ICONS = "iconButtons"; // round icon buttons side by side
    public static final String MORPH = "morph";     // liquid: deformation strength, percent
    public static final String DOTS = "dots";       // liquid: dot spacing, percent

    public static final boolean DEF_ENABLED = true;
    public static final int STYLE_DROPLET = 0;
    public static final int STYLE_POLAROID = 1;
    public static final int STYLE_SPRING = 2;
    public static final int STYLE_LIQUID = 3;
    public static final int DEF_STYLE = STYLE_LIQUID;
    public static final boolean DEF_DROPLET = true;
    public static final boolean DEF_LEFT = true;
    public static final boolean DEF_BOTTOM = true;
    public static final int DEF_DAMPING = 55;
    public static final int DEF_SPEED = 130;

    public static final boolean DEF_ICONS = true;
    public static final int DEF_MORPH = 100;
    public static final int DEF_DOTS = 100;
    public static final int MIN_MORPH = 50;
    public static final int MAX_MORPH = 150;
    public static final int MIN_DOTS = 60;
    public static final int MAX_DOTS = 200;

    public static final int MIN_DAMPING = 40;
    public static final int MAX_DAMPING = 95;
    public static final int MIN_SPEED = 80;
    public static final int MAX_SPEED = 250;

    /** Current style, falling back to the legacy droplet/spring boolean from older versions. */
    public static int readStyle(SharedPreferences p) {
        if (p == null) return DEF_STYLE;
        if (p.contains(STYLE)) return p.getInt(STYLE, DEF_STYLE);
        if (p.contains(DROPLET)) return p.getBoolean(DROPLET, true) ? STYLE_DROPLET : STYLE_SPRING;
        return DEF_STYLE;
    }
}
