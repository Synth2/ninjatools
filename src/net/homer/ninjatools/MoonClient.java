package net.homer.ninjatools;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import org.joml.Matrix4f;

/**
 * The moon's sky (Moon): night-sky stars on black, no clouds, no sunrise glow, and the Earth hanging overhead where the
 * moon would be (textures/environment/earth.png from tools/moon_earth.py, drawn big enough to cover the vanilla moon).
 *
 * SRG names: m_5927_ getBrightnessDependentFogColor, m_5781_ isFoggyAt, m_7518_ getSunriseColor, m_46472_ dimension,
 * m_46942_ getTimeOfDay, m_85836_/m_85849_ push/popPose, m_252781_ mulPose, m_252977_ rotationDegrees, f_252436_ YP,
 * f_252529_ XP, m_85850_ last, m_252922_ pose, m_85913_ Tesselator.getInstance, m_85915_ getBuilder, m_166779_ begin,
 * m_252986_ vertex, m_7421_ uv, m_5752_ endVertex, m_85914_ end, m_172817_ getPositionTexShader, f_85817_ POSITION_TEX.
 */
final class MoonClient {
    private static final ResourceLocation EARTH = new ResourceLocation("ninjatools", "textures/environment/earth.png");
    private static final float EARTH_SIZE = 42.0F;

    private MoonClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener(MoonClient::onRegisterEffects);
        MinecraftForge.EVENT_BUS.addListener(MoonClient::onRenderLevel);
    }

    private static void onRegisterEffects(RegisterDimensionSpecialEffectsEvent event) {
        event.register(new ResourceLocation("ninjatools", "moon"), new Effects());
    }

    /** The overworld's night sky without clouds or sunrise. */
    private static final class Effects extends DimensionSpecialEffects {
        Effects() {
            super(Float.NaN, true, DimensionSpecialEffects.SkyType.NORMAL, false, false);
        }

        @Override
        public Vec3 m_5927_(Vec3 fog, float brightness) {
            return fog;
        }

        @Override
        public boolean m_5781_(int x, int z) {
            return false;
        }

        @Override
        public float[] m_7518_(float timeOfDay, float partialTicks) {
            return null;
        }
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.m_91087_();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || mc.f_91073_ == null || mc.f_91073_.m_46472_() != Moon.MOON) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        pose.m_85836_();
        pose.m_252781_(Axis.f_252436_.m_252977_(-90.0F));
        pose.m_252781_(Axis.f_252529_.m_252977_(mc.f_91073_.m_46942_(event.getPartialTick()) * 360.0F));
        Matrix4f m = pose.m_85850_().m_252922_();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::m_172817_);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShaderTexture(0, EARTH);
        BufferBuilder b = Tesselator.m_85913_().m_85915_();
        b.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85817_);
        float s = EARTH_SIZE;
        b.m_252986_(m, -s, -100.0F, s).m_7421_(0.0F, 0.0F).m_5752_();
        b.m_252986_(m, s, -100.0F, s).m_7421_(1.0F, 0.0F).m_5752_();
        b.m_252986_(m, s, -100.0F, -s).m_7421_(1.0F, 1.0F).m_5752_();
        b.m_252986_(m, -s, -100.0F, -s).m_7421_(0.0F, 1.0F).m_5752_();
        Tesselator.m_85913_().m_85914_();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        pose.m_85849_();
    }
}
