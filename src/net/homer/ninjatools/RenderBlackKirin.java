package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.narutomod.client.model.ModelKirinHead;
import net.narutomod.client.renderer.RenderKirin;
import net.narutomod.entity.EntityKirin;

/**
 * ShinobiCraft's Kirin renderer, registered in place of its own, drawing the Kirin named SasukeKirin.BLACK in
 * Amaterasu's black fire: its own model and pose (copied from RenderKirin.render), but the glowing additive lightning
 * passes become a dark translucent body (black_kirin.png, tools/black_kirin.py), a dim purple-ember flame swirl over it
 * (ShinobiCraft's black fireball texture, scrolling) and a black haze around. Any other Kirin is ShinobiCraft's own.
 *
 * SRG names: m_7392_ render, f_19797_ tickCount, f_19859_ yRotO, f_19860_ xRotO, m_146908_ getYRot, m_146909_ getXRot,
 * m_14177_ wrapDegrees, m_252880_ translate, m_252781_ mulPose, f_252436_ YP, f_252529_ XP, m_85841_ scale,
 * m_110473_ entityTranslucent, m_110436_ energySwirl, m_171564_ bakeRoot, m_7770_ getCustomName.
 */
final class RenderBlackKirin extends RenderKirin {
    private static final ResourceLocation BODY = new ResourceLocation("ninjatools", "textures/entity/black_kirin.png");
    private static final ResourceLocation FLAMES = new ResourceLocation("narutomod", "textures/black_fireball.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    private final ModelKirinHead model;

    RenderBlackKirin(EntityRendererProvider.Context ctx) {
        super(ctx);
        // Built straight from its layer definition, as ShinobiCraft's renderer does (that layer isn't registered).
        model = new ModelKirinHead(ModelKirinHead.createBodyLayer().m_171564_());
    }

    static boolean black(EntityKirin.EC e) {
        return e.m_7770_() != null && SasukeKirin.BLACK.equals(e.m_7770_().getString());
    }

    @Override
    public void m_7392_(EntityKirin.EC e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!black(e)) {
            super.m_7392_(e, yaw, partial, pose, buffers, light);
            return;
        }
        float age = e.f_19797_ + partial;
        float grown = Math.min(age / e.getWait(), 1.0F);
        float y = -(e.f_19859_ + Mth.m_14177_(e.m_146908_() - e.f_19859_) * partial);
        float x = e.f_19860_ + (e.m_146909_() - e.f_19860_) * partial;
        float scale = e.getEntityScale();
        model.setupAnim(e, 0.0F, 0.0F, age, 0.0F, 0.0F);
        pose.m_85836_();
        pose.m_252880_(0.0F, scale, 0.0F);
        pose.m_252781_(Axis.f_252436_.m_252977_(y));
        pose.m_252781_(Axis.f_252529_.m_252977_(x - 180.0F));
        pose.m_85841_(scale, scale, scale);
        // The body: dark, nearly black, its strokes faint embers.
        model.setGlowPartsVisible(true);
        model.m_7695_(pose, buffers.m_6299_(RenderType.m_110473_(BODY)), FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, grown * 0.95F);
        model.setGlowPartsVisible(false);
        // Black fire licking over it: a slow scrolling swirl of dim purple embers.
        pose.m_85836_();
        pose.m_85841_(1.05F, 1.05F, 1.05F);
        float scroll = age * 0.02F % 1.0F;
        model.m_7695_(pose, buffers.m_6299_(RenderType.m_110436_(FLAMES, scroll, scroll)), FULL_BRIGHT, OverlayTexture.f_118083_,
                0.35F, 0.05F, 0.45F, grown * 0.6F);
        pose.m_85849_();
        // A black haze around it.
        pose.m_85836_();
        pose.m_85841_(1.12F, 1.12F, 1.12F);
        model.m_7695_(pose, buffers.m_6299_(RenderType.m_110473_(BODY)), FULL_BRIGHT, OverlayTexture.f_118083_, 0.0F, 0.0F, 0.0F, grown * 0.35F);
        pose.m_85849_();
        model.setGlowPartsVisible(true);
        pose.m_85849_();
    }
}
