package net.homer.ninjatools;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;

/**
 * Infinite Tsukuyomi on screen (InfiniteTsukuyomi): the moon is ShinobiCraft's own Rinne Sharingan (its icon,
 * narutomod:textures/item/rinnesharingan128.png), drawn big where the moon is, with a red cast over the world (the
 * fog); and a dreamer sees a white haze with the Rinne Sharingan turning slowly over everything.
 *
 * SRG names: m_46942_ getTimeOfDay, f_91073_ level, m_91268_ getWindow, m_85445_/m_85446_ guiScaled width/height,
 * m_280509_ fill, m_280163_ blit, m_280168_ pose, m_85836_/m_85849_ push/popPose, m_252880_ translate, m_252781_
 * mulPose, m_85850_ last, m_252922_ pose(matrix), m_85913_ Tesselator.getInstance, m_85915_ getBuilder, m_166779_
 * begin, m_252986_ vertex(matrix), m_7421_ uv, m_5752_ endVertex, m_85914_ end, m_172817_ getPositionTexShader,
 * f_85817_ POSITION_TEX, f_252436_/f_252529_/f_252403_ Axis YP/XP/ZP, m_252977_ rotationDegrees.
 */
final class InfiniteTsukuyomiClient {
    private static final ResourceLocation MOON = new ResourceLocation("narutomod", "textures/item/rinnesharingan128.png");
    private static final float MOON_SIZE = 60.0F;
    private static int moonTicks;
    private static int dreamTicks;

    private InfiniteTsukuyomiClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(InfiniteTsukuyomiClient::onRenderLevel);
        MinecraftForge.EVENT_BUS.addListener(InfiniteTsukuyomiClient::onFogColor);
        MinecraftForge.EVENT_BUS.addListener(InfiniteTsukuyomiClient::onRenderGui);
        MinecraftForge.EVENT_BUS.addListener(InfiniteTsukuyomiClient::onClientTick);
    }

    /** From the server: ticks the moon stays red, and (for a dreamer) ticks of dream; 0 ends them. */
    static void set(int moon, int dream) {
        moonTicks = moon;
        dreamTicks = dream;
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            moonTicks = Math.max(0, moonTicks - 1);
            dreamTicks = Math.max(0, dreamTicks - 1);
        }
    }

    /** The Rinne Sharingan moon, where the moon is (as the sky draws it: turned with the time of day, below the sun). */
    private static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.m_91087_();
        if (moonTicks <= 0 || event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || mc.f_91073_ == null) {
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
        RenderSystem.setShaderTexture(0, MOON);
        BufferBuilder b = Tesselator.m_85913_().m_85915_();
        b.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85817_);
        float s = MOON_SIZE;
        b.m_252986_(m, -s, -100.0F, s).m_7421_(0.0F, 0.0F).m_5752_();
        b.m_252986_(m, s, -100.0F, s).m_7421_(1.0F, 0.0F).m_5752_();
        b.m_252986_(m, s, -100.0F, -s).m_7421_(1.0F, 1.0F).m_5752_();
        b.m_252986_(m, -s, -100.0F, -s).m_7421_(0.0F, 1.0F).m_5752_();
        Tesselator.m_85913_().m_85914_();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        pose.m_85849_();
    }

    /** A red cast over the world while the moon is red. */
    private static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (moonTicks > 0) {
            event.setRed(Math.min(1.0F, event.getRed() * 0.5F + 0.35F));
            event.setGreen(event.getGreen() * 0.25F);
            event.setBlue(event.getBlue() * 0.25F);
        }
    }

    /** The dream: a white haze, the Rinne Sharingan turning slowly over everything. */
    private static void onRenderGui(RenderGuiEvent.Post event) {
        if (dreamTicks <= 0) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        g.m_280509_(0, 0, w, h, 0xA8F4F0F0);
        int size = (int) (h * 0.8F);
        PoseStack pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(w / 2.0F, h / 2.0F, 0.0F);
        pose.m_252781_(Axis.f_252403_.m_252977_((dreamTicks - event.getPartialTick()) * 0.6F));
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.35F);
        g.m_280163_(MOON, -size / 2, -size / 2, 0.0F, 0.0F, size, size, size, size);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        pose.m_85849_();
        String text = "Infinite Tsukuyomi - you are dreaming";
        g.m_280056_(mc.f_91062_, text, (w - mc.f_91062_.m_92895_(text)) / 2, h - 40, 0x884444, false);
    }
}
