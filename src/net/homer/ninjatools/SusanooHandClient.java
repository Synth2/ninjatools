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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The Susanoo Hand Grab drawn (NinjaNet.SusanooHandFx from SusanooHand, every tick), after the user's anime frame:
 * a giant ghostly Susanoo arm out of your shoulder, in the Susanoo's colour, its hand closed round them: translucent
 * boxes with bright edges and a soft glow, chakra flickering off it like flames.
 *   REACH (k 0..1): the arm shoots out, the hand open, fingers straight.
 *   HOLD (k 0..1 = closing): fingers wrap round them, the thumb over.
 *   THROW: the hand opens and fades out where it was.
 * Logs "[ninjatools/susanoohand-fx]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_90583_ getPosition, m_46467_ getGameTime, m_91269_
 * renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class SusanooHandClient {
    static final int REACH = 0;
    static final int HOLD = 1;
    static final int THROW = 2;
    static final int GONE = 3;

    private static final float FADE = 8.0F;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/susanoohand-fx");

    private static final class Hand {
        int phase = -1;
        Vec3 shoulder;
        Vec3 hand;
        Vec3 prevShoulder;
        Vec3 prevHand;
        float k;
        float height;
        float r;
        float g;
        float b;
        double last;
        double thrownAt = -1.0F;
        final long seed = System.nanoTime();
    }

    private static final Map<Integer, Hand> HANDS = new HashMap<>();

    private SusanooHandClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, SusanooHandClient::onRender);
    }

    static void update(int id, int phase, double sx, double sy, double sz, double hx, double hy, double hz, float k, float height, int rgb) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (phase == GONE) {
            HANDS.remove(id);
            return;
        }
        Hand h = HANDS.computeIfAbsent(id, i -> new Hand());
        double now = mc.f_91073_.m_46467_();
        if (h.phase != phase) {
            LOG.info("{} drawn at {} {} {}", phase == REACH ? "arm reaching" : phase == HOLD ? "hand holding" : "hand throwing",
                    (int) hx, (int) hy, (int) hz);
        }
        if (phase == THROW) {
            if (h.thrownAt < 0.0F) {
                h.thrownAt = now;
            }
            h.phase = THROW;
            h.last = now;
            return;
        }
        h.phase = phase;
        h.prevShoulder = h.shoulder == null ? new Vec3(sx, sy, sz) : h.shoulder;
        h.prevHand = h.hand == null ? new Vec3(hx, hy, hz) : h.hand;
        h.shoulder = new Vec3(sx, sy, sz);
        h.hand = new Vec3(hx, hy, hz);
        h.k = k;
        h.height = height;
        h.r = (rgb >> 16 & 255) / 255.0F;
        h.g = (rgb >> 8 & 255) / 255.0F;
        h.b = (rgb & 255) / 255.0F;
        h.last = now;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || HANDS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            HANDS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        for (Iterator<Hand> it = HANDS.values().iterator(); it.hasNext(); ) {
            Hand h = it.next();
            if (h.thrownAt >= 0.0F ? now - h.thrownAt > FADE : now - h.last > 10.0F || now < h.last - 40.0F) {
                it.remove();
            }
        }
        if (HANDS.isEmpty()) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        List<Box[]> all = new ArrayList<>();
        List<Hand> order = new ArrayList<>(HANDS.values());
        for (Hand h : order) {
            all.add(boxes(h, partial, now, cam));
        }
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        for (int i = 0; i < order.size(); i++) {
            Hand h = order.get(i);
            float a = alpha(h, now);
            for (Box bx : all.get(i)) {
                bx.fill(body, m, h.r, h.g, h.b, 0.3F * a);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (int i = 0; i < order.size(); i++) {
            Hand h = order.get(i);
            float a = alpha(h, now);
            float lr = 0.5F + 0.5F * h.r;
            float lg = 0.5F + 0.5F * h.g;
            float lb = 0.5F + 0.5F * h.b;
            Random rnd = new Random(h.seed + (long) now * 31L);
            for (Box bx : all.get(i)) {
                bx.edges(glow, m, lr, lg, lb, 0.85F * a, 0.03F);
                bx.grown(1.22F).fill(glow, m, h.r, h.g, h.b, 0.1F * a);
                // Chakra flickering off it like flames.
                if (rnd.nextFloat() < 0.5F) {
                    Vector3f base = bx.corner(rnd.nextInt(8));
                    Vector3f tip = new Vector3f(base).add((rnd.nextFloat() - 0.5F) * 0.3F, 0.35F + rnd.nextFloat() * 0.5F, (rnd.nextFloat() - 0.5F) * 0.3F);
                    flame(glow, m, base, tip, 0.12F + rnd.nextFloat() * 0.1F, h.r, h.g, h.b, 0.5F * a);
                }
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static float alpha(Hand h, double now) {
        return h.thrownAt >= 0.0F ? Math.max(0.0F, 1.0F - EffectTime.age(h.thrownAt, now) / FADE) : 1.0F;
    }

    /** All the boxes of the arm and the hand, camera-relative. */
    private static Box[] boxes(Hand h, float partial, double now, Vec3 cam) {
        float k = Math.min(1.0F, partial);
        Vector3f s0 = lerp(h.prevShoulder, h.shoulder, k, cam);
        Vector3f hc = lerp(h.prevHand, h.hand, k, cam);
        Vector3f f = new Vector3f(hc).sub(s0);
        float len = f.length();
        if (len < 1.0E-3F) {
            f.set(0.0F, 0.0F, 1.0F);
            len = 1.0F;
        }
        f.div(len);
        Vector3f side = new Vector3f(f).cross(0.0F, 1.0F, 0.0F);
        if (side.lengthSquared() < 1.0E-4F) {
            side.set(1.0F, 0.0F, 0.0F);
        }
        side.normalize();
        Vector3f up = new Vector3f(side).cross(f).normalize();
        float scale = Math.max(1.0F, h.height / 1.8F);
        // How closed the fingers are: open while reaching, closing on hold, opening again on the throw.
        float close = h.phase == REACH ? 0.0F : h.k;
        if (h.thrownAt >= 0.0F) {
            close = Math.max(0.0F, 1.0F - EffectTime.age(h.thrownAt, now) / 4.0F);
        }
        List<Box> out = new ArrayList<>();
        float grip = 0.62F * scale;
        // The palm on your side of them, the wrist and the arm back to the shoulder.
        Vector3f palm = new Vector3f(hc).sub(new Vector3f(f).mul(grip));
        Vector3f wrist = new Vector3f(palm).sub(new Vector3f(f).mul(0.45F * scale));
        out.add(new Box(palm, side, up, f, 0.5F * scale, 0.66F * scale, 0.2F * scale));
        out.add(Box.between(wrist, palm, up, 0.38F * scale, 0.42F * scale));
        Vector3f elbow = new Vector3f(s0).lerp(wrist, 0.5F).add(new Vector3f(up).mul(Math.min(1.2F, len * 0.08F)));
        segmented(out, s0, elbow, 0.32F, 0.36F, up);
        segmented(out, elbow, wrist, 0.36F, 0.4F * scale, up);
        // Four fingers wrapping round them at four heights, the thumb the other way over them.
        float[] heights = {0.42F, 0.14F, -0.14F, -0.42F};
        for (int i = 0; i < 4; i++) {
            finger(out, hc, f, side, up, heights[i] * scale, grip, 1.0F, close, 0.15F * scale, 3, 230.0F);
        }
        finger(out, hc, f, side, up, 0.55F * scale, grip, -1.0F, close, 0.16F * scale, 2, 140.0F);
        return out.toArray(new Box[0]);
    }

    /** An arm part from a to b in bony segments, its thickness going r0 -> r1. */
    private static void segmented(List<Box> out, Vector3f a, Vector3f b, float r0, float r1, Vector3f upHint) {
        Vector3f d = new Vector3f(b).sub(a);
        float len = d.length();
        if (len < 1.0E-3F) {
            return;
        }
        int n = Math.max(1, Math.round(len / 1.1F));
        for (int i = 0; i < n; i++) {
            Vector3f p0 = new Vector3f(a).lerp(b, i / (float) n);
            Vector3f p1 = new Vector3f(a).lerp(b, i == n - 1 ? 1.0F : (i + 0.86F) / (float) n);
            float r = r0 + (r1 - r0) * (i + 0.5F) / n;
            out.add(Box.between(p0, p1, upHint, r, r));
        }
    }

    /**
     * A finger round them at height h: from the palm's edge on one side (dirSign) round their far side, in segs
     * segments; straight forward when open (close 0), wrapped sweep degrees when closed.
     */
    private static void finger(List<Box> out, Vector3f c, Vector3f f, Vector3f side, Vector3f up, float h, float radius, float dirSign,
                               float close, float thick, int segs, float sweep) {
        Vector3f centre = new Vector3f(c).add(new Vector3f(up).mul(h));
        double start = Math.toRadians(40.0D);
        Vector3f prev = null;
        for (int i = 0; i <= segs; i++) {
            float t = i / (float) segs;
            // Closed: round the circle of `radius` round them. Open: straight forward from the same root.
            double ang = start + Math.toRadians(sweep) * t;
            Vector3f round = new Vector3f(centre).add(new Vector3f(f).mul((float) -Math.cos(ang) * radius))
                    .add(new Vector3f(side).mul((float) Math.sin(ang) * radius * dirSign));
            Vector3f root = new Vector3f(centre).add(new Vector3f(f).mul((float) -Math.cos(start) * radius))
                    .add(new Vector3f(side).mul((float) Math.sin(start) * radius * dirSign));
            Vector3f straight = new Vector3f(root).add(new Vector3f(f).mul(radius * 1.5F * t));
            Vector3f p = new Vector3f(straight).lerp(round, close);
            if (prev != null) {
                out.add(Box.between(prev, p, up, thick, thick));
            }
            prev = p;
        }
    }

    private static void flame(VertexConsumer out, Matrix4f m, Vector3f base, Vector3f tip, float w, float r, float g, float b, float a) {
        Vector3f e = new Vector3f(tip).sub(base).cross(base);
        if (e.lengthSquared() < 1.0E-8F) {
            return;
        }
        e.normalize().mul(w);
        quad(out, m, new Vector3f(base).sub(e), new Vector3f(base).add(e), tip, tip, r, g, b, a, a, 0.0F, 0.0F);
    }

    private static Vector3f lerp(Vec3 a, Vec3 b, float k, Vec3 cam) {
        return new Vector3f((float) (a.f_82479_ + (b.f_82479_ - a.f_82479_) * k - cam.f_82479_),
                (float) (a.f_82480_ + (b.f_82480_ - a.f_82480_) * k - cam.f_82480_),
                (float) (a.f_82481_ + (b.f_82481_ - a.f_82481_) * k - cam.f_82481_));
    }

    /** A box round a centre on three axes (unit vectors) with half sizes. */
    private record Box(Vector3f c, Vector3f x, Vector3f y, Vector3f z, float hx, float hy, float hz) {
        static Box between(Vector3f a, Vector3f b, Vector3f upHint, float hx, float hy) {
            Vector3f z = new Vector3f(b).sub(a);
            float len = z.length();
            z.div(Math.max(1.0E-4F, len));
            Vector3f x = new Vector3f(z).cross(upHint);
            if (x.lengthSquared() < 1.0E-4F) {
                x = new Vector3f(z).cross(1.0F, 0.0F, 0.0F);
            }
            x.normalize();
            Vector3f y = new Vector3f(x).cross(z).normalize();
            return new Box(new Vector3f(a).lerp(b, 0.5F), x, y, z, hx, hy, len * 0.5F);
        }

        Box grown(float s) {
            return new Box(c, x, y, z, hx * s, hy * s, hz * s);
        }

        Vector3f corner(int i) {
            return new Vector3f(c).add(new Vector3f(x).mul((i & 1) == 0 ? -hx : hx)).add(new Vector3f(y).mul((i & 2) == 0 ? -hy : hy))
                    .add(new Vector3f(z).mul((i & 4) == 0 ? -hz : hz));
        }

        private static final int[][] FACES = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

        void fill(VertexConsumer out, Matrix4f m, float r, float g, float b, float a) {
            Vector3f[] p = new Vector3f[8];
            for (int i = 0; i < 8; i++) {
                p[i] = corner(i);
            }
            for (int[] f : FACES) {
                quad(out, m, p[f[0]], p[f[1]], p[f[2]], p[f[3]], r, g, b, a, a, a, a);
            }
        }

        void edges(VertexConsumer out, Matrix4f m, float r, float g, float b, float a, float w) {
            for (int[] e : EDGES) {
                Vector3f p = corner(e[0]);
                Vector3f q = corner(e[1]);
                Vector3f n = new Vector3f(q).sub(p).cross(p);
                if (n.lengthSquared() < 1.0E-10F) {
                    continue;
                }
                n.normalize().mul(w);
                quad(out, m, new Vector3f(p).sub(n), new Vector3f(p).add(n), new Vector3f(q).add(n), new Vector3f(q).sub(n), r, g, b, a, a, a, a);
            }
        }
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
