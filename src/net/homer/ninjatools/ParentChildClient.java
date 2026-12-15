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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * The Parent and Child Rasengan's ball on screen (ParentChild, NinjaNet.PcBall every tick), drawn to the user's
 * reference (tools/ref/parent_child_rasengan_ref.png): a big pale-blue ball wound from countless thin white chakra
 * threads, each on its own tilted great circle turning at its own speed, a bright cyan rim round its edge and a soft
 * halo, whiter toward the middle. The body is solid translucent (debugQuads) so it reads in daylight; threads, rim and
 * halo are additive light (lightning). While it merges, the two hand Rasengans run into it from either side; diving,
 * speed lines stream off behind it; grinding, shockwave rings roll out over the ground under it.
 *
 * SRG names: m_110502_ lightning, m_269166_ debugQuads, m_6299_ getBuffer, m_109912_ endBatch, m_252986_ vertex,
 * m_85950_ color, m_5752_ endVertex, m_90583_ getPosition, m_46467_ getGameTime, f_91073_ level, m_91269_ renderBuffers,
 * m_110104_ bufferSource.
 */
final class ParentChildClient {
    private static final Logger LOG = LogManager.getLogger("ninjatools/parentchild");
    private static final int THREADS = 110;
    private static final int STREAKS = 12;
    private static final int SEG = 18;
    private static final int RIM_SEG = 64;

    private static final class Ball {
        Vec3 prev;
        Vec3 cur;
        float prevR;
        float r;
        int phase;
        Vector3f dir = new Vector3f(0.0F, 0.0F, 1.0F);
        long last;
        long born;
    }

    private static final Map<Integer, Ball> BALLS = new HashMap<>();

    /** Each thread's fixed tilt, radius (fraction), speed, length, start: the same every frame. */
    private static final Quaternionf[] TILT = new Quaternionf[THREADS];
    private static final float[] RAD = new float[THREADS];
    private static final float[] SPEED = new float[THREADS];
    private static final float[] LEN = new float[THREADS];
    private static final float[] START = new float[THREADS];

    static {
        Random r = new Random(7310L);
        for (int i = 0; i < THREADS; i++) {
            TILT[i] = new Quaternionf().rotationY(r.nextFloat() * 6.2832F).rotateX(r.nextFloat() * 3.1416F).rotateY(r.nextFloat() * 6.2832F);
            RAD[i] = 0.5F + 0.5F * (float) Math.sqrt(r.nextFloat());
            SPEED[i] = (0.1F + r.nextFloat() * 0.22F) * (r.nextBoolean() ? 1.0F : -1.0F);
            LEN[i] = 1.4F + r.nextFloat() * 2.6F;
            START[i] = r.nextFloat() * 6.2832F;
        }
    }

