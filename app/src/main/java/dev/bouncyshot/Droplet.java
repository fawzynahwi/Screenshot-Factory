package dev.bouncyshot;

/**
 * Choreography of the droplet animation, as a pure function of progress (tau, 0..1).
 *
 * The screenshot view is full-screen sized and is scaled / translated about its centre, with a
 * rounded-rect clip in its own (unscaled) coordinates. The pose describes that transform:
 *
 *  A  gather : the screen pinches into a circle (clip goes rect -> circle) while shrinking
 *  B  fall   : the circle falls with gravity, stretching tall and drifting to the target side
 *  C  smack  : it hits the floor and squashes flat and wide
 *  D  reform : it springs back (jiggle) and grows upward into the thumbnail rectangle
 *
 * At tau = 1 the pose equals the stock final pose, so the hook simply stops overriding there.
 */
public final class Droplet {
    private Droplet() {}

    public static final float A = 0.20f, B = 0.54f, C = 0.64f;

    public static final class Pose {
        public float tx, ty;   // translation of the view centre, px
        public float sx, sy;   // scale
        public float hh;       // clip half-height in view-local px (clip is centred vertically)
        public float r;        // clip corner radius in view-local px
    }

    /**
     * @param w         view width (screen width)
     * @param h         view height (screen height)
     * @param sF        stock final scale
     * @param r0        stock start corner radius
     * @param rEnd      stock end corner radius (view-local)
     * @param txEnd     stock final X translation
     * @param floorEdge screen Y of the thumbnail's bottom edge
     * @param size      droplet diameter relative to the thumbnail width (e.g. 1.25)
     * @param stretch   extra height while falling (e.g. 0.30)
     * @param squash    height factor at impact (e.g. 0.55)
     */
    public static void pose(Pose o, float tau, float w, float h, float sF, float r0, float rEnd,
                            float txEnd, float floorEdge, float size, float stretch, float squash) {
        final float sC = sF * size;
        final float R = w / 2f;
        final float syI = 1f + stretch;
        final float tyA = -0.04f * h;

        if (tau < A) {
            float u = tau / A;
            o.hh = lerp(h / 2f, R, easeInOut(u));
            o.r = lerp(r0, R, easeInOut(u));
            o.sx = o.sy = lerp(1f, sC, easeOut(u));
            o.tx = 0f;
            o.ty = lerp(0f, tyA, easeOut(u));
        } else if (tau < B) {
            float u = (tau - A) / (B - A);
            float sym = 1f + stretch * (float) Math.pow(u, 1.5);
            o.hh = R;
            o.r = R;
            o.sy = sC * sym;
            o.sx = sC / (float) Math.sqrt(sym);
            o.tx = txEnd * smooth(u);
            float tyI = floorEdge - R * sC * syI - h / 2f;
            o.ty = lerp(tyA, tyI, u * u);
        } else if (tau < C) {
            float u = (tau - B) / (C - B);
            float sym = lerp(syI, squash, easeOut(u));
            o.hh = R;
            o.r = R;
            o.sy = sC * sym;
            o.sx = sC / (float) Math.sqrt(sym);
            o.tx = txEnd;
            o.ty = floorEdge - o.hh * o.sy - h / 2f;
        } else {
            float u = (Math.min(tau, 1f) - C) / (1f - C);
            float e2 = easeInOut(Math.min(1f, u / 0.75f));
            float s = lerp(sC, sF, easeOut(u));
            float dev = (float) (Math.exp(-5.0 * u) * Math.cos(2.0 * Math.PI * 1.2 * u)) * (1f - u);
            float sym = 1f + (squash - 1f) * dev;
            o.hh = lerp(R, h / 2f, e2);
            o.r = lerp(R, rEnd, e2);
            o.sy = s * sym;
            o.sx = s / (float) Math.sqrt(sym);
            o.tx = txEnd;
            o.ty = floorEdge - o.hh * o.sy - h / 2f;
        }
        // keep the corner radius valid for the clip rect
        o.r = Math.min(o.r, Math.min(w, 2f * o.hh) / 2f);
    }

    /** Alpha for things that should only appear once the thumbnail has formed. */
    public static float lateAlpha(float tau) {
        float x = clamp01((tau - 0.84f) / 0.14f);
        return x * x * (3f - 2f * x);
    }

    /** Interpolator for the shadow scale: finishes early, long before it becomes visible. */
    public static float early(float t) {
        return easeOut(clamp01(t / 0.7f));
    }

    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float clamp01(float x) { return x < 0f ? 0f : (x > 1f ? 1f : x); }
    static float easeOut(float u) { float v = 1f - u; return 1f - v * v * v; }
    static float easeInOut(float u) { return u < 0.5f ? 4f * u * u * u : 1f - (float) Math.pow(-2f * u + 2f, 3) / 2f; }
    static float smooth(float u) { return u * u * (3f - 2f * u); }
}
