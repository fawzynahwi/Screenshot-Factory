package dev.bouncyshot;

import android.view.animation.Interpolator;

/**
 * Same damped-spring curve the stock screenshot app uses (u2.a), with the damping
 * ratio exposed. damping &lt; 1 overshoots and settles, lower values bounce more.
 * Time is normalised to the animator's duration, like the stock one.
 */
public final class SpringInterpolator implements Interpolator {
    private final double decay;
    private final double freq;
    private final double b;

    public SpringInterpolator(float damping, float response) {
        double k = Math.pow(2.0 * Math.PI / response, 2.0);
        double c = damping * 4.0 * Math.PI / response;
        freq = Math.sqrt(4.0 * k - c * c) / 2.0;
        decay = -(c / 2.0);
        b = decay / freq;
    }

    @Override
    public float getInterpolation(float t) {
        if (t >= 1f) return 1f;
        return (float) (Math.exp(decay * t) * (-Math.cos(freq * t) + b * Math.sin(freq * t)) + 1.0);
    }
}
