package dev.bouncyshot;

/** Keys and defaults shared by the settings app and the hook. */
public final class Prefs {
    private Prefs() {}

    public static final String GROUP = "settings";

    public static final String ENABLED = "enabled";
    public static final String DROPLET = "droplet"; // true = droplet animation, false = spring
    public static final String LEFT = "left";       // true = left side, false = right side
    public static final String BOTTOM = "bottom";   // true = bottom, false = top (stock)
    public static final String DAMPING = "damping"; // percent, lower = bouncier
    public static final String SPEED = "speed";     // percent of the stock duration

    public static final boolean DEF_ENABLED = true;
    public static final boolean DEF_DROPLET = true;
    public static final boolean DEF_LEFT = true;
    public static final boolean DEF_BOTTOM = true;
    public static final int DEF_DAMPING = 55;
    public static final int DEF_SPEED = 130;

    public static final int MIN_DAMPING = 40;
    public static final int MAX_DAMPING = 95;
    public static final int MIN_SPEED = 80;
    public static final int MAX_SPEED = 250;
}
