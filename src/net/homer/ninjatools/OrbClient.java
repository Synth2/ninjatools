package net.homer.ninjatools;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;

/**
 * A blast drawn as a smooth glowing orb. BLUE: bright white-blue facing you, deep blue toward the edge, a thin warm rim,
 * like the Storm 4 Rasengan blast. FIRE: yellow-white core, orange, red edge, a pink rim and a white shock ring round the
 * middle, like Storm 4's Ultra-Big Ball Rasengan. INDRA: white core, cyan edge. CLASH: the blue and purple
 * twisting round each other over a white core, for the two of them meeting. Client only; started by NinjaNet.Orb.
 *
 * SRG names: m_46467_ getGameTime, m_90583_ getPosition, m_85915_ getBuilder, m_166779_ begin, m_252986_ vertex,
 * m_85950_ color, m_5752_ endVertex, m_85914_ end, m_172811_ getPositionColorShader.
 */
final class OrbClient {
    private static final int STACKS = 32;
    private static final int SLICES = 48;
    static final int BLUE = 0;
    static final int FIRE = 1;
    static final int INDRA = 2;
    static final int CLASH = 3;
    static final int BARYON = 4;
    /** Matatabi's blue fire: white-cyan heart, deep blue, indigo edge. */
    static final int MATATABI = 5;
    /** Tailed Beast Bomb: white heart, violet, deep purple edge. */
    static final int BIJUDAMA = 6;
    /** Kokuo's steam: white, grey edge. */
    static final int STEAM = 7;
    /** Saiken's acid: pale yellow-green heart, acid green, deep green edge. */
    static final int ACID = 8;
    /** Chomei's scale powder going up: white-gold heart, pale yellow-green edge. */
    static final int SCALES = 9;
    /** The Six Paths Chidori's overload: lilac-white heart, violet, deep purple-black edge. */
    static final int ONYX = 10;
    private static final int RING_SEGMENTS = 96;
    private static final float RING_WIDTH = 0.8F;
    private static final float GROW = 14.0F;
    private static final float FADE = 14.0F;
    private static final List<Orb> ORBS = new ArrayList<>();

    private OrbClient() {
    }

