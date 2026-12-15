package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Draws a DarkSelf as the player it mirrors, washed nearly black-purple with pale eyes
 * (ninjatools:textures/entity/dark_self.png over their skin). Same skin lookup as ReanimatedRenderer.
 */
final class DarkSelfRenderer extends HumanoidMobRenderer<DarkSelf, PlayerModel<DarkSelf>> {
    private static final ResourceLocation DARK = new ResourceLocation("ninjatools", "textures/entity/dark_self.png");

    DarkSelfRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.m_174023_(ModelLayers.f_171162_), false), 0.5F);
        m_115326_(new RenderLayer<DarkSelf, PlayerModel<DarkSelf>>(this) {
            @Override
            public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, DarkSelf entity, float limbSwing,
                                float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
                m_117386_().m_7695_(pose, buffers.m_6299_(RenderType.m_110473_(DARK)), light, OverlayTexture.f_118083_,
                        1.0F, 1.0F, 1.0F, 1.0F);
            }
        });
    }

    @Override
    public ResourceLocation m_5478_(DarkSelf entity) {
        UUID soul = entity.soul();
        ClientPacketListener connection = Minecraft.m_91087_().m_91403_();
        PlayerInfo info = soul == null || connection == null ? null : connection.m_104949_(soul);
        return info != null ? info.m_105337_() : DefaultPlayerSkin.m_118627_(soul != null ? soul : entity.m_20148_());
    }
}
