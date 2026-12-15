package net.homer.ninjatools;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.renderer.UnlitTranslucentType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Kotoamatsukami on screen, after the user's reference (the Storm gif): Shisui's Mangekyo rises behind the caster like
 * a huge red moon (seen by everyone nearby, Kotoamatsukami.CINEMATIC ticks), the world darkens round it, then for the
 * caster and the victim the eye itself fills the screen, turning, and it ends in a white flash. The eye is the user's
 * own Shisui Mangekyo reference (textures/environment/shisui_mangekyo.png, from tools/ref/shisui_mangekyo_ref.png).
 *
 * SRG names: m_6815_ getEntity, m_146892_ getEyePosition, m_90583_ Camera.getPosition, m_91269_ renderBuffers,
 * m_110104_ bufferSource, m_109912_ endBatch, m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_7421_ uv,
 * m_86008_ overlayCoords, m_85969_ uv2, m_252939_ normal, m_5752_ endVertex, m_280163_ blit, m_280509_ fill.
 */
final class KotoClient {
    private static final ResourceLocation EYE = new ResourceLocation("ninjatools", "textures/environment/shisui_mangekyo.png");
    private static final int FULL_BRIGHT = 15728880;
    /** The moon: behind the caster (as you look at them) this far, this big. */
    private static final float BACK = 34.0F;
    private static final float SIZE = 26.0F;
    private static final int CLOSE_FROM = 34;
    private static final int CLOSE_TO = 52;

    private static int casterId;
    private static double start = -1000.0F;
    private static int length;
    private static boolean closeUp;

