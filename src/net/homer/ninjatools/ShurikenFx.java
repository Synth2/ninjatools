package net.homer.ninjatools;

import java.util.Arrays;
import java.util.Random;

/**
 * The remade Rasenshuriken (user references, 2026-11-10: the ball seen from above = a bright white four-armed pinwheel
 * round a small cyan heart inside a thin translucent shell; the blast = a pale cyan ball wound round with countless
 * white wind bands, loose bands sweeping round outside it), as plain geometry: quads with a colour and alpha per
 * corner, in two passes (SOFT = ordinary see-through, drawn far to near, so it reads against a bright sky; GLOW =
 * added light on top). No Minecraft classes on purpose: tools/preview/fx/ShurikenPreview.java draws this very code
 * offline from the player's camera, so what is checked there is what the game shows (RasenshurikenClient feeds it
 * to the screen). All positions are relative to the camera, in world axes.
 */
final class ShurikenFx {
    static final int SOFT = 0;
    static final int GLOW = 1;
    /** Wind Release: the default accent. */
    static final float[] WIND = {0.40F, 0.80F, 1.0F};
    private static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    private static final float[] UP = {0.0F, 1.0F, 0.0F};
    private static final float PI = (float) Math.PI;
    private static final float TAU = (float) (Math.PI * 2.0D);

    private ShurikenFx() {
    }

    /** Quads of both passes: 4 corners of x y z r g b a each. */
    static final class Mesh {
        static final int STRIDE = 28;
        final float[][] data = {new float[STRIDE * 4096], new float[STRIDE * 2048]};
        final int[] quads = new int[2];
        /** While fadeOver > 0, everything nearer the eye than fadeFrom + fadeOver thins out to nothing at fadeFrom. */
        float fadeFrom;
        float fadeOver;

        void clear() {
            quads[0] = 0;
            quads[1] = 0;
            fadeOver = 0.0F;
        }

        private int corner;

        void quad(int pass, float[] a, float[] b, float[] c, float[] d) {
            put(pass, a[0], a[1], a[2], a[3], a[4], a[5], a[6]);
            put(pass, b[0], b[1], b[2], b[3], b[4], b[5], b[6]);
            put(pass, c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            put(pass, d[0], d[1], d[2], d[3], d[4], d[5], d[6]);
        }

        /** One corner; every fourth closes a quad (dropped if it can't be seen). A quad's corners must not be mixed with another pass's. */
        void put(int pass, float x, float y, float z, float r, float g, float b, float a) {
            int base = quads[pass] * STRIDE;
            int at = base + corner * 7;
            if (at + 7 > data[pass].length) {
                data[pass] = Arrays.copyOf(data[pass], data[pass].length * 2);
            }
            float[] out = data[pass];
            if (fadeOver > 0.0F) {
                a *= smooth(((float) Math.sqrt(x * x + y * y + z * z) - fadeFrom) / fadeOver);
            }
            out[at] = x;
            out[at + 1] = y;
            out[at + 2] = z;
            out[at + 3] = r;
            out[at + 4] = g;
            out[at + 5] = b;
            out[at + 6] = a < 0.0F ? 0.0F : Math.min(a, 1.0F);
            if (++corner == 4) {
                corner = 0;
                if (out[base + 6] > 0.004F || out[base + 13] > 0.004F || out[base + 20] > 0.004F || out[base + 27] > 0.004F) {
                    quads[pass]++;
                }
            }
        }
    }

    // ---- the ball ------------------------------------------------------------------------------------------------

