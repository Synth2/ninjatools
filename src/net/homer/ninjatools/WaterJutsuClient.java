package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

/**
 * Water Release of the Five Elements update on screen (WaterJutsu), called by ElementPackClient for each pass: soft
 * (foam, spray, mist: see-through white), water (SC's own water1.png on cylinders and tubes), glow (a little light).
 * - Water Wall: two walls of water rising round you, spinning opposite ways and running upward, foam at the top.
 * - Great Waterfall: water churning high over them, a torrent pouring down onto them, spray at the bottom, then a
 *   ring wave racing outward.
 * - Water Fang Bullet: four twisting water drills bursting out of the ground, curving in and stabbing them.
 * - Water Severing Wave: a razor-thin pressurized jet blasting from your mouth, sweeping a thin mist wake as you turn.
 * Packet: Wall a = your feet, f = age; Waterfall a = the ground point, f = age; Fang a = their middle, b = the ground
 * under them, f = age; Sever a = tip, b = mouth, f = age.
 */
final class WaterJutsuClient {
    private WaterJutsuClient() {
    }

    private static float wallHeight(float a) {
        float up = ElementPackClient.easeOut(a / WaterJutsu.WALL_RISE);
        float down = 1.0F - ElementPackClient.ease((a - (WaterJutsu.WALL_TICKS - 10)) / 10.0F);
        return (float) WaterJutsu.WALL_H * up * down;
    }

    /** Top of the torrent above the ground at age a (0 before it pours). */
    private static float torrentTop(float a) {
        if (a < WaterJutsu.FALL_GATHER) {
            return 0.0F;
        }
        if (a < WaterJutsu.FALL_END) {
            return (float) WaterJutsu.FALL_HIGH;
        }
        return (float) WaterJutsu.FALL_HIGH * (1.0F - ElementPackClient.ease((a - WaterJutsu.FALL_END) / 6.0F));
    }

    /** Bottom of the torrent: falls from the top to the ground in its first 5 ticks. */
    private static float torrentBottom(float a) {
        return (float) WaterJutsu.FALL_HIGH * (1.0F - ElementPackClient.easeOut((a - WaterJutsu.FALL_GATHER) / 5.0F));
    }

    private static float severFade(float a) {
        if (a <= WaterJutsu.SEVER_ACTIVE) {
            return 1.0F;
        }
        return Math.max(0.0F, 1.0F - (a - WaterJutsu.SEVER_ACTIVE) / (float) (WaterJutsu.SEVER_END - WaterJutsu.SEVER_ACTIVE));
    }

    // ---------------------------------------------------------------- water (SC's art)

