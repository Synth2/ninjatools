package net.homer.ninjatools;

import java.util.Random;

/**
 * Heavenly Drill rework (2026-11-11, from the user's Storm Connections clip), as plain geometry like ShurikenFx (no
 * Minecraft classes: tools/preview/fx/HeavenlyPreview.java draws this very code from the player's camera). All
 * positions are relative to the camera, in world axes. Two passes: SOFT (see-through, far to near) and GLOW (added).
 *
 *  comet      - the target flying off as a fireball: white-hot heart, orange halo, a tapered red-orange tail.
 *  trail      - the same tail, thinner and gold, behind Naruto while he rushes after them.
 *  groundBurn - the burning streak the comet leaves along the ground: hot when fresh, embers, then gone.
 *  cloudPunch - going up through the cloud layer: a white shock ring and a puff torus bursting outward.
 *  cloudSpiral- coming back down: a slow spiral of white cloud bands round a dark hole in the cloud layer.
 *  beam       - the long red streak from the sky down to the falling target.
 *  dome       - the impact: a dark dome flash, then a huge red-orange dome with a white-blue heart and a ground ring.
 */
final class HeavenlyFx {
    static final int SOFT = ShurikenFx.SOFT;
    static final int GLOW = ShurikenFx.GLOW;
    static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    static final float[] HOT = {1.0F, 0.93F, 0.70F};
    static final float[] ORANGE = {1.0F, 0.52F, 0.12F};
    static final float[] RED = {0.95F, 0.16F, 0.06F};
    static final float[] DARK_RED = {0.35F, 0.04F, 0.02F};
    static final float[] GOLD = {1.0F, 0.75F, 0.25F};
    static final float[] CORE_BLUE = {0.70F, 0.88F, 1.0F};
    static final float[] CLOUD = {0.96F, 0.97F, 1.0F};
    static final float[] SHADOW = {0.10F, 0.11F, 0.16F};
    static final float[] SKY = {0.42F, 0.62F, 0.98F};
    private static final float TAU = (float) (Math.PI * 2.0D);
    private static final float[] UP = {0.0F, 1.0F, 0.0F};

    private HeavenlyFx() {
    }

    // ---- comet and rush trail ----------------------------------------------------------------------------------

    /** The target as a fireball at c flying along dir (unit), heart radius R, tail length L. */
    static void comet(ShurikenFx.Mesh m, float[] c, float[] dir, float R, float L, double time, long seed) {
        float[][] f = ShurikenFx.facing(c);
        // Tail first (far end soft), a few flickering tongues round the main one.
        Random r = new Random(seed);
        float[] tailEnd = mad(c, dir, -L);
        taper(m, GLOW, c, tailEnd, R * 1.35F, ORANGE, 0.75F, 0.0F);
        taper(m, GLOW, c, mad(c, dir, -L * 0.55F), R * 0.7F, HOT, 0.9F, 0.0F);
        taper(m, SOFT, c, tailEnd, R * 1.8F, RED, 0.35F, 0.0F);
        for (int i = 0; i < 5; i++) {
            float a = r.nextFloat() * TAU + (float) (time * (0.6 + r.nextFloat()) % TAU);
            float off = R * (0.5F + r.nextFloat() * 0.6F);
            float[] side = add(mul(f[0], (float) Math.cos(a) * off), mul(f[1], (float) Math.sin(a) * off));
            float flick = 0.55F + 0.45F * (float) Math.sin(time * 1.7 + i * 2.1);
            taper(m, GLOW, add(c, mul(side, 0.4F)), add(mad(c, dir, -L * (0.3F + 0.25F * flick)), side), R * 0.45F, ORANGE, 0.55F, 0.0F);
        }
        // The heart: discs facing the eye.
        disc(m, SOFT, c, f[0], f[1], R * 2.2F, 28, stop(0.0F, RED, 0.45F), stop(1.0F, RED, 0.0F));
        disc(m, GLOW, c, f[0], f[1], R * 1.5F, 28, stop(0.0F, ORANGE, 0.9F), stop(1.0F, ORANGE, 0.0F));
        disc(m, GLOW, c, f[0], f[1], R * 0.75F, 24, stop(0.0F, WHITE, 1.0F), stop(0.6F, HOT, 0.8F), stop(1.0F, HOT, 0.0F));
    }