    private KotoClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, KotoClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, KotoClient::onRenderGui);
    }

    static void start(int caster, int ticks, boolean eye) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        casterId = caster;
        length = ticks;
        closeUp = eye;
        start = mc.f_91073_.m_46467_();
    }

    private static float age(float partial) {
        Minecraft mc = Minecraft.m_91087_();
        return mc.f_91073_ == null ? 1.0E9F : (float) ((double) mc.f_91073_.m_46467_() + partial - start);
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        float age = age(event.getPartialTick());
        if (age < 0.0F || age > length) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Entity caster = mc.f_91073_.m_6815_(casterId);
        if (caster == null) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Vec3 eyes = caster.m_146892_();
        Vec3 away = new Vec3(eyes.f_82479_ - cam.f_82479_, 0.0D, eyes.f_82481_ - cam.f_82481_);
        if (caster == mc.f_91074_ && mc.f_91066_.m_92176_().m_90612_()) {
            // Your own moon, in first person: out ahead of you where you look.
            org.joml.Vector3f look = event.getCamera().m_253058_();
            away = new Vec3(look.x, 0.0D, look.z);
        }
        if (away.m_82556_() < 1.0E-4D) {
            return;
        }
        away = away.m_82541_();
        float fade = Math.min(1.0F, age / 8.0F) * Math.min(1.0F, (length - age) / 8.0F);
        // Rising up behind them as it comes in.
        float rise = 1.0F - (1.0F - Math.min(1.0F, age / 14.0F)) * (1.0F - Math.min(1.0F, age / 14.0F));
        Vec3 c = eyes.m_82549_(away.m_82490_(BACK)).m_82520_(0.0D, SIZE * (0.15D + 0.25D * rise), 0.0D);
        float size = SIZE * (0.85F + 0.15F * rise);
        Vector3f centre = new Vector3f((float) (c.f_82479_ - cam.f_82479_), (float) (c.f_82480_ - cam.f_82480_), (float) (c.f_82481_ - cam.f_82481_));
        Vector3f right = new Vector3f((float) -away.f_82481_, 0.0F, (float) away.f_82479_);
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Matrix4f m = stack.m_85850_().m_252922_();
        Matrix3f n = stack.m_85850_().m_252943_();
        RenderType glowType = RenderType.m_110502_();
        RenderType eyeType = UnlitTranslucentType.of(EYE);
        try {
            // A dim red halo, then the eye turning slowly.
            VertexConsumer glow = buffers.m_6299_(glowType);
            halo(glow, m, centre, right, up, size * 0.5F, size * 0.95F, 0.55F * fade);
            float spin = age * 0.035F;
            VertexConsumer out = buffers.m_6299_(eyeType);
            Vector3f[] p = new Vector3f[4];
            float[][] corner = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (int i = 0; i < 4; i++) {
                float a = corner[i][0];
                float b = corner[i][1];
                float ra = (float) (a * Math.cos(spin) - b * Math.sin(spin));
                float rb = (float) (a * Math.sin(spin) + b * Math.cos(spin));
                p[i] = new Vector3f(centre).add(new Vector3f(right).mul(ra * size * 0.5F)).add(new Vector3f(up).mul(rb * size * 0.5F));
            }
            float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
            for (int i = 0; i < 4; i++) {
                eyeVertex(out, m, n, p[i], uv[i][0], uv[i][1], 0.92F * fade);
            }
            for (int i = 3; i >= 0; i--) {
                eyeVertex(out, m, n, p[i], uv[i][0], uv[i][1], 0.92F * fade);
            }
        } finally {
            buffers.m_109912_(glowType);
            buffers.m_109912_(eyeType);
        }
    }

    private static void eyeVertex(VertexConsumer out, Matrix4f m, Matrix3f n, Vector3f p, float u, float v, float alpha) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_)
                .m_85969_(FULL_BRIGHT).m_252939_(n, 0.0F, 0.0F, 1.0F).m_5752_();
    }

    /** A soft red ring round the moon, fading outwards (additive). */
    private static void halo(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f right, Vector3f up, float inner, float outer, float alpha) {
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2.0D * i / seg;
            double a1 = Math.PI * 2.0D * (i + 1) / seg;
            Vector3f i0 = ring(c, right, up, a0, inner);
            Vector3f i1 = ring(c, right, up, a1, inner);
            Vector3f o0 = ring(c, right, up, a0, outer);
            Vector3f o1 = ring(c, right, up, a1, outer);
            Vector3f[] q = {i0, o0, o1, i1};
            float[] al = {alpha, 0.0F, 0.0F, alpha};
            for (int k = 0; k < 4; k++) {
                out.m_252986_(m, q[k].x, q[k].y, q[k].z).m_85950_(0.85F, 0.12F, 0.05F, al[k]).m_5752_();
            }
            for (int k = 3; k >= 0; k--) {
                out.m_252986_(m, q[k].x, q[k].y, q[k].z).m_85950_(0.85F, 0.12F, 0.05F, al[k]).m_5752_();
            }
        }
    }

    private static Vector3f ring(Vector3f c, Vector3f right, Vector3f up, double a, float r) {
        return new Vector3f(c).add(new Vector3f(right).mul((float) Math.cos(a) * r)).add(new Vector3f(up).mul((float) Math.sin(a) * r));
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        float age = age(event.getPartialTick());
        if (age < 0.0F || age > length + 8) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        // The world darkens while the moon is up.
        float dark = Math.min(1.0F, age / 8.0F) * Math.min(1.0F, Math.max(0.0F, length - age) / 8.0F);
        if (dark > 0.0F) {
            g.m_280509_(0, 0, w, h, (int) (0x70 * dark) << 24 | 0x140000);
        }
        if (!closeUp) {
            return;
        }
        if (age >= CLOSE_FROM && age <= CLOSE_TO) {
            float k = (age - CLOSE_FROM) / (CLOSE_TO - CLOSE_FROM);
            float zoom = k * k;
            int size = (int) (h * (0.35F + 2.6F * zoom));
            float alpha = Math.min(1.0F, k * 4.0F);
            PoseStack pose = g.m_280168_();
            pose.m_85836_();
            pose.m_252880_(w / 2.0F, h / 2.0F, 0.0F);
            pose.m_252781_(Axis.f_252403_.m_252977_(age * 9.0F));
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            g.m_280163_(EYE, -size / 2, -size / 2, 0.0F, 0.0F, size, size, size, size);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            pose.m_85849_();
        }
        // The white flash it ends in.
        float flash = age < CLOSE_TO - 3 ? 0.0F : age < CLOSE_TO ? (age - CLOSE_TO + 3) / 3.0F : Math.max(0.0F, 1.0F - (age - CLOSE_TO) / 10.0F);
        if (flash > 0.0F) {
            g.m_280509_(0, 0, w, h, (int) (0xF0 * flash) << 24 | 0xFFF6F0);
        }
    }
}