    /**
     * The Rasenshuriken itself at c, its blades turning in the plane with normal n, blade radius R.
     * form 0..1 = forming in the hand (the heart first, then the blades unfold), 1 = whole. dim = overall alpha
     * (the thrower's own first-person view). wake = the flight direction while thrown, else null.
     */
    static void ball(Mesh m, float[] c, float[] n, float R, float form, double time, long seed, float[] accent, float dim, float[] wake) {
        float[] tint = accent != null ? accent : WIND;
        float[] pale = mix(WHITE, tint, 0.38F);
        float[][] f = facing(c);
        float[][] pl = plane(n);
        float heart = smooth(form / 0.35F);
        float open = smooth((form - 0.22F) / 0.78F);
        float rb = R * (0.3F + 0.7F * open);
        float spin = ang(-time * 0.85D);

        if (wake != null) {
            wake(m, c, pl[2], wake, R, time, seed, pale, dim);
        }
        // Light round the whole thing.
        disc(m, GLOW, c, f[0], f[1], R * 1.3F * (0.45F + 0.55F * open), 28,
                stop(0.0F, tint, 0.40F * dim * heart), stop(0.35F, tint, 0.20F * dim * heart), stop(1.0F, tint, 0.0F));
        if (open > 0.02F) {
            float sweep = 1.22F * (0.55F + 0.45F * open);
            float width = 0.98F;
            // Afterimages of the turning blades, then their glow, then the blades.
            float[] ghost = {0.30F, 0.17F, 0.08F};
            for (int g = 2; g >= 0; g--) {
                arms(m, SOFT, c, pl[0], pl[1], rb, spin + (g + 1) * 0.17F, sweep, width, 1.0F, pale, pale, pale, ghost[g] * open * dim, 0.5F);
            }
            arms(m, GLOW, c, pl[0], pl[1], rb * 1.05F, spin, sweep, width * 1.3F, 1.0F, tint, tint, tint, 0.26F * open * dim, 0.6F);
            arms(m, SOFT, c, pl[0], pl[1], rb, spin, sweep, width, 0.13F, WHITE, mix(WHITE, tint, 0.14F), mix(WHITE, tint, 0.8F), 0.97F * open * dim, 0.9F);
            // Thin wind lines whirling over the blades.
            Random rnd = new Random(seed * 31L + 5L);
            for (int i = 0; i < 6; i++) {
                float rad = rb * (0.32F + 0.62F * rnd.nextFloat());
                float start = ang(-time * (1.25D + 0.5D * rnd.nextFloat()) + rnd.nextFloat() * 6.28D);
                float span = 0.55F + 0.6F * rnd.nextFloat();
                planeArc(m, SOFT, c, pl[0], pl[1], rad, start, span, R * 0.012F, WHITE, 0.5F * open * dim);
            }
            // The rim, and the thin shell round it (seen as a circle from above, as a lens from the side).
            ring(m, SOFT, c, pl[0], pl[1], rb * 1.0F, R * 0.014F, pale, 0.6F * open * dim);
            final float shellAlpha = open * dim;
            ellipsoid(m, SOFT, c, pl[0], pl[1], pl[2], rb * 1.09F, rb * 0.40F, 44, 14, (facing, out) -> {
                float k = (float) Math.pow(1.0F - Math.abs(facing), 2.4D);
                rgba(out, pale, 0.55F * k * shellAlpha);
            });
            ellipsoid(m, GLOW, c, pl[0], pl[1], pl[2], rb * 1.09F, rb * 0.40F, 44, 14, (facing, out) -> {
                float k = (float) Math.pow(1.0F - Math.abs(facing), 1.8D);
                rgba(out, tint, 0.30F * k * shellAlpha);
            });
        }
        // The heart: a small cyan Rasengan, nearer the eye than the blades so it sits on top of them.
        float rc = R * 0.25F * heart * (1.0F - 0.2F * open);
        float[] hc = mad(c, f[2], -R * 0.3F);
        float[] deep = mix(tint, WHITE, 0.12F);
        disc(m, SOFT, hc, f[0], f[1], rc * 1.3F, 24,
                stop(0.0F, deep, 0.97F * dim), stop(0.45F, deep, 0.97F * dim), stop(0.72F, mix(tint, WHITE, 0.55F), 0.9F * dim),
                stop(1.0F, WHITE, 0.0F));
        Random swirl = new Random(seed * 17L + 3L);
        for (int i = 0; i < 5; i++) {
            float rad = rc * (0.25F + 0.6F * swirl.nextFloat());
            planeArc(m, SOFT, hc, f[0], f[1], rad, ang(time * (0.5D + 0.5D * swirl.nextFloat()) + swirl.nextFloat() * 6.28D),
                    1.2F + swirl.nextFloat(), rc * 0.05F, WHITE, 0.8F * dim * heart);
        }
    }

    /** The wind it leaves behind in flight: a thin sheet narrowing to nothing and a few quick streaks. */
    private static void wake(Mesh m, float[] c, float[] n, float[] dir, float R, double time, long seed, float[] pale, float dim) {
        float[] side = cross(n, dir);
        if (len(side) < 1.0E-3F) {
            side = cross(UP, dir);
        }
        if (len(side) < 1.0E-3F) {
            return;
        }
        side = norm(side);
        int steps = 10;
        float length = R * 3.2F;
        float[][] l = new float[steps + 1][];
        float[][] r = new float[steps + 1][];
        float[] alpha = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float[] p = mad(c, dir, -(R * 0.5F + length * t));
            float hw = R * 0.9F * (float) Math.pow(1.0F - t, 1.4D);
            l[i] = mad(p, side, hw);
            r[i] = mad(p, side, -hw);
            alpha[i] = (1.0F - t) * (float) Math.min(1.0D, t * 6.0D) * dim;
        }
        for (int i = 0; i < steps; i++) {
            float[] ml = mul(add(l[i], r[i]), 0.5F);
            float[] mr = mul(add(l[i + 1], r[i + 1]), 0.5F);
            m.quad(SOFT, vt(l[i], pale, 0.0F), vt(l[i + 1], pale, 0.0F), vt(mr, pale, 0.16F * alpha[i + 1]), vt(ml, pale, 0.16F * alpha[i]));
            m.quad(SOFT, vt(ml, pale, 0.16F * alpha[i]), vt(mr, pale, 0.16F * alpha[i + 1]), vt(r[i + 1], pale, 0.0F), vt(r[i], pale, 0.0F));
        }
        Random rnd = new Random(seed * 13L + (long) Math.floor(time / 2.0D) * 7919L);
        for (int i = 0; i < 5; i++) {
            float[] a = mad(mad(mad(c, side, (rnd.nextFloat() * 1.8F - 0.9F) * R), n, (rnd.nextFloat() * 0.3F - 0.15F) * R), dir,
                    -(0.7F + 1.0F * rnd.nextFloat()) * R);
            float[] b = mad(a, dir, -(0.8F + 1.4F * rnd.nextFloat()) * R);
            streak(m, SOFT, a, b, R * 0.012F, WHITE, 0.45F * dim, 0.0F);
        }
    }

