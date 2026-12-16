package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Earth Release of the Five Elements update on screen (EarthJutsu), called by ElementPackClient: dirt (SC's dirt.png:
 * the mud river, the wake and the mound), rock (the stone tile of SC's spike_stone.png: spikes, chunks, the boulder,
 * the weight rock), soft (dust, cracks), glow (the weight seal).
 * Packets: see EarthJutsu (Headhunter f = 0 wake / 1 + since grab; River a = start, b = dir x length, f = age;
 * Weight f = 0 flying / 1 + since stuck, b.y = since landing or -1; Crusher a = ground, b = boulder, f = age).
 * SRG: m_91087_ Minecraft.getInstance, f_91073_ level, f_91074_ player, m_45547_ clip, m_6662_ getType, m_82450_
 * getLocation.
 */
final class EarthJutsuClient {
    private EarthJutsuClient() {
    }

    // ---------------------------------------------------------------- shapes

    private static final float TU = 0.75F, TV = 0.75F, T = 0.25F;

    private static void tileQuad(VertexConsumer out, ElementPackClient.Frame fr, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float shade) {
        ElementPackClient.vertex(out, fr, a, TU, TV + T, shade, shade, shade, 1.0F);
        ElementPackClient.vertex(out, fr, b, TU + T, TV + T, shade, shade, shade, 1.0F);
        ElementPackClient.vertex(out, fr, c, TU + T, TV, shade, shade, shade, 1.0F);
        ElementPackClient.vertex(out, fr, d, TU, TV, shade, shade, shade, 1.0F);
    }

    /** A four-sided stone spike from base c (half-width w) to c + tip. */
    static void spike(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, float w, Vector3f tip, float turn) {
        Vector3f apex = new Vector3f(c).add(tip);
        Vector3f[] base = new Vector3f[4];
        for (int k = 0; k < 4; k++) {
            float ang = turn + k * 1.5708F;
            base[k] = new Vector3f(c).add((float) Math.cos(ang) * w, 0.0F, (float) Math.sin(ang) * w);
        }
        for (int k = 0; k < 4; k++) {
            float shade = k % 2 == 0 ? 0.92F : 0.7F;
            tileQuad(out, fr, base[k], base[(k + 1) % 4], apex, apex, shade);
        }
    }

