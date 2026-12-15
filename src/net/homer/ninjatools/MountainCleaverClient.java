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
 * Mountain Cleaver drawn (NinjaNet.CleaverFx from MountainCleaver, every tick), checked first in an offline preview from
 * the rider's third-person camera (tools/preview/mountain_cleaver_preview.py):
 *   WINDUP (k 0..1): chakra streaks pouring in from all around into the Susanoo's sword hand, a glow growing there.
 *   FLY (k = distance out): a giant crescent of chakra (HALF_WIDTH each side, bowed forward BOW, THICK tall in the
 *   middle tapering to the tips) standing on the cut line: soft colour glow, light body, a white-hot core band; three
 *   fading afterimages behind it; white spray where it bites into the land.
 *   FADE: the crescent at the end of its run, fading out.
 * Light only (RenderType.lightning) plus a translucent body pass so it reads in daylight. Logs "[ninjatools/mountaincleaver-fx]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_90583_ getPosition, m_46467_ getGameTime, m_91269_
 * renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class MountainCleaverClient {
    static final int WINDUP = 0;
    static final int FLY = 1;
    static final int FADE = 2;
    static final int GONE = 3;

    private static final float THICK = 10.0F;
    private static final float FADE_TICKS = 12.0F;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/mountaincleaver-fx");

    private static final class Slash {
        int phase = -1;
        Vec3 origin;
        Vector3f dir;
        int yCut;
        Vec3 hand;
        float k;
        float prevK;
        float r;
        float g;
        float b;
        double last;
        double fadeStart = -1.0F;
        final long seed = System.nanoTime();
    }

    private static final Map<Integer, Slash> SLASHES = new HashMap<>();

    private MountainCleaverClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, MountainCleaverClient::onRender);
    }

    static void update(int id, int phase, double ox, double oy, double oz, float dx, float dz, int yCut, double hx, double hy, double hz, float k, int rgb) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (phase == GONE) {
            SLASHES.remove(id);
            return;
        }
        Slash s = SLASHES.computeIfAbsent(id, i -> new Slash());
        double now = mc.f_91073_.m_46467_();
        if (s.phase != phase) {
            LOG.info("{} drawn ({} {} {})", phase == WINDUP ? "windup" : phase == FLY ? "crescent flying" : "crescent fading", (int) ox, (int) oy, (int) oz);
            if (phase == FADE) {
                s.fadeStart = now;
            }
        }
        s.phase = phase;
        s.origin = new Vec3(ox, oy, oz);
        s.dir = new Vector3f(dx, 0.0F, dz);
        s.yCut = yCut;
        s.hand = new Vec3(hx, hy, hz);
        s.prevK = s.k == 0.0F ? k : s.k;
        s.k = k;
        s.r = (rgb >> 16 & 255) / 255.0F;
        s.g = (rgb >> 8 & 255) / 255.0F;
        s.b = (rgb & 255) / 255.0F;
        s.last = now;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SLASHES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            SLASHES.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        for (Iterator<Slash> it = SLASHES.values().iterator(); it.hasNext(); ) {
            Slash s = it.next();
            if (now - s.last > 10.0F || now < s.last - 40.0F || s.fadeStart >= 0.0F && now - s.fadeStart > FADE_TICKS) {
                it.remove();
            }
        }
        if (SLASHES.isEmpty()) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        for (Slash s : SLASHES.values()) {
            if (s.phase != WINDUP) {
                crescent(body, m, s, dist(s, partial), cam, 0.35F * fade(s, now), true);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Slash s : SLASHES.values()) {
            Random rnd = new Random(s.seed + (long) now * 31L);
            if (s.phase == WINDUP) {
                windup(glow, m, s, s.k, cam, rnd);
                continue;
            }
            float d = dist(s, partial);
            float f = fade(s, now);
            for (int i = 3; i >= 1; i--) {
                crescent(glow, m, s, d - i * 9.0F, cam, 0.22F * f * (1.0F - i / 4.0F), false);
            }
            crescent(glow, m, s, d, cam, f, false);
            spray(glow, m, s, d, cam, rnd, f);
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static float dist(Slash s, float partial) {
        return s.phase == FLY ? s.prevK + (s.k - s.prevK) * Math.min(1.0F, partial) : s.k;
    }

    private static float fade(Slash s, double now) {
        return s.fadeStart < 0.0F ? 1.0F : Math.max(0.0F, 1.0F - EffectTime.age(s.fadeStart, now) / FADE_TICKS);
    }

    private static Vector3f rel(double x, double y, double z, Vec3 cam) {
        return new Vector3f((float) (x - cam.f_82479_), (float) (y - cam.f_82480_), (float) (z - cam.f_82481_));
    }

    /** A point on the crescent: lateral s in -1..1, height fraction h in 0..1, its front at distance d. */
    private static Vector3f point(Slash s, float d, float lat, float h, Vec3 cam) {
        float half = (float) MountainCleaver.HALF_WIDTH;
        float fwd = d + (float) MountainCleaver.BOW * (1.0F - lat * lat);
        float tall = THICK * (1.0F - 0.75F * Math.abs(lat));
        double x = s.origin.f_82479_ + s.dir.x * fwd + -s.dir.z * lat * half;
        double z = s.origin.f_82481_ + s.dir.z * fwd + s.dir.x * lat * half;
        return rel(x, s.yCut + h * tall, z, cam);
    }

    /** The crescent: a curved band standing on the cut line, alpha a; body = the plain translucent pass. */
    private static void crescent(VertexConsumer out, Matrix4f m, Slash s, float d, Vec3 cam, float a, boolean body) {
        if (a <= 0.01F || d < 0.0F) {
            return;
        }
        int seg = 40;
        float lr = 0.5F + 0.5F * s.r;
        float lg = 0.6F + 0.4F * s.g;
        for (int i = 0; i < seg; i++) {
            float l0 = -1.0F + 2.0F * i / seg;
            float l1 = -1.0F + 2.0F * (i + 1) / seg;
            float tip0 = 1.0F - Math.abs(l0) * 0.6F;
            float tip1 = 1.0F - Math.abs(l1) * 0.6F;
            if (body) {
                quad(out, m, point(s, d, l0, 0.0F, cam), point(s, d, l1, 0.0F, cam), point(s, d, l1, 1.0F, cam), point(s, d, l0, 1.0F, cam),
                        lr, lg, 1.0F, a * tip0, a * tip1, a * tip1 * 0.4F, a * tip0 * 0.4F);
                continue;
            }
            // Soft glow over the whole band, a light body, a white-hot core in the lower middle.
            quad(out, m, point(s, d, l0, -0.25F, cam), point(s, d, l1, -0.25F, cam), point(s, d, l1, 0.45F, cam), point(s, d, l0, 0.45F, cam),
                    s.r, s.g, s.b, 0.0F, 0.0F, 0.5F * a * tip1, 0.5F * a * tip0);
            quad(out, m, point(s, d, l0, 0.45F, cam), point(s, d, l1, 0.45F, cam), point(s, d, l1, 1.35F, cam), point(s, d, l0, 1.35F, cam),
                    s.r, s.g, s.b, 0.5F * a * tip0, 0.5F * a * tip1, 0.0F, 0.0F);
            quad(out, m, point(s, d, l0, 0.0F, cam), point(s, d, l1, 0.0F, cam), point(s, d, l1, 0.9F, cam), point(s, d, l0, 0.9F, cam),
                    lr, lg, 1.0F, 0.6F * a * tip0, 0.6F * a * tip1, 0.25F * a * tip1, 0.25F * a * tip0);
            quad(out, m, point(s, d, l0, 0.25F, cam), point(s, d, l1, 0.25F, cam), point(s, d, l1, 0.5F, cam), point(s, d, l0, 0.5F, cam),
                    1.0F, 1.0F, 1.0F, a * tip0, a * tip1, a * tip1, a * tip0);
        }
    }

    /** White spray kicked up all along the crescent's foot where it slices into the land. */
    private static void spray(VertexConsumer out, Matrix4f m, Slash s, float d, Vec3 cam, Random rnd, float a) {
        for (int i = 0; i < 60; i++) {
            float lat = rnd.nextFloat() * 2.0F - 1.0F;
            Vector3f p = point(s, d, lat, 0.0F, cam);
            Vector3f q = new Vector3f(p).add(-s.dir.x * (1.0F + rnd.nextFloat() * 4.0F), 3.0F + rnd.nextFloat() * 9.0F, -s.dir.z * (1.0F + rnd.nextFloat() * 4.0F));
            line(out, m, p, q, 0.35F, 1.0F, 1.0F, 1.0F, 0.55F * a);
        }
    }

    /** Chakra pouring into the sword hand from all round, and a glow growing there. */
    private static void windup(VertexConsumer out, Matrix4f m, Slash s, float k, Vec3 cam, Random rnd) {
        Vector3f hand = rel(s.hand.f_82479_, s.hand.f_82480_, s.hand.f_82481_, cam);
        float lr = 0.5F + 0.5F * s.r;
        float lg = 0.6F + 0.4F * s.g;
        for (int i = 0; i < 40; i++) {
            Vector3f from = new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.3F, rnd.nextFloat() - 0.5F).normalize()
                    .mul(6.0F + 18.0F * (1.0F - k) + rnd.nextFloat() * 6.0F).add(hand);
            Vector3f to = new Vector3f(from).lerp(hand, 0.35F + rnd.nextFloat() * 0.3F);
            line(out, m, from, to, 0.08F + 0.12F * k, lr, lg, 1.0F, 0.5F + 0.4F * k);
        }
        disc(out, m, hand, 0.8F + 3.5F * k, lr, lg, 1.0F, 0.9F, 0.0F);
        disc(out, m, hand, 0.4F + 1.4F * k, 1.0F, 1.0F, 1.0F, 1.0F, 0.6F);
    }

    // ---- shapes ------------------------------------------------------------------------------------------------

    private static void disc(VertexConsumer out, Matrix4f m, Vector3f c, float rad, float r, float g, float b, float aIn, float aOut) {
        Vector3f view = new Vector3f(c);
        if (view.lengthSquared() < 1.0E-4F) {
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
