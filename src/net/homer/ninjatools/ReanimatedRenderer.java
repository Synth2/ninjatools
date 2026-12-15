package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Draws a Reanimated as the player whose soul it is (their skin, from the player list; Steve/Alex if they're offline)
 * in their armor, with Edo Tensei's cracks over the skin (ninjatools:textures/entity/edo_cracks.png, from
 * tools/edo_cracks.py).
 *
 * SRG names: m_174023_ bakeLayer, m_266367_ getModelManager, f_171162_ PLAYER, f_171164_/f_171165_ inner/outer armor,
 * m_115326_ addLayer, m_5478_ getTextureLocation, m_91403_ getConnection, m_104949_ getPlayerInfo, m_105337_
 * getSkinLocation, m_118627_ getDefaultSkin, m_6494_ RenderLayer.render, m_117386_ getParentModel, m_7695_
 * renderToBuffer, m_110473_ entityTranslucent, m_6299_ getBuffer, f_118083_ NO_OVERLAY.
 */
final class ReanimatedRenderer extends HumanoidMobRenderer<Reanimated, PlayerModel<Reanimated>> {
    private static final ResourceLocation CRACKS = new ResourceLocation("ninjatools", "textures/entity/edo_cracks.png");

    ReanimatedRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.m_174023_(ModelLayers.f_171162_), false), 0.5F);
        m_115326_(new HumanoidArmorLayer<>(this, new HumanoidModel<>(ctx.m_174023_(ModelLayers.f_171164_)),
                new HumanoidModel<>(ctx.m_174023_(ModelLayers.f_171165_)), ctx.m_266367_()));
        m_115326_(new RenderLayer<Reanimated, PlayerModel<Reanimated>>(this) {
            @Override
            public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, Reanimated entity, float limbSwing,
                                float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
                m_117386_().m_7695_(pose, buffers.m_6299_(RenderType.m_110473_(CRACKS)), light, OverlayTexture.f_118083_,
                        1.0F, 1.0F, 1.0F, 1.0F);
            }
        });
    }

    @Override
    public ResourceLocation m_5478_(Reanimated entity) {
        UUID soul = entity.soul();
        ClientPacketListener connection = Minecraft.m_91087_().m_91403_();
        PlayerInfo info = soul == null || connection == null ? null : connection.m_104949_(soul);
        return info != null ? info.m_105337_() : DefaultPlayerSkin.m_118627_(soul != null ? soul : entity.m_20148_());
    }
}