    /** A stone cube round c (half-size h), turned by yaw and pitch. */
    static void cube(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, float h, float yaw, float pitch) {
        Vector3f[] v = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            Vector3f p = new Vector3f((i & 1) == 0 ? -h : h, (i & 2) == 0 ? -h : h, (i & 4) == 0 ? -h : h);
            p.rotateX(pitch).rotateY(yaw);
            v[i] = p.add(c);
        }
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        float[] shade = {0.75F, 0.75F, 0.6F, 1.0F, 0.85F, 0.85F};
        for (int f = 0; f < 6; f++) {
            tileQuad(out, fr, v[faces[f][0]], v[faces[f][1]], v[faces[f][2]], v[faces[f][3]], shade[f]);
        }
    }

    private static Vector3f ballPoint(Vector3f c, float r, int i, int j, int lat, int lon, int seed) {
        float th = (float) Math.PI * i / lat, ph = 6.2832F * (j % lon) / lon;
        float bump = i == 0 || i == lat ? 1.0F : 1.0F + 0.16F * (ElementPackClient.hash(i * 31 + j % lon, seed) - 0.5F) * 2.0F;
        float rr = r * bump;
        return new Vector3f(c).add((float) (Math.sin(th) * Math.cos(ph)) * rr, (float) Math.cos(th) * rr, (float) (Math.sin(th) * Math.sin(ph)) * rr);
    }

    /** A craggy boulder: a bumpy sphere, one stone tile per face, lit from above. */
    static void boulder(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, float r, int seed) {
        int lat = 7, lon = 12;
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                Vector3f a = ballPoint(c, r, i, j, lat, lon, seed), b = ballPoint(c, r, i, j + 1, lat, lon, seed);
                Vector3f d = ballPoint(c, r, i + 1, j + 1, lat, lon, seed), e = ballPoint(c, r, i + 1, j, lat, lon, seed);
                float up = (float) Math.cos(Math.PI * (i + 0.5F) / lat);
                float shade = 0.62F + 0.3F * (up * 0.5F + 0.5F) + 0.06F * (float) Math.cos(6.2832F * (j + 0.5F) / lon);
                tileQuad(out, fr, e, d, b, a, Math.min(1.0F, shade));
            }
        }
    }

    /** A mound of dirt (dirt.png, repeating): a cone cut off at the top, rising from c. */
    static void mound(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, float r0, float r1, float h, int n, float tint) {
        if (h < 0.02F) {
            return;
        }
        for (int i = 0; i < n; i++) {
            float a0 = 6.2832F * i / n, a1 = 6.2832F * (i + 1) / n;
            Vector3f p0 = new Vector3f(c).add((float) Math.cos(a0) * r0, 0.0F, (float) Math.sin(a0) * r0);
            Vector3f p1 = new Vector3f(c).add((float) Math.cos(a1) * r0, 0.0F, (float) Math.sin(a1) * r0);
            Vector3f q1 = new Vector3f(c).add((float) Math.cos(a1) * r1, h, (float) Math.sin(a1) * r1);
            Vector3f q0 = new Vector3f(c).add((float) Math.cos(a0) * r1, h, (float) Math.sin(a0) * r1);
            float u0 = i * 0.5F, u1 = (i + 1) * 0.5F;
            float s = tint * (0.8F + 0.2F * (float) Math.cos(a0));
            ElementPackClient.vertex(out, fr, p0, u0, h * 0.5F, s, s, s, 1.0F);
            ElementPackClient.vertex(out, fr, p1, u1, h * 0.5F, s, s, s, 1.0F);
            ElementPackClient.vertex(out, fr, q1, u1, 0.0F, s, s, s, 1.0F);
            ElementPackClient.vertex(out, fr, q0, u0, 0.0F, s, s, s, 1.0F);
            // The top, a ring closing in.
            ElementPackClient.vertex(out, fr, q0, u0, 0.0F, s * 0.9F, s * 0.9F, s * 0.9F, 1.0F);
            ElementPackClient.vertex(out, fr, q1, u1, 0.0F, s * 0.9F, s * 0.9F, s * 0.9F, 1.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(c).add(0.0F, h, 0.0F), u1, 0.3F, s * 0.9F, s * 0.9F, s * 0.9F, 1.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(c).add(0.0F, h, 0.0F), u0, 0.3F, s * 0.9F, s * 0.9F, s * 0.9F, 1.0F);
        }
    }

    /** Rock chunks thrown out from c: k = 0..1 of their flight. */
    private static void chunks(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, int n, float speed, float size, float k, int seed) {
        if (k < 0.0F || k > 1.0F) {
            return;
        }
        float t = k * 12.0F;
        for (int i = 0; i < n; i++) {
            float ang = ElementPackClient.hash(i, seed) * 6.2832F;
            float out1 = speed * (0.5F + ElementPackClient.hash(i, seed + 1));
            float up = speed * (0.8F + 1.2F * ElementPackClient.hash(i, seed + 2));
            Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * out1 * t * 0.1F, up * t * 0.1F - 0.04F * t * t, (float) Math.sin(ang) * out1 * t * 0.1F);
            float sz = size * (0.5F + ElementPackClient.hash(i, seed + 3)) * (1.0F - 0.5F * k);
            cube(out, fr, p, sz, t * 0.4F + i, t * 0.3F);
        }
    }

    /** The ground's height (block top) near x, z, searched from around y; y itself when nothing is found. */
    private static double groundY(double x, double y, double z) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null || mc.f_91074_ == null) {
            return y;
        }
        Vec3 from = new Vec3(x, y + 2.5D, z), to = new Vec3(x, y - 4.0D, z);
        BlockHitResult hit = mc.f_91073_.m_45547_(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.f_91074_));
        return hit.m_6662_() == HitResult.Type.MISS ? y : hit.m_82450_().f_82480_;
    }

    // ---------------------------------------------------------------- passes

    static void dirt(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.EARTH_RIVER -> river(out, fr, s, a);
            case ElementPack.HEADHUNTER -> {
                if (s.f < 1.0F) {
                    // The hole you sank into, and the wake running to them: humps of dirt behind its head.
                    Vector3f from = ElementPackClient.rel(s.b, fr.cam);
                    Vector3f head = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    mound(out, fr, from, 0.9F, 0.7F, 0.18F, 10, 0.6F);
                    Vector3f d = new Vector3f(head).sub(from);
                    float len = d.length();
                    int n = (int) (len / 0.7F);
                    for (int i = 1; i <= n; i++) {
                        float k = i / (float) Math.max(1, n);
                        Vector3f p = new Vector3f(from).lerp(head, k);
                        float h = 0.12F + 0.3F * k * k;
                        mound(out, fr, p, 0.45F + 0.25F * k, 0.15F, h, 8, 0.85F);
                    }
                    mound(out, fr, head, 0.75F, 0.2F, 0.55F, 10, 0.9F);
                    return;
                }
                float t = a - 1.0F;
                Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                float rise = ElementPackClient.easeOut(t / 3.0F);
                float burst = 1.0F - ElementPackClient.ease((t - EarthJutsu.HH_HIT) / 4.0F);
                // The mound they're buried in, up to the neck.
                mound(out, fr, g.add(0.0F, -0.05F, 0.0F), 1.05F, 0.5F, 1.4F * rise * burst, 14, 0.85F);
            }
            default -> {
            }
        }
    }

    private static void river(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s, float a) {
        Vec3 dir3 = s.b;
        double len = dir3.m_82553_();
        if (len < 0.1D) {
            return;
        }
        Vec3 dir = dir3.m_82490_(1.0D / len), side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
        float fade = 1.0F - ElementPackClient.ease((a - EarthJutsu.RIVER_TICKS) / 10.0F);
        if (fade <= 0.0F) {
            return;
        }
        int nl = Math.max(2, (int) Math.ceil(len)), nw = 4;
        double hw = EarthJutsu.RIVER_HALF;
        Vec3[][] grid = new Vec3[nl + 1][nw + 1];
        double y = s.a.f_82480_;
        for (int i = 0; i <= nl; i++) {
            double along = len * i / nl;
            Vec3 mid = s.a.m_82549_(dir.m_82490_(along));
            y = groundY(mid.f_82479_, y, mid.f_82481_);
            for (int j = 0; j <= nw; j++) {
                double across = -hw + 2.0D * hw * j / nw;
                Vec3 p = mid.m_82549_(side.m_82490_(across));
                double gy = groundY(p.f_82479_, y, p.f_82481_);
                // Banks a little raised, the surface sinking away as it ends.
                double bank = (j == 0 || j == nw) ? 0.3D : 0.15D;
                grid[i][j] = new Vec3(p.f_82479_, gy + bank * fade - 0.2D * (1.0F - fade), p.f_82481_);
            }
        }
        float flow = fr.time * 0.12F;
        for (int i = 0; i < nl; i++) {
            for (int j = 0; j < nw; j++) {
                float v0 = (float) (len * i / nl) * 0.3F - flow, v1 = (float) (len * (i + 1) / nl) * 0.3F - flow;
                float u0 = j * 0.4F, u1 = (j + 1) * 0.4F;
                float shade = 0.62F + 0.08F * (float) Math.sin(i * 0.9F + fr.time * 0.3F + j);
                ElementPackClient.vertex(out, fr, ElementPackClient.rel(grid[i][j], fr.cam), u0, v0, shade, shade * 0.9F, shade * 0.8F, 0.97F);
                ElementPackClient.vertex(out, fr, ElementPackClient.rel(grid[i][j + 1], fr.cam), u1, v0, shade, shade * 0.9F, shade * 0.8F, 0.97F);
                ElementPackClient.vertex(out, fr, ElementPackClient.rel(grid[i + 1][j + 1], fr.cam), u1, v1, shade, shade * 0.9F, shade * 0.8F, 0.97F);
                ElementPackClient.vertex(out, fr, ElementPackClient.rel(grid[i + 1][j], fr.cam), u0, v1, shade, shade * 0.9F, shade * 0.8F, 0.97F);
            }
        }
        // The head: a wall of mud rolling forward while it grows.
        float grow = Math.min(1.0F, a / EarthJutsu.RIVER_GROW);
        float wave = (grow < 1.0F ? 1.0F : 1.0F - Math.min(1.0F, (a - EarthJutsu.RIVER_GROW) / 6.0F)) * fade;
        if (wave > 0.01F) {
            for (int j = 0; j < nw; j++) {
                Vector3f b0 = ElementPackClient.rel(grid[nl][j], fr.cam), b1 = ElementPackClient.rel(grid[nl][j + 1], fr.cam);
                Vector3f t0 = new Vector3f(b0).add(0.0F, 1.1F * wave, 0.0F).sub((float) dir.f_82479_ * 0.5F, 0.0F, (float) dir.f_82481_ * 0.5F);
                Vector3f t1 = new Vector3f(b1).add(0.0F, 1.1F * wave, 0.0F).sub((float) dir.f_82479_ * 0.5F, 0.0F, (float) dir.f_82481_ * 0.5F);
                ElementPackClient.vertex(out, fr, b0, j * 0.4F, 0.4F - flow, 0.55F, 0.48F, 0.4F, 1.0F);
                ElementPackClient.vertex(out, fr, b1, (j + 1) * 0.4F, 0.4F - flow, 0.55F, 0.48F, 0.4F, 1.0F);
                ElementPackClient.vertex(out, fr, t1, (j + 1) * 0.4F, -flow, 0.7F, 0.6F, 0.5F, 1.0F);
                ElementPackClient.vertex(out, fr, t0, j * 0.4F, -flow, 0.7F, 0.6F, 0.5F, 1.0F);
            }
        }
    }

    static void rock(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.HEADHUNTER -> {
                if (s.f < 1.0F) {
                    return;
                }
                float t = a - 1.0F;
                Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                // Stone hands closing in round them as they're dragged down.
                if (t < EarthJutsu.HH_HIT) {
                    float k = ElementPackClient.easeOut(t / 3.0F);
                    for (int i = 0; i < 4; i++) {
                        float ang = 0.4F + i * 1.5708F;
                        Vector3f base = new Vector3f(g).add((float) Math.cos(ang) * 1.1F, -0.1F, (float) Math.sin(ang) * 1.1F);
                        Vector3f tip = new Vector3f(-(float) Math.cos(ang) * 0.6F, 1.0F * k, -(float) Math.sin(ang) * 0.6F);
                        spike(out, fr, base, 0.22F, tip, ang);
                    }
                }
                // Out of the ground beside them, then the mound bursts.
                chunks(out, fr, ElementPackClient.rel(s.b, fr.cam), 8, 1.2F, 0.16F, (t - EarthJutsu.HH_POP) / 10.0F, s.id);
                chunks(out, fr, new Vector3f(g).add(0.0F, 0.8F, 0.0F), 14, 1.6F, 0.22F, (t - EarthJutsu.HH_HIT) / 10.0F, s.id + 7);
            }
            case ElementPack.WEIGHT_ROCK -> {
                Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                if (s.f < 1.0F) {
                    cube(out, fr, c, 0.22F, fr.time * 0.5F, fr.time * 0.37F);
                    return;
                }
                // Little stones circling low round them, pressing down.
                for (int i = 0; i < 4; i++) {
                    float ang = fr.time * 0.15F + i * 1.5708F;
                    float bob = (float) Math.sin(fr.time * 0.3F + i) * 0.1F;
                    cube(out, fr, new Vector3f(c).add((float) Math.cos(ang) * 0.85F, -0.2F + bob, (float) Math.sin(ang) * 0.85F), 0.14F, ang * 2.0F, ang);
                }
            }
            case ElementPack.MOUNTAIN_CRUSHER -> crusherRock(out, fr, s, a);
            default -> {
            }
        }
    }

    private static void crusherRock(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s, float a) {
        Vector3f g = ElementPackClient.rel(s.a, fr.cam);
        // The spikes: up fast, standing till the boulder comes down, then sinking back.
        float up = ElementPackClient.easeOut((a - EarthJutsu.MC_SPIKES) / 3.0F);
        float down = 1.0F - ElementPackClient.ease((a - EarthJutsu.MC_IMPACT) / 6.0F);
        float k = up * down;
        if (a >= EarthJutsu.MC_SPIKES && k > 0.01F) {
            spike(out, fr, new Vector3f(g).add(0.0F, -0.3F, 0.0F), 1.1F, new Vector3f(0.0F, 7.5F * k, 0.0F), 0.3F);
            for (int i = 0; i < 16; i++) {
                float ang = ElementPackClient.hash(i, s.id) * 0.3F + i * 0.3927F;
                float r = 2.2F + (float) EarthJutsu.MC_R * 0.75F * ElementPackClient.hash(i, s.id + 1);
                float h = (2.5F + 4.0F * ElementPackClient.hash(i, s.id + 2)) * k;
                Vector3f base = new Vector3f(g).add((float) Math.cos(ang) * r, -0.3F, (float) Math.sin(ang) * r);
                Vector3f tip = new Vector3f((float) Math.cos(ang) * h * 0.25F, h, (float) Math.sin(ang) * h * 0.25F);
                spike(out, fr, base, 0.45F + 0.35F * ElementPackClient.hash(i, s.id + 3), tip, ang);
            }
        }
        // The boulder: rocks gathering into it high above, then it falls.
        Vector3f b = ElementPackClient.rel(s.b, fr.cam);
        float form = ElementPackClient.easeOut((a - EarthJutsu.MC_FORM) / 8.0F);
        float gone = 1.0F - ElementPackClient.ease((a - (EarthJutsu.MC_END - 6)) / 6.0F);
        if (a >= EarthJutsu.MC_FORM && form * gone > 0.02F) {
            if (form < 1.0F) {
                for (int i = 0; i < 12; i++) {
                    float ang = i * 0.5236F;
                    float d = (1.0F - form) * 9.0F + EarthJutsu.MC_BOULDER * 0.6F;
                    cube(out, fr, new Vector3f(b).add((float) Math.cos(ang) * d, (ElementPackClient.hash(i, 4) - 0.5F) * d, (float) Math.sin(ang) * d), 0.6F,
                            ang + a * 0.2F, ang);
                }
            }
            boulder(out, fr, b, EarthJutsu.MC_BOULDER * form * gone, s.id);
        }
        chunks(out, fr, new Vector3f(g).add(0.0F, 0.5F, 0.0F), 24, 2.6F, 0.45F, (a - EarthJutsu.MC_IMPACT) / 14.0F, s.id + 11);
    }

    static void soft(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.HEADHUNTER -> {
                if (s.f < 1.0F) {
                    Vector3f head = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    ElementPackClient.disc(out, fr.m, new Vector3f(head).add(0.0F, 0.5F, 0.0F), 1.0F, 0.5F, 0.4F, 0.3F, 0.35F);
                    return;
                }
                float t = a - 1.0F;
                dust(out, fr, ElementPackClient.rel(s.b, fr.cam), (t - EarthJutsu.HH_POP) / 8.0F, 2.2F);
                dust(out, fr, ElementPackClient.rel(s.a, fr.cam), (t - EarthJutsu.HH_HIT) / 10.0F, 3.0F);
                dust(out, fr, ElementPackClient.rel(s.a, fr.cam), t / 6.0F, 1.8F);
            }
            case ElementPack.WEIGHT_ROCK -> {
                if (s.f >= 1.0F && s.b.f_82480_ >= 0.0D) {
                    Vector3f feet = ElementPackClient.rel(s.a, fr.cam).add(0.0F, -0.9F, 0.0F);
                    dust(out, fr, feet, (float) (s.b.f_82480_ + fr.partial) / 10.0F, 3.0F);
                }
            }
            case ElementPack.EARTH_RIVER -> {
                // Mud spattering up along the river.
                Vec3 d3 = s.b;
                double len = d3.m_82553_();
                float fade = 1.0F - ElementPackClient.ease((a - EarthJutsu.RIVER_TICKS) / 10.0F);
                if (len < 0.1D || fade <= 0.0F) {
                    return;
                }
                Vec3 dir = d3.m_82490_(1.0D / len), side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
                for (int i = 0; i < 14; i++) {
                    float k = (fr.time * 0.06F + ElementPackClient.hash(i, s.id)) % 1.0F;
                    double along = len * ElementPackClient.hash(i, s.id + 1);
                    double across = (ElementPackClient.hash(i, s.id + 2) - 0.5D) * 2.0D * EarthJutsu.RIVER_HALF * 0.8D;
                    Vec3 p = s.a.m_82549_(dir.m_82490_(along + k * 2.0D)).m_82549_(side.m_82490_(across));
                    Vector3f c = ElementPackClient.rel(p, fr.cam).add(0.0F, 0.3F + k * 0.6F, 0.0F);
                    ElementPackClient.disc(out, fr.m, c, 0.35F + 0.3F * k, 0.4F, 0.3F, 0.2F, 0.5F * (1.0F - k) * fade);
                }
            }
            case ElementPack.MOUNTAIN_CRUSHER -> {
                Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                // Cracks running out over the ground before the spikes.
                float crack = Math.min(1.0F, a / EarthJutsu.MC_CRACK);
                float cf = 1.0F - ElementPackClient.ease((a - EarthJutsu.MC_IMPACT) / 10.0F);
                for (int i = 0; i < 9; i++) {
                    float ang = i * 0.698F + ElementPackClient.hash(i, s.id) * 0.4F;
                    Vector3f prev = new Vector3f(g).add(0.0F, 0.06F, 0.0F);
                    int segs = 6;
                    for (int k = 1; k <= segs; k++) {
                        float r = (float) EarthJutsu.MC_R * 1.2F * crack * k / segs;
                        float wob = (ElementPackClient.hash(i * 7 + k, s.id + 5) - 0.5F) * 0.5F;
                        Vector3f p = new Vector3f(g).add((float) Math.cos(ang + wob) * r, 0.06F, (float) Math.sin(ang + wob) * r);
                        ElementPackClient.ribbon(out, fr.m, prev, p, 0.12F * (1.0F - 0.6F * k / segs), 0.12F, 0.08F, 0.05F, 0.85F * cf);
                        prev = p;
                    }
                }
                // Its shadow growing as it falls; the dust of the impact.
                float sh = Math.min(1.0F, Math.max(0.0F, (a - EarthJutsu.MC_FORM) / (EarthJutsu.MC_IMPACT - EarthJutsu.MC_FORM)));
                if (a < EarthJutsu.MC_IMPACT && a >= EarthJutsu.MC_FORM) {
                    ElementPackClient.disc(out, fr.m, new Vector3f(g).add(0.0F, 0.3F, 0.0F), EarthJutsu.MC_BOULDER * (0.6F + 0.6F * sh), 0.05F, 0.04F, 0.03F,
                            0.15F + 0.35F * sh);
                }
                dust(out, fr, g, (a - EarthJutsu.MC_SPIKES) / 10.0F, 7.0F);
                dust(out, fr, g, (a - EarthJutsu.MC_IMPACT) / 16.0F, 16.0F);
            }
            default -> {
            }
        }
    }

    /** A ring of dust rolling out from c (k = 0..1), r = how far. */
    private static void dust(VertexConsumer out, ElementPackClient.Frame fr, Vector3f c, float k, float r) {
        if (k < 0.0F || k > 1.0F) {
            return;
        }
        float e = ElementPackClient.easeOut(k);
        int n = Math.max(8, (int) (r * 2.5F));
        for (int i = 0; i < n; i++) {
            float ang = i * 6.2832F / n;
            Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * r * e, 0.4F + 0.8F * e, (float) Math.sin(ang) * r * e);
            ElementPackClient.disc(out, fr.m, p, 0.6F + r * 0.15F * e, 0.55F, 0.47F, 0.38F, 0.45F * (1.0F - k));
        }
    }

    static void glow(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        switch (s.kind) {
            case ElementPack.WEIGHT_ROCK -> {
                Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                if (s.f < 1.0F) {
                    Vector3f v = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_);
                    ElementPackClient.ribbon(out, fr.m, new Vector3f(c).sub(v), c, 0.12F, 1.0F, 0.65F, 0.25F, 0.5F);
                    ElementPackClient.disc(out, fr.m, c, 0.5F, 1.0F, 0.65F, 0.3F, 0.4F);
                    return;
                }
                // The seal's weight: amber rings pressing down over and over.
                Vector3f feet = new Vector3f(c).add(0.0F, -0.85F, 0.0F);
                float t = a - 1.0F;
                float fade = 1.0F - ElementPackClient.ease((t - (EarthJutsu.WEIGHT_TICKS - 10)) / 10.0F);
                for (int i = 0; i < 3; i++) {
                    float k = (fr.time * 0.06F + i / 3.0F) % 1.0F;
                    Vector3f p = new Vector3f(feet).add(0.0F, 2.4F * (1.0F - k), 0.0F);
                    ElementPackClient.groundRing(out, fr.m, p, 0.55F, 0.75F, 1.0F, 0.62F, 0.22F, 0.0F, 0.55F * k * fade);
                }
                ElementPackClient.groundRing(out, fr.m, new Vector3f(feet).add(0.0F, 0.05F, 0.0F), 0.6F, 1.1F, 1.0F, 0.55F, 0.2F, 0.0F, 0.6F * fade);
            }
            case ElementPack.MOUNTAIN_CRUSHER -> {
                float k = (a - EarthJutsu.MC_IMPACT) / 5.0F;
                if (k >= 0.0F && k <= 1.0F) {
                    Vector3f g = ElementPackClient.rel(s.a, fr.cam);
                    ElementPackClient.disc(out, fr.m, new Vector3f(g).add(0.0F, 1.0F, 0.0F), 12.0F * ElementPackClient.easeOut(k), 1.0F, 0.85F, 0.6F, 0.5F * (1.0F - k));
                }
            }
            default -> {
            }
        }
    }
}
