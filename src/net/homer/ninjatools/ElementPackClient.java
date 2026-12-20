package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.renderer.UnlitTranslucentType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the Five Elements update (ElementPack) from its one packet. Each cast is a State (kind, id) holding the last
 * two points (a is interpolated between packets), the number f and the age; some kinds also keep the path a has taken
 * (Running Fire's line, the Fire Dragon's body). A state is dropped a little after its packets stop (LINGER, so bursts
 * can finish). The drawing itself lives in one class per element (FireJutsuClient, ...), in three passes: textured
 * sprites (SC's own art, UnlitTranslucentType), see-through soft shapes (FxTypes.SOFT), added light (FxTypes.GLOW).
 *
 * SRG names: m_91087_ getInstance, f_91073_ level, m_90583_ Camera.getPosition, m_85850_ last, m_252922_ pose,
 * m_252943_ normal, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_252986_
 * vertex, m_85950_ color, m_7421_ uv, m_86008_ overlayCoords, m_85969_ uv2, m_252939_ normal, m_5752_ endVertex,
 * f_118083_ NO_OVERLAY.
 */
final class ElementPackClient {
    static final ResourceLocation FIREBALL = new ResourceLocation("narutomod", "textures/fireball.png");
    static final ResourceLocation WATER = new ResourceLocation("narutomod", "textures/water1.png");
    static final ResourceLocation WIND = new ResourceLocation("narutomod", "textures/whitewinds.png");
    static final ResourceLocation ROCK = new ResourceLocation("narutomod", "textures/spike_stone.png");
    static final ResourceLocation DIRT = new ResourceLocation("narutomod", "textures/dirt.png");
    static final int FULL_BRIGHT = 15728880;

    static final class State {
        int kind, id, age, heard;
        Vec3 a, prevA, b, prevB;
        float f;
        /** Where a has been (kinds that keep a path), with the client tick it was laid. */
        final List<Vec3> path = new ArrayList<>();
        final List<Integer> laid = new ArrayList<>();
        /** Client tick of the first packet with f >= 1 (a burst / an eruption), or -1. */
        int burstAt = -1;
    }

    private static final Map<Long, State> STATES = new HashMap<>();
    static int ticks;
    private static Object lastLevel;

    private ElementPackClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, ElementPackClient::onTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, ElementPackClient::onRender);
    }

    private static boolean keepsPath(int kind) {
        return kind == ElementPack.RUNNING_FIRE || kind == ElementPack.FIRE_DRAGON || kind == ElementPack.WATER_SEVER;
    }

    /** How long a state stays after its last packet (ticks). */
    private static int linger(int kind) {
        return kind == ElementPack.PHOENIX_FLOWER ? FireJutsu.PHOENIX_BURST + 2 : kind == ElementPack.CHIDORI_SENBON ? 2 : 3;
    }

    static void update(int kind, int id, int age, Vec3 a, Vec3 b, float f) {
        long key = (long) kind << 32 | (id & 0xFFFFFFFFL);
        if (f < 0.0F) {
            STATES.remove(key);
            return;
        }
        State s = STATES.computeIfAbsent(key, k -> new State());
        if (s.a == null) {
            s.prevA = a;
            s.prevB = b;
            s.kind = kind;
            s.id = id;
        } else {
            s.prevA = s.a;
            s.prevB = s.b == null ? b : s.b;
        }
        s.a = a;
        s.b = b;
        s.f = f;
        s.age = age;
        s.heard = ticks;
        if (f >= 1.0F && s.burstAt < 0) {
            s.burstAt = ticks;
        }
        if (keepsPath(kind) && (s.burstAt < 0 || kind == ElementPack.WATER_SEVER)
                && (s.path.isEmpty() || s.path.get(s.path.size() - 1).m_82557_(a) > 0.01D)) {
            s.path.add(a);
            s.laid.add(ticks);
            int cap = kind == ElementPack.WATER_SEVER ? 5 : 80;
            if (s.path.size() > cap) {
                s.path.remove(0);
                s.laid.remove(0);
            }
        }
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ticks++;
        Object level = Minecraft.m_91087_().f_91073_;
        if (level != lastLevel) {
            lastLevel = level;
            STATES.clear();
        }
        STATES.values().removeIf(s -> ticks - s.heard > linger(s.kind));
    }

    /** a, between the last two packets. */
    static Vec3 at(State s, float partial) {
        if (s.prevA == null || ticks - s.heard > 1) {
            return s.a;
        }
        return s.prevA.m_82549_(s.a.m_82546_(s.prevA).m_82490_(partial));
    }

    /** b, between the last two packets. */
    static Vec3 atB(State s, float partial) {
        if (s.b == null) {
            return null;
        }
        if (s.prevB == null || ticks - s.heard > 1) {
            return s.b;
        }
        return s.prevB.m_82549_(s.b.m_82546_(s.prevB).m_82490_(partial));
    }

    // ---------------------------------------------------------------- the passes

    /** What one frame draws into. */
    static final class Frame {
        Matrix4f m;
        Matrix3f n;
        Vec3 cam;
        float partial;
        float time;
        MultiBufferSource.BufferSource buffers;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || STATES.isEmpty()) {
            return;
        }
        Frame fr = new Frame();
        fr.m = event.getPoseStack().m_85850_().m_252922_();
        fr.n = event.getPoseStack().m_85850_().m_252943_();
        fr.cam = event.getCamera().m_90583_();
        fr.partial = event.getPartialTick();
        fr.time = ticks + fr.partial;
        fr.buffers = Minecraft.m_91087_().m_91269_().m_110104_();

        // 1) see-through shapes (domes, smoke)
        VertexConsumer soft = fr.buffers.m_6299_(FxTypes.SOFT);
        for (State s : STATES.values()) {
            FireJutsuClient.soft(soft, fr, s);
            WaterJutsuClient.soft(soft, fr, s);
            WindJutsuClient.soft(soft, fr, s);
            EarthJutsuClient.soft(soft, fr, s);
        }
        fr.buffers.m_109912_(FxTypes.SOFT);

        // 2) SC's flame art
        RenderType fire = UnlitTranslucentType.of(FIREBALL);
        VertexConsumer spr = fr.buffers.m_6299_(fire);
        for (State s : STATES.values()) {
            FireJutsuClient.sprites(spr, fr, s);
        }
        fr.buffers.m_109912_(fire);

        // 2b) SC's water art
        RenderType water = UnlitTranslucentType.of(WATER);
        VertexConsumer wat = fr.buffers.m_6299_(water);
        for (State s : STATES.values()) {
            WaterJutsuClient.water(wat, fr, s);
        }
        fr.buffers.m_109912_(water);

        // 2c) SC's wind art
        RenderType wind = UnlitTranslucentType.of(WIND);
        VertexConsumer wnd = fr.buffers.m_6299_(wind);
        for (State s : STATES.values()) {
            WindJutsuClient.wind(wnd, fr, s);
        }
        fr.buffers.m_109912_(wind);

        // 2d) SC's rock art (pillars, earth)
        RenderType rock = UnlitTranslucentType.of(ROCK);
        VertexConsumer rk = fr.buffers.m_6299_(rock);
        for (State s : STATES.values()) {
            LightningJutsuClient.rock(rk, fr, s);
            EarthJutsuClient.rock(rk, fr, s);
        }
        fr.buffers.m_109912_(rock);

        // 2e) SC's dirt art (mud, mounds)
        RenderType dirt = UnlitTranslucentType.of(DIRT);
        VertexConsumer drt = fr.buffers.m_6299_(dirt);
        for (State s : STATES.values()) {
            EarthJutsuClient.dirt(drt, fr, s);
        }
        fr.buffers.m_109912_(dirt);

        // 3) added light
        VertexConsumer glow = fr.buffers.m_6299_(FxTypes.GLOW);
        for (State s : STATES.values()) {
            FireJutsuClient.glow(glow, fr, s);
            WaterJutsuClient.glow(glow, fr, s);
            WindJutsuClient.glow(glow, fr, s);
            LightningJutsuClient.glow(glow, fr, s);
            EarthJutsuClient.glow(glow, fr, s);
        }
        fr.buffers.m_109912_(FxTypes.GLOW);
    }

    // ---------------------------------------------------------------- shared helpers

    static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    static Vector3f toCam(Vector3f c) {
        Vector3f v = new Vector3f(c).negate();
        return v.lengthSquared() > 1.0E-6F ? v.normalize() : new Vector3f(0.0F, 0.0F, 1.0F);
    }

    static float ease(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return k * k * (3.0F - 2.0F * k);
    }

    static float easeOut(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
    }

    /** Small stable noise in 0..1 from two ints. */
    static float hash(int a, int b) {
        int h = a * 73856093 ^ b * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535.0F;
    }

    /** A textured square facing the camera, turned by rot (radians). */
    static void sprite(VertexConsumer out, Frame fr, Vector3f c, float size, float rot, float red, float green, float blue, float alpha) {
        if (alpha <= 0.003F || size <= 0.001F) {
            return;
        }
        Vector3f view = toCam(c);
        Vector3f u = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-4F) {
            u.set(1.0F, 0.0F, 0.0F);
        }
        u.normalize();
        Vector3f v = new Vector3f(u).cross(view).normalize();
        float cs = (float) Math.cos(rot) * size, sn = (float) Math.sin(rot) * size;
        Vector3f x = new Vector3f(u).mul(cs).add(new Vector3f(v).mul(sn));
        Vector3f y = new Vector3f(v).mul(cs).sub(new Vector3f(u).mul(sn));
        vertex(out, fr, new Vector3f(c).sub(x).sub(y), 0.0F, 1.0F, red, green, blue, alpha);
        vertex(out, fr, new Vector3f(c).add(x).sub(y), 1.0F, 1.0F, red, green, blue, alpha);
        vertex(out, fr, new Vector3f(c).add(x).add(y), 1.0F, 0.0F, red, green, blue, alpha);
        vertex(out, fr, new Vector3f(c).sub(x).add(y), 0.0F, 0.0F, red, green, blue, alpha);
    }

    /** An upright flame: a textured quad from base up h, w wide at the bottom, narrow at the top, turned to the camera round the vertical. */
    static void tongue(VertexConsumer out, Frame fr, Vector3f base, float h, float w, float lean, float alpha) {
        if (alpha <= 0.003F || h <= 0.01F) {
            return;
        }
        Vector3f side = new Vector3f(-base.z, 0.0F, base.x);
        if (side.lengthSquared() < 1.0E-6F) {
            side.set(1.0F, 0.0F, 0.0F);
        }
        side.normalize();
        Vector3f bl = new Vector3f(base).sub(new Vector3f(side).mul(w));
        Vector3f br = new Vector3f(base).add(new Vector3f(side).mul(w));
        Vector3f top = new Vector3f(base).add(new Vector3f(side).mul(lean)).add(0.0F, h, 0.0F);
        Vector3f tl = new Vector3f(top).sub(new Vector3f(side).mul(w * 0.25F));
        Vector3f tr = new Vector3f(top).add(new Vector3f(side).mul(w * 0.25F));
        vertex(out, fr, bl, 0.05F, 0.95F, 1.0F, 1.0F, 1.0F, alpha);
        vertex(out, fr, br, 0.95F, 0.95F, 1.0F, 1.0F, 1.0F, alpha);
        vertex(out, fr, tr, 0.62F, 0.05F, 1.0F, 1.0F, 1.0F, alpha);
        vertex(out, fr, tl, 0.38F, 0.05F, 1.0F, 1.0F, 1.0F, alpha);
    }

    static void vertex(VertexConsumer out, Frame fr, Vector3f p, float u, float v, float red, float green, float blue, float alpha) {
        out.m_252986_(fr.m, p.x, p.y, p.z).m_85950_(red, green, blue, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_).m_85969_(FULL_BRIGHT)
                .m_252939_(fr.n, 0.0F, 1.0F, 0.0F).m_5752_();
    }

    /** An upright textured cylinder wall (both sides) round c from y0 to y1 (relative), n sides; the texture runs u round, v up. */
    static void cylinder(VertexConsumer out, Frame fr, Vector3f c, float r, float y0, float y1, int n, float u0, float uSpan, float v0, float vSpan,
                         float red, float green, float blue, float alpha, float alphaTop) {
        if (r <= 0.001F || Math.abs(y1 - y0) < 0.001F || alpha + alphaTop <= 0.003F) {
            return;
        }
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * 6.2832F, a1 = (i + 1) / (float) n * 6.2832F;
            float x0 = c.x + (float) Math.cos(a0) * r, z0 = c.z + (float) Math.sin(a0) * r;
            float x1 = c.x + (float) Math.cos(a1) * r, z1 = c.z + (float) Math.sin(a1) * r;
            float ua = u0 + uSpan * i / n, ub = u0 + uSpan * (i + 1) / n;
            vertex(out, fr, new Vector3f(x0, c.y + y0, z0), ua, v0 + vSpan, red, green, blue, alpha);
            vertex(out, fr, new Vector3f(x1, c.y + y0, z1), ub, v0 + vSpan, red, green, blue, alpha);
            vertex(out, fr, new Vector3f(x1, c.y + y1, z1), ub, v0, red, green, blue, alphaTop);
            vertex(out, fr, new Vector3f(x0, c.y + y1, z0), ua, v0, red, green, blue, alphaTop);
        }
    }

    /** A textured sphere round c (lat x lon quads); u runs round, v top to bottom, both offset (scrolling). */
    static void sphere(VertexConsumer out, Frame fr, Vector3f c, float r, int lat, int lon, float uOff, float vOff, float uSpan, float vSpan,
                       float red, float green, float blue, float alpha) {
        if (r <= 0.001F || alpha <= 0.003F) {
            return;
        }
        for (int i = 0; i < lat; i++) {
            float t0 = (float) Math.PI * i / lat, t1 = (float) Math.PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                float p0 = 6.2832F * j / lon, p1 = 6.2832F * (j + 1) / lon;
                Vector3f a = onSphere(c, r, t0, p0), b = onSphere(c, r, t0, p1), d = onSphere(c, r, t1, p1), e = onSphere(c, r, t1, p0);
                float ua = uOff + uSpan * j / lon, ub = uOff + uSpan * (j + 1) / lon, va = vOff + vSpan * i / lat, vb = vOff + vSpan * (i + 1) / lat;
                vertex(out, fr, a, ua, va, red, green, blue, alpha);
                vertex(out, fr, b, ub, va, red, green, blue, alpha);
                vertex(out, fr, d, ub, vb, red, green, blue, alpha);
                vertex(out, fr, e, ua, vb, red, green, blue, alpha);
            }
        }
    }

    private static Vector3f onSphere(Vector3f c, float r, float theta, float phi) {
        float st = (float) Math.sin(theta);
        return new Vector3f(c.x + r * st * (float) Math.cos(phi), c.y + r * (float) Math.cos(theta), c.z + r * st * (float) Math.sin(phi));
    }

    /** A textured tube along pts (relative to the camera) with a radius at each point, n sides; v runs along it. */
    static void tube(VertexConsumer out, Frame fr, Vector3f[] pts, float[] radii, int n, float vScroll, float uTwist, float red, float green,
                     float blue, float alpha) {
        if (pts.length < 2 || alpha <= 0.003F) {
            return;
        }
        Vector3f[][] rings = new Vector3f[pts.length][n];
        for (int k = 0; k < pts.length; k++) {
            Vector3f t = new Vector3f(pts[Math.min(pts.length - 1, k + 1)]).sub(pts[Math.max(0, k - 1)]);
            if (t.lengthSquared() < 1.0E-8F) {
                t.set(0.0F, 1.0F, 0.0F);
            }
            t.normalize();
            Vector3f a = Math.abs(t.y) < 0.9F ? new Vector3f(0.0F, 1.0F, 0.0F).cross(t) : new Vector3f(1.0F, 0.0F, 0.0F).cross(t);
            a.normalize();
            Vector3f b = new Vector3f(t).cross(a).normalize();
            for (int i = 0; i < n; i++) {
                float ang = i / (float) n * 6.2832F;
                rings[k][i] = new Vector3f(pts[k]).add(new Vector3f(a).mul((float) Math.cos(ang) * radii[k])).add(new Vector3f(b).mul((float) Math.sin(ang) * radii[k]));
            }
        }
        for (int k = 0; k + 1 < pts.length; k++) {
            float va = vScroll + k * 0.35F, vb = vScroll + (k + 1) * 0.35F;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float ua = uTwist * k + i / (float) n, ub = uTwist * k + (i + 1) / (float) n;
                vertex(out, fr, rings[k][i], ua, va, red, green, blue, alpha);
                vertex(out, fr, rings[k][j], ub, va, red, green, blue, alpha);
                vertex(out, fr, rings[k + 1][j], ub + uTwist, vb, red, green, blue, alpha);
                vertex(out, fr, rings[k + 1][i], ua + uTwist, vb, red, green, blue, alpha);
            }
        }
    }

    /** A flat strip from a to b, w either side, turned to face the camera; both ways round (untextured passes). */
    static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float alpha) {
        Vector3f along = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(along).cross(new Vector3f(a).negate());
        if (side.lengthSquared() < 1.0E-10F || alpha <= 0.003F) {
            return;
        }
        side.normalize().mul(w);
        Vector3f[] q = {new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side)};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }

    /** A soft round glow facing the camera: alpha in the middle, none at r (untextured passes). */
    static void disc(VertexConsumer out, Matrix4f m, Vector3f c, float r, float red, float green, float blue, float alpha) {
        if (alpha > 0.003F && r > 0.001F) {
            ParentChildClient.band(out, m, c, toCam(c), 0.0F, r, red, green, blue, alpha, 0.0F);
        }
    }

    /** A flat ring lying on the ground (normal up). */
    static void groundRing(VertexConsumer out, Matrix4f m, Vector3f c, float inner, float outer, float red, float green, float blue, float a, float b) {
        if (outer > 0.001F && (a > 0.003F || b > 0.003F)) {
            ParentChildClient.band(out, m, c, new Vector3f(0.0F, 1.0F, 0.0F), inner, outer, red, green, blue, a, b);
        }
    }
}