    /**
     * Four pinwheel arms in the plane (u, v): each grows from the middle to the rim, sweeping round and widening,
     * its end lying along the rim. feather = how much of the width fades at each edge (1 = all of it, a soft blur);
     * fringe = the colour it fades into at its edges.
     */
    private static void arms(Mesh m, int pass, float[] c, float[] u, float[] v, float R, float base, float sweep, float width,
                             float feather, float[] lead, float[] trail, float[] fringe, float alpha, float root) {
        if (alpha <= 0.004F) {
            return;
        }
        int steps = 16;
        // Stops across the width, -1 .. 1, and how solid each is: enough of them that the end follows the rim's curve.
        float[] across;
        float[] solid;
        if (feather >= 0.999F) {
            across = new float[9];
            solid = new float[9];
            for (int q = 0; q < 9; q++) {
                across[q] = -1.0F + q * 0.25F;
                solid[q] = 1.0F - Math.abs(across[q]);
            }
        } else {
            int inner = 6;
            across = new float[inner + 3];
            solid = new float[inner + 3];
            across[0] = -1.0F;
            across[inner + 2] = 1.0F;
            for (int q = 0; q <= inner; q++) {
                across[1 + q] = (-1.0F + feather) + (2.0F - 2.0F * feather) * q / inner;
                solid[1 + q] = 1.0F;
            }
        }
        int n = across.length;
        float[][] colour = new float[n][];
        for (int q = 0; q < n; q++) {
            colour[q] = q == 0 || q == n - 1 ? fringe : mix(trail, lead, (across[q] + 1.0F) * 0.5F);
        }
        float[] p = new float[(steps + 1) * n * 3];
        float[] as = new float[steps + 1];
        for (int k = 0; k < 4; k++) {
            float b = base + k * PI / 2.0F;
            for (int i = 0; i <= steps; i++) {
                float s = i / (float) steps;
                float rad = R * (0.10F + 0.90F * s);
                float th = b + sweep * s;
                float hw = width * (0.12F + 0.88F * (float) Math.sin(Math.min(1.0F, 1.5F * s) * Math.PI / 2.0D));
                for (int q = 0; q < n; q++) {
                    float a = th + (across[q] * 0.5F + 0.05F) * hw;
                    float cs = (float) Math.cos(a) * rad;
                    float sn = (float) Math.sin(a) * rad;
                    int o = (i * n + q) * 3;
                    p[o] = c[0] + u[0] * cs + v[0] * sn;
                    p[o + 1] = c[1] + u[1] * cs + v[1] * sn;
                    p[o + 2] = c[2] + u[2] * cs + v[2] * sn;
                }
                as[i] = alpha * (root + (1.0F - root) * Math.min(1.0F, s * 4.0F));
            }
            for (int i = 0; i < steps; i++) {
                for (int q = 0; q + 1 < n; q++) {
                    int o00 = (i * n + q) * 3;
                    int o10 = ((i + 1) * n + q) * 3;
                    float[] c0 = colour[q];
                    float[] c1 = colour[q + 1];
                    m.put(pass, p[o00], p[o00 + 1], p[o00 + 2], c0[0], c0[1], c0[2], as[i] * solid[q]);
                    m.put(pass, p[o10], p[o10 + 1], p[o10 + 2], c0[0], c0[1], c0[2], as[i + 1] * solid[q]);
                    m.put(pass, p[o10 + 3], p[o10 + 4], p[o10 + 5], c1[0], c1[1], c1[2], as[i + 1] * solid[q + 1]);
                    m.put(pass, p[o00 + 3], p[o00 + 4], p[o00 + 5], c1[0], c1[1], c1[2], as[i] * solid[q + 1]);
                }
            }
        }
    }

    // ---- the blast -----------------------------------------------------------------------------------------------

    private static final int BANDS = 30;
    /** The blast swells like ShinobiCraft's own: x1.15 a tick for 20 ticks. */
    static final float SWELL_TICKS = 20.0F;
    static final float FADE_TICKS = 20.0F;

