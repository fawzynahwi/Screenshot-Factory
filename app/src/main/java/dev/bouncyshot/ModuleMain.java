package dev.bouncyshot;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * Replaces the thumbnail animation of the HyperOS screenshot app
 * (com.miui.screenshot, tested layout: versionName RELEASE-1.6.2.11-02251424)
 * with a bouncier spring and lets it land bottom-left / bottom-right.
 *
 * The screenshot app is obfuscated, so every name below is tied to that version.
 */
public class ModuleMain extends XposedModule {
    private static final String TAG = "BouncyShot";
    private static final String PKG = "com.miui.screenshot";
    private static final String MAIN = "com.miui.screenshot.l";

    private SharedPreferences prefs;
    private ClassLoader cl;

    // fields of com.miui.screenshot.l
    private Field fTop, fScreenW, fScreenH, fThumbW, fThumbH, fPadRight, fLeftX, fBlockH;
    private Field fShadow, fButtons, fMarquee, fSend;

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!PKG.equals(param.getPackageName())) return;
        cl = param.getClassLoader();
        try {
            prefs = getRemotePreferences(Prefs.GROUP);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "remote preferences unavailable, using defaults", t);
        }
        try {
            install();
            log(Log.INFO, TAG, "hooks installed");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "install failed (different screenshot app version?)", t);
        }
    }

    // ---- settings -------------------------------------------------------------------------

    private boolean enabled() { return prefs == null || prefs.getBoolean(Prefs.ENABLED, Prefs.DEF_ENABLED); }
    private boolean left() { return prefs == null ? Prefs.DEF_LEFT : prefs.getBoolean(Prefs.LEFT, Prefs.DEF_LEFT); }
    private boolean bottom() { return prefs == null ? Prefs.DEF_BOTTOM : prefs.getBoolean(Prefs.BOTTOM, Prefs.DEF_BOTTOM); }

    private float damping() {
        int p = prefs == null ? Prefs.DEF_DAMPING : prefs.getInt(Prefs.DAMPING, Prefs.DEF_DAMPING);
        return Math.max(Prefs.MIN_DAMPING, Math.min(Prefs.MAX_DAMPING, p)) / 100f;
    }

    private float speed() {
        int p = prefs == null ? Prefs.DEF_SPEED : prefs.getInt(Prefs.SPEED, Prefs.DEF_SPEED);
        return Math.max(Prefs.MIN_SPEED, Math.min(Prefs.MAX_SPEED, p)) / 100f;
    }

    // ---- reflection helpers ---------------------------------------------------------------

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** The synthetic outer-instance field (R8 may rename this$0, so match by type). */
    private static Field outerField(Class<?> inner, Class<?> outer) throws NoSuchFieldException {
        for (Field f : inner.getDeclaredFields()) {
            if (f.getType() == outer) {
                f.setAccessible(true);
                return f;
            }
        }
        throw new NoSuchFieldException("outer instance of " + inner.getName());
    }

    private static Method exact(Class<?> c, String name, Class<?>... params) throws NoSuchMethodException {
        Method m = c.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    private static Method methodByName(Class<?> c, String name) throws NoSuchMethodException {
        for (Method m : c.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                m.setAccessible(true);
                return m;
            }
        }
        throw new NoSuchMethodException(c.getName() + "#" + name);
    }

    private boolean staticFlagG() {
        try {
            Field f = Class.forName("Q2.z", false, cl).getDeclaredField("g");
            f.setAccessible(true);
            return f.getBoolean(null);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- geometry -------------------------------------------------------------------------

    /** Top offset that makes the stock Y maths land the thumbnail at the bottom. */
    private int bottomTop(Object self, int origTop) throws IllegalAccessException {
        return fScreenH.getInt(self) - fThumbH.getInt(self) - origTop;
    }

    // ---- hooks ----------------------------------------------------------------------------

    private void install() throws Exception {
        Class<?> main = Class.forName(MAIN, false, cl);

        fTop = field(main, "B0");
        fScreenW = field(main, "X");
        fScreenH = field(main, "W");
        fThumbW = field(main, "p0");
        fThumbH = field(main, "q0");
        fPadRight = field(main, "A0");
        fLeftX = field(main, "g0");
        fBlockH = field(main, "t0");
        fShadow = field(main, "o");
        fButtons = field(main, "r");
        fMarquee = field(main, "s");
        fSend = field(main, "u");

        // 1) animator factories: swap interpolator + duration (kind picks the stock response)
        hookFactory(main, "E0", 1);
        hookFactory(main, "H0", 1);
        hookFactory(main, "K", 1);
        hookFactory(main, "F", 3);
        hookFactory(main, "K0", 3);
        hookFactory(main, "R0", 3);
        hookFactory(main, "S0", 2);

        // 2) left side: thumbnail X comes from W()
        hook(exact(main, "W")).intercept(chain -> {
            Object orig = chain.proceed();
            if (!enabled() || !left()) return orig;
            return Float.valueOf(fPadRight.getInt(chain.getThisObject()));
        });

        // 3) shadow wrapper has to follow the thumbnail to the left
        Class<?> shadowListener = Class.forName(MAIN + "$x", false, cl);
        final Field outerX = outerField(shadowListener, main);
        hook(exact(shadowListener, "onAnimationUpdate", ValueAnimator.class)).intercept(chain -> {
            Object r = chain.proceed();
            if (enabled() && left()) {
                Object outer = outerX.get(chain.getThisObject());
                View v = (View) fShadow.get(outer);
                float stockX = fScreenW.getInt(outer) - fThumbW.getInt(outer) - fPadRight.getInt(outer);
                float delta = fLeftX.getFloat(outer) - stockX;
                if (v != null) v.setTranslationX(v.getTranslationX() + delta);
            }
            return r;
        });

        // 4) bottom: keep the Scroll/Send buttons above the thumbnail instead of below it
        Class<?> yListener = Class.forName(MAIN + "$r", false, cl);
        final Field outerR = outerField(yListener, main);
        hook(exact(yListener, "onAnimationUpdate", ValueAnimator.class)).intercept(chain -> {
            Object r = chain.proceed();
            if (enabled() && bottom()) {
                Object outer = outerR.get(chain.getThisObject());
                float shift = -fBlockH.getInt(outer);
                shiftY((View) fButtons.get(outer), shift);
                shiftY((View) fMarquee.get(outer), shift);
                if (!staticFlagG()) shiftY((View) fSend.get(outer), shift);
            }
            return r;
        });

        // 5) bottom: touchable region must follow the thumbnail
        Class<?> insets = Class.forName(MAIN + "$D", false, cl);
        final Field outerD = outerField(insets, main);
        hook(methodByName(insets, "onComputeInternalInsets")).intercept(chain -> {
            if (!enabled() || !bottom()) return chain.proceed();
            Object outer = outerD.get(chain.getThisObject());
            int orig = fTop.getInt(outer);
            int block = fBlockH.getInt(outer) - fThumbH.getInt(outer); // buttons sit above in bottom mode
            fTop.setInt(outer, bottomTop(outer, orig) - block);
            try {
                return chain.proceed();
            } finally {
                fTop.setInt(outer, orig);
            }
        });
    }

    private static void shiftY(View v, float dy) {
        if (v != null) v.setTranslationY(v.getTranslationY() + dy);
    }

    private void hookFactory(Class<?> main, String name, int kind) throws Exception {
        Method m = main.getDeclaredMethod(name);
        m.setAccessible(true);
        hook(m).intercept(chain -> {
            if (!enabled()) return chain.proceed();
            Object self = chain.getThisObject();
            Object result;
            if (kind == 2 && bottom()) {
                // S0 computes the Y travel from the top padding: temporarily point it at the bottom
                int orig = fTop.getInt(self);
                fTop.setInt(self, bottomTop(self, orig));
                try {
                    result = chain.proceed();
                } finally {
                    fTop.setInt(self, orig);
                }
            } else {
                result = chain.proceed();
            }
            if (result instanceof ValueAnimator) tune((ValueAnimator) result, kind);
            return result;
        });
    }

    private void tune(ValueAnimator a, int kind) {
        float response = kind == 1 ? 0.75f : kind == 2 ? 0.77f : 0.86f; // stock values
        a.setInterpolator(new SpringInterpolator(damping(), response));
        a.setDuration((long) (a.getDuration() * speed()));
    }
}
