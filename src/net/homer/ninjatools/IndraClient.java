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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Indra's Arrow drawn (NinjaNet.IndraFx from IndraArrow, every tick), after the user's anime reference (2026-11-06):
 * a white-hot arrow with a cyan glow and a huge jagged chevron head, lightning crackling off it and streaming back
 * behind it, a bow of lightning in the Susanoo's hands, dark storm clouds gathering overhead with lightning inside.
 *   DRAW: bow (a jagged bolt along the bow's curve), string, arrow on it growing with the pull, crackle; clouds form.
 *   FLY: the arrow flying head first, bolts streaming back off the shaft, a fading glow trail.
 *   IMPACT: a white flash, giant bolts from the sky into the spot, bolts racing out over the ground, a shock ring
 *   (the cyan orb is OrbClient.INDRA, sent by the server).
 * All light is RenderType.lightning (additive), the clouds translucent debugQuads. Logs "[ninjatools/indra-fx]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex,
 * m_90583_ getPosition, m_46467_ getGameTime, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer,
 * m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class IndraClient {
    static final int DRAW = 0;
    static final int FLY = 1;
    static final int IMPACT = 2;
    static final int GONE = 3;

    private static final int BLAST_LIFE = 50;
    private static final int CLOUD_FORM = 40;
    private static final int CLOUD_FADE = 60;
    private static final int PUFFS = 70;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/indra-fx");

    private static final class Arrow {
        int phase = -1;
        Vec3 pos;
        Vec3 dir;
        float pull;
        float size;
        double last;
        final long seed = System.nanoTime();
        final ArrayDeque<Vec3> trail = new ArrayDeque<>();
        Cloud cloud;
    }

    private static final class Cloud {
        final Vec3 center;
        final float size;
        final double start;
        double end = -1.0F;
        final long seed = System.nanoTime() ^ 0x5DEECE66DL;

        Cloud(Vec3 center, float size, double start) {
            this.center = center;
            this.size = size;
            this.start = start;
        }
    }

    private record Blast(Vec3 at, float size, double start, long seed) {
    }

    private static final Map<Integer, Arrow> ARROWS = new HashMap<>();
    private static final List<Cloud> CLOUDS = new ArrayList<>();
    private static final List<Blast> BLASTS = new ArrayList<>();

    private IndraClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, IndraClient::onRender);
    }

    static void update(int id, int phase, double x, double y, double z, float dx, float dy, float dz, float pull, float size) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        Vec3 at = new Vec3(x, y, z);
        if (phase == IMPACT || phase == GONE) {
            Arrow a = ARROWS.remove(id);
            if (a != null && a.cloud != null) {
                a.cloud.end = now;
            }
            if (phase == IMPACT) {
                BLASTS.add(new Blast(at, size, now, System.nanoTime()));
                LOG.info("impact drawn at {} {} {} (size {})", (int) x, (int) y, (int) z, String.format("%.1f", size));
            }
            return;
        }
        Arrow a = ARROWS.computeIfAbsent(id, k -> new Arrow());
        if (a.phase != phase) {
            LOG.info("{} drawn at {} {} {} (size {})", phase == DRAW ? "bow" : "arrow in flight", (int) x, (int) y, (int) z, String.format("%.1f", size));
        }
        if (a.cloud == null) {
            a.cloud = new Cloud(at.m_82520_(0.0D, size * 2.2D, 0.0D), size, now);
            CLOUDS.add(a.cloud);
        }
        a.phase = phase;
        a.pos = at;
        Vec3 d = new Vec3(dx, dy, dz);
        a.dir = d.m_82556_() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : d.m_82541_();
        a.pull = pull;
        a.size = size;
        a.last = now;
        if (phase == FLY) {
            a.trail.addFirst(at);
            while (a.trail.size() > 8) {
                a.trail.removeLast();
            }
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (ARROWS.isEmpty() && CLOUDS.isEmpty() && BLASTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            ARROWS.clear();
            CLOUDS.clear();
            BLASTS.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        for (Iterator<Map.Entry<Integer, Arrow>> it = ARROWS.entrySet().iterator(); it.hasNext(); ) {
            Arrow a = it.next().getValue();
            if (now - a.last > 10.0F || now < a.last - 40.0F) {
                if (a.cloud != null) {
                    a.cloud.end = now;
                }
                it.remove();
            }
        }
        CLOUDS.removeIf(c -> c.end >= 0.0F && now - c.end > CLOUD_FADE || now < c.start - 40.0F);
        BLASTS.removeIf(b -> now - b.start > BLAST_LIFE || now < b.start - 40.0F);
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        if (!CLOUDS.isEmpty()) {
            VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
            for (Cloud c : CLOUDS) {
                cloudBody(dark, m, c, now, cam);
            }
            buffers.m_109912_(RenderType.m_269166_());
        }
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Cloud c : CLOUDS) {
            cloudLightning(glow, m, c, now, cam);
        }
        for (Arrow a : ARROWS.values()) {
            if (a.phase == DRAW) {
                drawBow(glow, m, a, now, cam);
            } else {
                drawFlight(glow, m, a, now, cam);
            }
        }
        for (Blast b : BLASTS) {
            drawBlast(glow, m, b, now, cam);
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    // ---- the bow -----------------------------------------------------------------------------------------------

    private static void drawBow(VertexConsumer out, Matrix4f m, Arrow a, double now, Vec3 cam) {
        float s = a.size;
        Vector3f c = rel(a.pos, cam);
        Vector3f d = v(a.dir);
        Vector3f up = new Vector3f(d).cross(0.0F, 1.0F, 0.0F).cross(d);
        if (up.lengthSquared() < 1.0E-4F) {
            up.set(0.0F, 1.0F, 0.0F);
        }
        up.normalize();
        int flick = (int) (now / 2.0F);
        Random r = new Random(a.seed + flick * 7919L);
        float grow = Math.min(1.0F, EffectTime.age(a.cloud.start, now) / 10.0F);
        // The bow's curve, drawn as a lightning bolt through its points.
        List<Vector3f> curve = new ArrayList<>();
        for (int i = -8; i <= 8; i++) {
            double t = Math.toRadians(i * 9.0D);
            curve.add(new Vector3f(c).add(new Vector3f(d).mul((float) (s * (0.5D + 0.6D * Math.cos(t))) * grow))
                    .add(new Vector3f(up).mul((float) (s * 1.5D * Math.sin(t)) * grow)));
        }
        List<Vector3f> bowLine = new ArrayList<>();
        for (int i = 0; i + 1 < curve.size(); i++) {
            List<Vector3f> seg = bolt(curve.get(i), curve.get(i + 1), r, 2, 0.12F);
            if (i > 0) {
                seg.remove(0);
            }
            bowLine.addAll(seg);
        }
        beam(out, m, bowLine, s * 0.035F, 1.0F);
        Vector3f top = curve.get(0);
        Vector3f bottom = curve.get(curve.size() - 1);
        float pull = a.pull;
        Vector3f nock = new Vector3f(c).add(new Vector3f(d).mul(s * (0.5F - pull)));
        // String.
        ribbon(out, m, List.of(top, nock, bottom), s * 0.006F, 1.0F, 1.0F, 1.0F, 0.9F);
        // The arrow on it, growing with the pull.
        Vector3f tip = new Vector3f(c).add(new Vector3f(d).mul(s * 1.7F));
        arrow(out, m, nock, tip, d, s * (0.5F + 0.4F * pull), s * (0.28F + 0.22F * pull), s * (0.03F + 0.04F * pull), r, 1.0F);
        // Crackle off the arrow and bow, more the further it's drawn.
        int n = 2 + (int) (pull * 8.0F);
        for (int i = 0; i < n; i++) {
            Vector3f from = new Vector3f(nock).lerp(tip, r.nextFloat());
            Vector3f to = new Vector3f(from).add(randomDir(r).mul(s * (0.3F + r.nextFloat() * 0.9F)));
            beam(out, m, bolt(from, to, r, 4, 0.25F), s * 0.012F, 0.8F);
        }
    }

    // ---- in flight ---------------------------------------------------------------------------------------------

    private static void drawFlight(VertexConsumer out, Matrix4f m, Arrow a, double now, Vec3 cam) {
        float s = a.size;
        Vector3f d = v(a.dir);
        Vector3f head = rel(a.pos, cam);
        float len = s * 3.2F;
        Vector3f back = new Vector3f(head).sub(new Vector3f(d).mul(len));
        int flick = (int) now;
        Random r = new Random(a.seed + flick * 7919L);
        arrow(out, m, back, head, d, s * 1.15F, s * 0.6F, s * 0.09F, r, 1.0F);
        // Bolts streaming back off the shaft and the barbs, like the reference.
        for (int i = 0; i < 9; i++) {
            Vector3f from = new Vector3f(back).lerp(head, 0.2F + r.nextFloat() * 0.8F);
            Vector3f to = new Vector3f(from).sub(new Vector3f(d).mul(s * (1.0F + r.nextFloat() * 2.5F)))
                    .add(randomDir(r).mul(s * (0.4F + r.nextFloat() * 1.0F)));
            beam(out, m, bolt(from, to, r, 4, 0.22F), s * (0.012F + r.nextFloat() * 0.02F), 0.85F);
        }
        // A glow trail over the last ticks.
        Vector3f prev = null;
        int i = 0;
        for (Vec3 p : a.trail) {
            Vector3f q = new Vector3f(rel(p, cam)).sub(new Vector3f(d).mul(len));
            if (prev != null) {
                float fade = 1.0F - i / 8.0F;
                ribbon(out, m, List.of(prev, q), s * 0.12F * fade, 0.35F, 0.85F, 1.0F, 0.25F * fade);
                ribbon(out, m, List.of(prev, q), s * 0.03F * fade, 1.0F, 1.0F, 1.0F, 0.5F * fade);
            }
            prev = q;
            i++;
        }
    }

    /**
     * The arrow from back to tip: a white shaft in a cyan glow and a jagged chevron head (headLen long, halfWidth to
     * each barb), turned round its own line to face the camera.
     */
    private static void arrow(VertexConsumer out, Matrix4f m, Vector3f back, Vector3f tip, Vector3f d, float headLen, float halfWidth,
                              float shaft, Random r, float alpha) {
        Vector3f mid = new Vector3f(back).lerp(tip, 0.5F);
        Vector3f side = new Vector3f(d).cross(mid);
        if (side.lengthSquared() < 1.0E-6F) {
            side.set(1.0F, 0.0F, 0.0F);
        }
        side.normalize();
        Vector3f headBase = new Vector3f(tip).sub(new Vector3f(d).mul(headLen * 0.7F));
        List<Vector3f> shaftLine = bolt(back, headBase, r, 3, 0.02F);
        beam(out, m, shaftLine, shaft, alpha);
        ribbon(out, m, shaftLine, shaft * 0.35F, 1.0F, 1.0F, 1.0F, alpha);
        // Right half outline (x back along -d over headLen, y out along side over halfWidth), tip first.
        float[][] half = {
                {0.0F, 0.0F}, {0.26F, 0.34F}, {0.21F, 0.25F}, {0.52F, 0.62F}, {0.46F, 0.51F}, {0.8F, 0.88F}, {0.74F, 0.77F},
                {1.12F, 0.98F}, {0.86F, 0.62F}, {0.93F, 0.52F}, {0.62F, 0.3F}, {0.68F, 0.21F}, {0.42F, 0.08F}, {0.5F, 0.03F}
        };
        List<float[]> outline = new ArrayList<>();
        for (float[] p : half) {
            outline.add(new float[] {p[0] + (p[0] > 0.0F ? (r.nextFloat() - 0.5F) * 0.04F : 0.0F), p[1] * (1.0F + (r.nextFloat() - 0.5F) * 0.08F)});
        }
        for (int i = half.length - 1; i >= 1; i--) {
            float[] p = outline.get(i);
            outline.add(new float[] {p[0], -p[1]});
        }
        Vector3f center = point(tip, d, side, headLen, halfWidth, 0.3F, 0.0F);
        // Glow first (bigger, cyan), then the white-hot body.
        for (int layer = 0; layer < 2; layer++) {
            float grow = layer == 0 ? 1.25F : 1.0F;
            float cr = layer == 0 ? 0.35F : 1.0F;
            float cg = layer == 0 ? 0.85F : 1.0F;
            float a = layer == 0 ? 0.35F * alpha : 0.95F * alpha;
            for (int i = 0; i < outline.size(); i++) {
                float[] p0 = outline.get(i);
                float[] p1 = outline.get((i + 1) % outline.size());
                Vector3f q0 = point(tip, d, side, headLen * grow, halfWidth * grow, p0[0], p0[1]).add(new Vector3f(d).mul(headLen * (grow - 1.0F) * 0.3F));
                Vector3f q1 = point(tip, d, side, headLen * grow, halfWidth * grow, p1[0], p1[1]).add(new Vector3f(d).mul(headLen * (grow - 1.0F) * 0.3F));
                quad(out, m, center, center, q1, q0, cr, cg, 1.0F, a * 0.8F, a * 0.8F, a, a);
            }
        }
        // Streaks flaring back off both barbs.
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            Vector3f barb = point(tip, d, side, headLen, halfWidth, 1.0F, sgn);
            for (int k = 0; k < 3; k++) {
                Vector3f to = new Vector3f(barb).sub(new Vector3f(d).mul(headLen * (0.4F + r.nextFloat() * 0.8F)))
                        .add(new Vector3f(side).mul(sgn * halfWidth * (r.nextFloat() - 0.3F) * 0.5F));
                ribbon(out, m, List.of(barb, to), shaft * 0.6F, 0.6F, 0.95F, 1.0F, 0.6F * alpha);
            }
        }
    }

    private static Vector3f point(Vector3f tip, Vector3f d, Vector3f side, float len, float width, float x, float y) {
        return new Vector3f(tip).sub(new Vector3f(d).mul(x * len)).add(new Vector3f(side).mul(y * width));
    }

    // ---- the impact --------------------------------------------------------------------------------------------

    private static void drawBlast(VertexConsumer out, Matrix4f m, Blast b, double now, Vec3 cam) {
        float age = EffectTime.age(b.start, now);
        float s = b.size;
        Vector3f c = rel(b.at, cam);
        if (age < 10.0F) {
            disc(out, m, c, s * (1.0F + age * 0.4F), 1.0F - age / 10.0F);
        }
        // Giant bolts from the sky into the spot, a new volley every 5 ticks.
        if (age < 32.0F) {
            int volley = (int) (age / 5.0F);
            float k = (age % 5.0F) / 5.0F;
            Random r = new Random(b.seed + volley * 104729L);
            for (int i = 0; i < 3; i++) {
                Vector3f to = new Vector3f(c).add((r.nextFloat() - 0.5F) * s, 0.0F, (r.nextFloat() - 0.5F) * s);
                Vector3f from = new Vector3f(to).add((r.nextFloat() - 0.5F) * s * 6.0F, s * 18.0F, (r.nextFloat() - 0.5F) * s * 6.0F);
                beam(out, m, bolt(from, to, r, 6, 0.18F), s * (0.08F + r.nextFloat() * 0.06F), 1.0F - k * 0.7F);
            }
        }
        // Bolts racing out over the ground.
        if (age < 36.0F) {
            float fade = age < 26.0F ? 1.0F : 1.0F - (age - 26.0F) / 10.0F;
            int flick = (int) (age / 2.0F);
            Random r = new Random(b.seed + 31 + flick * 7919L);
            float reach = s * Math.min(12.0F, 1.5F + age * 0.5F);
            for (int i = 0; i < 14; i++) {
                double ang = Math.PI * 2.0D * (i + r.nextFloat()) / 14.0D;
                Vector3f to = new Vector3f(c).add((float) Math.cos(ang) * reach * (0.6F + r.nextFloat() * 0.4F), r.nextFloat() * s * 0.6F,
                        (float) Math.sin(ang) * reach * (0.6F + r.nextFloat() * 0.4F));
                beam(out, m, bolt(new Vector3f(c), to, r, 5, 0.15F), s * 0.03F, fade);
            }
        }
        // A thin shock ring rolling out over the ground.
        float k = Math.min(1.0F, age / 30.0F);
        float rr = s * (1.0F + 14.0F * (1.0F - (1.0F - k) * (1.0F - k)));
        groundRing(out, m, new Vector3f(c).add(0.0F, 0.3F, 0.0F), rr, s * 0.08F, 0.7F * (1.0F - k));
    }

    // ---- the clouds --------------------------------------------------------------------------------------------

    private static float cloudAlpha(Cloud c, double now) {
        float form = Math.min(1.0F, EffectTime.age(c.start, now) / CLOUD_FORM);
        float fade = c.end < 0.0F ? 1.0F : Math.max(0.0F, 1.0F - EffectTime.age(c.end, now) / CLOUD_FADE);
        return form * fade;
    }

    /** Dark storm clouds: soft grey puffs in a wide lumpy ring overhead, filling in as the bow is drawn. */
    private static void cloudBody(VertexConsumer out, Matrix4f m, Cloud c, double now, Vec3 cam) {
        float total = cloudAlpha(c, now);
        if (total <= 0.01F) {
            return;
        }
        Random r = new Random(c.seed);
        Vector3f base = rel(c.center, cam);
        float s = c.size;
        float age = EffectTime.age(c.start, now);
        for (int i = 0; i < PUFFS; i++) {
            double ang = r.nextDouble() * Math.PI * 2.0D;
            float dist = s * (0.6F + 5.5F * (float) Math.sqrt(r.nextFloat()));
            float h = s * (r.nextFloat() * 0.8F);
            float rad = s * (0.9F + r.nextFloat() * 1.3F);
            float shade = 0.25F + r.nextFloat() * 0.25F;
            float appear = Math.min(1.0F, Math.max(0.0F, (age - i * 0.45F) / 10.0F));
            // Drifting slowly round.
            double turn = ang + age * 0.002D;
            Vector3f p = new Vector3f(base).add((float) Math.cos(turn) * dist, h, (float) Math.sin(turn) * dist);
            softDisc(out, m, p, rad * (0.7F + 0.3F * appear), shade, shade, shade * 1.1F, 0.6F * appear * total);
        }
    }

    /** Lightning flickering inside the clouds: a lit puff now and then, a bolt jumping between two. */
    private static void cloudLightning(VertexConsumer out, Matrix4f m, Cloud c, double now, Vec3 cam) {
        float total = cloudAlpha(c, now);
        if (total <= 0.05F) {
            return;
        }
        int flick = (int) (now / 3.0F);
        Random r = new Random(c.seed + flick * 6007L);
        if (r.nextFloat() > 0.6F) {
            return;
        }
        Vector3f base = rel(c.center, cam);
        float s = c.size;
        Vector3f a = new Vector3f(base).add((r.nextFloat() - 0.5F) * s * 9.0F, r.nextFloat() * s * 0.6F, (r.nextFloat() - 0.5F) * s * 9.0F);
        Vector3f b = new Vector3f(a).add((r.nextFloat() - 0.5F) * s * 5.0F, (r.nextFloat() - 0.5F) * s, (r.nextFloat() - 0.5F) * s * 5.0F);
        disc(out, m, a, s * 1.6F, 0.25F * total);
        beam(out, m, bolt(a, b, r, 5, 0.2F), s * 0.025F, 0.8F * total);
    }

    // ---- shapes ------------------------------------------------------------------------------------------------

    /** A jagged bolt from a to b by midpoint displacement: depth levels, jitter = sideways throw per length. */
    private static List<Vector3f> bolt(Vector3f a, Vector3f b, Random r, int depth, float jitter) {
        List<Vector3f> pts = new ArrayList<>();
        pts.add(new Vector3f(a));
        pts.add(new Vector3f(b));
        float j = jitter;
        for (int level = 0; level < depth; level++) {
            List<Vector3f> next = new ArrayList<>();
            for (int i = 0; i + 1 < pts.size(); i++) {
                Vector3f p = pts.get(i);
                Vector3f q = pts.get(i + 1);
                next.add(p);
                Vector3f seg = new Vector3f(q).sub(p);
                float len = seg.length();
                Vector3f perp = randomDir(r).cross(seg);
                if (perp.lengthSquared() > 1.0E-8F) {
                    perp.normalize().mul(len * j * (r.nextFloat() * 2.0F - 1.0F));
                }
                next.add(new Vector3f(p).lerp(q, 0.5F).add(perp));
            }
            next.add(pts.get(pts.size() - 1));
            pts = next;
            j *= 0.55F;
        }
        return pts;
    }

    /** A bolt as light: a wide faint cyan glow and a thin white core. */
    private static void beam(VertexConsumer out, Matrix4f m, List<Vector3f> pts, float width, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        ribbon(out, m, pts, width * 3.5F, 0.3F, 0.8F, 1.0F, 0.22F * alpha);
        ribbon(out, m, pts, width * 1.6F, 0.55F, 0.92F, 1.0F, 0.45F * alpha);
        ribbon(out, m, pts, width * 0.6F, 1.0F, 1.0F, 1.0F, 0.95F * alpha);
    }

    /** A camera-facing strip along the points (the camera is the origin). */
    private static void ribbon(VertexConsumer out, Matrix4f m, List<Vector3f> pts, float w, float cr, float cg, float cb, float a) {
        if (a <= 0.01F || w <= 0.0F) {
            return;
        }
        for (int i = 0; i + 1 < pts.size(); i++) {
            Vector3f p = pts.get(i);
            Vector3f q = pts.get(i + 1);
            Vector3f e = new Vector3f(q).sub(p).cross(p);
            if (e.lengthSquared() < 1.0E-10F) {
                continue;
            }
            e.normalize().mul(w);
            quad(out, m, new Vector3f(p).sub(e), new Vector3f(p).add(e), new Vector3f(q).add(e), new Vector3f(q).sub(e), cr, cg, cb, a, a, a, a);
        }
    }

    /** A bright disc facing the camera, white in the middle, cyan to nothing at the edge. */
    private static void disc(VertexConsumer out, Matrix4f m, Vector3f c, float rad, float a) {
        if (a <= 0.01F) {
            return;
        }
        Vector3f[] b = facing(c);
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            Vector3f q0 = around(c, b, rad, i * Math.PI * 2.0D / seg);
            Vector3f q1 = around(c, b, rad, (i + 1) * Math.PI * 2.0D / seg);
            Vector3f h0 = around(c, b, rad * 0.4F, i * Math.PI * 2.0D / seg);
            Vector3f h1 = around(c, b, rad * 0.4F, (i + 1) * Math.PI * 2.0D / seg);
            quad(out, m, c, c, h1, h0, 1.0F, 1.0F, 1.0F, a, a, a * 0.8F, a * 0.8F);
            quad(out, m, h0, h1, q1, q0, 0.45F, 0.88F, 1.0F, a * 0.8F, a * 0.8F, 0.0F, 0.0F);
        }
    }

    /** A soft translucent puff facing the camera (solid middle, nothing at the edge). */
    private static void softDisc(VertexConsumer out, Matrix4f m, Vector3f c, float rad, float cr, float cg, float cb, float a) {
        if (a <= 0.01F) {
            return;
        }
        Vector3f[] b = facing(c);
        int seg = 12;
        for (int i = 0; i < seg; i++) {
            Vector3f q0 = around(c, b, rad, i * Math.PI * 2.0D / seg);
            Vector3f q1 = around(c, b, rad, (i + 1) * Math.PI * 2.0D / seg);
            quad(out, m, c, c, q1, q0, cr, cg, cb, a, a, 0.0F, 0.0F);
        }
    }

    private static void groundRing(VertexConsumer out, Matrix4f m, Vector3f c, float r, float w, float a) {
        if (a <= 0.01F) {
            return;
        }
        int seg = 64;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0D / seg;
            double a1 = (i + 1) * Math.PI * 2.0D / seg;
            Vector3f i0 = new Vector3f(c).add((float) Math.cos(a0) * (r - w), 0.0F, (float) Math.sin(a0) * (r - w));
            Vector3f i1 = new Vector3f(c).add((float) Math.cos(a1) * (r - w), 0.0F, (float) Math.sin(a1) * (r - w));
            Vector3f o0 = new Vector3f(c).add((float) Math.cos(a0) * (r + w), 0.0F, (float) Math.sin(a0) * (r + w));
            Vector3f o1 = new Vector3f(c).add((float) Math.cos(a1) * (r + w), 0.0F, (float) Math.sin(a1) * (r + w));
            quad(out, m, i0, i1, o1, o0, 0.7F, 0.95F, 1.0F, a, a, a, a);
        }
    }

    private static Vector3f[] facing(Vector3f c) {
        Vector3f view = new Vector3f(c);
        if (view.lengthSquared() < 1.0E-4F) {
            view.set(0.0F, 0.0F, 1.0F);
        }
        view.normalize();
        Vector3f right = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize();
        return new Vector3f[] {right, new Vector3f(right).cross(view).normalize()};
    }

    private static Vector3f around(Vector3f c, Vector3f[] b, float r, double a) {
        return new Vector3f(c).add(new Vector3f(b[0]).mul((float) Math.cos(a) * r)).add(new Vector3f(b[1]).mul((float) Math.sin(a) * r));
    }

    private static Vector3f randomDir(Random r) {
        Vector3f v = new Vector3f(r.nextFloat() * 2.0F - 1.0F, r.nextFloat() * 2.0F - 1.0F, r.nextFloat() * 2.0F - 1.0F);
        if (v.lengthSquared() < 1.0E-4F) {
            v.set(0.0F, 1.0F, 0.0F);
        }
        return v.normalize();
    }

    private static Vector3f v(Vec3 p) {
        return new Vector3f((float) p.f_82479_, (float) p.f_82480_, (float) p.f_82481_);
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    /** One quad, both windings. */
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
