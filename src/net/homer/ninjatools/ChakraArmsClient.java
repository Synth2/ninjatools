package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Kurama's chakra arms: glowing golden arms out of a player's back (upper arm, forearm, fist), reaching for entities
 * the server names (a Rasengan, a truth-seeking ball, someone grabbed). They stretch out over `extend` ticks. Drawn
 * with the lightning render type (additive light, like lightning bolts), a bright core inside a softer glow.
 *
 * SRG names: m_110502_ RenderType.lightning, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer,
 * m_109912_ endBatch, m_252986_ vertex(matrix, x, y, z), m_85950_ color, m_5752_ endVertex, m_85850_ last, m_252922_
 * pose, m_90583_ Camera.getPosition, m_20318_ getPosition(partial), m_6815_ getEntity, f_20883_ yBodyRot, f_91073_
 * level, m_85836_/m_85849_ push/popPose, m_85837_ translate.
 */
final class ChakraArmsClient {
    private static final float R = 1.0F;
    private static final float G = 0.78F;
    private static final float B = 0.2F;

    /** colour: 0xRRGGBB, or 0 for Kurama's gold (each beast's grab has its own, KuramaArms.colour). */
    private record Arms(int[] targets, int life, int extend, float width, int age, int colour) {
        Arms older() {
            return new Arms(targets, life, extend, width, age + 1, colour);
        }
    }

    /** The colour being drawn (set per owner before their arms). */
    private static float cr = R;
    private static float cg = G;
    private static float cb = B;

    private static final Map<Integer, Arms> ARMS = new HashMap<>();