    static float blastRadius(float full, float age) {
        return full * (float) Math.pow(1.15D, Math.min(age, SWELL_TICKS) - SWELL_TICKS);
    }

    /**
     * The blast at c: a pale ball of wind of radius `full` once swollen, wound round with white wind bands, a spiral
     * at its crown, loose bands sweeping round outside, needles of wind flickering inside. It holds `hold` ticks,
     * then unwinds outward over FADE_TICKS.
     */
    static void blast(Mesh m, float[] c, float full, float age, float hold, long seed, float[] accent) {
        float[] tint = accent != null ? accent : WIND;
        float[] pale = mix(WHITE, tint, 0.3F);
        float end = clamp((age - hold) / FADE_TICKS);
        float live = 1.0F - end;
        if (live <= 0.004F) {
            return;
        }
        float swell = clamp(age / SWELL_TICKS);
        float r = blastRadius(full, age) * (1.0F + 0.3F * end * end);
        float dist = len(c);
        // Standing inside it you look through the ball's skin from behind: thinned so the screen isn't whited out.
        float inside = clamp((dist / Math.max(r, 1.0E-3F) - 0.85F) / 0.3F);
        float bodyAlpha = (0.3F + 0.7F * inside) * live;
        float[][] f = facing(c);
        Random rnd = new Random(seed);
        // Whatever of it comes right up to the eye thins away, or one band would fill the screen.
        m.fadeFrom = 0.8F;
        m.fadeOver = 3.2F;

        // The axis the bands are wound round: near upright, leaning, slowly turning.
        float lean = 0.2F;
        float azimuth = rnd.nextFloat() * TAU + age * 0.006F;
        float[] axis = norm(v((float) (Math.sin(lean) * Math.cos(azimuth)), (float) Math.cos(lean), (float) (Math.sin(lean) * Math.sin(azimuth))));
        float[][] eq = plane(axis);

        // Light round it, then the ball itself: paler where you look straight into it, deeper cyan toward the edge.
        disc(m, GLOW, c, f[0], f[1], r * 1.45F, 36,
                stop(0.0F, tint, 0.22F * live * inside), stop(0.6F, tint, 0.12F * live * inside), stop(1.0F, tint, 0.0F));
        final float[] heartCol = mix(WHITE, tint, 0.22F);
        final float[] edgeCol = mix(WHITE, tint, 0.95F);
        final float ba = bodyAlpha;
        final boolean outside = inside > 0.5F;
        ellipsoid(m, SOFT, c, eq[0], eq[1], eq[2], r, r, 40, 20, (facing, out) -> {
            if (outside && facing > 0.05F) {
                rgba(out, edgeCol, 0.0F);
                return;
            }
            float k = Math.abs(facing);
            float[] col = mix(edgeCol, heartCol, (float) Math.pow(k, 0.7D));
            rgba(out, col, ba * (0.86F - 0.2F * k));
        });

        // The shuriken's own blades, flung wide and gone as it bursts.
        if (age < 12.0F) {
            float[][] flat = plane(UP);
            float gone = 1.0F - age / 12.0F;
            arms(m, SOFT, c, flat[0], flat[1], r * 1.35F, ang(-age * 0.6D), 1.22F, 0.98F, 0.5F, WHITE, pale, pale, 0.7F * gone, 0.4F);
        }

        // The wind bands.
        double turned = age + 2.0D * 12.0D * (1.0D - Math.exp(-age / 12.0D));
        for (int i = 0; i < BANDS; i++) {
            float lat = -1.22F + 2.44F * (i + 0.5F) / BANDS + (rnd.nextFloat() - 0.5F) * 0.05F;
            int strokes = 2 + (i % 2);
            float speed = 0.085F * (0.6F + 0.8F * rnd.nextFloat()) * (i % 7 == 3 ? -0.7F : 1.0F);
            float shellR = r * (0.985F + 0.04F * rnd.nextFloat());
            float phase = rnd.nextFloat() * TAU;
            for (int k = 0; k < strokes; k++) {
                float span = Math.min(TAU / strokes * 0.92F, 0.9F + 1.7F * rnd.nextFloat()) * (1.0F - 0.5F * end) * (0.35F + 0.65F * swell);
                float w = (0.011F + 0.042F * rnd.nextFloat() * rnd.nextFloat()) * r;
                float start = ang(phase + k * TAU / strokes + turned * speed);
                band(m, c, eq, shellR, lat, start, span, w, i, pale, 0.96F * live, true);
            }
        }
        // The spiral at its crown.
        {
            int seg = 40;
            float[][] a = new float[seg + 1][];
            float[][] b = new float[seg + 1][];
            float[] al = new float[seg + 1];
            float turn = ang(turned * 0.11D);
            for (int j = 0; j <= seg; j++) {
                float t = j / (float) seg;
                float lat = 1.24F + 0.30F * t;
                float lon = turn + t * 2.3F * TAU;
                float[] dir = onSphere(eq, lat, lon);
                float[] mer = meridian(eq, lat, lon);
                float[] pos = mad(c, dir, r * 1.01F);
                float w = r * 0.02F * (float) Math.pow(Math.sin(Math.PI * t), 0.6D);
                a[j] = mad(pos, mer, w);
                b[j] = mad(pos, mer, -w);
                al[j] = 0.92F * live * front(dir, pos);
            }
            for (int j = 0; j < seg; j++) {
                m.quad(SOFT, vt(a[j], WHITE, al[j]), vt(a[j + 1], WHITE, al[j + 1]), vt(b[j + 1], WHITE, al[j + 1]), vt(b[j], WHITE, al[j]));
            }
        }
        // Loose bands sweeping round outside.
        for (int k = 0; k < 4; k++) {
            float tilt = 0.12F + 0.4F * rnd.nextFloat();
            float az = rnd.nextFloat() * TAU;
            float[] nrm = norm(v((float) (Math.sin(tilt) * Math.cos(az)), (float) Math.cos(tilt), (float) (Math.sin(tilt) * Math.sin(az))));
            float[][] pl = plane(nrm);
            float rad = r * (1.13F + 0.07F * k) * (1.0F + 0.25F * end);
            float start = ang(turned * (0.05D + 0.02D * k) * (k % 2 == 0 ? 1.0D : -1.0D) + rnd.nextFloat() * 6.28D);
            float span = (1.5F + 1.2F * rnd.nextFloat()) * (0.3F + 0.7F * swell);
            float[] centre = mad(c, UP, r * (0.05F + 0.18F * rnd.nextFloat()));
            sweepArc(m, centre, pl, rad, start, span, r * (0.026F + 0.016F * rnd.nextFloat()), WHITE, 0.88F * live);
        }
        // Deeper bands inside the ball, seen through its skin.
        for (int i = 0; i < 12; i++) {
            float lat = -1.0F + 2.0F * (i + 0.5F) / 12.0F;
            float speed = -0.07F * (0.6F + 0.8F * rnd.nextFloat());
            float span = (1.2F + 1.6F * rnd.nextFloat()) * (1.0F - 0.5F * end) * (0.35F + 0.65F * swell);
            float w = (0.012F + 0.02F * rnd.nextFloat()) * r;
            band(m, c, eq, r * 0.7F, lat, ang(rnd.nextFloat() * 6.28D + turned * speed), span, w, i + 40, pale, 0.5F * live, false);
        }
        m.fadeOver = 0.0F;
    }

