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
 * The Sword of Nunoboko's world-cutting slash on screen (Nunoboko.slash): a huge black crescent flying out along the
 * ground at the server's speed, its middle leading and its tips trailing (the same curve the trench is carved in),
 * tilted like a diagonal cut; a black blade (debugQuads, so it can be truly dark) inside a purple glow with a bright
 * white cutting edge (additive). Fades out at the end of its range.
 *
 * SRG names: m_110502_ lightning, m_269166_ debugQuads, m_252986_ vertex, m_85950_ color, m_5752_ endVertex.
 */
final class NunobokoClient {
    private record Slash(Vec3 start, Vec3 dir, float width, float height, float speed, float range, double begin, int life) {
    }

    private static final List<Slash> SLASHES = new ArrayList<>();
    private static final int SEG = 24;

    private NunobokoClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, NunobokoClient::onRender);
    }

    static void add(double x, double y, double z, double dx, double dz, float width, float height, float speed, int ticks, float range) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            SLASHES.add(new Slash(new Vec3(x, y, z), new Vec3(dx, 0.0D, dz), width, height, speed, range, mc.f_91073_.m_46467_(), ticks));
        }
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
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Matrix4f m = stack.m_85850_().m_252922_();
        try {
            for (Iterator<Slash> it = SLASHES.iterator(); it.hasNext(); ) {
                Slash s = it.next();
                float age = EffectTime.age(s.begin, now);
                if (age > s.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                float d = Math.min(s.range, age * s.speed);
                float fade = d >= s.range ? Math.max(0.0F, 1.0F - (age - s.range / s.speed) / 6.0F) : 1.0F;
                draw(buffers, m, s, d, cam, fade, true);
                // A smear of fading ghost crescents behind it.
                for (int g = 1; g <= 3; g++) {
                    float back = d - g * s.speed * 0.8F;
                    if (back > 0.0F) {
                        draw(buffers, m, s, back, cam, fade * (0.45F - g * 0.12F), false);
                    }
                }
            }
        } finally {
            buffers.m_109912_(RenderType.m_269166_());
            buffers.m_109912_(RenderType.m_110502_());
        }
    }

    private static void draw(MultiBufferSource buffers, Matrix4f m, Slash s, float d, Vec3 cam, float fade, boolean solid) {
        Vector3f dir = new Vector3f((float) s.dir.f_82479_, 0.0F, (float) s.dir.f_82481_);
        Vector3f side = new Vector3f(-dir.z, 0.0F, dir.x);
        Vector3f base = new Vector3f((float) (s.start.f_82479_ - cam.f_82479_), (float) (s.start.f_82480_ - cam.f_82480_),
                (float) (s.start.f_82481_ - cam.f_82481_)).add(new Vector3f(dir).mul(d));
        float half = s.width / 2.0F;
        Vector3f[] edge = new Vector3f[SEG + 1];
        Vector3f[] back = new Vector3f[SEG + 1];
        Vector3f[] glowOut = new Vector3f[SEG + 1];
        for (int i = 0; i <= SEG; i++) {
            float u = -1.0F + 2.0F * i / SEG;
            float lead = -(u * u) * s.width * 0.18F;
            // Tilted like a diagonal cut, middle highest.
            float y = s.height * 0.5F + u * half * 0.35F;
            Vector3f p = new Vector3f(base).add(new Vector3f(dir).mul(lead)).add(new Vector3f(side).mul(u * half)).add(0.0F, y, 0.0F);
            float thick = (1.0F - u * u) * (1.0F + s.width * 0.08F) + 0.1F;
            edge[i] = p;
            back[i] = new Vector3f(p).sub(new Vector3f(dir).mul(thick));
            glowOut[i] = new Vector3f(p).add(new Vector3f(dir).mul(thick * 0.6F + 0.8F));
        }
        if (solid) {
            VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
            for (int i = 0; i < SEG; i++) {
                quad(dark, m, back[i], edge[i], edge[i + 1], back[i + 1], 0.03F, 0.0F, 0.05F, 0.92F * fade);
            }
        }
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (int i = 0; i < SEG; i++) {
            Vector3f backGlow0 = new Vector3f(back[i]).sub(new Vector3f(dir).mul(1.2F));
            Vector3f backGlow1 = new Vector3f(back[i + 1]).sub(new Vector3f(dir).mul(1.2F));
            quad(glow, m, backGlow0, glowOut[i], glowOut[i + 1], backGlow1, 0.5F, 0.2F, 0.85F, 0.35F * fade);
            Vector3f e0 = new Vector3f(edge[i]).add(new Vector3f(dir).mul(0.3F));
            Vector3f e1 = new Vector3f(edge[i + 1]).add(new Vector3f(dir).mul(0.3F));
            quad(glow, m, edge[i], e0, e1, edge[i + 1], 1.0F, 1.0F, 1.0F, 0.85F * fade);
        }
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
}