    /** Naruto rushing: a thin gold tail behind c along -dir. */
    static void trail(ShurikenFx.Mesh m, float[] c, float[] dir, float L, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        taper(m, GLOW, c, mad(c, dir, -L), 0.55F, GOLD, 0.65F * alpha, 0.0F);
        taper(m, GLOW, c, mad(c, dir, -L * 0.6F), 0.22F, HOT, 0.8F * alpha, 0.0F);
        taper(m, SOFT, c, mad(c, dir, -L), 0.9F, RED, 0.25F * alpha, 0.0F);
    }

    // ---- the burning streak on the ground ------------------------------------------------------------------------

    static final float BURN_HOT = 10.0F;
    static final float BURN_LIFE = 70.0F;

    /** pts = ground points in path order (camera-relative), ages = ticks since each was laid. */
    static void groundBurn(ShurikenFx.Mesh m, float[][] pts, float[] ages, int n, double time) {
        for (int i = 0; i + 1 < n; i++) {
            float[] a = pts[i];
            float[] b = pts[i + 1];
            float[] d = sub(b, a);
            if (len(d) < 1.0E-3F || len(d) > 8.0F) {
                continue;
            }
            float[] side = norm(cross(UP, d));
            float ka = heat(ages[i]);
            float kb = heat(ages[i + 1]);
            float ea = ember(ages[i]);
            float eb = ember(ages[i + 1]);
            if (ea <= 0.01F && eb <= 0.01F) {
                continue;
            }
            float[] a0 = lift(a, 0.04F);
            float[] b0 = lift(b, 0.04F);
            // Scorch: a dark band, wider.
            band(m, SOFT, a0, b0, side, 1.5F, SHADOW, 0.55F * ea, 0.55F * eb);
            // Embers: red, then the hot line on top while fresh.
            band(m, GLOW, lift(a, 0.06F), lift(b, 0.06F), side, 0.9F, RED, 0.6F * ea, 0.6F * eb);
            band(m, GLOW, lift(a, 0.08F), lift(b, 0.08F), side, 0.45F, ORANGE, 0.9F * ka, 0.9F * kb);
            band(m, GLOW, lift(a, 0.1F), lift(b, 0.1F), side, 0.18F, HOT, ka, kb);
            // Flame licks standing up off the hot part.
            if (ka > 0.2F && i % 2 == 0) {
                float h = 0.9F + 0.6F * (float) Math.abs(Math.sin(time * 0.9 + i * 1.3));
                float[] top = lift(a, h * ka * 1.6F);
                taper(m, GLOW, a, top, 0.35F, ORANGE, 0.7F * ka, 0.0F);
                taper(m, GLOW, a, lift(a, h * ka), 0.15F, HOT, 0.8F * ka, 0.0F);
            }
        }
    }

    private static float heat(float age) {
        return 1.0F - ShurikenFx.smooth(age / BURN_HOT);
    }

    private static float ember(float age) {
        return 1.0F - ShurikenFx.smooth((age - BURN_LIFE * 0.4F) / (BURN_LIFE * 0.6F));
    }

    // ---- cloud layer ---------------------------------------------------------------------------------------------

    static final float PUNCH_LIFE = 30.0F;