    static void water(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.WATER_WALL -> {
                Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                float h = wallHeight(a);
                float r = (float) WaterJutsu.WALL_R;
                ElementPackClient.cylinder(out, fr, c, r, -0.1F, h, 24, fr.time * 0.04F, 4.0F, -fr.time * 0.12F, 1.5F, 0.85F, 0.95F, 1.0F, 0.55F, 0.25F);
                ElementPackClient.cylinder(out, fr, c, r * 0.86F, -0.1F, h * 0.88F, 20, -fr.time * 0.06F, 3.0F, -fr.time * 0.18F, 1.2F, 0.8F, 0.9F, 1.0F, 0.35F,
                        0.15F);
            }
            case ElementPack.WATERFALL -> {
                Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                float R = (float) WaterJutsu.FALL_R;
                if (a < WaterJutsu.FALL_GATHER) {
                    // Water churning up high, before it drops.
                    float k = ElementPackClient.easeOut(a / WaterJutsu.FALL_GATHER);
                    Vector3f top = new Vector3f(g).add(0.0F, (float) WaterJutsu.FALL_HIGH, 0.0F);
                    ElementPackClient.cylinder(out, fr, top, R * k, -1.0F, 1.0F, 20, fr.time * 0.05F, 3.0F, fr.time * 0.1F, 1.0F, 0.85F, 0.95F, 1.0F, 0.8F, 0.8F);
                    ElementPackClient.cylinder(out, fr, top, R * k * 0.7F, -0.6F, 1.4F, 16, -fr.time * 0.07F, 2.0F, fr.time * 0.1F, 1.0F, 0.85F, 0.95F, 1.0F, 0.7F,
                            0.7F);
                    return;
                }
                float top = torrentTop(a), bottom = Math.max(0.0F, torrentBottom(a));
                if (top - bottom > 0.05F) {
                    ElementPackClient.cylinder(out, fr, g, R, bottom, top, 24, fr.time * 0.02F, 4.0F, fr.time * 0.28F, 5.0F, 0.85F, 0.95F, 1.0F, 0.7F, 0.5F);
                    ElementPackClient.cylinder(out, fr, g, R * 0.7F, bottom, top, 18, -fr.time * 0.03F, 3.0F, fr.time * 0.35F, 5.0F, 0.85F, 0.95F, 1.0F, 0.45F, 0.3F);
                }
                if (a >= WaterJutsu.FALL_END) {
                    // The wave: a low ring of water racing out and sinking.
                    float k = (a - WaterJutsu.FALL_END) / WaterJutsu.WAVE_TICKS;
                    if (k < 1.3F) {
                        float rr = (float) WaterJutsu.WAVE_R * ElementPackClient.easeOut(k);
                        float h = 2.2F * (1.0F - ElementPackClient.ease(k / 1.3F));
                        ElementPackClient.cylinder(out, fr, g, Math.max(0.5F, rr), -0.1F, h, 32, fr.time * 0.03F, 6.0F, -fr.time * 0.1F, 1.0F, 0.85F, 0.95F, 1.0F,
                                0.8F, 0.2F);
                    }
                }
            }
            case ElementPack.WATER_FANG -> {
                for (int i = 0; i < WaterJutsu.FANGS; i++) {
                    Vector3f[] pts = fang(s, fr, i, a);
                    if (pts == null) {
                        continue;
                    }
                    float alpha = fangAlpha(a, i);
                    float[] radii = new float[pts.length];
                    for (int k = 0; k < pts.length; k++) {
                        radii[k] = 0.55F * (1.0F - k / (float) (pts.length - 1)) + 0.04F;
                    }
                    ElementPackClient.tube(out, fr, pts, radii, 8, -fr.time * 0.3F, 0.18F, 0.85F, 0.95F, 1.0F, 0.85F * alpha);
                }
            }
            case ElementPack.WATER_SEVER -> {
                if (s.b == null) {
                    return;
                }
                float fade = severFade(a);
                if (fade <= 0.01F) {
                    return;
                }
                Vector3f from = ElementPackClient.rel(ElementPackClient.atB(s, fr.partial), fr.cam);
                Vector3f tip = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                int n = 8;
                Vector3f[] pts = new Vector3f[n];
                float[] radii = new float[n];
                for (int k = 0; k < n; k++) {
                    float t = k / (float) (n - 1);
                    pts[k] = new Vector3f(from).lerp(tip, t);
                    float r = k == 0 ? 0.045F : k == n - 1 ? 0.022F : 0.085F * (1.0F - 0.35F * t);
                    radii[k] = r * (0.5F + 0.5F * fade);
                }
                ElementPackClient.tube(out, fr, pts, radii, 8, -fr.time * 0.95F, 0.12F, 0.82F, 0.95F, 1.0F, 0.9F * fade);
            }
            default -> {
            }
        }
    }

    private static float fangAlpha(float a, int i) {
        float hit = WaterJutsu.FANG_HIT + 2 * i;
        return a < hit ? 1.0F : Math.max(0.0F, 1.0F - (a - hit) / 6.0F);
    }

    /** Fang i at age a: from its root in the ground round them, up and curving in; null before it shows. */
    private static Vector3f[] fang(ElementPackClient.State s, ElementPackClient.Frame fr, int i, float a) {
        if (s.b == null || fangAlpha(a, i) <= 0.0F) {
            return null;
        }
        Vector3f g = ElementPackClient.rel(s.b, fr.cam);
        Vector3f aim = ElementPackClient.rel(s.a, fr.cam);
        float ang = i * 1.5708F + 0.4F;
        float R = (float) WaterJutsu.FANG_R;
        Vector3f root = new Vector3f(g).add((float) Math.cos(ang) * R, -0.3F, (float) Math.sin(ang) * R);
        // Rising: the tip climbs out of the ground, turning round; then it bends in to them.
        float rise = ElementPackClient.easeOut(a / WaterJutsu.FANG_RISE);
        float bend = ElementPackClient.ease((a - WaterJutsu.FANG_RISE) / (WaterJutsu.FANG_HIT + 2 * i - WaterJutsu.FANG_RISE));
        float swirl = ang + 0.8F * rise;
        Vector3f up = new Vector3f(g).add((float) Math.cos(swirl) * R * 0.9F, 3.2F * rise, (float) Math.sin(swirl) * R * 0.9F);
        Vector3f tip = new Vector3f(up).lerp(aim, bend);
        Vector3f ctrl = new Vector3f(root).add(0.0F, 3.0F * rise, 0.0F).lerp(up, 0.4F);
        int n = 10;
        Vector3f[] pts = new Vector3f[n];
        for (int k = 0; k < n; k++) {
            float t = k / (float) (n - 1);
            Vector3f p1 = new Vector3f(root).lerp(ctrl, t);
            Vector3f p2 = new Vector3f(ctrl).lerp(tip, t);
            pts[k] = p1.lerp(p2, t);
        }
        return pts;
    }

    // ---------------------------------------------------------------- foam and spray

    static void soft(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.WATER_WALL -> {
                Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                float h = wallHeight(a);
                float r = (float) WaterJutsu.WALL_R;
                if (h > 0.1F) {
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, h, 0.0F), r * 0.8F, r * 1.12F, 1.0F, 1.0F, 1.0F, 0.0F, 0.7F);
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, 0.05F, 0.0F), r * 0.9F, r * 1.6F, 0.9F, 0.95F, 1.0F, 0.6F, 0.0F);
                    for (int i = 0; i < 10; i++) {
                        float ang = i * 0.628F + fr.time * 0.08F;
                        float k = (fr.time * 0.07F + ElementPackClient.hash(i, s.id)) % 1.0F;
                        Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * r * (1.0F + 0.4F * k), h + 0.8F * k, (float) Math.sin(ang) * r * (1.0F + 0.4F * k));
                        ElementPackClient.disc(out, fr.m, p, 0.5F + 0.4F * k, 1.0F, 1.0F, 1.0F, 0.5F * (1.0F - k));
                    }
                }
                if (a < 8.0F) {
                    float k = a / 8.0F;
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, 0.08F, 0.0F), r * 2.2F * k, r * 2.6F * k, 1.0F, 1.0F, 1.0F, 0.0F,
                            0.8F * (1.0F - k));
                }
            }
            case ElementPack.WATERFALL -> {
                Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                float R = (float) WaterJutsu.FALL_R;
                if (a >= WaterJutsu.FALL_GATHER + 3 && a < WaterJutsu.FALL_END + 6) {
                    // Spray where it hits the ground.
                    for (int i = 0; i < 16; i++) {
                        float ang = i * 0.3927F + fr.time * 0.05F;
                        float k = (fr.time * 0.09F + ElementPackClient.hash(i, s.id)) % 1.0F;
                        Vector3f p = new Vector3f(g).add((float) Math.cos(ang) * R * (1.0F + 0.6F * k), 0.5F + 2.2F * k * (1.0F - k) * 2.0F,
                                (float) Math.sin(ang) * R * (1.0F + 0.6F * k));
                        ElementPackClient.disc(out, fr.m, p, 0.9F + 0.6F * k, 1.0F, 1.0F, 1.0F, 0.55F * (1.0F - k));
                    }
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(g).add(0.0F, 0.06F, 0.0F), 0.0F, R * 1.7F, 0.95F, 0.98F, 1.0F, 0.6F, 0.0F);
                }
                if (a >= WaterJutsu.FALL_END) {
                    float k = (a - WaterJutsu.FALL_END) / WaterJutsu.WAVE_TICKS;
                    if (k < 1.3F) {
                        float rr = (float) WaterJutsu.WAVE_R * ElementPackClient.easeOut(k);
                        float h = 2.2F * (1.0F - ElementPackClient.ease(k / 1.3F));
                        ElementPackClient.groundRing(out, fr.m, new Vector3f(g).add(0.0F, h, 0.0F), Math.max(0.0F, rr - 0.5F), rr + 0.4F, 1.0F, 1.0F, 1.0F, 0.0F,
                                0.75F * (1.0F - k / 1.3F));
                    }
                }
            }
            case ElementPack.WATER_FANG -> {
                for (int i = 0; i < WaterJutsu.FANGS; i++) {
                    Vector3f[] pts = fang(s, fr, i, a);
                    if (pts != null) {
                        // A white foam line spiralling round each drill.
                        float alpha = fangAlpha(a, i);
                        Vector3f prev = null;
                        for (int k = 0; k < pts.length; k++) {
                            float rr = 0.6F * (1.0F - k / (float) pts.length);
                            float tw = k * 1.3F + fr.time * 0.5F;
                            Vector3f p = new Vector3f(pts[k]).add((float) Math.cos(tw) * rr, 0.0F, (float) Math.sin(tw) * rr);
                            if (prev != null) {
                                ElementPackClient.ribbon(out, fr.m, prev, p, 0.06F, 1.0F, 1.0F, 1.0F, 0.8F * alpha);
                            }
                            prev = p;
                        }
                    }
                    float hit = WaterJutsu.FANG_HIT + 2 * i;
                    if (a >= hit && a < hit + 8.0F) {
                        float k = (a - hit) / 8.0F;
                        Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                        for (int j = 0; j < 5; j++) {
                            float ang = j * 1.2566F + i;
                            Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * 1.2F * k, 0.6F * k, (float) Math.sin(ang) * 1.2F * k);
                            ElementPackClient.disc(out, fr.m, p, 0.5F + 0.5F * k, 1.0F, 1.0F, 1.0F, 0.7F * (1.0F - k));
                        }
                    }
                }
            }
            case ElementPack.WATER_SEVER -> {
                if (s.b == null) {
                    return;
                }
                float fade = severFade(a);
                if (fade <= 0.01F) {
                    return;
                }
                Vector3f from = ElementPackClient.rel(ElementPackClient.atB(s, fr.partial), fr.cam);
                Vector3f tip = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                // Crisp white high-pressure core line.
                ElementPackClient.ribbon(out, fr.m, from, tip, 0.032F * fade, 0.96F, 0.99F, 1.0F, 0.92F * fade);
                // Thin sweeping mist arc across the recent tip positions.
                int n = s.path.size();
                for (int i = 0; i < n; i++) {
                    Vector3f p0 = ElementPackClient.rel(s.path.get(i), fr.cam);
                    Vector3f p1 = i + 1 < n ? ElementPackClient.rel(s.path.get(i + 1), fr.cam) : tip;
                    float k = (i + 1) / (float) (n + 1);
                    ElementPackClient.ribbon(out, fr.m, p0, p1, 0.055F * k, 0.85F, 0.96F, 1.0F, 0.55F * k * fade);
                    Vector3f m0 = new Vector3f(from).lerp(p0, 0.65F);
                    Vector3f m1 = new Vector3f(from).lerp(p1, 0.65F);
                    ElementPackClient.ribbon(out, fr.m, m0, m1, 0.035F * k, 0.9F, 0.97F, 1.0F, 0.35F * k * fade);
                }
                // Small crisp spray at the cutting tip and mouth.
                ElementPackClient.disc(out, fr.m, from, 0.22F * fade, 0.92F, 0.98F, 1.0F, 0.55F * fade);
                for (int i = 0; i < 4; i++) {
                    float ang = i * 1.5708F + fr.time * 0.45F;
                    float k = (fr.time * 0.22F + ElementPackClient.hash(i, s.id)) % 1.0F;
                    Vector3f sp = new Vector3f(tip).add((float) Math.cos(ang) * 0.35F * k, (0.15F + 0.25F * (float) Math.sin(ang * 2.0F)) * k,
                            (float) Math.sin(ang) * 0.35F * k);
                    ElementPackClient.disc(out, fr.m, sp, (0.2F + 0.18F * k) * fade, 1.0F, 1.0F, 1.0F, 0.6F * (1.0F - k) * fade);
                }
            }
            default -> {
            }
        }
    }

    static void glow(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        if (s.kind == ElementPack.WATERFALL) {
            if (a < WaterJutsu.FALL_GATHER) {
                Vector3f top = ElementPackClient.rel(s.a.m_82520_(0.0D, WaterJutsu.FALL_HIGH, 0.0D), fr.cam);
                ElementPackClient.disc(out, fr.m, top, 6.0F * ElementPackClient.easeOut(a / WaterJutsu.FALL_GATHER), 0.3F, 0.55F, 1.0F, 0.25F);
            }
        } else if (s.kind == ElementPack.WATER_SEVER && s.b != null) {
            float fade = severFade(a);
            if (fade > 0.01F) {
                Vector3f from = ElementPackClient.rel(ElementPackClient.atB(s, fr.partial), fr.cam);
                Vector3f tip = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                ElementPackClient.ribbon(out, fr.m, from, tip, 0.055F * fade, 0.55F, 0.9F, 1.0F, 0.28F * fade);
                ElementPackClient.disc(out, fr.m, tip, 0.35F * fade, 0.7F, 0.95F, 1.0F, 0.22F * fade);
            }
        }
    }
}
