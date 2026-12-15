package net.homer.ninjatools;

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

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * Madara's Perfect Susanoo Ultimate, stage 1, drawn (NinjaNet.MadaraUltFx from MadaraUlt, every tick with its time), on
 * the player's own camera:
 *   0..PUNCH+4: blue chakra flaring up round him (thin flame tongues).
 *   PUNCH..SEED: a glow at his eyes. EYE..RISE: a small pink seed at his chest in a curtain of blue chakra streaks.
 * Light only (RenderType.lightning). Logs "[ninjatools/madarault-fx]".
 *
 * SRG names: m_110502_ lightning, m_90583_ getPosition, m_46467_ getGameTime, m_91269_ renderBuffers, m_110104_
 * bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class MadaraUltClient {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/madarault-fx");

    private static final class Cast {
        int t;
        Vec3 at;
        float eye;
        float yaw;
        float ring;
        int yCut;
        double last;
        final long seed = System.nanoTime();
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();

    private MadaraUltClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, MadaraUltClient::onRender);
    }

    static void update(int id, int t, double x, double y, double z, float eye, float yaw, float ring, int yCut) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (t < 0) {
            CASTS.remove(id);
            return;
        }
        Cast c = CASTS.computeIfAbsent(id, i -> {
            LOG.info("perfect susanoo stage 1 drawn at {} {} {}", (int) x, (int) y, (int) z);
            return new Cast();
        });
        c.t = t;
        c.at = new Vec3(x, y, z);
        c.eye = eye;
        c.yaw = yaw;
        c.ring = ring;
        c.yCut = yCut;
        c.last = mc.f_91073_.m_46467_();
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || CASTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            CASTS.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext(); ) {
            Cast c = it.next();
            if (now - c.last > 10.0F || now < c.last - 40.0F) {
                it.remove();
            }
        }
        if (CASTS.isEmpty()) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        for (Cast c : CASTS.values()) {
            float t = c.t + event.getPartialTick();
            if (c.ring > 0.5F && t >= MadaraUlt.CUT) {
                ring(body, m, c, cam, ringFade(t), true, null);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Cast c : CASTS.values()) {
            float tt = c.t + event.getPartialTick();
            if (c.ring > 0.5F && tt >= MadaraUlt.CUT) {
                ring(glow, m, c, cam, ringFade(tt), false, new Random(c.seed + (long) now * 17L));
            }
            float t = c.t + event.getPartialTick();
            Random rnd = new Random(c.seed + (long) now * 31L);
            Vector3f feet = new Vector3f((float) (c.at.f_82479_ - cam.f_82479_), (float) (c.at.f_82480_ - cam.f_82480_), (float) (c.at.f_82481_ - cam.f_82481_));
            if (t < MadaraUlt.PUNCH + 4) {
                flare(glow, m, feet, rnd, Math.min(1.0F, t / 3.0F) * Math.min(1.0F, (MadaraUlt.PUNCH + 4 - t) / 3.0F));
            }
            if (t >= MadaraUlt.PUNCH && t < MadaraUlt.SEED) {
                float k = Math.min(1.0F, (t - MadaraUlt.PUNCH) / 3.0F) * Math.min(1.0F, (MadaraUlt.SEED - t) / 3.0F);
                Vector3f eye = new Vector3f(feet).add(0.0F, c.eye, 0.0F);
                disc(glow, m, eye, 0.55F, 0.75F, 0.55F, 1.0F, 0.0F, 0.6F * k);
                disc(glow, m, eye, 0.18F, 1.0F, 0.95F, 1.0F, k, 0.4F * k);
            }
            if (t >= MadaraUlt.EYE && t < MadaraUlt.RISE + 1) {
                float k = Math.min(1.0F, (t - MadaraUlt.EYE) / 6.0F);
                float out = t < MadaraUlt.RISE ? 1.0F : Math.max(0.0F, MadaraUlt.RISE + 1 - t);
                seed(glow, m, feet, rnd, k, out);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static float ringFade(float t) {
        return t <= MadaraUlt.RING_END ? 1.0F : Math.max(0.0F, 1.0F - (t - MadaraUlt.RING_END) / 14.0F);
    }

    /**
     * The ring: a full circle of the Mountain Cleaver's crescent band standing on the cut line at radius c.ring, 10 tall:
     * a soft glow, a light body, a white-hot core; white spray along its foot. body = the plain translucent pass.
     */
    private static void ring(VertexConsumer out, Matrix4f m, Cast c, Vec3 cam, float a, boolean body, Random rnd) {
        if (a <= 0.01F) {
            return;
        }
        float r = c.ring;
        float tall = 10.0F;
        int seg = Math.max(64, (int) (r * 2.0F));
        float cx = (float) (c.at.f_82479_ - cam.f_82479_);
        float cy = (float) (c.yCut - cam.f_82480_);
        float cz = (float) (c.at.f_82481_ - cam.f_82481_);
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0D / seg;
            double a1 = (i + 1) * Math.PI * 2.0D / seg;
            float x0 = cx + (float) Math.cos(a0) * r;
            float z0 = cz + (float) Math.sin(a0) * r;
            float x1 = cx + (float) Math.cos(a1) * r;
            float z1 = cz + (float) Math.sin(a1) * r;
            if (body) {
                band(out, m, x0, z0, x1, z1, cy, 0.0F, tall, 0.55F, 0.75F, 1.0F, 0.35F * a, 0.12F * a);
                continue;
            }
            band(out, m, x0, z0, x1, z1, cy, -0.25F * tall, 0.45F * tall, 0.18F, 0.36F, 1.0F, 0.0F, 0.5F * a);
            band(out, m, x0, z0, x1, z1, cy, 0.45F * tall, 1.35F * tall, 0.18F, 0.36F, 1.0F, 0.5F * a, 0.0F);
            band(out, m, x0, z0, x1, z1, cy, 0.0F, 0.9F * tall, 0.59F, 0.68F, 1.0F, 0.6F * a, 0.25F * a);
            band(out, m, x0, z0, x1, z1, cy, 0.25F * tall, 0.5F * tall, 1.0F, 1.0F, 1.0F, a, a);
        }
        if (rnd != null && a > 0.5F) {
            for (int i = 0; i < 90; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2.0D;
                Vector3f p = new Vector3f(cx + (float) Math.cos(ang) * r, cy, cz + (float) Math.sin(ang) * r);
                Vector3f q = new Vector3f(p).add((float) Math.cos(ang) * (1.0F + rnd.nextFloat() * 3.0F), 3.0F + rnd.nextFloat() * 8.0F,
                        (float) Math.sin(ang) * (1.0F + rnd.nextFloat() * 3.0F));
                line(out, m, p, q, 0.35F, 1.0F, 1.0F, 1.0F, 0.55F * a);
            }
        }
    }

    /** A vertical strip of the band between two ring points, from height y0 to y1 over the cut, alpha a0 (bottom) to a1 (top). */
    private static void band(VertexConsumer out, Matrix4f m, float x0, float z0, float x1, float z1, float cy, float y0, float y1,
                             float r, float g, float b, float a0, float a1) {
        quad(out, m, new Vector3f(x0, cy + y0, z0), new Vector3f(x1, cy + y0, z1), new Vector3f(x1, cy + y1, z1), new Vector3f(x0, cy + y1, z0),
                r, g, b, a0, a0, a1, a1);
    }

    /** Blue chakra flaring up round him: thin flame tongues rising off a ring at his feet. */
    private static void flare(VertexConsumer out, Matrix4f m, Vector3f feet, Random rnd, float a) {
        for (int i = 0; i < 40; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            float r = 0.6F + rnd.nextFloat() * 0.9F;
            Vector3f base = new Vector3f(feet).add((float) Math.cos(ang) * r, rnd.nextFloat() * 1.2F, (float) Math.sin(ang) * r);
            Vector3f tip = new Vector3f(base).add((rnd.nextFloat() - 0.5F) * 0.4F, 1.0F + rnd.nextFloat() * 2.0F, (rnd.nextFloat() - 0.5F) * 0.4F);
            flame(out, m, base, tip, 0.08F + rnd.nextFloat() * 0.1F, 0.35F, 0.6F, 1.0F, 0.7F * a);
        }
    }

    /** The seed: small white heart, pink edge, at his chest; the blue curtain of streaks round him. */
    private static void seed(VertexConsumer out, Matrix4f m, Vector3f feet, Random rnd, float k, float a) {
        Vector3f chest = new Vector3f(feet).add(0.0F, 1.4F, 0.0F);
        float rad = 0.25F + 0.5F * k;
        disc(out, m, chest, rad * 2.2F, 1.0F, 0.4F, 0.85F, 0.0F, 0.45F * a);
        disc(out, m, chest, rad, 1.0F, 0.95F, 1.0F, a, 0.6F * a);
        for (int i = 0; i < 60; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            float r = 3.0F + rnd.nextFloat() * 3.0F;
            float top = 5.0F + rnd.nextFloat() * 14.0F;
            float len = 2.0F + rnd.nextFloat() * 6.0F;
            Vector3f p = new Vector3f(chest).add((float) Math.cos(ang) * r, top, (float) Math.sin(ang) * r);
            line(out, m, p, new Vector3f(p).add(0.0F, -len, 0.0F), 0.04F, 0.4F, 0.6F, 1.0F, 0.55F * k * a);
        }
    }

    private static void disc(VertexConsumer out, Matrix4f m, Vector3f c, float rad, float r, float g, float b, float aIn, float aOut) {
        Vector3f view = new Vector3f(c);
        if (view.lengthSquared() < 1.0E-4F || aIn <= 0.01F && aOut <= 0.01F) {
            return;
        }
        view.normalize();
        Vector3f x = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (x.lengthSquared() < 1.0E-4F) {
            x.set(1.0F, 0.0F, 0.0F);
        }
        x.normalize();
        Vector3f y = new Vector3f(x).cross(view).normalize();
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double t0 = i * Math.PI * 2.0D / seg;
            double t1 = (i + 1) * Math.PI * 2.0D / seg;
            Vector3f q0 = new Vector3f(c).add(new Vector3f(x).mul((float) Math.cos(t0) * rad)).add(new Vector3f(y).mul((float) Math.sin(t0) * rad));
            Vector3f q1 = new Vector3f(c).add(new Vector3f(x).mul((float) Math.cos(t1) * rad)).add(new Vector3f(y).mul((float) Math.sin(t1) * rad));
            quad(out, m, c, c, q1, q0, r, g, b, aIn, aIn, aOut, aOut);
        }
    }

    private static void line(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float r, float g, float bl, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        Vector3f e = new Vector3f(b).sub(a).cross(a);
        if (e.lengthSquared() < 1.0E-10F) {
            return;
        }
        e.normalize().mul(w);
        quad(out, m, new Vector3f(a).sub(e), new Vector3f(a).add(e), new Vector3f(b).add(e), new Vector3f(b).sub(e), r, g, bl, alpha, alpha, alpha, alpha);
    }

    private static void flame(VertexConsumer out, Matrix4f m, Vector3f base, Vector3f tip, float w, float r, float g, float b, float a) {
        Vector3f e = new Vector3f(tip).sub(base).cross(base);
        if (e.lengthSquared() < 1.0E-8F || a <= 0.01F) {
            return;
        }
        e.normalize().mul(w);
        quad(out, m, new Vector3f(base).sub(e), new Vector3f(base).add(e), tip, tip, r, g, b, a, a, 0.0F, 0.0F);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                             float r, float g, float b, float a0, float a1, float a2, float a3) {
        vx(out, m, p0, r, g, b, a0);
        vx(out, m, p1, r, g, b, a1);
        vx(out, m, p2, r, g, b, a2);
        vx(out, m, p3, r, g, b, a3);
        vx(out, m, p3, r, g, b, a3);
        vx(out, m, p2, r, g, b, a2);
        vx(out, m, p1, r, g, b, a1);
        vx(out, m, p0, r, g, b, a0);
    }

    private static void vx(VertexConsumer out, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, b, a).m_5752_();
    }
}
