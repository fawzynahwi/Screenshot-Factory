package dev.bouncyshot;

/**
 * Polaroid choreography as a pure function of progress (tau, 0..1).
 *
 *  1  flash   : the screen blows out to white and fades back
 *  2  snap    : the screen shrinks into a tilted instant photo (white card around it)
 *  3  drop    : the photo drops to the bottom corner, swinging upright
 *  4  settle  : it lands with a squash and a wobble; the card melts away
 *
 * The photo "develops" the whole time: it starts washed out and grey and ends in full colour.
 * At tau = 1 the pose equals the stock final pose, so the hook stops overriding there.
 */
public final class Polaroid {
    private Polaroid() {}

    /** Photo scale divided by card scale (the card is this much bigger than the photo). */
    public static final float CARD_INSET = 0.84f;
    /** Card centre sits this far below the photo centre (fraction of view height, photo-local). */
    public static final float CARD_OFFSET = 0.04f;

    public static final class Pose {
        public float tx, ty, sx, sy, rot; // photo transform (rot in degrees, clockwise)
        public float r;                   // photo clip corner radius (view-local px)
        public float sat, bright, flash;  // colour: saturation 0..1, brightness factor, white flash 0..1
        public float cardAlpha;           // 1 = white card fully visible
    }

    public static void pose(Pose o, float tau, float w, float h, float sF, float r0, float rEnd,
                            float txEnd, float floorEdge) {
        final float s0 = 0.50f, ty0 = -0.10f * h, rot0 = -7f;
        final float rP = 0.049f * w, dx = 0.029f * w;
        final float sxE = sF * 1.06f, syE = sF * 0.90f;

        o.flash = tau < 0.25f ? 0.9f * (float) Math.exp(-tau / 0.05f) : 0f;
        float dv = easeInOut(clamp01((tau - 0.22f) / 0.73f));
        o.sat = dv;
        o.bright = lerp(1.45f, 1f, dv);
        o.cardAlpha = 1f - smooth(clamp01((tau - 0.68f) / 0.28f));

        if (tau < 0.04f) {
            o.tx = 0; o.ty = 0; o.sx = 1; o.sy = 1; o.rot = 0; o.r = r0;
        } else if (tau < 0.32f) {
            float e = easeOut((tau - 0.04f) / 0.28f);
            o.tx = 0; o.ty = lerp(0, ty0, e);
            o.sx = o.sy = lerp(1, s0, e);
            o.rot = lerp(0, rot0, e);
            o.r = lerp(r0, rP, e);
        } else if (tau < 0.62f) {
            float u = (tau - 0.32f) / 0.30f, e = u * u, ex = easeInOut(u);
            o.tx = lerp(0, txEnd + dx, ex);
            o.ty = lerp(ty0, pinned(floorEdge, h, syE), e);
            o.sx = lerp(s0, sxE, e);
            o.sy = lerp(s0, syE, e);
            o.rot = lerp(rot0, 5f, ex);
            o.r = lerp(rP, rEnd, e);
        } else {
            float u = (Math.min(tau, 1f) - 0.62f) / 0.38f;
            float p = spring(u, 4.5f, 1.3f);
            o.sy = sF * (1f - 0.10f * p);
            o.sx = sF * (1f + 0.06f * p);
            o.tx = txEnd + dx * p;
            o.ty = pinned(floorEdge, h, o.sy);
            o.rot = 5f * p;
            o.r = rEnd;
        }
    }

    /** Translation that keeps the photo's bottom edge on the floor. */
    private static float pinned(float floorEdge, float h, float sy) {
        return floorEdge - (h / 2f) * sy - h / 2f;
    }

    static float spring(float u, float k, float f) {
        return (float) (Math.exp(-k * u) * Math.cos(2.0 * Math.PI * f * u)) * (1f - u);
    }

    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float clamp01(float x) { return x < 0f ? 0f : (x > 1f ? 1f : x); }
    static float easeOut(float u) { float v = 1f - u; return 1f - v * v * v; }
    static float easeInOut(float u) { return u < 0.5f ? 4f * u * u * u : 1f - (float) Math.pow(-2f * u + 2f, 3) / 2f; }
    static float smooth(float u) { return u * u * (3f - 2f * u); }
}