    private ParentChildClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, ParentChildClient::onRender);
    }

    static void update(int id, double x, double y, double z, float radius, int phase, double dirX, double dirZ) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (phase >= 4) {
            if (BALLS.remove(id) != null) {
                LOG.info("[ninjatools/parentchild] ball {} gone", id);
            }
            return;
        }
        Vec3 at = new Vec3(x, y, z);
        Ball b = BALLS.get(id);
        if (b == null) {
            b = new Ball();
            b.cur = at;
            b.r = radius;
            b.born = mc.f_91073_.m_46467_();
            BALLS.put(id, b);
            LOG.info("[ninjatools/parentchild] ball {} drawn at {} r {}", id, at, radius);
        }
        b.prev = b.cur;
        b.prevR = b.r;
        b.cur = at;
        b.r = radius;
        b.phase = phase;
        b.dir.set((float) dirX, 0.0F, (float) dirZ);
        if (b.dir.lengthSquared() < 1.0E-6F) {
            b.dir.set(0.0F, 0.0F, 1.0F);
        }
        b.dir.normalize();
        b.last = mc.f_91073_.m_46467_();
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || BALLS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            BALLS.clear();
            return;
        }
        long game = mc.f_91073_.m_46467_();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        for (Iterator<Ball> it = BALLS.values().iterator(); it.hasNext(); ) {
            Ball b = it.next();
            if (game - b.last > 4L || game < b.last - 40L) {
                it.remove();
            }
        }
        if (BALLS.isEmpty()) {
            return;
        }
        // Solid bodies first (so they read on bright daylight), then the light over them.
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        for (Ball b : BALLS.values()) {
            float k = Math.min(1.0F, Math.max(0.0F, game - b.last + partial));
            Vector3f c = centre(b, k, cam);
            float r = b.prevR + (b.r - b.prevR) * k;
            sphere(body, m, c, r * 0.97F, 0.55F, 0.8F, 1.0F, 0.34F);
            sphere(body, m, c, r * 0.62F, 0.85F, 0.95F, 1.0F, 0.22F);
            if (b.phase == 0) {
                for (int s = -1; s <= 1; s += 2) {
                    Vector3f h = hand(b, c, r, s);
                    sphere(body, m, h, handR(r), 0.4F, 0.7F, 1.0F, 0.4F);
                }
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        for (Ball b : BALLS.values()) {
            float k = Math.min(1.0F, Math.max(0.0F, game - b.last + partial));
            Vector3f c = centre(b, k, cam);
            float r = b.prevR + (b.r - b.prevR) * k;
            double t = (double) game + partial;
            draw(out, m, b, c, r, t);
            if (b.phase == 0) {
                for (int s = -1; s <= 1; s += 2) {
                    small(out, m, hand(b, c, r, s), handR(r), t + s * 3.0F);
                }
            }
            if (b.phase == 2) {
                Vector3f vel = new Vector3f((float) (b.cur.f_82479_ - b.prev.f_82479_), (float) (b.cur.f_82480_ - b.prev.f_82480_),
                        (float) (b.cur.f_82481_ - b.prev.f_82481_));
                speedLines(out, m, c, r, vel, t);
            }
            if (b.phase == 3) {
                rings(out, m, c, r, t);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static Vector3f centre(Ball b, float k, Vec3 cam) {
        return new Vector3f((float) (b.prev.f_82479_ + (b.cur.f_82479_ - b.prev.f_82479_) * k - cam.f_82479_),
                (float) (b.prev.f_82480_ + (b.cur.f_82480_ - b.prev.f_82480_) * k - cam.f_82480_),
                (float) (b.prev.f_82481_ + (b.cur.f_82481_ - b.prev.f_82481_) * k - cam.f_82481_));
    }

    /** How far the merge has come (the server grows it 0.35 -> 1.7 while merging). */
    private static float merged(float r) {
        return Math.min(1.0F, Math.max(0.0F, (r - 0.35F) / 1.35F));
    }

    private static float handR(float r) {
        return 0.32F * (1.0F - merged(r)) + 0.05F;
    }

    /** Each parent's own Rasengan, at their inner hand on the ball's back, drawn in to the middle as it merges. */
    private static Vector3f hand(Ball b, Vector3f c, float r, int side) {
        Vector3f right = new Vector3f(-b.dir.z, 0.0F, b.dir.x);
        Vector3f at = new Vector3f(c).add(new Vector3f(b.dir).mul(-r)).add(right.mul(side * 0.61F)).add(0.0F, -0.25F * r, 0.0F);
        return at.lerp(c, merged(r));
    }

    /** The ball: wound threads, a cyan rim, a halo, a white heart. */
    private static void draw(VertexConsumer out, Matrix4f m, Ball b, Vector3f c, float r, double t) {
        Vector3f view = new Vector3f(c).negate();
        if (view.lengthSquared() < 1.0E-6F) {
            view.set(0.0F, 0.0F, 1.0F);
        }
        view.normalize();
        // Halo and rim, facing you.
        ring(out, m, c, view, r * 1.0F, r * 1.55F, 0.55F, 0.85F, 1.0F, 0.28F, 0.0F);
        ring(out, m, c, view, r * 0.86F, r * 1.0F, 0.45F, 0.9F, 1.0F, 0.0F, 0.95F);
        ring(out, m, c, view, r * 1.0F, r * 1.1F, 0.45F, 0.9F, 1.0F, 0.95F, 0.0F);
        // The white heart, soft.
        ring(out, m, c, view, 0.0F, r * 0.55F, 0.95F, 0.98F, 1.0F, 0.45F, 0.0F);
        float w = 0.006F + r * 0.007F;
        for (int i = 0; i < THREADS; i++) {
            float start = EffectTime.angle(START[i] + t * SPEED[i]);
            arc(out, m, c, TILT[i], r * RAD[i], w, start, LEN[i], 0.88F, 0.96F, 1.0F, 0.62F);
        }
        // Wind whipping round the outside.
        for (int i = 0; i < STREAKS; i++) {
            Quaternionf q = new Quaternionf().rotationY(EffectTime.angle(i * 1.9D + t * 0.04D)).rotateX(i * 0.77F + 0.9F);
            float rr = r * (1.08F + 0.16F * (i % 3) / 2.0F);
            arc(out, m, c, q, rr, w * 0.8F, EffectTime.angle(t * (0.35D + 0.04D * i) + i * 2.0D), 2.0F, 0.75F, 0.92F, 1.0F, 0.4F);
        }
    }

    /** The ball's translucent body (debugQuads pass), for other giant Rasengans (UltraBallClient). */
    static void body(VertexConsumer out, Matrix4f m, Vector3f c, float r) {
        sphere(out, m, c, r * 0.97F, 0.55F, 0.8F, 1.0F, 0.34F);
        sphere(out, m, c, r * 0.62F, 0.85F, 0.95F, 1.0F, 0.22F);
    }

    /** The ball's light (lightning pass): threads, rim, halo, heart. */
    static void light(VertexConsumer out, Matrix4f m, Vector3f c, float r, double t) {
        draw(out, m, null, c, r, t);
    }

    /** Diving speed lines, for other giant Rasengans. */
    static void streaks(VertexConsumer out, Matrix4f m, Vector3f c, float r, Vector3f vel, double t) {
        speedLines(out, m, c, r, vel, t);
    }

    static void globe(VertexConsumer out, Matrix4f m, Vector3f c, float r, float red, float green, float blue, float alpha) {
        sphere(out, m, c, r, red, green, blue, alpha);
    }

    static void band(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f n, float inner, float outer, float red, float green, float blue,
                     float a, float b) {
        ring(out, m, c, n, inner, outer, red, green, blue, a, b);
    }

    static void thread(VertexConsumer out, Matrix4f m, Vector3f c, Quaternionf q, float rr, float w, float start, float len, float red,
                       float green, float blue, float alpha) {
        arc(out, m, c, q, rr, w, start, len, red, green, blue, alpha);
    }

    /** A hand Rasengan on its way into the big one: a few bands, a glow. */
    private static void small(VertexConsumer out, Matrix4f m, Vector3f c, float r, double t) {
        Vector3f view = new Vector3f(c).negate().normalize();
        ring(out, m, c, view, 0.0F, r * 1.4F, 0.6F, 0.85F, 1.0F, 0.6F, 0.0F);
        for (int i = 0; i < 10; i++) {
            arc(out, m, c, TILT[i], r * RAD[i], 0.008F, EffectTime.angle(START[i] + t * SPEED[i] * 3.0D), 3.0F, 0.9F, 0.97F, 1.0F, 0.75F);
        }
    }

    /** Diving: white speed lines streaming off behind it. */
    private static void speedLines(VertexConsumer out, Matrix4f m, Vector3f c, float r, Vector3f vel, double t) {
        float speed = vel.length();
        if (speed < 0.05F) {
            return;
        }
        Vector3f back = new Vector3f(vel).div(-speed);
        Vector3f u = new Vector3f(back).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-4F) {
            u.set(1.0F, 0.0F, 0.0F);
        }
        u.normalize();
        Vector3f v = new Vector3f(u).cross(back).normalize();
        Random rand = new Random(31L + (long) (t / 2.0F));
        for (int i = 0; i < 18; i++) {
            float a = rand.nextFloat() * 6.2832F;
            float d = r * (0.5F + 0.6F * rand.nextFloat());
            Vector3f from = new Vector3f(c).add(new Vector3f(u).mul((float) Math.cos(a) * d)).add(new Vector3f(v).mul((float) Math.sin(a) * d));
            Vector3f to = new Vector3f(from).add(new Vector3f(back).mul(speed * (2.5F + rand.nextFloat() * 3.0F)));
            line(out, m, from, to, 0.03F + r * 0.01F, 0.92F, 0.97F, 1.0F, 0.55F, 0.0F);
        }
    }

    /** Grinding: shockwave rings rolling out over the ground under it. */
    private static void rings(VertexConsumer out, Matrix4f m, Vector3f c, float r, double t) {
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f base = new Vector3f(c).add(0.0F, -r * 0.85F, 0.0F);
        for (int i = 0; i < 3; i++) {
            float k = (float) (((t + i * 4.0D) % 12.0D) / 12.0D);
            float inner = r * (0.9F + 1.6F * k);
            ring(out, m, base, up, inner, inner + r * 0.35F, 0.55F, 0.88F, 1.0F, 0.6F * (1.0F - k), 0.0F);
        }
    }

    /** A flat annulus round c facing n, inner..outer, its alpha going a (inner) -> b (outer). Drawn both ways round. */
    private static void ring(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f n, float inner, float outer, float red, float green,
                             float blue, float a, float b) {
        Vector3f u = new Vector3f(n).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-4F) {
            u = new Vector3f(n).cross(1.0F, 0.0F, 0.0F);
        }
        u.normalize();
        Vector3f v = new Vector3f(u).cross(n).normalize();
        for (int s = 0; s < RIM_SEG; s++) {
            double a0 = Math.PI * 2.0D * s / RIM_SEG;
            double a1 = Math.PI * 2.0D * (s + 1) / RIM_SEG;
            Vector3f d0 = new Vector3f(u).mul((float) Math.cos(a0)).add(new Vector3f(v).mul((float) Math.sin(a0)));
            Vector3f d1 = new Vector3f(u).mul((float) Math.cos(a1)).add(new Vector3f(v).mul((float) Math.sin(a1)));
            Vector3f p0 = new Vector3f(d0).mul(inner).add(c);
            Vector3f p1 = new Vector3f(d1).mul(inner).add(c);
            Vector3f q0 = new Vector3f(d0).mul(outer).add(c);
            Vector3f q1 = new Vector3f(d1).mul(outer).add(c);
            v(out, m, p0, red, green, blue, a);
            v(out, m, q0, red, green, blue, b);
            v(out, m, q1, red, green, blue, b);
            v(out, m, p1, red, green, blue, a);
            v(out, m, p1, red, green, blue, a);
            v(out, m, q1, red, green, blue, b);
            v(out, m, q0, red, green, blue, b);
            v(out, m, p0, red, green, blue, a);
        }
    }

    /** A thread round a great circle (tilted by q) of radius rr round c: an arc of `len` radians, fading at its tail. */
    private static void arc(VertexConsumer out, Matrix4f m, Vector3f c, Quaternionf q, float rr, float w, float start, float len, float red,
                            float green, float blue, float alpha) {
        Vector3f n = q.transform(new Vector3f(0.0F, 1.0F, 0.0F)).mul(w);
        for (int s = 0; s < SEG; s++) {
            float a0 = start - len * s / SEG;
            float a1 = start - len * (s + 1) / SEG;
            Vector3f p0 = q.transform(new Vector3f((float) Math.cos(a0) * rr, 0.0F, (float) Math.sin(a0) * rr)).add(c);
            Vector3f p1 = q.transform(new Vector3f((float) Math.cos(a1) * rr, 0.0F, (float) Math.sin(a1) * rr)).add(c);
            // Brightest in the middle of the thread, fading at both ends.
            float f0 = alpha * (float) Math.sin(Math.PI * s / SEG);
            float f1 = alpha * (float) Math.sin(Math.PI * (s + 1) / SEG);
            ribbon(out, m, p0, p1, n, red, green, blue, f0, f1);
        }
    }

    private static void line(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float fa,
                             float fb) {
        Vector3f d = new Vector3f(b).sub(a);
        // Facing the camera (at the origin): across the line and the view.
        Vector3f n = new Vector3f(d).cross(a);
        if (n.lengthSquared() < 1.0E-8F) {
            n.set(1.0F, 0.0F, 0.0F);
        }
        n.normalize().mul(w);
        ribbon(out, m, a, b, n, red, green, blue, fa, fb);
    }

    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f n, float red, float green, float blue,
                               float fa, float fb) {
        Vector3f a0 = new Vector3f(a).sub(n);
        Vector3f a1 = new Vector3f(a).add(n);
        Vector3f b0 = new Vector3f(b).sub(n);
        Vector3f b1 = new Vector3f(b).add(n);
        v(out, m, a0, red, green, blue, fa);
        v(out, m, b0, red, green, blue, fb);
        v(out, m, b1, red, green, blue, fb);
        v(out, m, a1, red, green, blue, fa);
        v(out, m, a1, red, green, blue, fa);
        v(out, m, b1, red, green, blue, fb);
        v(out, m, b0, red, green, blue, fb);
        v(out, m, a0, red, green, blue, fa);
    }

    private static void sphere(VertexConsumer out, Matrix4f m, Vector3f c, float r, float red, float green, float blue, float alpha) {
        int stacks = 14;
        int slices = 22;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                sp(out, m, c, r, i, j, stacks, slices, red, green, blue, alpha);
                sp(out, m, c, r, i + 1, j, stacks, slices, red, green, blue, alpha);
                sp(out, m, c, r, i + 1, j + 1, stacks, slices, red, green, blue, alpha);
                sp(out, m, c, r, i, j + 1, stacks, slices, red, green, blue, alpha);
            }
        }
    }

    private static void sp(VertexConsumer out, Matrix4f m, Vector3f c, float r, int stack, int slice, int stacks, int slices, float red,
                           float green, float blue, float alpha) {
        double polar = Math.PI * stack / stacks;
        double around = Math.PI * 2.0D * slice / slices;
        out.m_252986_(m, c.x + (float) (Math.sin(polar) * Math.cos(around)) * r, c.y + (float) Math.cos(polar) * r,
                c.z + (float) (Math.sin(polar) * Math.sin(around)) * r).m_85950_(red, green, blue, alpha).m_5752_();
    }

    private static void v(VertexConsumer out, Matrix4f m, Vector3f p, float red, float green, float blue, float alpha) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(red, green, blue, alpha).m_5752_();
    }
}
