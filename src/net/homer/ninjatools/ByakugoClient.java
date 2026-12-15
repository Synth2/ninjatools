package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.HashMap;
import java.util.Map;

/**
 * Byakugo's seal on screen: the purple diamond on the forehead (textures/entity/byakugo_seal.png, a skin overlay on the
 * head and the hat layer), glowing, on every player whose seal is released (NinjaNet.ByakugoSeal, refreshed by the
 * server every 40 ticks; it goes after 70 without one). The user: "where is the thing on the forehead?".
 *
 * SRG names: m_115326_ addLayer, m_117386_ getParentModel, m_234338_ entityTranslucentEmissive, m_7695_ renderToBuffer.
 */
final class ByakugoClient {
    private static final ResourceLocation SEAL = new ResourceLocation("ninjatools", "textures/entity/byakugo_seal.png");
    private static final Map<Integer, Long> ON = new HashMap<>();

    private ByakugoClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class, ByakugoClient::onAddLayers);
    }

    static void set(int id, boolean on) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (on) {
            ON.put(id, mc.f_91073_.m_46467_() + 70L);
        } else {
            ON.remove(id);
        }
    }

    private static boolean on(AbstractClientPlayer p) {
        Long until = ON.get(p.m_19879_());
        return until != null && p.m_9236_().m_46467_() <= until;
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            LivingEntityRenderer<?, ?> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer player) {
                player.m_115326_(new Seal(player));
            }
        }
    }

    private static final class Seal extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Seal(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                            float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
            if (!on(player) || player.m_20145_()) {
                return;
            }
            // A small diamond drawn on the forehead between the brows, just in front of the hat layer (the skin-pixel version
            // came out as a huge purple cross: "EWW").
            pose.m_85836_();
            try {
                m_117386_().f_102808_.m_104299_(pose);
                org.joml.Matrix4f m = pose.m_85850_().m_252922_();
                com.mojang.blaze3d.vertex.VertexConsumer out = buffers.m_6299_(RenderType.m_269166_());
                float cx = 0.0F;
                float cy = -5.3F / 16.0F;
                float z = -4.62F / 16.0F;
                // The user's reference: a tall rhombus, width about 0.62 of its height, lavender #8877B0.
                float w = 0.68F / 16.0F;
                float h = 1.1F / 16.0F;
                float[][] q = {{cx, cy - h}, {cx + w, cy}, {cx, cy + h}, {cx - w, cy}};
                for (int pass = 0; pass < 2; pass++) {
                    for (int i = 0; i < 4; i++) {
                        float[] v = q[pass == 0 ? i : 3 - i];
                        out.m_252986_(m, v[0], v[1], z).m_85950_(0.533F, 0.467F, 0.69F, 1.0F).m_5752_();
                    }
                }
            } finally {
                pose.m_85849_();
            }
        }
    }
}
