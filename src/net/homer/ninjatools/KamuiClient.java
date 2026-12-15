package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Kamui's swirl on screen (KamuiRaikiri; NinjaNet.KamuiFx): space twisting into a vortex, facing whoever looks at it.
 * Dark spiral arms (translucent, darkening, not glowing) turning and drawn in to the middle, a black hole of a core, and a
 * thin violet glow along each arm's edge. It opens over the first third of its life, turns, then closes to a point.
 *
 * The same swirl HELD (Kamui's warp, KamuiAim; NinjaNet.KamuiHoldFx every tick of the hold, one per caster): opens over
 * HOLD_OPEN ticks, stays open and glides after the spot it is sent, and closes over HOLD_CLOSE ticks once the packets
 * stop (release, warp, no chakra). Seen from closer than HOLD_NEAR (your own warp in first person) it is drawn that
 * far along the line of sight instead, so it doesn't swallow the camera. Logged as "[ninjatools/kamui-client]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex.
 */
final class KamuiClient {
    private static final int ARMS = 4;
    private static final int SEGMENTS = 22;

    private record Swirl(Vec3 at, float radius, double start, int life) {
    }

    private static final List<Swirl> SWIRLS = new ArrayList<>();

    private static final Logger LOG = LogManager.getLogger("ninjatools/kamui-client");
    private static final float HOLD_OPEN = 6.0F;
    private static final float HOLD_GRACE = 2.5F;
    private static final float HOLD_CLOSE = 5.0F;
    private static final double HOLD_NEAR = 1.3D;

    private static final class Held {
        Level level;
        Vec3 from;
        Vec3 to;
        double moved;
        float radius;
        double start;
        double last;
        boolean drawn;

        Vec3 at(double now) {
            double k = Math.max(0.0D, Math.min(1.0D, now - moved));
            return new Vec3(from.f_82479_ + (to.f_82479_ - from.f_82479_) * k, from.f_82480_ + (to.f_82480_ - from.f_82480_) * k,
                    from.f_82481_ + (to.f_82481_ - from.f_82481_) * k);
        }

        /** 0 closed .. 1 open. */
        float open(double now) {
            float in = Math.min(1.0F, (float) (now - start) / HOLD_OPEN);
            float since = (float) (now - last) - HOLD_GRACE;
            return since <= 0.0F ? in : in * Math.max(0.0F, 1.0F - since / HOLD_CLOSE);
        }
    }

    private static final Map<Integer, Held> HELD = new HashMap<>();

    private KamuiClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, KamuiClient::onRender);
    }

    static void add(double x, double y, double z, float radius, int life) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            SWIRLS.add(new Swirl(new Vec3(x, y, z), radius, mc.f_91073_.m_46467_(), life));
        }
    }

    /** One tick of a caster's held swirl: it is at (x, y, z) now. */
    static void hold(int caster, double x, double y, double z, float radius) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + mc.m_91296_();
        Vec3 at = new Vec3(x, y, z);
        Held h = HELD.get(caster);
        if (h == null || h.level != mc.f_91073_ || h.open(now) <= 0.0F) {
            h = new Held();
            h.level = mc.f_91073_;
            h.from = at;
            h.start = now;
            HELD.put(caster, h);
            LOG.info("held swirl of caster {} opens at {} {} {} (radius {})", caster, String.format("%.1f", x), String.format("%.1f", y),
                    String.format("%.1f", z), radius);
        } else {
            h.from = h.at(now);
        }
        h.to = at;
        h.moved = now;
        h.radius = radius;
        h.last = now;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SWIRLS.isEmpty() && HELD.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            SWIRLS.clear();
            HELD.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType dark = RenderType.m_269166_();
        RenderType glow = RenderType.m_110502_();
        VertexConsumer d = buffers.m_6299_(dark);
        for (Iterator<Swirl> it = SWIRLS.iterator(); it.hasNext(); ) {
            Swirl s = it.next();
            float age = EffectTime.age(s.start, now);
            if (age > s.life || age < -40.0F) {
                it.remove();
                continue;
            }
            draw(d, null, m, s, age, cam);
        }
        for (Iterator<Held> it = HELD.values().iterator(); it.hasNext(); ) {
            Held h = it.next();
            if (h.level != mc.f_91073_ || now - h.last > HOLD_GRACE + HOLD_CLOSE || now < h.start - 40.0D) {
                it.remove();
                continue;
            }
            if (!h.drawn) {
                h.drawn = true;
                LOG.info("held swirl first drawn, {} blocks from the camera", String.format("%.1f", h.at(now).m_82554_(cam)));
            }
            draw(d, null, m, near(h.at(now), cam), h.radius, h.open(now), EffectTime.age(h.start, now), cam);
        }
        buffers.m_109912_(dark);
        VertexConsumer g = buffers.m_6299_(glow);
        for (Swirl s : SWIRLS) {
            draw(null, g, m, s, EffectTime.age(s.start, now), cam);
        }
        for (Held h : HELD.values()) {
            draw(null, g, m, near(h.at(now), cam), h.radius, h.open(now), EffectTime.age(h.start, now), cam);
        }
        buffers.m_109912_(glow);
    }

    /** The spot itself, or HOLD_NEAR along the line of sight to it when the camera is closer than that. */
    private static Vec3 near(Vec3 at, Vec3 cam) {
        Vec3 to = at.m_82546_(cam);
        double d = to.m_82553_();
        if (d >= HOLD_NEAR) {
            return at;
        }
        Vec3 dir = d < 1.0E-3D ? new Vec3(0.0D, -1.0D, 0.0D) : to.m_82490_(1.0D / d);
        return cam.m_82549_(dir.m_82490_(HOLD_NEAR));
    }

    private static void draw(VertexConsumer dark, VertexConsumer glow, Matrix4f m, Swirl s, float age, Vec3 cam) {
        float k = age / s.life;
        float open = k < 0.33F ? k / 0.33F : k > 0.75F ? Math.max(0.0F, (1.0F - k) / 0.25F) : 1.0F;
        draw(dark, glow, m, s.at, s.radius, open, age, cam);
    }

    private static void draw(VertexConsumer dark, VertexConsumer glow, Matrix4f m, Vec3 at, float radius, float open, float age, Vec3 cam) {
        float R = radius * open;
        if (R < 0.02F) {
            return;
        }
        Vector3f c = new Vector3f((float) (at.f_82479_ - cam.f_82479_), (float) (at.f_82480_ - cam.f_82480_), (float) (at.f_82481_ - cam.f_82481_));
        Vector3f f = new Vector3f(c).normalize();
        Vector3f right = new Vector3f(f).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize();
        Vector3f up = new Vector3f(right).cross(f).normalize();
        float spin = age * 0.35F;
        if (dark != null) {
            // The core: a dark disc.
            for (int i = 0; i < 16; i++) {
                double a1 = i * Math.PI * 2.0D / 16.0D;
                double a2 = (i + 1) * Math.PI * 2.0D / 16.0D;
                v(dark, m, c, 0.04F, 0.02F, 0.06F, 0.9F);
                v(dark, m, at(c, right, up, (float) Math.cos(a1) * R * 0.22F, (float) Math.sin(a1) * R * 0.22F), 0.04F, 0.02F, 0.06F, 0.9F);
                v(dark, m, at(c, right, up, (float) Math.cos(a2) * R * 0.22F, (float) Math.sin(a2) * R * 0.22F), 0.04F, 0.02F, 0.06F, 0.9F);
                v(dark, m, c, 0.04F, 0.02F, 0.06F, 0.9F);
            }
        }
        for (int arm = 0; arm < ARMS; arm++) {
            float base = arm * (float) Math.PI * 2.0F / ARMS + spin;
            for (int i = 0; i < SEGMENTS; i++) {
                float t1 = i / (float) SEGMENTS;
                float t2 = (i + 1) / (float) SEGMENTS;
                // A spiral from the rim in to the core, wider at the rim.
                float r1 = R * (1.0F - t1 * 0.85F);
                float r2 = R * (1.0F - t2 * 0.85F);
                float a1 = base + t1 * 3.6F;
                float a2 = base + t2 * 3.6F;
                float w1 = R * 0.22F * (1.0F - t1 * 0.7F);
                float w2 = R * 0.22F * (1.0F - t2 * 0.7F);
                Vector3f p1 = at(c, right, up, (float) Math.cos(a1) * r1, (float) Math.sin(a1) * r1);
                Vector3f p2 = at(c, right, up, (float) Math.cos(a2) * r2, (float) Math.sin(a2) * r2);
                Vector3f q1 = at(c, right, up, (float) Math.cos(a1) * (r1 - w1), (float) Math.sin(a1) * (r1 - w1));
                Vector3f q2 = at(c, right, up, (float) Math.cos(a2) * (r2 - w2), (float) Math.sin(a2) * (r2 - w2));
                float fade = t1 < 0.15F ? t1 / 0.15F : 1.0F;
                if (dark != null) {
                    float al = 0.75F * fade;
                    v(dark, m, p1, 0.08F, 0.04F, 0.12F, al);
                    v(dark, m, p2, 0.08F, 0.04F, 0.12F, al);
                    v(dark, m, q2, 0.02F, 0.01F, 0.04F, al);
                    v(dark, m, q1, 0.02F, 0.01F, 0.04F, al);
                } else {
                    // A thin violet glow along the arm's outer edge.
                    Vector3f e1 = at(c, right, up, (float) Math.cos(a1) * (r1 + R * 0.03F), (float) Math.sin(a1) * (r1 + R * 0.03F));
                    Vector3f e2 = at(c, right, up, (float) Math.cos(a2) * (r2 + R * 0.03F), (float) Math.sin(a2) * (r2 + R * 0.03F));
                    float al = 0.45F * fade * open;
                    v(glow, m, e1, 0.55F, 0.35F, 0.9F, al);
                    v(glow, m, e2, 0.55F, 0.35F, 0.9F, al);
                    v(glow, m, p2, 0.3F, 0.15F, 0.6F, 0.0F);
                    v(glow, m, p1, 0.3F, 0.15F, 0.6F, 0.0F);
                    v(glow, m, p1, 0.3F, 0.15F, 0.6F, 0.0F);
                    v(glow, m, p2, 0.3F, 0.15F, 0.6F, 0.0F);
                    v(glow, m, e2, 0.55F, 0.35F, 0.9F, al);
                    v(glow, m, e1, 0.55F, 0.35F, 0.9F, al);
                }
            }
        }
    }

    private static Vector3f at(Vector3f c, Vector3f right, Vector3f up, float x, float y) {
        return new Vector3f(c).add(new Vector3f(right).mul(x)).add(new Vector3f(up).mul(y));
    }

    private static void v(VertexConsumer out, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, b, a).m_5752_();
    }
}