    /** One wind band: a brush stroke lying on the ball along a line of latitude, thin at both ends. */
    private static void band(Mesh m, float[] c, float[][] eq, float r, float lat, float start, float span, float halfWidth, int wobble,
                             float[] pale, float alpha, boolean glow) {
        int seg = Math.max(6, (int) (span / 0.085F));
        // Per point along it: upper edge, lower edge, middle, glow reach (3 each), alpha, how much it faces the eye.
        final int S = 14;
        float[] t = new float[(seg + 1) * S];
        float[] e1 = eq[0];
        float[] e2 = eq[1];
        float[] ax = eq[2];
        for (int j = 0; j <= seg; j++) {
            float u = j / (float) seg;
            float lon = start + span * u;
            float la = lat + 0.03F * (float) Math.sin(lon * 2.0F + wobble * 1.7F);
            float cl = (float) Math.cos(la);
            float sl = (float) Math.sin(la);
            float co = (float) Math.cos(lon);
            float so = (float) Math.sin(lon);
            float dx = cl * co * e1[0] + cl * so * e2[0] + sl * ax[0];
            float dy = cl * co * e1[1] + cl * so * e2[1] + sl * ax[1];
            float dz = cl * co * e1[2] + cl * so * e2[2] + sl * ax[2];
            float w = halfWidth * (float) Math.pow(Math.sin(Math.PI * u), 0.55D);
            float mx = (-sl * co * e1[0] - sl * so * e2[0] + cl * ax[0]) * w;
            float my = (-sl * co * e1[1] - sl * so * e2[1] + cl * ax[1]) * w;
            float mz = (-sl * co * e1[2] - sl * so * e2[2] + cl * ax[2]) * w;
            float px = c[0] + dx * r;
            float py = c[1] + dy * r;
            float pz = c[2] + dz * r;
            float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
            float fr = pl < 1.0E-4F ? 1.0F : smooth((-(dx * px + dy * py + dz * pz) / pl + 0.15F) / 0.4F);
            int o = j * S;
            t[o] = px + mx;
            t[o + 1] = py + my;
            t[o + 2] = pz + mz;
            t[o + 3] = px - mx;
            t[o + 4] = py - my;
            t[o + 5] = pz - mz;
            t[o + 6] = px;
            t[o + 7] = py;
            t[o + 8] = pz;
            t[o + 9] = mx * 2.6F;
            t[o + 10] = my * 2.6F;
            t[o + 11] = mz * 2.6F;
            t[o + 12] = alpha * (0.42F + 0.58F * fr);
            t[o + 13] = fr;
        }
        float pr = pale[0];
        float pg = pale[1];
        float pb = pale[2];
        for (int j = 0; j < seg; j++) {
            int a = j * S;
            int b = a + S;
            float f0 = t[a + 13];
            float f1 = t[b + 13];
            float a0 = t[a + 12];
            float a1 = t[b + 12];
            m.put(SOFT, t[a], t[a + 1], t[a + 2], pr + (1.0F - pr) * f0, pg + (1.0F - pg) * f0, pb + (1.0F - pb) * f0, a0);
            m.put(SOFT, t[b], t[b + 1], t[b + 2], pr + (1.0F - pr) * f1, pg + (1.0F - pg) * f1, pb + (1.0F - pb) * f1, a1);
            m.put(SOFT, t[b + 3], t[b + 4], t[b + 5], pr + (1.0F - pr) * f1, pg + (1.0F - pg) * f1, pb + (1.0F - pb) * f1, a1);
            m.put(SOFT, t[a + 3], t[a + 4], t[a + 5], pr + (1.0F - pr) * f0, pg + (1.0F - pg) * f0, pb + (1.0F - pb) * f0, a0);
            if (!glow) {
                continue;
            }
            float g0 = a0 * 0.10F;
            float g1 = a1 * 0.10F;
            m.put(GLOW, t[a + 6] + t[a + 9], t[a + 7] + t[a + 10], t[a + 8] + t[a + 11], pr, pg, pb, 0.0F);
            m.put(GLOW, t[b + 6] + t[b + 9], t[b + 7] + t[b + 10], t[b + 8] + t[b + 11], pr, pg, pb, 0.0F);
            m.put(GLOW, t[b + 6], t[b + 7], t[b + 8], pr, pg, pb, g1);
            m.put(GLOW, t[a + 6], t[a + 7], t[a + 8], pr, pg, pb, g0);
            m.put(GLOW, t[a + 6], t[a + 7], t[a + 8], pr, pg, pb, g0);
            m.put(GLOW, t[b + 6], t[b + 7], t[b + 8], pr, pg, pb, g1);
            m.put(GLOW, t[b + 6] - t[b + 9], t[b + 7] - t[b + 10], t[b + 8] - t[b + 11], pr, pg, pb, 0.0F);
            m.put(GLOW, t[a + 6] - t[a + 9], t[a + 7] - t[a + 10], t[a + 8] - t[a + 11], pr, pg, pb, 0.0F);
        }
    }

