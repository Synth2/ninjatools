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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Minato's Flying Thunder God on screen (Hiraishin.flash / Hiraishin.streak, NinjaNet.FtgFx):
 * - FLASH where he vanishes or appears: a tall bright yellow-white streak of light (camera-facing), a burst of short
 *   rays and a ring on the ground, all gone in FLASH_LIFE ticks;
 * - STREAK a thrown Flying Thunder God kunai: a bright yellow line shooting from the hand to where it's going, its head
 *   leading, its tail fading.
 * Additive light (RenderType.lightning).
 *
 * SRG names: m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex, m_90583_ getPosition.
 */
final class FtgClient {
    static final int FLASH = 0;
    static final int STREAK = 1;
    /** FTG Rasengan (FtgRasengan): the entity (x0 = id, y0/z0 = direction f) lies face-down along f / is drawn upside
     * down, for `ticks`. Their name tag is hidden meanwhile (it would lie down / flip too). */
    static final int LIE = 2;
    static final int FLIP = 3;

    private record Turn(int kind, double fx, double fz, double start, int ticks) {
    }

    private static final java.util.Map<Integer, Turn> TURNS = new java.util.HashMap<>();

    private static final java.util.Set<Integer> PUSHED = new java.util.HashSet<>();
    private static final float FLASH_LIFE = 8.0F;

    private record Fx(int kind, Vec3 a, Vec3 b, double start, int life) {
    }

    private static final List<Fx> FX = new ArrayList<>();

