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
 * Six Paths: Ultra-Big Ball Rasenshuriken drawn (NinjaNet.RasenFx from UltraRasengan, every tick), after the user's
 * reference (Six Paths Kurama-mode Naruto holding a yellow-white Rasengan in one hand and a black Truth-Seeking Ball
 * in the other):
 *   FORM: the Rasengan (gold-white heart, blue-white swirl) and the Truth-Seeking Ball (black, violet rim) held wide
 *   apart come together, the black ball sinks into the Rasengan, then four huge wind blades and a ring grow out.
 *   FLY: the spinning Rasenshuriken (black heart, white-blue ball, ring, crescent blades, whirling wind lines).
 *   CLASH: held against Indra's Arrow: the shuriken pressing on a pulsing white collision with lightning and wind
 *   tearing out of it (dir = towards the clash point).
 *   IMPACT: the Rasenshuriken's burst: a dome of countless wind needles swelling out, a ring over the ground.
 *   BLAST: the Valley of the End blast (bigger burst; IndraClient draws the lightning half).
 * Light is RenderType.lightning (additive), the black ball translucent debugQuads. Logs "[ninjatools/rasenshuriken-fx]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex,
 * m_90583_ getPosition, m_46467_ getGameTime, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer,
 * m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class RasenshurikenClient {
    static final int FORM = 0;
    static final int FLY = 1;
    static final int CLASH = 2;
    static final int IMPACT = 3;
    static final int GONE = 4;
    static final int BLAST = 5;
    /** The plain Rasenshuriken still in the hand (progress = blades grown): no trail. */
    static final int HELD = 6;

    private static final int FADE = 20;
    private static final int DEFAULT_HOLD = 25;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/rasenshuriken-fx");

    private static final class Star {
        int phase = -1;
        Vec3 pos;
        Vec3 dir;
        float progress;
        float size;
        boolean plain;
        float[] accent;
        float dim = 1.0F;
        /** When it left the hand (NaN while held), and where it faced in the hand: it tips over flat as it flies. */
        double flyStart = Double.NaN;
        Vec3 heldDir;
        double last;
        final long seed = System.nanoTime();
    }

    private record Burst(Vec3 at, float size, double start, long seed, int hold, boolean solid, float[] accent, boolean molten) {
    }

    private static final Map<Integer, Star> STARS = new HashMap<>();
    private static final List<Burst> BURSTS = new ArrayList<>();

    private RasenshurikenClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, RasenshurikenClient::onRender);
    }

    static void update(int id, int phase, double x, double y, double z, float dx, float dy, float dz, float progress, float size) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        Vec3 at = new Vec3(x, y, z);
        if (phase == IMPACT || phase == BLAST || phase == GONE) {
            STARS.remove(id);
            if (phase != GONE) {
                BURSTS.add(new Burst(at, phase == BLAST ? size * 1.6F : size, now, System.nanoTime(), DEFAULT_HOLD, false, null, false));
                LOG.info("{} drawn at {} {} {}", phase == BLAST ? "valley blast" : "burst", (int) x, (int) y, (int) z);
            }
            return;
        }
        Star s = STARS.computeIfAbsent(id, k -> new Star());
        if (s.phase != phase) {
            LOG.info("{} drawn at {} {} {} (size {})", phase == FORM ? "forming" : phase == FLY ? "thrown" : phase == HELD ? "held" : "clash",
                    (int) x, (int) y, (int) z, String.format("%.1f", size));
            if (phase == FLY) {
                s.flyStart = now;
            }
        }
        if (phase == HELD) {
            s.heldDir = new Vec3(dx, dy, dz);
        }
        s.phase = phase;
        s.pos = at;
        s.dir = new Vec3(dx, dy, dz);
        s.progress = progress;
        s.size = size;
        s.last = now;
    }

    /**
     * The plain Rasenshuriken (ShinobiCraft's own, no Truth-Seeking Ball), drawn by ShurikenFx: progress = how far it has
     * formed in the hand, accent = its colour (null = wind), dim = overall alpha (the thrower's own first-person view).
     */
    static void updatePlain(int id, int phase, double x, double y, double z, float dx, float dy, float dz, float progress, float size,
                            float[] accent, float dim) {
        update(id, phase, x, y, z, dx, dy, dz, progress, size);
        Star s = STARS.get(id);
        if (s != null) {
            s.plain = true;
            s.accent = accent;
            s.dim = dim;
        }
    }

    /**
     * A plain Rasenshuriken's blast at a point, begun `already` ticks ago: size x 10 = its full radius, holding until
     * `hold` ticks after it began, then gone over FADE more. molten = the (switched off) Lava blade burst instead.
     */
    static void burstAt(Vec3 at, float size, int hold, float[] accent, boolean molten, float already) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        BURSTS.add(new Burst(at, size, mc.f_91073_.m_46467_() - already, System.nanoTime(), hold, true, accent, molten));
        LOG.info("plain burst drawn at {} {} {} (size {}, holds {}t)", (int) at.f_82479_, (int) at.f_82480_, (int) at.f_82481_,
                String.format("%.2f", size), hold);
    }

    static void drop(int id) {
        STARS.remove(id);
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || STARS.isEmpty() && BURSTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            STARS.clear();
            BURSTS.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        for (Iterator<Star> it = STARS.values().iterator(); it.hasNext(); ) {
            Star s = it.next();
            if (now - s.last > 10.0F || now < s.last - 40.0F) {
                it.remove();
            }
        }
        BURSTS.removeIf(b -> now - b.start > b.hold + FADE || now < b.start - 40.0F);
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
        for (Star s : STARS.values()) {
            darkPart(dark, m, s, now, cam);
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Star s : STARS.values()) {
            if (s.plain) {
                continue;
            }
            if (s.phase == FORM) {
                forming(glow, m, s, now, cam);
            } else {
                Vector3f c = rel(s.pos, cam);
                shuriken(glow, m, c, planeNormal(s), s.size, 1.0F, now, s.seed);
                if (s.phase == FLY) {
                    trail(glow, m, s, now, cam);
                } else {
                    collision(glow, m, s, now, cam);
                }
            }
        }
        for (Burst b : BURSTS) {
            if (b.solid && !b.molten) {
                continue;
            }
            burst(glow, m, b, now, cam);
        }
        buffers.m_109912_(RenderType.m_110502_());
        remade(buffers, m, now, cam);
    }

    private static final ShurikenFx.Mesh MESH = new ShurikenFx.Mesh();
    /** A thrown one flies flat, banked this much toward its thrower so the blades show from behind. */
    private static final double BANK = 0.38D;
    private static final double TIP_TICKS = 5.0D;

    /** The remade Rasenshuriken (ShurikenFx): every plain one in a hand or in flight, and their blasts. */
    private static void remade(MultiBufferSource.BufferSource buffers, Matrix4f m, double now, Vec3 cam) {
        MESH.clear();
        for (Star s : STARS.values()) {
            if (!s.plain) {
                continue;
            }
            float[] c = fx(s.pos, cam);
            boolean flying = s.phase == FLY;
            Vec3 normal = s.dir;
            float[] wake = null;
            if (flying) {
                Vec3 d = s.dir.m_82556_() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : s.dir.m_82541_();
                Vec3 level = new Vec3(d.f_82479_, 0.0D, d.f_82481_);
                Vec3 flat = new Vec3(0.0D, 1.0D, 0.0D).m_82546_(level.m_82490_(BANK)).m_82541_();
                Vec3 from = s.heldDir != null && s.heldDir.m_82556_() > 1.0E-6D ? s.heldDir.m_82541_() : flat;
                double t = Double.isNaN(s.flyStart) ? 1.0D : Math.min(1.0D, Math.max(0.0D, (now - s.flyStart) / TIP_TICKS));
                double k = t * t * (3.0D - 2.0D * t);
                normal = from.m_82490_(1.0D - k).m_82549_(flat.m_82490_(k));
                if (normal.m_82556_() < 1.0E-6D) {
                    normal = flat;
                }
                wake = new float[] {(float) d.f_82479_, (float) d.f_82480_, (float) d.f_82481_};
            }
            ShurikenFx.ball(MESH, c, new float[] {(float) normal.f_82479_, (float) normal.f_82480_, (float) normal.f_82481_}, s.size * 1.8F,
                    flying ? 1.0F : s.progress, now, s.seed, s.accent, s.dim, wake);
        }
        for (Burst b : BURSTS) {
            if (b.solid && !b.molten) {
                ShurikenFx.blast(MESH, fx(b.at, cam), b.size * 10.0F, EffectTime.age(b.start, now), b.hold, b.seed, b.accent);
            }
        }
        flush(buffers, m, ShurikenFx.SOFT, FxTypes.SOFT);
        flush(buffers, m, ShurikenFx.GLOW, FxTypes.GLOW);
    }

    private static void flush(MultiBufferSource.BufferSource buffers, Matrix4f m, int pass, RenderType type) {
        int quads = MESH.quads[pass];
        if (quads == 0) {
            return;
        }
        VertexConsumer out = buffers.m_6299_(type);
        float[] d = MESH.data[pass];
        for (int i = 0, n = quads * 4; i < n; i++) {
            int at = i * 7;
            out.m_252986_(m, d[at], d[at + 1], d[at + 2]).m_85950_(d[at + 3], d[at + 4], d[at + 5], d[at + 6]).m_5752_();
        }
        buffers.m_109912_(type);
    }

    private static float[] fx(Vec3 p, Vec3 cam) {
        return new float[] {(float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_)};
    }

    /** The blades turn in the plane facing where it's going (or, while forming, where the thrower looks). */
    private static Vector3f planeNormal(Star s) {
        return flightDir(s);
    }

    private static Vector3f flightDir(Star s) {
        Vector3f n = new Vector3f((float) s.dir.f_82479_, (float) s.dir.f_82480_, (float) s.dir.f_82481_);
        if (n.lengthSquared() < 1.0E-6F) {
            n.set(0.0F, 0.0F, 1.0F);
        }
        return n.normalize();
    }

    // ---- forming ----------------------------------------------------------------------------------------------

    /** Where the two balls are while forming: wide apart in the arms, coming together by 0.55. */
    private static Vector3f[] formingSpots(Star s, Vec3 cam) {
        Vector3f c = rel(s.pos, cam);
        Vector3f n = planeNormal(s);
        Vector3f side = new Vector3f(n).cross(0.0F, 1.0F, 0.0F);
        if (side.lengthSquared() < 1.0E-4F) {
            side.set(1.0F, 0.0F, 0.0F);
        }
        side.normalize();
        float k = Math.min(1.0F, s.progress / 0.55F);
        float ease = k * k * (3.0F - 2.0F * k);
        float apart = s.size * 2.6F * (1.0F - ease);
        float low = s.size * 0.8F * (1.0F - ease);
        Vector3f gold = new Vector3f(c).add(new Vector3f(side).mul(apart)).add(0.0F, -low, 0.0F);
        Vector3f black = new Vector3f(c).sub(new Vector3f(side).mul(apart)).add(0.0F, -low, 0.0F);
        return new Vector3f[] {gold, black};
    }

    private static void darkPart(VertexConsumer out, Matrix4f m, Star s, double now, Vec3 cam) {
        if (s.plain) {
            return;
        }
        float r = s.size * 0.25F;
        Vector3f at;
        if (s.phase == FORM) {
            Vector3f[] spots = formingSpots(s, cam);
            float p = s.progress;
            // The black ball sinks into the Rasengan between 0.55 and 0.75, shrinking to its heart.
            float sink = Math.max(0.0F, Math.min(1.0F, (p - 0.55F) / 0.2F));
            at = spots[1];
            r = s.size * (0.18F + 0.17F * Math.min(1.0F, p / 0.4F)) * (1.0F - 0.3F * sink);
        } else {
            at = rel(s.pos, cam);
        }
        disc(out, m, at, r, 0.02F, 0.0F, 0.04F, 0.97F, 0.97F);
    }

    private static void forming(VertexConsumer out, Matrix4f m, Star s, double now, Vec3 cam) {
        Vector3f[] spots = formingSpots(s, cam);
        float p = s.progress;
        float grow = Math.min(1.0F, p / 0.4F);
        // The Truth-Seeking Ball's violet rim.
        float tsb = s.size * (0.18F + 0.17F * grow);
        ring(out, m, spots[1], facing(spots[1]), tsb * 1.05F, tsb * 0.12F, 0.7F, 0.35F, 1.0F, 0.8F);
        disc(out, m, spots[1], tsb * 1.6F, 0.5F, 0.2F, 0.8F, 0.0F, 0.25F);
        if (p < 0.55F) {
            rasengan(out, m, spots[0], s.size * (0.25F + 0.25F * grow), now, s.seed, 1.0F);
        } else {
            // Merged: the Rasengan round the black heart, the blades growing out after 0.75.
            Vector3f c = rel(s.pos, cam);
            float blades = Math.max(0.0F, Math.min(1.0F, (p - 0.75F) / 0.25F));
            if (p < 0.62F) {
                disc(out, m, c, s.size * (1.2F - (p - 0.55F) * 8.0F), 1.0F, 1.0F, 1.0F, 0.9F, 0.0F);
            }
            shuriken(out, m, c, planeNormal(s), s.size, blades, now, s.seed);
        }
    }

    // ---- the Rasenshuriken --------------------------------------------------------------------------------------

    /** A Rasengan: gold-white glow, swirling blue-white lines, a bright rim; hollow so a black heart can show. */
    private static void rasengan(VertexConsumer out, Matrix4f m, Vector3f c, float r, double now, long seed, float alpha) {
        Vector3f[] b = facing(c);
        disc(out, m, c, r * 1.7F, 1.0F, 0.85F, 0.45F, 0.0F, 0.35F * alpha);
        annulus(out, m, c, b, r * 0.45F, r, 0.75F, 0.92F, 1.0F, 0.75F * alpha);
        ring(out, m, c, b, r, r * 0.08F, 1.0F, 1.0F, 1.0F, 0.9F * alpha);
        Random rnd = new Random(seed);
        for (int i = 0; i < 14; i++) {
            float rad = r * (0.5F + rnd.nextFloat() * 0.48F);
            float start = EffectTime.angle(rnd.nextFloat() * 6.28D + now * (0.5D + rnd.nextFloat() * 0.4D));
            float span = 1.2F + rnd.nextFloat() * 1.6F;
            arc(out, m, c, b, rad, start, span, r * 0.03F, 0.85F, 0.95F, 1.0F, 0.8F * alpha);
        }
    }

    /**
     * The whole shuriken at c turning in the plane normal to n: black heart (drawn in the dark pass), Rasengan round it,
     * a ring, and four crescent wind blades growing to full by `blades`, with whirling wind lines over them.
     */
    private static void shuriken(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f n, float size, float blades, double now, long seed) {
        float r = size * 0.55F;
        rasengan(out, m, c, r, now, seed, 1.0F);
        if (blades <= 0.01F) {
            return;
        }
        Vector3f u = new Vector3f(n).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-4F) {
            u.set(1.0F, 0.0F, 0.0F);
        }
        u.normalize();
        Vector3f v = new Vector3f(n).cross(u).normalize();
        Vector3f[] plane = {u, v};
        double spin = now * 0.9D;
        float len = size * 2.3F * blades;
        ring(out, m, c, plane, r * 1.25F, r * 0.06F, 0.8F, 0.95F, 1.0F, 0.9F * blades);
        ring(out, m, c, plane, r * 1.25F, r * 0.2F, 0.4F, 0.8F, 1.0F, 0.25F * blades);
        for (int k = 0; k < 4; k++) {
            blade(out, m, c, plane, EffectTime.angle(spin + k * Math.PI / 2.0D), r * 1.1F, len, size * 0.85F * blades);
        }
        // Whirling wind lines over the disc of the blades.
        Random rnd = new Random(seed + 99);
        for (int i = 0; i < 36; i++) {
            float rad = r * 1.2F + rnd.nextFloat() * len * 0.9F;
            float start = EffectTime.angle(rnd.nextFloat() * 6.28D + spin * (1.2D + rnd.nextFloat() * 0.6D));
            arc(out, m, c, plane, rad, start, 0.5F + rnd.nextFloat() * 0.9F, size * 0.02F, 0.9F, 0.97F, 1.0F, 0.5F * blades);
        }
    }

    /** One crescent blade: wide at the root, sweeping back against the spin to a point. */
    private static void blade(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f[] plane, float base, float r0, float len, float width) {
        int steps = 10;
        Vector3f[] left = new Vector3f[steps + 1];
        Vector3f[] right = new Vector3f[steps + 1];
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float ang = base - t * 0.95F;
            float rad = r0 + t * len;
            float w = width * (float) Math.pow(1.0F - t, 0.8F) * (0.6F + 0.4F * (float) Math.sin(Math.PI * Math.min(1.0F, t * 1.6F + 0.1F)));
            Vector3f spine = around(c, plane, rad, ang);
            Vector3f across = around(new Vector3f(), plane, 1.0F, ang + (float) Math.PI / 2.0F);
            left[i] = new Vector3f(spine).add(new Vector3f(across).mul(w * 0.35F));
            right[i] = new Vector3f(spine).sub(new Vector3f(across).mul(w * 0.65F));
        }
        for (int i = 0; i < steps; i++) {
            float t = i / (float) steps;
            float a0 = 0.55F * (1.0F - t * 0.6F);
            float a1 = 0.55F * (1.0F - (t + 1.0F / steps) * 0.6F);
            quad(out, m, left[i], left[i + 1], right[i + 1], right[i], 0.75F, 0.92F, 1.0F, a0, a1, a1 * 0.5F, a0 * 0.5F);
        }
        // Bright leading edge.
        List<Vector3f> edge = new ArrayList<>();
        for (Vector3f p : left) {
            edge.add(p);
        }
        ribbon(out, m, edge, width * 0.03F, 1.0F, 1.0F, 1.0F, 0.85F);
    }

    // ---- in flight, clashing, bursting -------------------------------------------------------------------------

    private static void trail(VertexConsumer out, Matrix4f m, Star s, double now, Vec3 cam) {
        Vector3f c = rel(s.pos, cam);
        Vector3f d = flightDir(s);
        Random rnd = new Random(s.seed + (long) now);
        for (int i = 0; i < 10; i++) {
            Vector3f off = randomDir(rnd).mul(s.size * (0.4F + rnd.nextFloat() * 1.6F));
            Vector3f a = new Vector3f(c).add(off);
            Vector3f b = new Vector3f(a).sub(new Vector3f(d).mul(s.size * (1.5F + rnd.nextFloat() * 3.0F)));
            ribbon(out, m, List.of(a, b), s.size * 0.025F, 0.85F, 0.95F, 1.0F, 0.45F);
        }
    }

    /** Pressing against Indra's Arrow: a pulsing white collision, lightning and wind tearing out of it. */
    private static void collision(VertexConsumer out, Matrix4f m, Star s, double now, Vec3 cam) {
        Vector3f c = rel(s.pos, cam);
        Vector3f toPoint = new Vector3f((float) s.dir.f_82479_, (float) s.dir.f_82480_, (float) s.dir.f_82481_);
        Vector3f p = new Vector3f(c).add(toPoint);
        float size = s.size;
        float pulse = 0.8F + 0.2F * (float) Math.sin(now * 1.7F);
        disc(out, m, p, size * 2.2F * pulse, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F);
        disc(out, m, p, size * 4.0F * pulse, 0.6F, 0.9F, 1.0F, 0.35F, 0.0F);
        int flick = (int) (now / 2.0F);
        Random rnd = new Random(s.seed + flick * 7919L);
        for (int i = 0; i < 10; i++) {
            Vector3f to = new Vector3f(p).add(randomDir(rnd).mul(size * (3.0F + rnd.nextFloat() * 6.0F)));
            List<Vector3f> bolt = bolt(p, to, rnd, 5, 0.2F);
            ribbon(out, m, bolt, size * 0.12F, 0.35F, 0.85F, 1.0F, 0.3F);
            ribbon(out, m, bolt, size * 0.03F, 1.0F, 1.0F, 1.0F, 0.9F);
        }
        Vector3f[] b = facing(p);
        for (int i = 0; i < 12; i++) {
            float rad = size * (1.5F + rnd.nextFloat() * 5.0F);
            arc(out, m, p, b, rad, EffectTime.angle(rnd.nextFloat() * 6.28D + now * 0.3D), 0.6F + rnd.nextFloat(), size * 0.04F, 0.95F, 0.98F, 1.0F, 0.6F);
        }
        float ringK = (float) ((now % 8.0D) / 8.0D);
        ring(out, m, p, b, size * (1.5F + ringK * 8.0F), size * 0.08F, 0.9F, 0.97F, 1.0F, 0.7F * (1.0F - ringK));
    }

    /** The burst: a dome of countless wind needles swelling out, a white shell, a ring over the ground. */
    private static void burst(VertexConsumer out, Matrix4f m, Burst b, double now, Vec3 cam) {
        float age = EffectTime.age(b.start, now);
        float s = b.size;
        Vector3f c = rel(b.at, cam);
        float k = Math.min(1.0F, age / 18.0F);
        float ease = 1.0F - (1.0F - k) * (1.0F - k);
        float radius = s * (1.0F + 9.0F * ease);
        float fade = age < b.hold ? 1.0F : Math.max(0.0F, 1.0F - (age - b.hold) / FADE);
        if (b.molten) {
            lavaBurst(out, m, c, b.size * 10.0F, age, b.seed);
            return;
        }
        if (age < 6.0F) {
            disc(out, m, c, s * (2.0F + age), 1.0F, 1.0F, 1.0F, 1.0F - age / 6.0F, 0.0F);
        }
        // The shell: a soft white edge where the dome is.
        Vector3f[] f = facing(c);
        annulus(out, m, c, f, radius * 0.75F, radius, 0.85F, 0.95F, 1.0F, 0.35F * fade);
        ring(out, m, c, f, radius, s * 0.1F, 1.0F, 1.0F, 1.0F, 0.7F * fade);
        // Wind needles all through it, re-cut every 2 ticks.
        Random rnd = new Random(b.seed + (int) (age / 2.0F) * 7919L);
        for (int i = 0; i < 90; i++) {
            Vector3f d = randomDir(rnd);
            if (d.y < -0.2F) {
                d.y = -d.y * 0.3F;
            }
            float at = radius * (0.2F + rnd.nextFloat() * 0.8F);
            float len = s * (0.6F + rnd.nextFloat() * 1.6F);
            Vector3f p0 = new Vector3f(c).add(new Vector3f(d).mul(at));
            Vector3f p1 = new Vector3f(c).add(new Vector3f(d).mul(at + len));
            ribbon(out, m, List.of(p0, p1), s * 0.02F, 0.9F, 0.97F, 1.0F, 0.75F * fade);
        }
        // Over the ground.
        float rr = s * (2.0F + 12.0F * ease);
        Vector3f flatU = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f flatV = new Vector3f(0.0F, 0.0F, 1.0F);
        ring(out, m, new Vector3f(c).add(0.0F, -s * 0.5F, 0.0F), new Vector3f[] {flatU, flatV}, rr, s * 0.12F, 0.8F, 0.95F, 1.0F, 0.6F * fade);
    }

    /** The Lava Release Rasenshuriken's accent: its ball is drawn fully molten (identity compared). */
    static final float[] LAVA_ACCENT = {1.0F, 0.5F, 0.15F};
    private static final int SLASHES = 18;

    /**
     * The Lava Release Rasenshuriken's blast: a molten blade burst. The shuriken flies apart into curved lava slashes that
     * sweep outward across the ground to the edge of its magma ring (radius `reach`), molten drops arc out and fall back,
     * the ring glows on the ground until it burns out, embers rise. (Picked by the user from a sheet of concepts.)
     */
    private static void lavaBurst(VertexConsumer out, Matrix4f m, Vector3f c, float reach, float age, long seed) {
        float ease = 1.0F - (1.0F - Math.min(1.0F, age / 20.0F)) * (1.0F - Math.min(1.0F, age / 20.0F));
        float slashFade = age < 24.0F ? 1.0F : Math.max(0.0F, 1.0F - (age - 24.0F) / 32.0F);
        float ringFade = age < 80.0F ? 1.0F : Math.max(0.0F, 1.0F - (age - 80.0F) / 20.0F);
        float pulse = 0.85F + 0.15F * (float) Math.sin(age * 0.35F);
        Vector3f flatU = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f flatV = new Vector3f(0.0F, 0.0F, 1.0F);
        Vector3f[] flat = {flatU, flatV};
        Vector3f ground = new Vector3f(c).add(0.0F, -0.45F, 0.0F);
        // The slashes.
        if (slashFade > 0.01F) {
            float rt = reach * (0.12F + 0.88F * ease);
            for (int k = 0; k < SLASHES; k++) {
                Random rnd = new Random(seed * 13L + k * 104729L);
                float a0 = (float) (Math.PI * 2.0D * k / SLASHES) + rnd.nextFloat() * 0.25F + age * 0.012F;
                float sweep = 0.75F + 0.35F * rnd.nextFloat();
                float lift = 0.5F + 1.1F * rnd.nextFloat();
                float base = 0.35F + 0.7F * rnd.nextFloat();
                float wmax = (0.2F + 0.16F * rnd.nextFloat()) * (0.4F + 0.6F * ease);
                int n = 14;
                Vector3f[] up = new Vector3f[n + 1];
                Vector3f[] dn = new Vector3f[n + 1];
                List<Vector3f> spine = new ArrayList<>();
                for (int s2 = 0; s2 <= n; s2++) {
                    float t = s2 / (float) n;
                    float ang = a0 + sweep * t;
                    float rad = rt * (0.15F + 0.85F * t);
                    float y = c.y + base + lift * (float) Math.sin(Math.PI * t) * (1.0F - 0.5F * ease);
                    Vector3f p = new Vector3f(c.x + (float) Math.cos(ang) * rad, y, c.z + (float) Math.sin(ang) * rad);
                    float w = wmax * (float) Math.sin(Math.PI * Math.min(1.0F, t * 1.1F + 0.02F)) + 0.015F;
                    up[s2] = new Vector3f(p).add(0.0F, w, 0.0F);
                    dn[s2] = new Vector3f(p).sub(0.0F, w * 0.6F, 0.0F);
                    spine.add(up[s2]);
                }
                for (int s2 = 0; s2 < n; s2++) {
                    float t = s2 / (float) n;
                    float a = (0.95F - 0.4F * t) * slashFade;
                    quad(out, m, up[s2], up[s2 + 1], dn[s2 + 1], dn[s2], 1.0F, 0.36F + 0.3F * t, 0.05F, a, a * 0.85F, a * 0.5F, a * 0.5F);
                }
                ribbon(out, m, spine, wmax * 0.12F + 0.012F, 1.0F, 0.9F, 0.5F, 0.95F * slashFade);
            }
        }
        // Molten drops thrown out and falling back.
        for (int i = 0; i < 56; i++) {
            Random rnd = new Random(seed * 29L + i * 7919L);
            float delay = rnd.nextFloat() * 8.0F;
            float t = age - delay;
            if (t <= 0.0F) {
                continue;
            }
            float ang = rnd.nextFloat() * 6.2832F;
            float vh = (0.09F + 0.2F * rnd.nextFloat()) * reach / 6.0F;
            float vy = 0.3F + 0.35F * rnd.nextFloat();
            float y = vy * t - 0.5F * 0.04F * t * t;
            if (y < -0.4F) {
                continue;
            }
            Vector3f p = new Vector3f(c.x + (float) Math.cos(ang) * vh * t, c.y + y, c.z + (float) Math.sin(ang) * vh * t);
            ribbon(out, m, List.of(p, new Vector3f(p).sub(0.0F, 0.32F, 0.0F)), 0.05F + 0.04F * rnd.nextFloat(), 1.0F, 0.62F + 0.3F * rnd.nextFloat(), 0.15F, 0.95F);
        }
        // The magma ring on the ground and its glow.
        annulus(out, m, ground, flat, 0.0F, reach, 1.0F, 0.3F, 0.04F, 0.1F * ringFade * pulse);
        ring(out, m, ground, flat, reach * 0.97F, reach * 0.022F, 1.0F, 0.5F, 0.1F, 0.8F * ringFade * pulse);
        ring(out, m, ground, flat, reach * 0.62F, reach * 0.01F, 1.0F, 0.7F, 0.25F, 0.4F * ringFade);
        if (age < 12.0F) {
            disc(out, m, new Vector3f(c).add(0.0F, 0.5F, 0.0F), reach * 0.45F * (1.0F - age / 12.0F) + 0.4F, 1.0F, 0.85F, 0.5F, 0.6F * (1.0F - age / 12.0F), 0.0F);
        }
        // Embers rising off it.
        for (int i = 0; i < 40; i++) {
            Random rnd = new Random(seed * 17L + i * 7919L);
            float ang = rnd.nextFloat() * 6.2832F;
            float dist = reach * (float) Math.sqrt(rnd.nextFloat()) * 0.95F;
            float speed = 0.04F + 0.06F * rnd.nextFloat();
            float rise = (age * speed + rnd.nextFloat() * 4.0F) % 4.5F;
            Vector3f a0 = new Vector3f(c.x + (float) Math.cos(ang) * dist, c.y - 0.4F + rise, c.z + (float) Math.sin(ang) * dist);
            ribbon(out, m, List.of(a0, new Vector3f(a0).add(0.0F, 0.3F, 0.0F)), 0.035F, 1.0F, 0.6F + 0.3F * rnd.nextFloat(), 0.15F, 0.85F * (1.0F - rise / 4.5F) * ringFade);
        }
    }

    // ---- shapes ------------------------------------------------------------------------------------------------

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
                Vector3f perp = randomDir(r).cross(seg);
                if (perp.lengthSquared() > 1.0E-8F) {
                    perp.normalize().mul(seg.length() * j * (r.nextFloat() * 2.0F - 1.0F));
                }
                next.add(new Vector3f(p).lerp(q, 0.5F).add(perp));
            }
            next.add(pts.get(pts.size() - 1));
            pts = next;
            j *= 0.55F;
        }
        return pts;
    }

    /** A thin curved line: radius r round c in the plane (b[0], b[1]) from angle start over span. */
    private static void arc(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f[] b, float r, float start, float span, float w,
                            float cr, float cg, float cb, float a) {
        List<Vector3f> pts = new ArrayList<>();
        int steps = 8;
        for (int i = 0; i <= steps; i++) {
            pts.add(around(c, b, r, start + span * i / steps));
        }
        ribbon(out, m, pts, w, cr, cg, cb, a);
    }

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

    /** A disc facing the camera: centre alpha aIn, edge alpha aOut. */
    private static void disc(VertexConsumer out, Matrix4f m, Vector3f c, float rad, float cr, float cg, float cb, float aIn, float aOut) {
        if (aIn <= 0.01F && aOut <= 0.01F) {
            return;
        }
        Vector3f[] b = facing(c);
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            Vector3f q0 = around(c, b, rad, i * (float) Math.PI * 2.0F / seg);
            Vector3f q1 = around(c, b, rad, (i + 1) * (float) Math.PI * 2.0F / seg);
            quad(out, m, c, c, q1, q0, cr, cg, cb, aIn, aIn, aOut, aOut);
        }
    }

    /** A flat band from r0 to r1 in the plane b, solid at r0 fading to nothing at r1. */
    private static void annulus(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f[] b, float r0, float r1, float cr, float cg, float cb, float a) {
        if (a <= 0.01F) {
            return;
        }
        int seg = 32;
        for (int i = 0; i < seg; i++) {
            float t0 = i * (float) Math.PI * 2.0F / seg;
            float t1 = (i + 1) * (float) Math.PI * 2.0F / seg;
            quad(out, m, around(c, b, r0, t0), around(c, b, r0, t1), around(c, b, r1, t1), around(c, b, r1, t0), cr, cg, cb, a, a, 0.0F, 0.0F);
        }
    }

    private static void ring(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f[] b, float r, float w, float cr, float cg, float cb, float a) {
        if (a <= 0.01F) {
            return;
        }
        int seg = 48;
        for (int i = 0; i < seg; i++) {
            float t0 = i * (float) Math.PI * 2.0F / seg;
            float t1 = (i + 1) * (float) Math.PI * 2.0F / seg;
            quad(out, m, around(c, b, r - w, t0), around(c, b, r - w, t1), around(c, b, r + w, t1), around(c, b, r + w, t0), cr, cg, cb, a, a, a, a);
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

    private static Vector3f around(Vector3f c, Vector3f[] b, float r, float a) {
        return new Vector3f(c).add(new Vector3f(b[0]).mul((float) Math.cos(a) * r)).add(new Vector3f(b[1]).mul((float) Math.sin(a) * r));
    }

    private static Vector3f randomDir(Random r) {
        Vector3f v = new Vector3f(r.nextFloat() * 2.0F - 1.0F, r.nextFloat() * 2.0F - 1.0F, r.nextFloat() * 2.0F - 1.0F);
        if (v.lengthSquared() < 1.0E-4F) {
            v.set(0.0F, 1.0F, 0.0F);
        }
        return v.normalize();
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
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