    /** A loose band outside the ball: a wide arc in its own tilted plane, thin at both ends, facing outward. */
    private static void sweepArc(Mesh m, float[] c, float[][] pl, float rad, float start, float span, float halfWidth, float[] rgb, float alpha) {
        int seg = Math.max(8, (int) (span / 0.08F));
        float[][] a = new float[seg + 1][];
        float[][] b = new float[seg + 1][];
        float[] al = new float[seg + 1];
        for (int j = 0; j <= seg; j++) {
            float t = j / (float) seg;
            float[] pos = around(c, pl[0], pl[1], rad, start + span * t);
            float w = halfWidth * (float) Math.pow(Math.sin(Math.PI * t), 0.6D);
            a[j] = mad(pos, pl[2], w);
            b[j] = mad(pos, pl[2], -w);
            al[j] = alpha * (float) Math.min(1.0D, Math.sin(Math.PI * t) * 3.0D);
        }
        for (int j = 0; j < seg; j++) {
            m.quad(SOFT, vt(a[j], rgb, al[j]), vt(a[j + 1], rgb, al[j + 1]), vt(b[j + 1], rgb, al[j + 1]), vt(b[j], rgb, al[j]));
        }
    }

    /** 1 where the ball's surface there faces the eye, 0 on its far side. */
    private static float front(float[] outward, float[] pos) {
        float l = len(pos);
        if (l < 1.0E-4F) {
            return 1.0F;
        }
        return smooth((-dot(outward, pos) / l + 0.15F) / 0.4F);
    }

    // ---- shapes --------------------------------------------------------------------------------------------------

    interface Shade {
        /** facing = surface normal . view direction: -1 looking straight at it, +1 its far side. */
        void at(float facing, float[] rgbaOut);
    }

