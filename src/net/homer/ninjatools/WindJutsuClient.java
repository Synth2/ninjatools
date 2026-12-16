package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

/**
 * Wind Release of the Five Elements update on screen (WindJutsu), called by ElementPackClient for each pass: soft
 * (dust, the pale sphere), wind (SC's own whitewinds.png: blades, the cannon, the vortex), glow (bright edges).
 * - Cutting Whirlwind: three flat blades of wind sweeping across in front (each a little tilted), a bright leading edge.
 * - Gale Palm: a cone of rushing air with rings rippling along it; a ring burst where it stops.
 * - Pressure Damage: a ball of churning wind over the hands, thrown; a sphere of wind bursting out, a tall spinning
 *   vortex of three walls, dust at its foot, a last ring blast.
 * Packets: Whirlwind a = chest at the cast, b = flat facing, f = age; Gale a = front, b = direction, f = 0 / 1 + since
 * burst; Pressure f = 0 gathering, 1 flying (a = ball), 2 + since burst (a = centre).
 */
final class WindJutsuClient {
    private WindJutsuClient() {
    }

    // ---------------------------------------------------------------- Cutting Whirlwind

    /** Blade i's age in its sweep (may be < 0 before, > SWEEP after). */
    private static float bladeT(float a, int i) {
        return a - 2.0F - i * WindJutsu.BLADE_GAP;
    }