    /**
     * Shooting up through the clouds at c (on the cloud layer), seen from below (where Naruto is): the sky showing
     * through the punched hole, a bright rim, light rays round it, and a few puffs thrown out.
     */
    static void cloudPunch(ShurikenFx.Mesh m, float[] c, float age) {
        if (age < 0.0F || age > PUNCH_LIFE) {
            return;
        }
        float k = age / PUNCH_LIFE;
        float fade = 1.0F - ShurikenFx.smooth((k - 0.35F) / 0.65F);
        float grow = 1.0F - (1.0F - k) * (1.0F - k);
        float[] u = {1.0F, 0.0F, 0.0F};
        float[] v = {0.0F, 0.0F, 1.0F};
        float hole = 2.5F + 9.0F * grow;
        float[] under = lift(c, -0.4F);
        disc(m, SOFT, under, u, v, hole, 36, stop(0.0F, SKY, 0.95F * fade), stop(0.8F, SKY, 0.9F * fade), stop(1.0F, SKY, 0.0F));
        ring(m, GLOW, lift(under, -0.05F), u, v, hole, 0.9F, WHITE, 0.9F * fade);
        // Rays fanning out from the rim, along the underside of the layer.
        for (int i = 0; i < 22; i++) {
            float a = TAU * i / 22.0F + 0.13F * (i % 3);
            float[] dir = {(float) Math.cos(a), 0.0F, (float) Math.sin(a)};
            float lenR = (6.0F + 8.0F * ((i * 7) % 5) / 4.0F) * (0.6F + grow);
            taper2(m, GLOW, mad(under, dir, hole + 0.6F), mad(under, dir, hole + lenR), 0.12F, WHITE, 0.7F * fade, 0.0F);
        }
        Random r = new Random(77L);
        for (int i = 0; i < 12; i++) {
            float a = TAU * i / 12.0F + r.nextFloat() * 0.3F;
            float rad = hole + 1.0F + 4.0F * grow * r.nextFloat();
            float[] p = add(c, new float[] {(float) Math.cos(a) * rad, -1.0F + 2.0F * r.nextFloat(), (float) Math.sin(a) * rad});
            float[][] f = ShurikenFx.facing(p);
            float s = 1.5F + 1.5F * r.nextFloat();
            disc(m, SOFT, p, f[0], f[1], s, 16, stop(0.0F, CLOUD, 0.8F * fade), stop(0.6F, CLOUD, 0.45F * fade), stop(1.0F, CLOUD, 0.0F));
        }
    }

    static final float SPIRAL_LIFE = 90.0F;

    /** Coming down: a slowly turning spiral of cloud bands, radius R, round a dark hole, on the layer at c. */
    static void cloudSpiral(ShurikenFx.Mesh m, float[] c, float R, float age) {
        if (age < 0.0F || age > SPIRAL_LIFE) {
            return;
        }
        float in = ShurikenFx.smooth(age / 12.0F);
        float out = 1.0F - ShurikenFx.smooth((age - SPIRAL_LIFE * 0.6F) / (SPIRAL_LIFE * 0.4F));
        float alpha = in * out;
        float[] u = {1.0F, 0.0F, 0.0F};
        float[] v = {0.0F, 0.0F, 1.0F};
        float turn = age * 0.035F;
        float[] base = lift(c, 0.6F);
        disc(m, SOFT, lift(c, 0.4F), u, v, R * 0.32F, 36, stop(0.0F, SHADOW, 0.9F * alpha), stop(0.7F, SHADOW, 0.75F * alpha),
                stop(1.0F, SHADOW, 0.0F));
        for (int arm = 0; arm < 4; arm++) {
            float start = arm * TAU / 4.0F + turn;
            spiralArm(m, base, u, v, R * 0.18F, R, start, 1.9F, R * 0.08F, CLOUD, 0.9F * alpha);
        }
        ring(m, SOFT, base, u, v, R * 0.33F, R * 0.04F, CLOUD, 0.9F * alpha);
    }