    private static void ellipsoid(Mesh m, int pass, float[] c, float[] u, float[] v, float[] n, float ra, float rb, int lon, int lat, Shade shade) {
        int row = lon + 1;
        float[] vert = new float[(lat + 1) * row * 7];
        float[] rgbaOut = new float[4];
        for (int i = 0; i <= lat; i++) {
            float phi = -PI / 2.0F + PI * i / lat;
            float cp = (float) Math.cos(phi);
            float sp = (float) Math.sin(phi);
            for (int j = 0; j <= lon; j++) {
                float lam = TAU * j / lon;
                float cl = (float) Math.cos(lam);
                float sl = (float) Math.sin(lam);
                float a = ra * cp * cl;
                float b = ra * cp * sl;
                float h = rb * sp;
                float px = c[0] + u[0] * a + v[0] * b + n[0] * h;
                float py = c[1] + u[1] * a + v[1] * b + n[1] * h;
                float pz = c[2] + u[2] * a + v[2] * b + n[2] * h;
                float na = cp * cl / ra;
                float nb = cp * sl / ra;
                float nh = sp / rb;
                float nx = u[0] * na + v[0] * nb + n[0] * nh;
                float ny = u[1] * na + v[1] * nb + n[1] * nh;
                float nz = u[2] * na + v[2] * nb + n[2] * nh;
                float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
                float facing = pl < 1.0E-4F || nl < 1.0E-8F ? -1.0F : (nx * px + ny * py + nz * pz) / (nl * pl);
                shade.at(facing, rgbaOut);
                int o = (i * row + j) * 7;
                vert[o] = px;
                vert[o + 1] = py;
                vert[o + 2] = pz;
                vert[o + 3] = rgbaOut[0];
                vert[o + 4] = rgbaOut[1];
                vert[o + 5] = rgbaOut[2];
                vert[o + 6] = rgbaOut[3];
            }
        }
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                int a = (i * row + j) * 7;
                int b = a + 7;
                int d = a + row * 7;
                int e = d + 7;
                m.put(pass, vert[a], vert[a + 1], vert[a + 2], vert[a + 3], vert[a + 4], vert[a + 5], vert[a + 6]);
                m.put(pass, vert[b], vert[b + 1], vert[b + 2], vert[b + 3], vert[b + 4], vert[b + 5], vert[b + 6]);
                m.put(pass, vert[e], vert[e + 1], vert[e + 2], vert[e + 3], vert[e + 4], vert[e + 5], vert[e + 6]);
                m.put(pass, vert[d], vert[d + 1], vert[d + 2], vert[d + 3], vert[d + 4], vert[d + 5], vert[d + 6]);
            }
        }
    }

    private static float[] stop(float t, float[] rgb, float a) {
        return new float[] {t, rgb[0], rgb[1], rgb[2], a};
    }

    /** A disc in the plane (u, v) shaded in rings: stops = {where 0..1, r, g, b, a}, from the middle out. */
    private static void disc(Mesh m, int pass, float[] c, float[] u, float[] v, float radius, int seg, float[]... stops) {
        if (radius <= 1.0E-4F) {
            return;
        }
        for (int k = 0; k + 1 < stops.length; k++) {
            float[] s0 = stops[k];
            float[] s1 = stops[k + 1];
            if (s0[4] <= 0.004F && s1[4] <= 0.004F) {
                continue;
            }
            for (int i = 0; i < seg; i++) {
                float a0 = TAU * i / seg;
                float a1 = TAU * (i + 1) / seg;
                m.quad(pass, vx(around(c, u, v, radius * s0[0], a0), s0), vx(around(c, u, v, radius * s0[0], a1), s0),
                        vx(around(c, u, v, radius * s1[0], a1), s1), vx(around(c, u, v, radius * s1[0], a0), s1));
            }
        }
    }

    private static float[] vx(float[] p, float[] stop) {
        return new float[] {p[0], p[1], p[2], stop[1], stop[2], stop[3], stop[4]};
    }

    /** A thin ring in the plane (u, v), soft at both edges. */
    private static void ring(Mesh m, int pass, float[] c, float[] u, float[] v, float radius, float halfWidth, float[] rgb, float alpha) {
        if (alpha <= 0.004F) {
            return;
        }
        int seg = 56;
        for (int i = 0; i < seg; i++) {
            float a0 = TAU * i / seg;
            float a1 = TAU * (i + 1) / seg;
            float[] i0 = around(c, u, v, radius - halfWidth, a0);
            float[] i1 = around(c, u, v, radius - halfWidth, a1);
            float[] m0 = around(c, u, v, radius, a0);
            float[] m1 = around(c, u, v, radius, a1);
            float[] o0 = around(c, u, v, radius + halfWidth, a0);
            float[] o1 = around(c, u, v, radius + halfWidth, a1);
            m.quad(pass, vt(i0, rgb, 0.0F), vt(i1, rgb, 0.0F), vt(m1, rgb, alpha), vt(m0, rgb, alpha));
            m.quad(pass, vt(m0, rgb, alpha), vt(m1, rgb, alpha), vt(o1, rgb, 0.0F), vt(o0, rgb, 0.0F));
        }
    }

    /** An arc in the plane (u, v), thin at both ends. */
    private static void planeArc(Mesh m, int pass, float[] c, float[] u, float[] v, float radius, float start, float span, float halfWidth,
                                 float[] rgb, float alpha) {
        if (alpha <= 0.004F || radius <= 1.0E-4F) {
            return;
        }
        int seg = Math.max(5, (int) (span / 0.12F));
        for (int i = 0; i < seg; i++) {
            float t0 = i / (float) seg;
            float t1 = (i + 1) / (float) seg;
            float w0 = halfWidth * (float) Math.sin(Math.PI * t0);
            float w1 = halfWidth * (float) Math.sin(Math.PI * t1);
            float a0 = start + span * t0;
            float a1 = start + span * t1;
            float al0 = alpha * (float) Math.min(1.0D, Math.sin(Math.PI * t0) * 2.5D);
            float al1 = alpha * (float) Math.min(1.0D, Math.sin(Math.PI * t1) * 2.5D);
            m.quad(pass, vt(around(c, u, v, radius - w0, a0), rgb, al0), vt(around(c, u, v, radius - w1, a1), rgb, al1),
                    vt(around(c, u, v, radius + w1, a1), rgb, al1), vt(around(c, u, v, radius + w0, a0), rgb, al0));
        }
    }

    /** A straight line of light from a to b turned to face the eye, alpha a0 at a and a1 at b. */
    private static void streak(Mesh m, int pass, float[] a, float[] b, float halfWidth, float[] rgb, float a0, float a1) {
        float[] side = cross(sub(b, a), mul(add(a, b), 0.5F));
        if (len(side) < 1.0E-6F) {
            return;
        }
        side = mul(norm(side), halfWidth);
        m.quad(pass, vt(sub(a, side), rgb, a0), vt(add(a, side), rgb, a0), vt(add(b, side), rgb, a1), vt(sub(b, side), rgb, a1));
    }

    // ---- small maths ---------------------------------------------------------------------------------------------

    /** {right, up, view}: the plane facing the eye at c. */
    static float[][] facing(float[] c) {
        float[] view = len(c) < 1.0E-4F ? v(0.0F, 0.0F, 1.0F) : norm(c);
        float[] right = cross(view, UP);
        if (len(right) < 1.0E-3F) {
            right = v(1.0F, 0.0F, 0.0F);
        }
        right = norm(right);
        return new float[][] {right, norm(cross(right, view)), view};
    }

    /** {u, v, n}: two directions spanning the plane with normal n. */
    static float[][] plane(float[] normal) {
        float[] n = len(normal) < 1.0E-4F ? v(0.0F, 1.0F, 0.0F) : norm(normal);
        float[] u = cross(n, UP);
        if (len(u) < 1.0E-3F) {
            u = v(1.0F, 0.0F, 0.0F);
        }
        u = norm(u);
        return new float[][] {u, norm(cross(n, u)), n};
    }

    private static float[] onSphere(float[][] eq, float lat, float lon) {
        float cl = (float) Math.cos(lat);
        return add(add(mul(eq[0], cl * (float) Math.cos(lon)), mul(eq[1], cl * (float) Math.sin(lon))), mul(eq[2], (float) Math.sin(lat)));
    }

    private static float[] meridian(float[][] eq, float lat, float lon) {
        float sl = (float) Math.sin(lat);
        return add(add(mul(eq[0], -sl * (float) Math.cos(lon)), mul(eq[1], -sl * (float) Math.sin(lon))), mul(eq[2], (float) Math.cos(lat)));
    }

    private static float[] around(float[] c, float[] u, float[] v, float r, float a) {
        float cs = (float) Math.cos(a) * r;
        float sn = (float) Math.sin(a) * r;
        return new float[] {c[0] + u[0] * cs + v[0] * sn, c[1] + u[1] * cs + v[1] * sn, c[2] + u[2] * cs + v[2] * sn};
    }

    private static float[] randomDir(Random r) {
        float y = r.nextFloat() * 2.0F - 1.0F;
        float a = r.nextFloat() * TAU;
        float h = (float) Math.sqrt(Math.max(0.0F, 1.0F - y * y));
        return v(h * (float) Math.cos(a), y, h * (float) Math.sin(a));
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

    /** An angle kept small before it becomes a float (world clocks run into the hundreds of millions). */
    private static float ang(double a) {
        double t = a % (Math.PI * 2.0D);
        return (float) t;
    }

    static float[] v(float x, float y, float z) {
        return new float[] {x, y, z};
    }

    private static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] mul(float[] a, float s) {
        return new float[] {a[0] * s, a[1] * s, a[2] * s};
    }

    private static float[] mad(float[] a, float[] b, float s) {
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

    private static float[] norm(float[] a) {
        float l = len(a);
        return l < 1.0E-8F ? v(0.0F, 1.0F, 0.0F) : mul(a, 1.0F / l);
    }

    private static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static float clamp(float x) {
        return Math.min(1.0F, Math.max(0.0F, x));
    }

    static float smooth(float x) {
        float t = clamp(x);
        return t * t * (3.0F - 2.0F * t);
    }
}