    private FtgClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, FtgClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, net.minecraftforge.client.event.RenderLivingEvent.Pre.class,
                FtgClient::onLivingPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, net.minecraftforge.client.event.RenderLivingEvent.Post.class,
                FtgClient::onLivingPost);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, net.minecraftforge.client.event.RenderNameTagEvent.class,
                FtgClient::onNameTag);
        MinecraftForge.EVENT_BUS.addListener(FtgClient::onClientTick);
    }

    private static java.lang.reflect.Field anglesField;

    /**
     * Before the entities tick: a Rasengan held by someone drawn upside down (FLIP) goes to the flipped hand. ShinobiCraft
     * re-places a held ball every tick on the client too, at `angles`, the hand its renderer measured on the UNflipped
     * model (it floated beside you, user clip 2026-11-14); setting `angles` here puts it between your hand and their back
     * (and the client sends it to the server, so both agree).
     */
    private static void fixHeldBalls(Minecraft mc) {
        if (TURNS.isEmpty() || mc.f_91073_ == null) {
            return;
        }
        for (net.minecraft.world.entity.Entity e : mc.f_91073_.m_104735_()) {
            if (!(e instanceof net.narutomod.entity.EntityRasengan.EC ball) || ball.shootingEntity == null) {
                continue;
            }
            Turn t = turn(ball.shootingEntity);
            if (t == null || t.kind() != FLIP) {
                continue;
            }
            Vec3 feet = ball.shootingEntity.m_20182_();
            double r = Math.max(0.3D, Math.min(1.5D, ball.m_20205_() * 0.5D));
            Vec3 hand = feet.m_82520_(t.fz() * FtgRasengan.HAND_RIGHT, -FtgRasengan.HAND_UP, -t.fx() * FtgRasengan.HAND_RIGHT);
            Vec3 at = hand.m_82520_(0.0D, -r, 0.0D);
            try {
                if (anglesField == null) {
                    anglesField = net.narutomod.entity.EntityRasengan.EC.class.getDeclaredField("angles");
                    anglesField.setAccessible(true);
                }
                anglesField.set(ball, at);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                return;
            }
        }
    }

    private static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) {
            fixHeldBalls(Minecraft.m_91087_());
        }
    }

    private static Turn turn(net.minecraft.world.entity.Entity e) {
        Turn t = TURNS.get(e.m_19879_());
        if (t == null) {
            return null;
        }
        double age = e.m_9236_().m_46467_() - t.start();
        if (age < 0 || age >= t.ticks()) {
            TURNS.remove(e.m_19879_());
            return null;
        }
        return t;
    }

    /**
     * LIE: the model turned 90 degrees about the horizontal axis across f (up -> f: head forward, face down), shifted back
     * so its middle stays near their position and raised to lie on the ground. FLIP: turned 180 about f (upside down,
     * still facing f), the model hanging below the feet. World-aligned at the entity, before its own body rotation.
     */
    private static void onLivingPre(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> event) {
        Turn t = turn(event.getEntity());
        if (t == null) {
            return;
        }
        com.mojang.blaze3d.vertex.PoseStack stack = event.getPoseStack();
        stack.m_85836_();
        if (t.kind() == LIE) {
            stack.m_85837_(-t.fx() * 0.9D, 0.15D, -t.fz() * 0.9D);
            stack.m_252781_(new org.joml.Quaternionf().rotationAxis((float) (Math.PI / 2.0D), (float) t.fz(), 0.0F, (float) -t.fx()));
        } else {
            stack.m_252781_(new org.joml.Quaternionf().rotationAxis((float) Math.PI, (float) t.fx(), 0.0F, (float) t.fz()));
        }
        PUSHED.add(event.getEntity().m_19879_());
    }

    private static void onLivingPost(net.minecraftforge.client.event.RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().m_19879_())) {
            event.getPoseStack().m_85849_();
        }
    }

    private static void onNameTag(net.minecraftforge.client.event.RenderNameTagEvent event) {
        if (turn(event.getEntity()) != null) {
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
        }
    }

    static void add(int kind, double x0, double y0, double z0, double x1, double y1, double z1, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (kind == LIE || kind == FLIP) {
            if (mc.f_91073_ != null) {
                if (TURNS.size() > 64) {
                    TURNS.clear();
                }
                TURNS.put((int) Math.round(x0), new Turn(kind, y0, z0, mc.f_91073_.m_46467_(), ticks));
            }
            return;
        }
        if (mc.f_91073_ != null) {
            FX.add(new Fx(kind, new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), mc.f_91073_.m_46467_(), kind == FLASH ? (int) FLASH_LIFE : ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FX.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FX.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Matrix4f m = stack.m_85850_().m_252922_();
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        try {
            for (Iterator<Fx> it = FX.iterator(); it.hasNext(); ) {
                Fx f = it.next();
                float age = EffectTime.age(f.start, now);
                if (age > f.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                if (f.kind == FLASH) {
                    flash(out, m, v(f.a.m_82546_(cam)), age / FLASH_LIFE);
                } else {
                    streak(out, m, v(f.a.m_82546_(cam)), v(f.b.m_82546_(cam)), age / Math.max(1, f.life));
                }
            }
        } finally {
            buffers.m_109912_(RenderType.m_110502_());
        }
    }

    /** At feet position p, k from 0 to 1 over its life. */
    private static void flash(VertexConsumer out, Matrix4f m, Vector3f p, float k) {
        float fade = (1.0F - k) * (1.0F - k);
        Vector3f eye = new Vector3f(0.0F, 0.0F, 0.0F);
        // The tall streak of light where he was / is: thin, bright, flaring then shrinking.
        float h = 2.8F * (0.7F + 0.6F * (1.0F - k));
        float w = 0.35F * (1.0F - k * 0.7F);
        Vector3f bottom = new Vector3f(p).add(0.0F, -0.2F, 0.0F);
        Vector3f top = new Vector3f(p).add(0.0F, h, 0.0F);
        ribbon(out, m, bottom, top, eye, w * 2.2F, 1.0F, 0.85F, 0.2F, 0.45F * fade);
        ribbon(out, m, bottom, top, eye, w, 1.0F, 0.97F, 0.75F, 0.95F * fade);
        // Rays bursting out of the middle.
        Vector3f mid = new Vector3f(p).add(0.0F, 1.0F, 0.0F);
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI * 2.0D / 10.0D + i * 0.37D;
            double tilt = (i % 3 - 1) * 0.5D;
            Vector3f d = new Vector3f((float) Math.cos(a), (float) tilt, (float) Math.sin(a)).normalize();
            float r0 = 0.2F + 1.4F * k;
            float r1 = r0 + 0.6F * (1.0F - k);
            ribbon(out, m, new Vector3f(d).mul(r0).add(mid), new Vector3f(d).mul(r1).add(mid), eye, 0.04F, 1.0F, 0.9F, 0.4F, 0.8F * fade);
        }
        // A ring on the ground.
        float r = 0.4F + 1.8F * k;
        int segs = 28;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0D / segs;
            double a1 = (i + 1) * Math.PI * 2.0D / segs;
            Vector3f o0 = new Vector3f(p.x + (float) Math.cos(a0) * r, p.y + 0.05F, p.z + (float) Math.sin(a0) * r);
            Vector3f o1 = new Vector3f(p.x + (float) Math.cos(a1) * r, p.y + 0.05F, p.z + (float) Math.sin(a1) * r);
            Vector3f i0 = new Vector3f(p.x + (float) Math.cos(a0) * r * 0.8F, p.y + 0.05F, p.z + (float) Math.sin(a0) * r * 0.8F);
            Vector3f i1 = new Vector3f(p.x + (float) Math.cos(a1) * r * 0.8F, p.y + 0.05F, p.z + (float) Math.sin(a1) * r * 0.8F);
            quad(out, m, o0, o1, i1, i0, 1.0F, 0.85F, 0.3F, 0.6F * fade);
        }
    }

    /** The kunai's flight: the head races from a to b over its life, a fading tail behind it. */
    private static void streak(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float k) {
        float head = Math.min(1.0F, k * 1.15F);
        float tail = Math.max(0.0F, head - 0.45F);
        Vector3f h = new Vector3f(b).sub(a).mul(head).add(a);
        Vector3f t = new Vector3f(b).sub(a).mul(tail).add(a);
        Vector3f eye = new Vector3f(0.0F, 0.0F, 0.0F);
        float fade = k > 0.85F ? (1.0F - k) / 0.15F : 1.0F;
        ribbon(out, m, t, h, eye, 0.12F, 1.0F, 0.8F, 0.2F, 0.4F * fade);
        ribbon(out, m, t, h, eye, 0.035F, 1.0F, 0.97F, 0.8F, 0.95F * fade);
    }

    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f eye, float w, float r, float g, float bl,
                               float alpha) {
        Vector3f side = new Vector3f(b).sub(a).cross(new Vector3f(eye).sub(a));
        if (side.lengthSquared() < 1.0E-10F) {
            return;
        }
        side.normalize().mul(w);
        quad(out, m, new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side), r, g, bl, alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float r, float g, float bl,
                             float alpha) {
        Vector3f[] q = {a, b, c, d};
        for (Vector3f p : q) {
            out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, bl, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(r, g, bl, alpha).m_5752_();
        }
    }

    private static Vector3f v(Vec3 p) {
        return new Vector3f((float) p.f_82479_, (float) p.f_82480_, (float) p.f_82481_);
    }
}
