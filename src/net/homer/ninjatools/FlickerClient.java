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
import java.util.Random;

/**
 * The Body Flicker's streaks (NinjaNet.FlickerFx, sent from NinjaCombat.appearBeside), after the user's Shisui gif:
 * where you vanish your body smears into vertical lines (the dark copy: Afterimages SMEAR) and thin black streaks
 * hang in the air for a moment, stretching up and down as they fade; where you appear a few streaks snap down into
 * your body. Drawn as translucent (darkening, not glowing) thin quads facing the camera.
 *
 * SRG names: m_269166_ debugQuads, m_252986_ vertex, m_85950_ color, m_5752_ endVertex, m_90583_ getPosition.
 */
final class FlickerClient {
    private static final int VANISH_LIFE = 12;
    private static final int APPEAR_LIFE = 5;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/flicker");

    private record Fx(Vec3 at, float width, float height, boolean appear, double start, long seed) {
    }

    private static final List<Fx> FX = new ArrayList<>();

    private FlickerClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, FlickerClient::onRender);
    }

    static void add(double x, double y, double z, float width, float height, boolean appear) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null && FX.size() < 64) {
            FX.add(new Fx(new Vec3(x, y, z), width, height, appear, mc.f_91073_.m_46467_(), (long) (x * 31.0D + z * 17.0D) ^ System.nanoTime()));
            LOG.info("{} streaks at {} {} {}", appear ? "appear" : "vanish", String.format("%.1f", x), String.format("%.1f", y), String.format("%.1f", z));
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
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_269166_();
        VertexConsumer out = buffers.m_6299_(type);
        for (Iterator<Fx> it = FX.iterator(); it.hasNext(); ) {
            Fx f = it.next();
            float age = EffectTime.age(f.start, now);
            int life = f.appear ? APPEAR_LIFE : VANISH_LIFE;
            if (age > life || age < -40.0F) {
                it.remove();
                continue;
            }
            draw(out, m, f, age / life, cam);
        }
        buffers.m_109912_(type);
    }

    private static void draw(VertexConsumer out, Matrix4f m, Fx f, float k, Vec3 cam) {
        Random rnd = new Random(f.seed);
        int lines = f.appear ? 5 : 10;
        Vector3f base = new Vector3f((float) (f.at.f_82479_ - cam.f_82479_), (float) (f.at.f_82480_ - cam.f_82480_), (float) (f.at.f_82481_ - cam.f_82481_));
        float fade = f.appear ? 1.0F - k : (1.0F - k) * (1.0F - k);
        for (int i = 0; i < lines; i++) {
            // Spread over the body's width, the middle denser.
            double a = rnd.nextDouble() * Math.PI * 2.0D;
            double r = Math.sqrt(rnd.nextDouble()) * f.width * 0.55D;
            float x = (float) (Math.cos(a) * r);
            float z = (float) (Math.sin(a) * r);
            float h = f.height * (0.5F + rnd.nextFloat() * 0.7F);
            float y0 = rnd.nextFloat() * f.height * 0.35F;
            float bottom;
            float top;
            if (f.appear) {
                // Snapping down into the body: long at first, gone by the end.
                bottom = y0;
                top = y0 + h * (1.0F - k) + 0.1F;
            } else {
                // Vanishing: stretching up and down, thinning out.
                float stretch = 1.0F + k * (0.6F + rnd.nextFloat() * 0.8F);
                float mid = y0 + h * 0.5F;
                bottom = mid - h * 0.5F * stretch - k * 0.3F;
                top = mid + h * 0.5F * stretch + k * 0.5F;
            }
            float w = (0.03F + rnd.nextFloat() * 0.04F) * (f.appear ? 1.0F : 1.0F - k * 0.4F);
            float shade = 0.02F + rnd.nextFloat() * 0.06F;
            float alpha = (0.6F + rnd.nextFloat() * 0.3F) * fade;
            Vector3f p = new Vector3f(base).add(x, 0.0F, z);
            // Facing the camera: the strip's width is across the line of sight.
            Vector3f side = new Vector3f(-p.z, 0.0F, p.x);
            if (side.lengthSquared() < 1.0E-6F) {
                side.set(1.0F, 0.0F, 0.0F);
            }
            side.normalize().mul(w);
            v(out, m, new Vector3f(p).add(0.0F, bottom, 0.0F).sub(side), shade, alpha * 0.4F);
            v(out, m, new Vector3f(p).add(0.0F, bottom, 0.0F).add(side), shade, alpha * 0.4F);
            v(out, m, new Vector3f(p).add(0.0F, top, 0.0F).add(side), shade, 0.0F);
            v(out, m, new Vector3f(p).add(0.0F, top, 0.0F).sub(side), shade, 0.0F);
            // The dense middle of the streak.
            float midY = bottom + (top - bottom) * 0.35F;
            v(out, m, new Vector3f(p).add(0.0F, bottom, 0.0F).sub(side), shade, alpha * 0.4F);
            v(out, m, new Vector3f(p).add(0.0F, bottom, 0.0F).add(side), shade, alpha * 0.4F);
            v(out, m, new Vector3f(p).add(0.0F, midY, 0.0F).add(side), shade, alpha);
            v(out, m, new Vector3f(p).add(0.0F, midY, 0.0F).sub(side), shade, alpha);
        }
    }

    private static void v(VertexConsumer out, Matrix4f m, Vector3f p, float shade, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(shade, shade, shade * 1.15F, a).m_5752_();
    }
}