    /** Point at flat angle ang (from the facing, + = left), radius r, height y (+ tilt by distance) round the origin. */
    private static Vector3f arcPoint(Vector3f o, Vector3f fwd, float ang, float r, float y) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
        // fwd rotated by ang toward the left (fwd.z, -fwd.x is to the left in MC's x/z).
        float x = fwd.x * c + fwd.z * s, z = fwd.z * c - fwd.x * s;
        return new Vector3f(o.x + x * r, o.y + y, o.z + z * r);
    }

    private static void blade(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s, int i, float a, boolean glow) {
        float t = bladeT(a, i);
        if (t < 0.0F || t > WindJutsu.BLADE_SWEEP + 8.0F) {
            return;
        }
        Vector3f o = ElementPackClient.rel(s.a, fr.cam);
        Vector3f fwd = new Vector3f((float) s.b.f_82479_, 0.0F, (float) s.b.f_82481_);
        if (fwd.lengthSquared() < 1.0E-6F) {
            return;
        }
        fwd.normalize();
        float lead = (float) WindJutsu.sweepAngle(i, Math.min(t, WindJutsu.BLADE_SWEEP));
        float start = (float) WindJutsu.sweepAngle(i, 0.0D);
        float fade = t <= WindJutsu.BLADE_SWEEP ? 1.0F : 1.0F - (t - WindJutsu.BLADE_SWEEP) / 8.0F;
        float tilt = (i % 2 == 0 ? 0.12F : -0.12F);
        float r0 = 1.2F, r1 = (float) WindJutsu.WHIRL_REACH;
        int n = 14;
        for (int k = 0; k < n; k++) {
            float f0 = k / (float) n, f1 = (k + 1) / (float) n;
            float a0 = start + (lead - start) * f0, a1 = start + (lead - start) * f1;
            // Brightest at the leading edge, gone at the start.
            float al0 = f0 * f0 * fade, al1 = f1 * f1 * fade;
            float y0 = tilt * (a0 - start) * 4.0F, y1 = tilt * (a1 - start) * 4.0F;
            if (glow) {
                if (k == n - 1) {
                    for (int j = 0; j < 3; j++) {
                        float rr = r0 + (r1 - r0) * (0.35F + j * 0.3F);
                        ElementPackClient.ribbon(out, fr.m, arcPoint(o, fwd, a0, rr, y0), arcPoint(o, fwd, a1, rr, y1), 0.05F, 0.9F, 0.97F, 1.0F, 0.8F * fade);
                    }
                }
                continue;
            }
            ElementPackClient.vertex(out, fr, arcPoint(o, fwd, a0, r0, y0), f0 + fr.time * 0.1F, 0.0F, 1.0F, 1.0F, 1.0F, al0 * 0.3F);
            ElementPackClient.vertex(out, fr, arcPoint(o, fwd, a1, r0, y1), f1 + fr.time * 0.1F, 0.0F, 1.0F, 1.0F, 1.0F, al1 * 0.3F);
            ElementPackClient.vertex(out, fr, arcPoint(o, fwd, a1, r1, y1), f1 + fr.time * 0.1F, 1.0F, 1.0F, 1.0F, 1.0F, al1 * 0.85F);
            ElementPackClient.vertex(out, fr, arcPoint(o, fwd, a0, r1, y0), f0 + fr.time * 0.1F, 1.0F, 1.0F, 1.0F, 1.0F, al0 * 0.85F);
        }
    }

    // ---------------------------------------------------------------- passes

    static void wind(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.CUTTING_WHIRLWIND -> {
                for (int i = 0; i < WindJutsu.BLADES; i++) {
                    blade(out, fr, s, i, a, false);
                }
            }
            case ElementPack.GALE_PALM -> {
                if (s.burstAt >= 0) {
                    return;
                }
                Vector3f front = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                Vector3f dir = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_).normalize();
                int n = 8;
                Vector3f[] pts = new Vector3f[n];
                float[] radii = new float[n];
                for (int k = 0; k < n; k++) {
                    float back = k * 0.9F;
                    pts[k] = new Vector3f(front).sub(new Vector3f(dir).mul(back));
                    radii[k] = 1.3F * (1.0F - k / (float) n) + 0.15F;
                }
                ElementPackClient.tube(out, fr, pts, radii, 12, fr.time * 0.6F, 0.1F, 1.0F, 1.0F, 1.0F, 0.45F);
            }
            case ElementPack.PRESSURE_DAMAGE -> {
                if (s.f < 2.0F) {
                    Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    float r = ballRadius(s, fr);
                    ElementPackClient.sphere(out, fr, c, r, 8, 12, fr.time * 0.15F, fr.time * 0.05F, 2.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.7F);
                    ElementPackClient.sphere(out, fr, c, r * 0.8F, 6, 10, -fr.time * 0.2F, 0.0F, 2.0F, 1.0F, 0.9F, 0.95F, 1.0F, 0.6F);
                    return;
                }
                float t = s.f - 2.0F + fr.partial;
                Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                float R = (float) WindJutsu.PD_R;
                if (t < WindJutsu.PD_SPHERE + 6) {
                    float k = t / (WindJutsu.PD_SPHERE + 6.0F);
                    ElementPackClient.sphere(out, fr, c, R * ElementPackClient.easeOut(k * 1.4F), 10, 16, fr.time * 0.1F, 0.0F, 3.0F, 1.5F, 1.0F, 1.0F, 1.0F,
                            0.7F * (1.0F - k));
                }
                float v = (t - WindJutsu.PD_SPHERE + 2.0F) / 6.0F;
                float end = 1.0F - ElementPackClient.ease((t - (WindJutsu.PD_SPHERE + WindJutsu.PD_VORTEX - 4)) / 8.0F);
                float grow = ElementPackClient.easeOut(v) * end;
                if (grow > 0.01F) {
                    for (int w = 0; w < 3; w++) {
                        float rr = R * (0.35F + 0.3F * w);
                        float h = (14.0F - 3.0F * w) * grow;
                        float spin = fr.time * (0.09F - 0.02F * w) * (w % 2 == 0 ? 1.0F : -1.0F);
                        ElementPackClient.cylinder(out, fr, new Vector3f(c).add(0.0F, -1.0F, 0.0F), rr * (0.8F + 0.2F * grow), 0.0F, h, 28, spin, 5.0F,
                                -fr.time * 0.08F, 2.0F, 1.0F, 1.0F, 1.0F, 0.55F * grow, 0.1F * grow);
                    }
                }
            }
            default -> {
            }
        }
    }

    private static float ballRadius(ElementPackClient.State s, ElementPackClient.Frame fr) {
        return s.f < 1.0F ? 0.2F + (WindJutsu.PD_BALL - 0.2F) * ElementPackClient.easeOut((s.age + fr.partial) / WindJutsu.PD_GATHER) : WindJutsu.PD_BALL;
    }

    static void soft(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        if (s.kind == ElementPack.PRESSURE_DAMAGE && s.f >= 2.0F) {
            float t = a - 2.0F;
            Vector3f c = ElementPackClient.rel(s.a, fr.cam);
            float R = (float) WindJutsu.PD_R;
            float end = 1.0F - ElementPackClient.ease((t - (WindJutsu.PD_SPHERE + WindJutsu.PD_VORTEX - 4)) / 8.0F);
            if (t < WindJutsu.PD_SPHERE + 4) {
                float k = t / (WindJutsu.PD_SPHERE + 4.0F);
                ParentChildClient.globe(out, fr.m, c, R * ElementPackClient.easeOut(k * 1.4F), 0.92F, 0.95F, 1.0F, 0.22F * (1.0F - k));
            }
            // Dust whirling at the foot of the vortex.
            for (int i = 0; i < 18; i++) {
                float ang = i * 0.349F + fr.time * 0.12F;
                float rr = R * (0.4F + 0.6F * ElementPackClient.hash(i, s.id));
                float k = (fr.time * 0.05F + ElementPackClient.hash(i, 9)) % 1.0F;
                Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * rr, -0.5F + k * 4.0F, (float) Math.sin(ang) * rr);
                ElementPackClient.disc(out, fr.m, p, 1.2F + k, 0.7F, 0.66F, 0.6F, 0.35F * (1.0F - k) * end);
            }
        }
        if (s.kind == ElementPack.GALE_PALM && s.burstAt >= 0) {
            float k = (ElementPackClient.ticks - s.burstAt + fr.partial) / WindJutsu.GALE_BURST;
            ElementPackClient.disc(out, fr.m, ElementPackClient.rel(s.a, fr.cam), 1.0F + 2.5F * k, 0.95F, 0.97F, 1.0F, 0.45F * (1.0F - k));
        }
    }

    static void glow(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.CUTTING_WHIRLWIND -> {
                for (int i = 0; i < WindJutsu.BLADES; i++) {
                    blade(out, fr, s, i, a, true);
                }
            }
            case ElementPack.GALE_PALM -> {
                Vector3f dir = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_).normalize();
                if (s.burstAt < 0) {
                    Vector3f front = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    for (int k = 0; k < 5; k++) {
                        float back = ((fr.time * 2.2F + k * 1.4F) % 7.0F);
                        float r = 1.4F - back * 0.15F;
                        Vector3f p = new Vector3f(front).sub(new Vector3f(dir).mul(back));
                        ParentChildClient.band(out, fr.m, p, dir, r * 0.85F, r, 0.95F, 0.97F, 1.0F, 0.0F, 0.5F * (1.0F - back / 7.0F));
                    }
                } else {
                    float k = (ElementPackClient.ticks - s.burstAt + fr.partial) / WindJutsu.GALE_BURST;
                    Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                    for (int j = 0; j < 2; j++) {
                        float r = (1.5F + 3.0F * ElementPackClient.easeOut(k)) * (1.0F - 0.3F * j);
                        ParentChildClient.band(out, fr.m, c, dir, r * 0.8F, r, 1.0F, 1.0F, 1.0F, 0.0F, 0.7F * (1.0F - k));
                    }
                }
            }
            case ElementPack.PRESSURE_DAMAGE -> {
                if (s.f < 2.0F) {
                    Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    float r = ballRadius(s, fr);
                    ElementPackClient.disc(out, fr.m, c, r * 2.2F, 0.85F, 0.92F, 1.0F, 0.35F);
                    if (s.f < 1.0F) {
                        // Air sucked in, spiralling onto the ball.
                        for (int i = 0; i < 14; i++) {
                            float k = (fr.time * 0.07F + i / 14.0F) % 1.0F;
                            float ang = i * 2.399F + k * 3.0F;
                            float d = r + 6.0F * (1.0F - k);
                            Vector3f p0 = new Vector3f(c).add((float) Math.cos(ang) * d, (float) Math.sin(i * 1.7F) * d * 0.4F, (float) Math.sin(ang) * d);
                            Vector3f p1 = new Vector3f(c).add((float) Math.cos(ang + 0.4F) * (d - 1.0F), (float) Math.sin(i * 1.7F) * (d - 1.0F) * 0.4F,
                                    (float) Math.sin(ang + 0.4F) * (d - 1.0F));
                            ElementPackClient.ribbon(out, fr.m, p0, p1, 0.05F, 0.9F, 0.95F, 1.0F, 0.7F * k);
                        }
                    }
                    return;
                }
                float t = a - 2.0F;
                Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                float fin = t - (WindJutsu.PD_SPHERE + WindJutsu.PD_VORTEX);
                if (t < 8.0F) {
                    ElementPackClient.disc(out, fr.m, c, 14.0F * ElementPackClient.easeOut(t / 3.0F), 0.9F, 0.95F, 1.0F, 0.6F * (1.0F - t / 8.0F));
                }
                if (fin >= 0.0F && fin < 10.0F) {
                    float k = fin / 10.0F;
                    float r = (float) WindJutsu.PD_R * (1.0F + 1.2F * ElementPackClient.easeOut(k));
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, 0.2F, 0.0F), r * 0.85F, r, 1.0F, 1.0F, 1.0F, 0.0F, 0.8F * (1.0F - k));
                }
            }
            default -> {
            }
        }
    }
}
