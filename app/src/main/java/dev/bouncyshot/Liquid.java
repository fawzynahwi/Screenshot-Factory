package dev.bouncyshot;

/**
 * Liquid morph: one AGSL fragment shader (Android 13+) that draws the whole animation on the
 * screenshot view. For every output pixel it works out where that pixel comes from in the
 * screenshot, so the content itself bends while it pours into the corner:
 *
 *  - funnel : rows near the target corner start moving first, the top rows lag behind
 *  - ripple : a wave runs through the shape and the content, strongest mid-way, zero at the end
 *  - bounce : the spring overshoot squashes the shape a little when it lands
 *  - glow   : a translucent gradient plus a tiny dot grid, bottom only, fading out upward
 *
 * At progress 1 the shape is exactly the stock thumbnail, so the effect is simply removed there.
 */
public final class Liquid {
    private Liquid() {}

    public static final float DOT_RADIUS = 0.22f;   // dot radius as a fraction of the cell
    public static final float CELL_FRACTION = 0.018f; // cell size as a fraction of the view width at 100%

    public static final String AGSL = "" +
            "uniform shader image;\n" +
            "uniform float2 res;\n" +      // view size in px
            "uniform float t;\n" +         // animation progress 0..1
            "uniform float pc;\n" +        // morph progress, clamped to 1
            "uniform float po;\n" +        // morph progress with the spring overshoot
            "uniform float env;\n" +       // wobble envelope 0..1..0
            "uniform float amp;\n" +       // user strength multiplier
            "uniform float tl;\n" +        // target thumbnail rect (px)
            "uniform float tr;\n" +
            "uniform float tt;\n" +
            "uniform float tb;\n" +
            "uniform float r0;\n" +        // corner radius at the start / end (px)
            "uniform float rT;\n" +
            "uniform float cell;\n" +      // dot grid cell (px, in screenshot space)
            "\n" +
            "float sm(float x) { x = clamp(x, 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }\n" +
            "\n" +
            "float3 pal(float phi) {\n" +
            "  float p = fract(phi) * 4.0;\n" +
            "  float3 a = float3(66.0, 133.0, 244.0) / 255.0;\n" +
            "  float3 b = float3(155.0, 114.0, 255.0) / 255.0;\n" +
            "  float3 c = float3(255.0, 92.0, 140.0) / 255.0;\n" +
            "  float3 d = float3(255.0, 176.0, 46.0) / 255.0;\n" +
            "  if (p < 1.0) return mix(a, b, p);\n" +
            "  if (p < 2.0) return mix(b, c, p - 1.0);\n" +
            "  if (p < 3.0) return mix(c, d, p - 2.0);\n" +
            "  return mix(d, a, p - 3.0);\n" +
            "}\n" +
            "\n" +
            "half4 main(float2 fc) {\n" +
            "  float W = res.x;\n" +
            "  float H = res.y;\n" +
            "  float yn = fc.y / H;\n" +
            "  float e = env * amp;\n" +
            // ---- per-row funnel ----
            "  float delay = 0.42 * (1.0 - yn);\n" +
            "  float h = sm((pc - delay) / (1.0 - delay));\n" +
            "  float xo = 0.055 * W * e * sin(6.2831853 * (1.3 * yn - 2.2 * t));\n" +
            "  float sq = max(0.0, po - 1.0) / 0.08;\n" +
            "  float xl = h * tl + xo - sq * 0.05 * W * h;\n" +
            "  float xr = W + (tr - W) * h + xo + sq * 0.05 * W * h;\n" +
            "  float gtop = sm((pc - 0.25) / 0.75);\n" +
            "  float yTop = tt * gtop + max(0.0, po - 1.0) * tt * 0.9;\n" +
            "  float yBot = mix(H, tb, pc);\n" +
            "  float hS = max(yBot - yTop, 1.0);\n" +
            "  float wS = max(xr - xl, 1.0);\n" +
            "  float u0 = (fc.x - xl) / wS;\n" +
            "  float v0 = (fc.y - yTop) / hS;\n" +
            // ---- rounded-rect mask of the deformed shape ----
            "  float px = (u0 - 0.5) * wS;\n" +
            "  float py = (v0 - 0.5) * hS;\n" +
            "  float rr = mix(r0, rT, pc);\n" +
            "  float2 q = float2(abs(px) - (wS * 0.5 - rr), abs(py) - (hS * 0.5 - rr));\n" +
            "  float sdf = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rr;\n" +
            "  float mask = clamp(0.5 - sdf, 0.0, 1.0);\n" +
            "  if (mask <= 0.0) return half4(0.0);\n" +
            // ---- liquid ripple inside the content ----
            "  float us = u0 + 0.010 * e * sin(6.2831853 * (3.0 * v0 - 2.5 * t));\n" +
            "  float vs = v0 + 0.008 * e * sin(6.2831853 * (2.2 * u0 + 1.8 * t));\n" +
            "  float2 sp = float2(clamp(us, 0.0, 1.0) * W, clamp(vs, 0.0, 1.0) * H);\n" +
            "  float3 col = image.eval(sp).rgb;\n" +
            // ---- bottom-only gradient + tiny dots, attached to the content ----
            "  float hg = 0.20 + 0.34 * sm(t / 0.25);\n" +
            "  float gw = sm((vs - (1.0 - hg)) / hg);\n" +
            "  float eg = sm(t / 0.05) * (1.0 - sm((t - 0.42) / 0.38));\n" +
            "  float gwe = gw * eg;\n" +
            "  float3 G = pal(0.9 * us + 0.5 * t) * 1.05;\n" +
            "  float2 cid = floor(sp / cell);\n" +
            "  float2 cc = (cid + 0.5) * cell;\n" +
            "  float scale = sqrt((wS / W) * (hS / H));\n" +
            "  float cover = clamp((cell * " + DOT_RADIUS + " - length(sp - cc)) * scale + 0.5, 0.0, 1.0);\n" +
            "  float a = cover * clamp(gwe * 1.25, 0.0, 1.0);\n" +
            "  float3 dc = clamp(image.eval(cc).rgb * 1.2 + 0.08, 0.0, 1.0);\n" +
            "  float mg = clamp(gwe * 1.2, 0.0, 1.0) * 0.8;\n" +
            "  float3 dotcol = mix(dc, G, mg);\n" +
            "  float3 outc = mix(col, dotcol, a);\n" +
            "  float wa = 0.40 * gwe;\n" +
            "  outc = 1.0 - (1.0 - outc) * (1.0 - G * wa);\n" +
            // ---- quick flash, bottom only ----
            "  float fl = 0.50 * exp(-t / 0.05) * sm((vs - 0.45) / 0.55);\n" +
            "  outc = mix(outc, float3(1.0), fl);\n" +
            "  return half4(half3(outc * mask), half(mask));\n" +
            "}\n";
}