    private record Orb(Vec3 at, float radius, long start, int life, int style) {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, OrbClient::onRenderLevel);
    }

    static void start(double x, double y, double z, float radius, int life, int style) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            ORBS.add(new Orb(new Vec3(x, y, z), radius, mc.f_91073_.m_46467_(), life, style));
        }
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ORBS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            ORBS.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::m_172811_);
        for (Iterator<Orb> it = ORBS.iterator(); it.hasNext();) {
            Orb o = it.next();
            float age = EffectTime.age(o.start(), now);
            if (age >= o.life()) {
                it.remove();
                continue;
            }
            float grown = Math.min(1.0F, age / GROW);
            float radius = o.radius() * (1.0F - (1.0F - grown) * (1.0F - grown) * (1.0F - grown));
            float alpha = Math.min(1.0F, (o.life() - age) / FADE);
            stack.m_85836_();
            stack.m_85837_(o.at().f_82479_ - cam.f_82479_, o.at().f_82480_ - cam.f_82480_, o.at().f_82481_ - cam.f_82481_);
            Matrix4f m = stack.m_85850_().m_252922_();
            Vec3 toCam = cam.m_82546_(o.at());
            Vec3 view = toCam.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 1.0D, 0.0D) : toCam.m_82541_();
            sphere(m, radius, view, alpha, false, o.style());
            sphere(m, radius * 1.04F, view, alpha, true, o.style());
            if (o.style() == FIRE || o.style() == CLASH || o.style() == BARYON || o.style() == BIJUDAMA) {
                ring(m, radius, alpha);
            }
            stack.m_85849_();
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** The flat white shock ring round the middle, fading outward. */
    private static void ring(Matrix4f m, float r, float alpha) {
        BufferBuilder b = Tesselator.m_85913_().m_85915_();
        b.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85815_);
        float outer = r * (1.0F + RING_WIDTH);
        float inner = r * 0.9F;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a = Math.PI * 2.0D * i / RING_SEGMENTS;
            double c = Math.PI * 2.0D * (i + 1) / RING_SEGMENTS;
            ringPoint(b, m, inner, a, 0.75F * alpha);
            ringPoint(b, m, outer, a, 0.0F);
            ringPoint(b, m, outer, c, 0.0F);
            ringPoint(b, m, inner, c, 0.75F * alpha);
        }
        Tesselator.m_85913_().m_85914_();
    }

    private static void ringPoint(BufferBuilder b, Matrix4f m, float r, double a, float alpha) {
        b.m_252986_(m, (float) Math.cos(a) * r, 0.0F, (float) Math.sin(a) * r);
        b.m_85950_(1.0F, 0.88F, 0.96F, alpha);
        b.m_5752_();
    }

    private static void sphere(Matrix4f m, float r, Vec3 view, float alpha, boolean rim, int style) {
        BufferBuilder b = Tesselator.m_85913_().m_85915_();
        b.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85815_);
        for (int i = 0; i < STACKS; i++) {
            for (int j = 0; j < SLICES; j++) {
                point(b, m, r, i, j, view, alpha, rim, style);
                point(b, m, r, i + 1, j, view, alpha, rim, style);
                point(b, m, r, i + 1, j + 1, view, alpha, rim, style);
                point(b, m, r, i, j + 1, view, alpha, rim, style);
            }
        }
        Tesselator.m_85913_().m_85914_();
    }

    private static void point(BufferBuilder b, Matrix4f m, float r, int stack, int slice, Vec3 view, float alpha, boolean rim, int style) {
        double polar = Math.PI * stack / STACKS;
        double around = Math.PI * 2.0D * slice / SLICES;
        float nx = (float) (Math.sin(polar) * Math.cos(around));
        float ny = (float) Math.cos(polar);
        float nz = (float) (Math.sin(polar) * Math.sin(around));
        float facing = (float) Math.abs(nx * view.f_82479_ + ny * view.f_82480_ + nz * view.f_82481_);
        b.m_252986_(m, nx * r, ny * r, nz * r);
        if (style == ONYX) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.55F, 0.25F, 0.9F, alpha * 0.65F * edge * edge * edge);
            } else {
                b.m_85950_(0.25F + 0.6F * f2 * f2, 0.05F + 0.6F * f2 * f2, 0.45F + 0.5F * f2, alpha * (0.4F + 0.3F * facing));
            }
        } else if (style == SCALES) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.8F, 1.0F, 0.5F, alpha * 0.6F * edge * edge * edge);
            } else {
                b.m_85950_(0.9F + 0.1F * f2, 0.85F + 0.15F * f2, 0.35F + 0.6F * f2, alpha * (0.38F + 0.3F * facing));
            }
        } else if (style == ACID) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.6F, 1.0F, 0.3F, alpha * 0.6F * edge * edge * edge);
            } else {
                b.m_85950_(0.3F + 0.6F * f2, 0.75F + 0.25F * f2, 0.1F + 0.5F * f2 * f2, alpha * (0.38F + 0.3F * facing));
            }
        } else if (style == STEAM) {
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.9F, 0.92F, 0.95F, alpha * 0.55F * edge * edge * edge);
            } else {
                b.m_85950_(0.85F, 0.87F, 0.9F, alpha * (0.32F + 0.3F * facing));
            }
        } else if (style == BIJUDAMA) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.75F, 0.45F, 1.0F, alpha * 0.65F * edge * edge * edge);
            } else {
                b.m_85950_(0.35F + 0.65F * f2 * f2, 0.08F + 0.8F * f2 * f2, 0.7F + 0.3F * f2, alpha * (0.42F + 0.3F * facing));
            }
        } else if (style == MATATABI) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.45F, 0.55F, 1.0F, alpha * 0.6F * edge * edge * edge);
            } else {
                b.m_85950_(0.12F + 0.8F * f2 * f2, 0.3F + 0.65F * f2, 1.0F, alpha * (0.4F + 0.3F * facing));
            }
        } else if (style == BARYON) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(1.0F, 0.75F, 0.3F, alpha * 0.6F * edge * edge * edge);
            } else {
                // Baryon's flames: pale at the heart, then orange, a deep red at the edge.
                b.m_85950_(1.0F, 0.1F + 0.7F * f2, 0.06F + 0.55F * f2 * f2, alpha * (0.42F + 0.28F * facing));
            }
        } else if (style == INDRA) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(0.55F, 0.95F, 1.0F, alpha * 0.6F * edge * edge * edge);
            } else {
                // Cyan-white like the anime's arrow (user reference 2026-11-06), not Sasuke's purple.
                b.m_85950_(0.35F + 0.65F * f2, 0.8F + 0.2F * f2, 1.0F, alpha * (0.34F + 0.28F * facing));
            }
        } else if (style == CLASH) {
            float f2 = facing * facing;
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(1.0F, 0.75F, 0.9F, alpha * 0.55F * edge * edge * edge);
            } else {
                float mix = 0.5F + 0.5F * (float) Math.sin(around * 4.0D + polar * 6.0D);
                float red = 0.25F + 0.45F * mix;
                float green = 0.72F - 0.5F * mix;
                b.m_85950_(red + (1.0F - red) * f2, green + (1.0F - green) * f2, 1.0F, alpha * (0.36F + 0.3F * facing));
            }
        } else if (style == FIRE) {
            if (rim) {
                float edge = 1.0F - facing;
                b.m_85950_(1.0F, 0.25F, 0.55F, alpha * 0.6F * edge * edge * edge);
            } else {
                // Yellow-white in the middle, through orange to red at the edge.
                float f2 = facing * facing;
                b.m_85950_(1.0F, 0.18F + 0.75F * f2, 0.06F + 0.6F * f2 * f2, alpha * (0.38F + 0.3F * facing));
            }
        } else if (rim) {
            float edge = 1.0F - facing;
            b.m_85950_(1.0F, 0.55F, 0.2F, alpha * 0.5F * edge * edge * edge * edge);
        } else {
            // White in the middle, deepening to blue toward the edge.
            b.m_85950_(0.35F + 0.65F * facing * facing, 0.75F + 0.25F * facing, 1.0F, alpha * (0.28F + 0.22F * facing));
        }
        b.m_5752_();
    }
}
