package dev.bouncyshot;

import android.animation.ValueAnimator;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.content.res.Resources;
import android.graphics.Outline;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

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
    private Field fImg, fOverlay, fScaleF, fRadiusStart, fRadiusBtn, fLong;
    private int btnD, btnM; // round button diameter and the stock margin below/above the thumbnail

    // droplet look (relative to the thumbnail): diameter, stretch while falling, height at impact
    private static final float DROP_SIZE = 1.25f, DROP_STRETCH = 0.30f, DROP_SQUASH = 0.55f;
    private static final int CH_SCALE = 1, CH_TX = 2, CH_TY = 4, CH_CLIP = 8;

    private final Droplet.Pose pose = new Droplet.Pose();
    private float poseTau = -1f;
    private final float[] savedAlpha = {1f, 1f, 1f, 1f};

    // polaroid: pose, per-frame cache and the white card that sits behind the photo
    private final Polaroid.Pose pp = new Polaroid.Pose();
    private float ppTau = -1f;
    private View card;

    // liquid: one AGSL shader on the screenshot view
    private RuntimeShader liquidShader;
    private boolean liquidBroken;
    private float liquidTau = -1f;
    private final SpringInterpolator liquidSpring = new SpringInterpolator(0.62f, 0.80f);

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
            log(Log.INFO, TAG, "hooks installed (0.6.4)");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "install failed (different screenshot app version?)", t);
        }
    }

    // ---- settings -------------------------------------------------------------------------

    private boolean enabled() { return prefs == null || prefs.getBoolean(Prefs.ENABLED, Prefs.DEF_ENABLED); }
    private boolean left() { return prefs == null ? Prefs.DEF_LEFT : prefs.getBoolean(Prefs.LEFT, Prefs.DEF_LEFT); }
    private int style() {
        int st = Prefs.readStyle(prefs);
        // the liquid shader needs Android 13+; fall back to polaroid if unavailable or broken
        if (st == Prefs.STYLE_LIQUID && (Build.VERSION.SDK_INT < 33 || liquidBroken)) return Prefs.STYLE_POLAROID;
        return st;
    }
    private boolean liquid() { return style() == Prefs.STYLE_LIQUID; }
    private boolean iconButtons() { return prefs == null ? Prefs.DEF_ICONS : prefs.getBoolean(Prefs.ICONS, Prefs.DEF_ICONS); }
    private boolean droplet() { return style() == Prefs.STYLE_DROPLET; }
    private boolean polaroid() { return style() == Prefs.STYLE_POLAROID; }
    /** Droplet and Polaroid drive the screenshot view themselves; Spring only retunes the stock animators. */
    private boolean custom() { return style() != Prefs.STYLE_SPRING; }
    /** Effective "land at the bottom": droplet and polaroid always land at the bottom. */
    private boolean bottom() {
        return custom() || (prefs == null ? Prefs.DEF_BOTTOM : prefs.getBoolean(Prefs.BOTTOM, Prefs.DEF_BOTTOM));
    }

    private float damping() {
        int p = prefs == null ? Prefs.DEF_DAMPING : prefs.getInt(Prefs.DAMPING, Prefs.DEF_DAMPING);
        return Math.max(Prefs.MIN_DAMPING, Math.min(Prefs.MAX_DAMPING, p)) / 100f;
    }

    private float morph() {
        int p = prefs == null ? Prefs.DEF_MORPH : prefs.getInt(Prefs.MORPH, Prefs.DEF_MORPH);
        return Math.max(Prefs.MIN_MORPH, Math.min(Prefs.MAX_MORPH, p)) / 100f;
    }

    private float dots() {
        int p = prefs == null ? Prefs.DEF_DOTS : prefs.getInt(Prefs.DOTS, Prefs.DEF_DOTS);
        return Math.max(Prefs.MIN_DOTS, Math.min(Prefs.MAX_DOTS, p)) / 100f;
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
        fImg = field(main, "p");
        fOverlay = field(main, "q");
        fScaleF = field(main, "C");
        fRadiusStart = field(main, "c0");
        fRadiusBtn = field(main, "f0");
        fLong = field(main, "t");

        // 1) animator factories: swap interpolator + duration (kind picks the stock response)
        hookFactory(main, "E0", 1);
        hookFactory(main, "H0", 4);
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
                if (iconButtons() && btnD > 0) { // one row of round buttons right above the thumbnail
                    shift = -(fThumbH.getInt(outer) + btnD + 2 * btnM);
                }
                shiftY((View) fButtons.get(outer), shift);
                shiftY((View) fMarquee.get(outer), shift);
                if (!staticFlagG()) shiftY((View) fSend.get(outer), shift);
            }
            applyCustom(outerR.get(chain.getThisObject()), (ValueAnimator) chain.getArg(0), CH_TY);
            return r;
        });

        // 4b) droplet: after each stock listener writes a channel of the screenshot view, rewrite it
        hookListener(main, "p", CH_SCALE);
        hookListener(main, "n", CH_CLIP);
        hookListener(main, "t", CH_TX);

        // 4d) round icon buttons: the app resizes the buttons on every frame (F0), so take that over
        hook(exact(main, "F0", float.class)).intercept(chain -> {
            if (!enabled() || !iconButtons()) return chain.proceed();
            styleButtons(chain.getThisObject());
            return null;
        });

        // 4c) droplet: remember the alphas the stock animation expects at the end
        hook(exact(main, "O0", Runnable.class)).intercept(chain -> {
            log(Log.INFO, TAG, "animation start: enabled=" + enabled() + " style=" + style()
                    + " left=" + left() + " prefs=" + (prefs != null));
            if (enabled() && iconButtons()) {
                try {
                    styleButtons(chain.getThisObject());
                } catch (Throwable t) {
                    log(Log.ERROR, TAG, "icon buttons setup failed", t);
                }
            }
            if (enabled() && custom()) {
                Object self = chain.getThisObject();
                poseTau = -1f;
                ppTau = -1f;
                liquidTau = -1f;
                View[] v = lateViews(self);
                for (int i = 0; i < v.length; i++) savedAlpha[i] = v[i] != null ? v[i].getAlpha() : 1f;
                if (polaroid()) {
                    try {
                        ensureCard(self);
                    } catch (Throwable t) {
                        log(Log.ERROR, TAG, "polaroid card setup failed", t);
                    }
                }
            }
            return chain.proceed();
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

    private void hookListener(Class<?> main, String inner, int channels) throws Exception {
        Class<?> c = Class.forName(MAIN + "$" + inner, false, cl);
        final Field outerF = outerField(c, main);
        hook(exact(c, "onAnimationUpdate", ValueAnimator.class)).intercept(chain -> {
            Object r = chain.proceed();
            applyCustom(outerF.get(chain.getThisObject()), (ValueAnimator) chain.getArg(0), channels);
            return r;
        });
    }

    private View[] lateViews(Object outer) throws IllegalAccessException {
        return new View[]{(View) fButtons.get(outer), (View) fMarquee.get(outer),
                (View) fSend.get(outer), (View) fShadow.get(outer)};
    }

    /**
     * Droplet: the stock animators keep running (linear, same duration) so the end state is exactly
     * the stock one; every frame the screenshot view's transform and clip are overridden here.
     */
    private boolean loggedOverrideError;

    private void applyCustom(Object outer, ValueAnimator va, int channels) {
        try {
            if (!enabled()) return;
            if (droplet()) applyDropletUnchecked(outer, va, channels);
            else if (polaroid()) applyPolaroidUnchecked(outer, va, channels);
            else if (liquid()) applyLiquidUnchecked(outer, va, channels);
        } catch (Throwable t) {
            if (!loggedOverrideError) {
                loggedOverrideError = true;
                log(Log.ERROR, TAG, "animation override failed", t);
            }
        }
    }

    private void applyDropletUnchecked(Object outer, ValueAnimator va, int channels) throws Exception {
        if (!enabled() || !droplet()) return;
        float tau = va.getAnimatedFraction();
        View[] late = lateViews(outer);
        if (tau >= 1f) { // stock final state stands
            for (int i = 0; i < late.length; i++) if (late[i] != null) late[i].setAlpha(savedAlpha[i]);
            return;
        }
        View img = (View) fImg.get(outer);
        View ovl = (View) fOverlay.get(outer);
        if (img == null || ovl == null) return;

        if (tau != poseTau) { // one pose per frame, shared by the four listeners
            float w = fScreenW.getInt(outer), h = fScreenH.getInt(outer);
            float sF = fScaleF.getFloat(outer);
            float rEnd = fRadiusBtn.getFloat(outer) / sF;
            float txEnd = fLeftX.getFloat(outer) - w / 2f + fThumbW.getInt(outer) / 2f;
            float floor = h - fTop.getInt(outer);
            Droplet.pose(pose, tau, w, h, sF, fRadiusStart.getFloat(outer), rEnd, txEnd, floor,
                    DROP_SIZE, DROP_STRETCH, DROP_SQUASH);
            poseTau = tau;
        }
        for (View v : new View[]{img, ovl}) {
            if ((channels & CH_SCALE) != 0) {
                v.setPivotX(v.getWidth() / 2f);
                v.setPivotY(v.getHeight() / 2f);
                v.setScaleX(pose.sx);
                v.setScaleY(pose.sy);
            }
            if ((channels & CH_TX) != 0) v.setTranslationX(pose.tx);
            if ((channels & CH_TY) != 0) v.setTranslationY(pose.ty);
            if ((channels & CH_CLIP) != 0) {
                final int top = Math.round(v.getHeight() / 2f - pose.hh);
                final int bottom = Math.round(v.getHeight() / 2f + pose.hh);
                final float radius = pose.r;
                v.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, top, view.getWidth(), bottom, radius);
                    }
                });
                v.setClipToOutline(true);
            }
        }
        // buttons and shadow only show up once the thumbnail has formed
        float a = Droplet.lateAlpha(tau);
        for (View v : late) if (v != null) v.setAlpha(a);
    }

    // ---- polaroid -------------------------------------------------------------------------

    /** Adds the white polaroid card as a sibling right behind the screenshot view. */
    private void ensureCard(Object outer) throws Exception {
        View img = (View) fImg.get(outer);
        if (img == null || !(img.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) img.getParent();
        if (card != null && card.getParent() == parent) {
            card.setVisibility(View.VISIBLE);
            return;
        }
        if (card != null && card.getParent() instanceof ViewGroup) ((ViewGroup) card.getParent()).removeView(card);
        View c = new View(img.getContext());
        c.setBackgroundColor(0xFFF4F1EA);
        c.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 0.05f * view.getWidth());
            }
        });
        c.setClipToOutline(true);
        int w = fScreenW.getInt(outer), h = fScreenH.getInt(outer);
        parent.addView(c, parent.indexOfChild(img), new ViewGroup.LayoutParams(w, h));
        card = c;
    }

    /** Card = the photo transform scaled up by 1/CARD_INSET, shifted down so the bottom margin is wider. */
    private void updateCard(View img) {
        View c = card;
        if (c == null || c.getParent() == null || c.getWidth() == 0) return;
        if (pp.cardAlpha <= 0.01f) {
            c.setVisibility(View.INVISIBLE);
            return;
        }
        c.setVisibility(View.VISIBLE);
        float a = Polaroid.CARD_INSET;
        float d = Polaroid.CARD_OFFSET * c.getHeight() * pp.sy; // screen-space offset of the card centre
        double rad = Math.toRadians(pp.rot);
        c.setPivotX(c.getWidth() / 2f);
        c.setPivotY(c.getHeight() / 2f);
        c.setScaleX(pp.sx / a);
        c.setScaleY(pp.sy / a);
        c.setRotation(pp.rot);
        c.setTranslationX(pp.tx - (float) Math.sin(rad) * d);
        c.setTranslationY(pp.ty + (float) Math.cos(rad) * d);
        c.setAlpha(pp.cardAlpha);
    }

    private void applyColor(ImageView iv) {
        float fl = Math.min(1f, pp.flash);
        float m = pp.bright * (1f - fl), add = 255f * fl;
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(pp.sat);
        cm.postConcat(new ColorMatrix(new float[]{
                m, 0, 0, 0, add,
                0, m, 0, 0, add,
                0, 0, m, 0, add,
                0, 0, 0, 1, 0}));
        iv.setColorFilter(new ColorMatrixColorFilter(cm));
    }

    private void applyPolaroidUnchecked(Object outer, ValueAnimator va, int channels) throws Exception {
        float tau = va.getAnimatedFraction();
        View[] late = lateViews(outer);
        View img = (View) fImg.get(outer);
        View ovl = (View) fOverlay.get(outer);
        if (tau >= 1f) { // stock final state stands
            for (int i = 0; i < late.length; i++) if (late[i] != null) late[i].setAlpha(savedAlpha[i]);
            if (img != null) {
                img.setRotation(0f);
                if (img instanceof ImageView) ((ImageView) img).setColorFilter(null);
            }
            if (ovl != null) ovl.setRotation(0f);
            if (card != null) card.setVisibility(View.GONE);
            return;
        }
        if (img == null || ovl == null) return;

        if (tau != ppTau) { // one pose per frame, shared by the stock listeners
            float w = fScreenW.getInt(outer), h = fScreenH.getInt(outer);
            float sF = fScaleF.getFloat(outer);
            float rEnd = fRadiusBtn.getFloat(outer) / sF;
            float txEnd = fLeftX.getFloat(outer) - w / 2f + fThumbW.getInt(outer) / 2f;
            float floor = h - fTop.getInt(outer);
            Polaroid.pose(pp, tau, w, h, sF, fRadiusStart.getFloat(outer), rEnd, txEnd, floor);
            ppTau = tau;
            updateCard(img);
        }
        for (View v : new View[]{img, ovl}) {
            if ((channels & CH_SCALE) != 0) {
                v.setPivotX(v.getWidth() / 2f);
                v.setPivotY(v.getHeight() / 2f);
                v.setScaleX(pp.sx);
                v.setScaleY(pp.sy);
                v.setRotation(pp.rot);
            }
            if ((channels & CH_TX) != 0) v.setTranslationX(pp.tx);
            if ((channels & CH_TY) != 0) v.setTranslationY(pp.ty);
            if ((channels & CH_CLIP) != 0) {
                final float radius = pp.r;
                v.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                    }
                });
                v.setClipToOutline(true);
            }
        }
        if ((channels & CH_SCALE) != 0 && img instanceof ImageView) applyColor((ImageView) img);
        float a = Droplet.lateAlpha(tau);
        for (View v : late) if (v != null) v.setAlpha(a);
    }

    // ---- round icon buttons ----------------------------------------------------------------

    private static int dimen(Resources res, String pkg, String name, int fallback) {
        int id = res.getIdentifier(name, "dimen", pkg);
        return id != 0 ? res.getDimensionPixelSize(id) : fallback;
    }

    private static final int TAG_STYLED = 0x7f0f0b5a;

    /** Scroll and Send become round icon buttons in a single row. Idempotent and cheap per frame. */
    private void styleButtons(Object outer) throws Exception {
        View share = (View) fButtons.get(outer);
        if (share == null) return;
        View group = (View) fSend.get(outer);                    // btnLongShotViewGroup
        TextView longBtn = (TextView) fLong.get(outer);          // btnLongShot
        Resources res = share.getResources();
        String pkg = share.getContext().getPackageName();
        float dp = res.getDisplayMetrics().density;
        btnD = dimen(res, pkg, "screenshot_thumbnail_btn_height", Math.round(41.5f * dp));
        btnM = dimen(res, pkg, "screenshot_thumbnail_btn_margin_top", Math.round(3.6f * dp));
        int gap = Math.round(8 * dp);
        boolean hasGroup = group != null && longBtn != null && !staticFlagG();

        if (share instanceof TextView) circleStyle((TextView) share, IconDrawable.SEND, btnD);
        if (hasGroup) circleStyle(longBtn, IconDrawable.SCROLL, btnD);

        // centre the row over the thumbnail
        int thumbW = fThumbW.getInt(outer);
        int rowW = hasGroup ? 2 * btnD + gap : btnD;
        int off = Math.max(0, (thumbW - rowW) / 2);

        if (hasGroup) {
            ViewGroup.LayoutParams gl = group.getLayoutParams();
            ViewGroup.MarginLayoutParams gm = gl instanceof ViewGroup.MarginLayoutParams ? (ViewGroup.MarginLayoutParams) gl : null;
            if (gl.width != btnD || gl.height != btnD || (gm != null && gm.leftMargin != off)) {
                gl.width = btnD;
                gl.height = btnD;
                if (gm != null) gm.leftMargin = off;
                group.setLayoutParams(gl);
            }
            ViewGroup.LayoutParams cl = longBtn.getLayoutParams();
            if (cl.width != btnD || cl.height != btnD) {
                cl.width = btnD;
                cl.height = btnD;
                longBtn.setLayoutParams(cl);
            }
        }
        ViewGroup.LayoutParams lp = share.getLayoutParams();
        if (lp instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams sp = (RelativeLayout.LayoutParams) lp;
            boolean done = sp.width == btnD && sp.height == btnD
                    && sp.leftMargin == (hasGroup ? gap : off)
                    && (!hasGroup || (sp.getRule(RelativeLayout.RIGHT_OF) == group.getId()
                    && sp.getRule(RelativeLayout.ALIGN_PARENT_START) == 0
                    && sp.getRule(RelativeLayout.ALIGN_PARENT_LEFT) == 0));
            if (!done) {
                sp.width = btnD;
                sp.height = btnD;
                if (hasGroup) {
                    sp.removeRule(RelativeLayout.BELOW);
                    // the stock layout pins Send to the parent's start, which overrides RIGHT_OF
                    sp.removeRule(RelativeLayout.ALIGN_PARENT_START);
                    sp.removeRule(RelativeLayout.ALIGN_PARENT_LEFT);
                    sp.addRule(RelativeLayout.ALIGN_TOP, group.getId());
                    sp.addRule(RelativeLayout.RIGHT_OF, group.getId());
                    sp.leftMargin = gap;
                    sp.topMargin = 0;
                } else {
                    sp.leftMargin = off;
                }
                share.setLayoutParams(sp);
            }
        }
    }

    private void circleStyle(TextView tv, int icon, int d) {
        if (tv.getTag(TAG_STYLED) != null) return;
        CharSequence label = tv.getText();
        if (label != null && label.length() > 0) tv.setContentDescription(label);
        tv.setText("");
        tv.setCompoundDrawables(null, null, null, null);
        tv.setPadding(0, 0, 0, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xE61C1C1E);
        bg.setStroke(Math.max(1, Math.round(tv.getResources().getDisplayMetrics().density * 0.75f)), 0x33FFFFFF);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, new IconDrawable(icon)});
        int pad = Math.round(d * 0.27f);
        ld.setLayerInset(1, pad, pad, pad, pad);
        tv.setBackground(ld);
        tv.setTag(TAG_STYLED, Boolean.TRUE);
    }

    // ---- liquid ---------------------------------------------------------------------------

    private void applyLiquidUnchecked(Object outer, ValueAnimator va, int channels) throws Exception {
        float tau = va.getAnimatedFraction();
        View[] late = lateViews(outer);
        View img = (View) fImg.get(outer);
        View ovl = (View) fOverlay.get(outer);
        if (tau >= 1f) { // stock final thumbnail takes over exactly where the shader ended
            for (int i = 0; i < late.length; i++) if (late[i] != null) late[i].setAlpha(savedAlpha[i]);
            if (img != null) img.setRenderEffect(null);
            if (ovl != null) ovl.setVisibility(View.VISIBLE);
            return;
        }
        if (img == null || ovl == null) return;
        if (liquidShader == null) {
            try {
                liquidShader = new RuntimeShader(Liquid.AGSL);
            } catch (Throwable t) {
                liquidBroken = true; // style() now falls back to polaroid
                log(Log.ERROR, TAG, "liquid shader failed to compile", t);
                return;
            }
        }
        // the shader draws everything in screen space, so keep the stock transforms neutral
        for (View v : new View[]{img, ovl}) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            v.setRotation(0f);
            v.setClipToOutline(false);
        }
        ovl.setVisibility(View.INVISIBLE); // the stock white flash overlay would cover the screen

        if (tau != liquidTau) {
            liquidTau = tau;
            float w = img.getWidth(), h = img.getHeight();
            float u = Math.max(0f, Math.min(1f, (tau - 0.14f) / 0.80f));
            float po = liquidSpring.getInterpolation(u);
            float pc = Math.min(po, 1f);
            float env = (float) Math.pow(Math.sin(Math.PI * u), 1.4);
            float tl = fLeftX.getFloat(outer);
            float tw = fThumbW.getInt(outer), th = fThumbH.getInt(outer);
            float tb = h - fTop.getInt(outer);
            RuntimeShader s = liquidShader;
            s.setFloatUniform("res", w, h);
            s.setFloatUniform("t", tau);
            s.setFloatUniform("pc", pc);
            s.setFloatUniform("po", po);
            s.setFloatUniform("env", env);
            s.setFloatUniform("amp", morph());
            s.setFloatUniform("tl", tl);
            s.setFloatUniform("tr", tl + tw);
            s.setFloatUniform("tt", tb - th);
            s.setFloatUniform("tb", tb);
            s.setFloatUniform("r0", fRadiusStart.getFloat(outer));
            s.setFloatUniform("rT", fRadiusBtn.getFloat(outer));
            s.setFloatUniform("cell", Math.max(4f, Liquid.CELL_FRACTION * w * dots()));
            img.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "image"));
        }
        float a = Droplet.lateAlpha(tau);
        for (View v : late) if (v != null) v.setAlpha(a);
    }

    private void tune(ValueAnimator a, int kind) {
        if (custom()) {
            if (kind == 4) a.setInterpolator(t -> Droplet.early(t)); // shadow scale: finish early
            else a.setInterpolator(new LinearInterpolator());
            a.setDuration((long) ((liquid() ? 1300L : polaroid() ? 1200L : 900L) * speed()));
            return;
        }
        float response = kind == 1 ? 0.75f : kind == 2 ? 0.77f : 0.86f; // stock values
        a.setInterpolator(new SpringInterpolator(damping(), response));
        a.setDuration((long) (a.getDuration() * speed()));
    }
}