    /** One log-spiral band from radius r0 to r1, turning `turns` radians, thick in the middle. */
    private static void spiralArm(ShurikenFx.Mesh m, float[] c, float[] u, float[] v, float r0, float r1, float start, float turns,
                                  float halfWidth, float[] rgb, float alpha) {
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            float t0 = i / (float) seg;
            float t1 = (i + 1) / (float) seg;
            float rr0 = r0 * (float) Math.pow(r1 / r0, t0);
            float rr1 = r0 * (float) Math.pow(r1 / r0, t1);
            float a0 = start + turns * t0;
            float a1 = start + turns * t1;
            float w0 = halfWidth * (float) Math.sin(Math.PI * t0) * (0.5F + t0);
            float w1 = halfWidth * (float) Math.sin(Math.PI * t1) * (0.5F + t1);
            float al0 = alpha * (float) Math.min(1.0, Math.sin(Math.PI * t0) * 2.0);
            float al1 = alpha * (float) Math.min(1.0, Math.sin(Math.PI * t1) * 2.0);
            // Soft at both edges: transparent sides, the colour along the middle.
            m.quad(SOFT, vt(around(c, u, v, rr0 - w0, a0), rgb, 0.0F), vt(around(c, u, v, rr1 - w1, a1), rgb, 0.0F),
                    vt(around(c, u, v, rr1, a1), rgb, al1), vt(around(c, u, v, rr0, a0), rgb, al0));
            m.quad(SOFT, vt(around(c, u, v, rr0, a0), rgb, al0), vt(around(c, u, v, rr1, a1), rgb, al1),
                    vt(around(c, u, v, rr1 + w1, a1), rgb, 0.0F), vt(around(c, u, v, rr0 + w0, a0), rgb, 0.0F));
        }
    }

    // ---- the red streak down -------------------------------------------------------------------------------------

    /** From top (where the Rasengan hit) down to the falling target at bottom; alpha fades from the top with time. */
    static void beam(ShurikenFx.Mesh m, float[] top, float[] bottom, float age) {
        float topFade = Math.max(0.0F, 1.0F - age / 50.0F);
        taper2(m, SOFT, bottom, top, 2.6F, RED, 0.45F, 0.15F * topFade);
        taper2(m, GLOW, bottom, top, 1.5F, RED, 0.95F, 0.3F * topFade);
        taper2(m, GLOW, bottom, top, 0.6F, ORANGE, 1.0F, 0.4F * topFade);
        taper2(m, GLOW, bottom, top, 0.22F, HOT, 1.0F, 0.5F * topFade);
    }

    // ---- the impact ----------------------------------------------------------------------------------------------

    static final float DARK_TICKS = 4.0F;
    static final float DOME_GROW = 10.0F;
    static final float DOME_LIFE = 70.0F;

    /** At ground point c, full radius R. */
    static void dome(ShurikenFx.Mesh m, float[] c, float R, float age) {
        if (age < 0.0F || age > DOME_LIFE) {
            return;
        }
        float[] u = {1.0F, 0.0F, 0.0F};
        float[] v = {0.0F, 0.0F, 1.0F};
        if (age < DARK_TICKS) {
            // The dark flash: an inky dome with a white rim, swelling fast.
            float k = age / DARK_TICKS;
            float r = R * (0.25F + 0.35F * k);
            hemisphere(m, SOFT, c, r, r * 0.9F, (facing, out) -> rgba(out, SHADOW, 0.92F));
            ring(m, GLOW, lift(c, 0.2F), u, v, r, R * 0.03F, WHITE, 1.0F);
            return;
        }
        float t = age - DARK_TICKS;
        float grow = ShurikenFx.smooth(t / DOME_GROW);
        float fade = 1.0F - ShurikenFx.smooth((t - (DOME_LIFE - DARK_TICKS) * 0.55F) / ((DOME_LIFE - DARK_TICKS) * 0.45F));
        float r = R * (0.6F + 0.4F * grow);
        float h = r * 0.72F;
        // Shell: red-orange, brighter at the rim (looking along the surface), see-through in the middle.
        hemisphere(m, SOFT, c, r, h, (facing, out) -> {
            float rim = 1.0F - Math.abs(facing);
            rgba(out, mix(RED, ORANGE, rim * rim), (0.6F + 0.4F * rim) * fade);
        });
        hemisphere(m, GLOW, c, r * 1.02F, h * 1.02F, (facing, out) -> {
            float rim = (float) Math.pow(1.0F - Math.abs(facing), 3.0);
            rgba(out, ORANGE, 0.8F * rim * fade);
        });
        // The heart: white-blue, low in the dome.
        float[] heart = lift(c, h * 0.3F);
        float[][] f = ShurikenFx.facing(heart);
        disc(m, GLOW, heart, f[0], f[1], r * 0.55F, 32, stop(0.0F, WHITE, 1.0F * fade), stop(0.35F, CORE_BLUE, 0.85F * fade),
                stop(1.0F, CORE_BLUE, 0.0F));
        // Red glow over the land round it.
        disc(m, GLOW, lift(c, 0.25F), u, v, r * 1.7F, 48, stop(0.55F, RED, 0.5F * fade), stop(1.0F, RED, 0.0F));
        // Dark rim where it meets the ground, and the shock ring running out over the land.
        ring(m, SOFT, lift(c, 0.3F), u, v, r, R * 0.06F, DARK_RED, 0.8F * fade);
        float run = ShurikenFx.smooth(t / 25.0F);
        ring(m, GLOW, lift(c, 0.4F), u, v, r + R * 0.9F * run, R * 0.05F, RED, 0.7F * (1.0F - run) * fade);
    }

    private static void hemisphere(ShurikenFx.Mesh m, int pass, float[] c, float r, float h, ShurikenFx.Shade shade) {
        int lon = 40;
        int lat = 12;
        float[] rgbaOut = new float[4];
        float[][][] g = new float[lat + 1][lon + 1][];
        for (int i = 0; i <= lat; i++) {
            float phi = (float) (Math.PI / 2.0D) * i / lat;
            float cp = (float) Math.cos(phi);
            float sp = (float) Math.sin(phi);
            for (int j = 0; j <= lon; j++) {
                float lam = TAU * j / lon;
                float[] p = {c[0] + r * cp * (float) Math.cos(lam), c[1] + h * sp, c[2] + r * cp * (float) Math.sin(lam)};
                float[] nrm = norm(new float[] {cp * (float) Math.cos(lam) / r, sp / h, cp * (float) Math.sin(lam) / r});
                float pl = len(p);
                float facing = pl < 1.0E-4F ? -1.0F : dot(nrm, p) / pl;
                shade.at(facing, rgbaOut);
                g[i][j] = new float[] {p[0], p[1], p[2], rgbaOut[0], rgbaOut[1], rgbaOut[2], rgbaOut[3]};
            }
        }
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                m.quad(pass, g[i][j], g[i][j + 1], g[i + 1][j + 1], g[i + 1][j]);
            }
        }
    }

    // ---- shapes ----------------------------------------------------------------------------------------------------

    /** A streak from a to b facing the eye, width w at a narrowing to nothing at b. */
    private static void taper(ShurikenFx.Mesh m, int pass, float[] a, float[] b, float w, float[] rgb, float a0, float a1) {
        float[] side = cross(sub(b, a), mul(add(a, b), 0.5F));
        if (len(side) < 1.0E-6F) {
            return;
        }
        side = norm(side);
        int seg = 6;
        for (int i = 0; i < seg; i++) {
            float t0 = i / (float) seg;
            float t1 = (i + 1) / (float) seg;
            float w0 = w * (1.0F - t0);
            float w1 = w * (1.0F - t1);
            float[] p0 = mix(a, b, t0);
            float[] p1 = mix(a, b, t1);
            float al0 = a0 + (a1 - a0) * t0;
            float al1 = a0 + (a1 - a0) * t1;
            // Soft edges: a bright middle strip and two fading sides.
            m.quad(pass, vt(sub(p0, mul(side, w0)), rgb, 0.0F), vt(p0, rgb, al0), vt(p1, rgb, al1), vt(sub(p1, mul(side, w1)), rgb, 0.0F));
            m.quad(pass, vt(p0, rgb, al0), vt(add(p0, mul(side, w0)), rgb, 0.0F), vt(add(p1, mul(side, w1)), rgb, 0.0F), vt(p1, rgb, al1));
        }
    }

    /** Same width all along (a beam), alpha a0 at a, a1 at b. */
    private static void taper2(ShurikenFx.Mesh m, int pass, float[] a, float[] b, float w, float[] rgb, float a0, float a1) {
        float[] side = cross(sub(b, a), mul(add(a, b), 0.5F));
        if (len(side) < 1.0E-6F) {
            return;
        }
        side = mul(norm(side), w);
        int seg = 12;
        for (int i = 0; i < seg; i++) {
            float t0 = i / (float) seg;
            float t1 = (i + 1) / (float) seg;
            float[] p0 = mix(a, b, t0);
            float[] p1 = mix(a, b, t1);
            float al0 = a0 + (a1 - a0) * t0;
            float al1 = a0 + (a1 - a0) * t1;
            m.quad(pass, vt(sub(p0, side), rgb, 0.0F), vt(p0, rgb, al0), vt(p1, rgb, al1), vt(sub(p1, side), rgb, 0.0F));
            m.quad(pass, vt(p0, rgb, al0), vt(add(p0, side), rgb, 0.0F), vt(add(p1, side), rgb, 0.0F), vt(p1, rgb, al1));
        }
    }

    /** A flat band on the ground from a to b, half width hw, soft at the sides. */
    private static void band(ShurikenFx.Mesh m, int pass, float[] a, float[] b, float[] side, float hw, float[] rgb, float aa, float ab) {
        float[] s = mul(side, hw);
        m.quad(pass, vt(sub(a, s), rgb, 0.0F), vt(a, rgb, aa), vt(b, rgb, ab), vt(sub(b, s), rgb, 0.0F));
        m.quad(pass, vt(a, rgb, aa), vt(add(a, s), rgb, 0.0F), vt(add(b, s), rgb, 0.0F), vt(b, rgb, ab));
    }

    private static void disc(ShurikenFx.Mesh m, int pass, float[] c, float[] u, float[] v, float radius, int seg, float[]... stops) {
        for (int k = 0; k + 1 < stops.length; k++) {
            float[] s0 = stops[k];
            float[] s1 = stops[k + 1];
            if (s0[4] <= 0.004F && s1[4] <= 0.004F) {
                continue;
            }
            for (int i = 0; i < seg; i++) {
                float a0 = TAU * i / seg;
                float a1 = TAU * (i + 1) / seg;
                m.quad(pass, sv(around(c, u, v, radius * s0[0], a0), s0), sv(around(c, u, v, radius * s0[0], a1), s0),
                        sv(around(c, u, v, radius * s1[0], a1), s1), sv(around(c, u, v, radius * s1[0], a0), s1));
            }
        }
    }

    private static void ring(ShurikenFx.Mesh m, int pass, float[] c, float[] u, float[] v, float radius, float hw, float[] rgb, float alpha) {
        if (alpha <= 0.004F) {
            return;
        }
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            float a0 = TAU * i / seg;
            float a1 = TAU * (i + 1) / seg;
            float[] i0 = around(c, u, v, Math.max(0.0F, radius - hw), a0);
            float[] i1 = around(c, u, v, Math.max(0.0F, radius - hw), a1);
            float[] m0 = around(c, u, v, radius, a0);
            float[] m1 = around(c, u, v, radius, a1);
            float[] o0 = around(c, u, v, radius + hw, a0);
            float[] o1 = around(c, u, v, radius + hw, a1);
            m.quad(pass, vt(i0, rgb, 0.0F), vt(i1, rgb, 0.0F), vt(m1, rgb, alpha), vt(m0, rgb, alpha));
            m.quad(pass, vt(m0, rgb, alpha), vt(m1, rgb, alpha), vt(o1, rgb, 0.0F), vt(o0, rgb, 0.0F));
        }
    }

    // ---- small maths ---------------------------------------------------------------------------------------------

    static float[] stop(float t, float[] rgb, float a) {
        return new float[] {t, rgb[0], rgb[1], rgb[2], a};
    }

    private static float[] sv(float[] p, float[] s) {
        return new float[] {p[0], p[1], p[2], s[1], s[2], s[3], Math.min(1.0F, Math.max(0.0F, s[4]))};
    }

    private static float[] vt(float[] p, float[] rgb, float a) {
        return new float[] {p[0], p[1], p[2], rgb[0], rgb[1], rgb[2], Math.min(1.0F, Math.max(0.0F, a))};
    }

    private static void rgba(float[] out, float[] rgb, float a) {
        out[0] = rgb[0];
        out[1] = rgb[1];
        out[2] = rgb[2];
        out[3] = Math.min(1.0F, Math.max(0.0F, a));
    }

    private static float[] around(float[] c, float[] u, float[] v, float r, float a) {
        float cs = (float) Math.cos(a) * r;
        float sn = (float) Math.sin(a) * r;
        return new float[] {c[0] + u[0] * cs + v[0] * sn, c[1] + u[1] * cs + v[1] * sn, c[2] + u[2] * cs + v[2] * sn};
    }

    static float[] lift(float[] p, float h) {
        return new float[] {p[0], p[1] + h, p[2]};
    }

    static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static float[] sub(float[] a, float[] b) {
        return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static float[] mul(float[] a, float s) {
        return new float[] {a[0] * s, a[1] * s, a[2] * s};
    }

    static float[] mad(float[] a, float[] b, float s) {
        return new float[] {a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float len(float[] a) {
        return (float) Math.sqrt(dot(a, a));
    }

    static float[] norm(float[] a) {
        float l = len(a);
        return l < 1.0E-8F ? new float[] {0.0F, 1.0F, 0.0F} : mul(a, 1.0F / l);
    }

    private static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }
}
