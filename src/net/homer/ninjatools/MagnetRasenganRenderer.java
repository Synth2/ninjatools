package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.narutomod.client.renderer.OwnerAttachments;
import net.narutomod.client.renderer.RenderRasengan;
import net.narutomod.entity.EntityRasengan;

/**
 * ShinobiCraft's Rasengan renderer, registered in place of its own: the Magnet Release Rasengan (MagnetRasengan) goes
 * through a buffer that swaps its fixed blue for sand and makes the ball solid, and the Toad Sage's left ball
 * (RasenganForms.TWIN_NAME) is pinned to their hand. Every other Rasengan's ball is the remade one (RasenganLook). Client only.
 *
 * SRG names: m_7392_ render, m_6299_ getBuffer, m_5483_ vertex, m_6122_ color, m_7421_ uv, m_7122_ overlayCoords,
 * m_7120_ uv2, m_5601_ normal, m_5752_ endVertex, m_7404_ defaultColor, m_141991_ unsetDefaultColor, m_7770_ getCustomName.
 */
final class MagnetRasenganRenderer extends RenderRasengan<EntityRasengan.EC> {
    private static final float[] BALL = {0.86F, 0.68F, 0.4F};
    private static final float[] SHELL = {0.7F, 0.52F, 0.28F};

    MagnetRasenganRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void m_7392_(EntityRasengan.EC entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        Component name = entity.m_7770_();
        if (name != null && name.getString().startsWith(RasenganForms.TWIN_NAME)) {
            twin(entity, yaw, partial, pose, buffers, light);
            return;
        }
        if (name == null || !MagnetRasengan.RENDER_NAME.equals(name.getString())) {
            super.m_7392_(entity, yaw, partial, pose, buffers, light);
            return;
        }
        RenderType ballType = getBallRenderType();
        super.m_7392_(entity, yaw, partial, pose,
                type -> new Tinted(buffers.m_6299_(type), type == ballType ? BALL : SHELL, type == ballType), light);
    }

    /**
     * The ball itself: the remade Rasengan (RasenganLook) for all but the Magnet one, which keeps ShinobiCraft's shells
     * (tinted to sand by the buffer above). Placement in the hand and the arm pose stay ShinobiCraft's.
     */
    @Override
    protected void renderModel(EntityRasengan.EC entity, PoseStack pose, MultiBufferSource buffers, float a, float b) {
        Component name = entity.m_7770_();
        if (name != null && MagnetRasengan.RENDER_NAME.equals(name.getString())) {
            super.renderModel(entity, pose, buffers, a, b);
            return;
        }
        RasenganLook.draw(entity, pose, buffers);
    }

    /** The ball's own spot is far from where it's drawn, so being out of view there means nothing. */
    @Override
    public boolean m_5523_(EntityRasengan.EC entity, Frustum frustum, double x, double y, double z) {
        Component name = entity.m_7770_();
        return name != null && name.getString().startsWith(RasenganForms.TWIN_NAME) || super.m_5523_(entity, frustum, x, y, z);
    }

    /** The player a left ball belongs to: ShinobiCraft then draws it in their render pass, with their arms posed. */
    @Override
    public LivingEntity attachmentOwner(EntityRasengan.EC entity) {
        Component name = entity.m_7770_();
        if (name != null && name.getString().startsWith(RasenganForms.TWIN_NAME)
                && entity.m_9236_().m_6815_(Integer.parseInt(name.getString().substring(RasenganForms.TWIN_NAME.length()))) instanceof Player owner) {
            return owner;
        }
        return super.attachmentOwner(entity);
    }

    /** The Toad Sage's left ball: mounted on their posed left arm like ShinobiCraft's own is on the right. */
    private void twin(EntityRasengan.EC entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        LivingEntity owner = attachmentOwner(entity);
        if (OwnerAttachments.defer(entity, owner)) {
            return;
        }
        OwnerAttachments.Context context = OwnerAttachments.context(owner);
        if (context == null) {
            // First person, where your own body isn't drawn: by the hand is near enough.
            Vec3 hand = owner.m_20318_(partial).m_82549_(RasenganForms.leftHandOffset(Mth.m_14189_(partial, owner.f_20884_, owner.f_20883_)));
            Vec3 by = hand.m_82546_(entity.m_20318_(partial)).m_82520_(0.0D, -entity.m_20206_() * 0.5D, 0.0D);
            pose.m_85836_();
            pose.m_85837_(by.f_82479_, by.f_82480_, by.f_82481_);
            super.m_7392_(entity, yaw, partial, pose, buffers, light);
            pose.m_85849_();
            return;
        }
        float scale = entity.getEntityScale();
        pose.m_85836_();
        context.mount(HumanoidArm.LEFT, pose);
        pose.m_85837_(0.0625D, 0.625D + 0.175D * scale, 0.0D);
        pose.m_85841_(scale, scale, scale);
        renderModel(entity, pose, buffers, partial + entity.f_19797_, 1.0F);
        pose.m_85849_();
    }

    /** Passes everything through except the colour. */
    private record Tinted(VertexConsumer out, float[] tint, boolean solid) implements VertexConsumer {
        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            out.m_5483_(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            out.m_6122_((int) (r * tint[0]), (int) (g * tint[1]), (int) (b * tint[2]), solid ? 255 : a);
            return this;
        }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            out.m_7421_(u, v);
            return this;
        }

        @Override
        public VertexConsumer m_7122_(int u, int v) {
            out.m_7122_(u, v);
            return this;
        }

        @Override
        public VertexConsumer m_7120_(int u, int v) {
            out.m_7120_(u, v);
            return this;
        }

        @Override
        public VertexConsumer m_5601_(float x, float y, float z) {
            out.m_5601_(x, y, z);
            return this;
        }

        @Override
        public void m_5752_() {
            out.m_5752_();
        }

        @Override
        public void m_7404_(int r, int g, int b, int a) {
            out.m_7404_(r, g, b, a);
        }

        @Override
        public void m_141991_() {
            out.m_141991_();
        }
    }
}