    private ChakraArmsClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ChakraArmsClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(ChakraArmsClient::onRenderLevel);
    }

    /** From the server: life 0 takes them away. */
    static void set(int owner, int[] targets, int life, int extend, float width, int colour) {
        if (life <= 0 || targets.length == 0) {
            ARMS.remove(owner);
        } else {
            ARMS.put(owner, new Arms(targets, life, Math.max(1, extend), width, 0, colour));
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ARMS.isEmpty()) {
            return;
        }
        if (Minecraft.m_91087_().f_91073_ == null) {
            ARMS.clear();
            return;
        }
        Iterator<Map.Entry<Integer, Arms>> it = ARMS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Arms> e = it.next();
            Arms a = e.getValue().older();
            if (a.age() >= a.life()) {
                it.remove();
            } else {
                e.setValue(a);
            }
        }
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ARMS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        ClientLevel level = mc.f_91073_;
        if (level == null) {
            return;
        }
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack pose = event.getPoseStack();
        pose.m_85836_();
        pose.m_85837_(-cam.f_82479_, -cam.f_82480_, -cam.f_82481_);
        Matrix4f m = pose.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        for (Map.Entry<Integer, Arms> e : ARMS.entrySet()) {
            Entity owner = level.m_6815_(e.getKey());
            if (owner == null) {
                continue;
            }
            Arms a = e.getValue();
            if (a.colour() == 0) {
                cr = R;
                cg = G;
                cb = B;
            } else {
                cr = (a.colour() >> 16 & 0xFF) / 255.0F;
                cg = (a.colour() >> 8 & 0xFF) / 255.0F;
                cb = (a.colour() & 0xFF) / 255.0F;
            }
            float reach = Math.min(1.0F, (a.age() + partial) / a.extend());
            Vec3 base = owner.m_20318_(partial);
            float yaw = owner instanceof LivingEntity living ? living.f_20883_ : owner.m_146908_();
            double rad = Math.toRadians(yaw);
            Vec3 forward = new Vec3(-Math.sin(rad), 0.0D, Math.cos(rad));
            Vec3 right = new Vec3(-forward.f_82481_, 0.0D, forward.f_82479_);
            for (int i = 0; i < a.targets().length; i++) {
                Entity target = level.m_6815_(a.targets()[i]);
                if (target == null) {
                    continue;
                }
                // Out of the back, left and right of the spine, alternately.
                double side = (i % 2 == 0 ? -1.0D : 1.0D) * 0.45D;
                Vec3 shoulder = base.m_82520_(0.0D, owner.m_20206_() * 0.78D, 0.0D).m_82549_(right.m_82490_(side))
                        .m_82549_(forward.m_82490_(-0.3D));
                Vec3 to = target.m_20318_(partial).m_82520_(0.0D, target.m_20206_() * 0.5D, 0.0D);
                Vec3 hand = shoulder.m_82549_(to.m_82546_(shoulder).m_82490_(reach));
                double length = hand.m_82554_(shoulder);
                // The elbow bends up and outward.
                Vec3 elbow = shoulder.m_82549_(hand.m_82546_(shoulder).m_82490_(0.45D))
                        .m_82520_(0.0D, length * 0.18D, 0.0D).m_82549_(right.m_82490_(side * length * 0.25D));
                float w = a.width();
                double t = (double) level.m_46467_() + partial;
                arm(out, m, shoulder, elbow, hand, to, w, t, reach >= 1.0F, i);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
        pose.m_85849_();
    }

    /**
     * The arm, reworked (the user: Kurama's grab should get a visual rework; it was glowing boxes): a smooth tapered
     * arm curving from the shoulder through the elbow to the hand, a bright core inside a body of chakra inside a
     * flickering flame-like outer layer, and a clawed hand whose fingers close round them once it's reached them.
     */
    private static void arm(VertexConsumer out, Matrix4f m, Vec3 shoulder, Vec3 elbow, Vec3 hand, Vec3 target, float w, double t, boolean holding,
                            int seed) {
        int segs = 16;
        Vec3[] path = new Vec3[segs + 1];
        for (int i = 0; i <= segs; i++) {
            double k = i / (double) segs;
            path[i] = shoulder.m_82490_((1 - k) * (1 - k)).m_82549_(elbow.m_82490_(2 * (1 - k) * k)).m_82549_(hand.m_82490_(k * k));
        }
        // Core, body, flames.
        tube(out, m, path, w * 0.32F, w * 0.25F, 0.6F, 0.9F, t, 0.0F, seed);
        tube(out, m, path, w * 0.75F, w * 0.55F, 0.0F, 0.55F, t, 0.08F, seed);
        tube(out, m, path, w * 1.25F, w * 0.95F, 0.0F, 0.2F, t, 0.35F, seed);
        // The hand: a palm, four clawed fingers and a thumb round the arm's end, curling in on them.
        Vec3 dir = hand.m_82546_(path[segs - 2]);
        dir = dir.m_82556_() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.m_82541_();
        Vec3 helper = Math.abs(dir.f_82480_) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u = dir.m_82537_(helper).m_82541_();
        Vec3 v = dir.m_82537_(u).m_82541_();
        double palm = w * 1.1D;
        Vec3[] ball = {hand.m_82549_(dir.m_82490_(-palm * 0.4D)), hand, hand.m_82549_(dir.m_82490_(palm * 0.4D))};
        tube(out, m, ball, (float) palm * 0.8F, (float) palm * 0.7F, 0.2F, 0.6F, t, 0.1F, seed + 7);
        double close = holding ? 1.0D : 0.35D;
        for (int f = 0; f < 5; f++) {
            double ang = f * Math.PI * 2.0D / 5.0D + 0.3D;
            Vec3 out1 = u.m_82490_(Math.cos(ang)).m_82549_(v.m_82490_(Math.sin(ang)));
            float fw = f == 0 ? 0.32F : 0.26F;
            Vec3 p0 = hand.m_82549_(out1.m_82490_(palm * 0.8D));
            Vec3 p1 = p0.m_82549_(dir.m_82490_(w * 1.3D)).m_82549_(out1.m_82490_(w * (0.5D - 0.3D * close)));
            Vec3 p2 = p1.m_82549_(dir.m_82490_(w * (1.0D - 0.4D * close))).m_82549_(out1.m_82490_(-w * 0.7D * close));
            Vec3 tip = p2.m_82549_(dir.m_82490_(w * 0.3D)).m_82549_(out1.m_82490_(-w * 0.8D * close));
            Vec3[] finger = {p0, p1, p2, tip};
            tube(out, m, finger, w * fw, w * 0.06F, 0.3F, 0.75F, t, 0.05F, seed + f * 13);
        }
    }

    /**
     * A round tube along `path`, radius r0 to r1, its colour mixed `white` toward white, see-through `alpha`; `flicker`
     * makes its surface lick like flame.
     */
    private static void tube(VertexConsumer out, Matrix4f m, Vec3[] path, float r0, float r1, float white, float alpha, double t, float flicker,
                             int seed) {
        int sides = 10;
        float red = cr + (1.0F - cr) * white;
        float green = cg + (1.0F - cg) * white;
        float blue = cb + (1.0F - cb) * white;
        Vec3[] prev = null;
        for (int i = 0; i < path.length; i++) {
            Vec3 d = i < path.length - 1 ? path[i + 1].m_82546_(path[i]) : path[i].m_82546_(path[i - 1]);
            if (d.m_82556_() < 1.0E-8D) {
                d = new Vec3(0.0D, 1.0D, 0.0D);
            }
            d = d.m_82541_();
            Vec3 helper = Math.abs(d.f_82480_) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 u = d.m_82537_(helper).m_82541_();
            Vec3 v = d.m_82537_(u).m_82541_();
            float k = path.length > 1 ? i / (float) (path.length - 1) : 0.0F;
            float r = r0 + (r1 - r0) * k;
            Vec3[] ring = new Vec3[sides + 1];
            for (int j = 0; j <= sides; j++) {
                double ang = j * Math.PI * 2.0D / sides;
                float lick = 1.0F + flicker * (float) Math.sin(ang * 3.0D + k * 14.0D - t * 0.9D + seed);
                ring[j] = path[i].m_82549_(u.m_82490_(Math.cos(ang) * r * lick)).m_82549_(v.m_82490_(Math.sin(ang) * r * lick));
            }
            if (prev != null) {
                for (int j = 0; j < sides; j++) {
                    for (Vec3 p : new Vec3[] {prev[j], prev[j + 1], ring[j + 1], ring[j], ring[j], ring[j + 1], prev[j + 1], prev[j]}) {
                        out.m_252986_(m, (float) p.f_82479_, (float) p.f_82480_, (float) p.f_82481_).m_85950_(red, green, blue, alpha).m_5752_();
                    }
                }
            }
            prev = ring;
        }
    }

    /** A square beam from a to b, `width` thick. */
    private static void box(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, float width, float alpha) {
        Vec3 dir = b.m_82546_(a);
        if (dir.m_82553_() < 1.0E-4D) {
            return;
        }
        dir = dir.m_82541_();
        Vec3 helper = Math.abs(dir.f_82480_) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u = dir.m_82537_(helper).m_82541_().m_82490_(width / 2.0D);
        Vec3 v = dir.m_82537_(u).m_82541_().m_82490_(width / 2.0D);
        Vec3[] ca = {a.m_82549_(u).m_82549_(v), a.m_82549_(u).m_82546_(v), a.m_82546_(u).m_82546_(v), a.m_82546_(u).m_82549_(v)};
        Vec3[] cb = {b.m_82549_(u).m_82549_(v), b.m_82549_(u).m_82546_(v), b.m_82546_(u).m_82546_(v), b.m_82546_(u).m_82549_(v)};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(out, m, ca[i], ca[j], cb[j], cb[i], alpha);
        }
        quad(out, m, ca[0], ca[1], ca[2], ca[3], alpha);
        quad(out, m, cb[3], cb[2], cb[1], cb[0], alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4, float alpha) {
        for (Vec3 p : new Vec3[] {p1, p2, p3, p4, p4, p3, p2, p1}) {
            out.m_252986_(m, (float) p.f_82479_, (float) p.f_82480_, (float) p.f_82481_).m_85950_(cr, cg, cb, alpha).m_5752_();
        }
    }
}
