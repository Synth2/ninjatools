package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The Rasengan's drill trail (RasenganImpact): a spinning wind vortex round someone the Rasengan sent flying, opening
 * out behind them along the way they're going: HELIX streaks winding back LENGTH blocks, widening, plus a ring round them,
 * pale blue-white additive light, fading out. Turns to follow them; waits while they're frozen in the hit-stop.
 *
 * SRG names: m_6815_ getEntity, m_20318_ getPosition, f_19854_/f_19855_/f_19856_ xo/yo/zo, m_110502_ lightning.
 */
final class RasenganTrailClient {
    private static final int HELIX = 3;
    private static final float LENGTH = 4.5F;
    private static final int STEPS = 24;

    private static final class Trail {
        double start;
        int life;
        Vec3 dir = new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static final Map<Integer, Trail> TRAILS = new HashMap<>();

    private RasenganTrailClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, RasenganTrailClient::onRender);
    }

    static void add(int entity, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            Trail t = new Trail();
            t.start = mc.f_91073_.m_46467_();
            t.life = ticks;
            TRAILS.put(entity, t);
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || TRAILS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            TRAILS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110502_();
        try {
            for (Iterator<Map.Entry<Integer, Trail>> it = TRAILS.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Trail> en = it.next();
                Trail tr = en.getValue();
                Entity e = mc.f_91073_.m_6815_(en.getKey());
                float age = EffectTime.age(tr.start, now);
                if (e == null || age > tr.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                Vec3 vel = new Vec3(e.m_20185_() - e.f_19854_, e.m_20186_() - e.f_19855_, e.m_20189_() - e.f_19856_);
                if (vel.m_82556_() > 0.01D) {
                    tr.dir = vel.m_82541_();
                }
                float fade = Math.min(1.0F, (tr.life - age) / 8.0F);
                Vec3 pos = e.m_20318_(partial).m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
                stack.m_85836_();
                try {
                    stack.m_85837_(pos.f_82479_ - cam.f_82479_, pos.f_82480_ - cam.f_82480_, pos.f_82481_ - cam.f_82481_);
                    draw(buffers.m_6299_(type), stack.m_85850_().m_252922_(), tr.dir, age, fade);
                } finally {
                    stack.m_85849_();
                }
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    private static void draw(VertexConsumer out, Matrix4f m, Vec3 dir, float age, float fade) {
        Vector3f f = new Vector3f((float) dir.f_82479_, (float) dir.f_82480_, (float) dir.f_82481_);
        Vector3f u = Math.abs(f.y) < 0.9F ? new Vector3f(f).cross(0.0F, 1.0F, 0.0F).normalize() : new Vector3f(f).cross(1.0F, 0.0F, 0.0F).normalize();
        Vector3f w = new Vector3f(f).cross(u).normalize();
        float spin = age * 0.9F;
        for (int h = 0; h < HELIX; h++) {
            Vector3f prev = null;
            for (int s = 0; s <= STEPS; s++) {
                float k = s / (float) STEPS;
                float back = -k * LENGTH;
                float r = 0.45F + 0.9F * k;
                float a = spin + h * (float) (Math.PI * 2.0D / HELIX) + k * 7.0F;
                Vector3f p = new Vector3f(f).mul(back).add(new Vector3f(u).mul((float) Math.cos(a) * r)).add(new Vector3f(w).mul((float) Math.sin(a) * r));
                if (prev != null) {
                    ribbon(out, m, prev, p, f, 0.05F + 0.06F * k, 0.75F, 0.9F, 1.0F, 0.75F * fade * (1.0F - k));
                }
                prev = p;
            }
        }
        // A ring round them, turning.
        Vector3f prev = null;
        for (int s = 0; s <= 24; s++) {
            float a = spin * 1.5F + s * (float) (Math.PI * 2.0D / 24);
            Vector3f p = new Vector3f(u).mul((float) Math.cos(a) * 0.7F).add(new Vector3f(w).mul((float) Math.sin(a) * 0.7F));
            if (prev != null) {
                ribbon(out, m, prev, p, f, 0.05F, 0.85F, 0.95F, 1.0F, 0.6F * fade);
            }
            prev = p;
        }
    }

    /** A ribbon from a to b, widened along `across`, both ways round. */
    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f across, float w, float red, float green,
                               float blue, float alpha) {
        float x = across.x * w;
        float y = across.y * w;
        float z = across.z * w;
        float[][] q = {{a.x - x, a.y - y, a.z - z}, {b.x - x, b.y - y, b.z - z}, {b.x + x, b.y + y, b.z + z}, {a.x + x, a.y + y, a.z + z}};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i][0], q[i][1], q[i][2]).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i][0], q[i][1], q[i][2]).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }
}
