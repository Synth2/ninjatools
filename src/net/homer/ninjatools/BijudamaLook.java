package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.narutomod.entity.EntityTailBeastBall;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * ShinobiCraft's Tailed Beast Bombs (EntityTailBeastBall and EntitySmallBijudama, from players, Kurama and every beast)
 * drawn in the look the user liked on the Ultra-Big Ball Rasengan's orbiting bombs (UltraBallClient, 2026-11-06):
 * a near-black ball with a deep purple tint, a violet-white rim and a soft violet halo, plus violet streaks behind it
 * when it flies. Size = the entity's own box (ShinobiCraft scales it as the bomb grows). While its shooter builds it up
 * in first person it's faint, as ShinobiCraft's own renderer does, so it doesn't blind you.
 *
 * SRG names: m_7392_ render, m_5478_ getTextureLocation, m_20205_ getBbWidth, m_20206_ getBbHeight, m_20185_ getX,
 * f_19790_ xo, m_90583_ getPosition, m_90592_ getEntity, f_114358_ camera, m_92176_ getCameraType, m_85836_ pushPose,
 * m_85837_ translate, m_85849_ popPose, m_85850_ last, m_252922_ pose, m_269166_ debugQuads, m_110502_ lightning,
 * m_20184_ getDeltaMovement.
 */
final class BijudamaLook extends EntityRenderer<Entity> {
    private static final ResourceLocation NONE = new ResourceLocation("ninjatools", "textures/entity/none.png");

    BijudamaLook(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation m_5478_(Entity e) {
        return NONE;
    }

    @Override
    public void m_7392_(Entity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float r = Math.max(0.05F, e.m_20205_() * 0.5F);
        float alpha = 1.0F;
        Minecraft mc = Minecraft.m_91087_();
        if (e instanceof EntityTailBeastBall ball && ball.isBuildingUp() && ball.getShooter() != null
                && ball.getShooter().equals(this.f_114476_.f_114358_.m_90592_()) && mc.f_91066_.m_92176_() == CameraType.FIRST_PERSON) {
            alpha = 0.2F;
        }
        // Into camera-relative space (the camera at the origin), where the shared drawing helpers work.
        Vec3 cam = this.f_114476_.f_114358_.m_90583_();
        double x = e.f_19790_ + (e.m_20185_() - e.f_19790_) * partial;
        double y = e.f_19791_ + (e.m_20186_() - e.f_19791_) * partial;
        double z = e.f_19792_ + (e.m_20189_() - e.f_19792_) * partial;
        Vector3f off = new Vector3f((float) (x - cam.f_82479_), (float) (y - cam.f_82480_), (float) (z - cam.f_82481_));
        pose.m_85836_();
        pose.m_85837_(-off.x, -off.y, -off.z);
        Matrix4f m = pose.m_85850_().m_252922_();
        Vector3f c = new Vector3f(off).add(0.0F, e.m_20206_() * 0.5F, 0.0F);
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        ParentChildClient.globe(body, m, c, r, 0.04F, 0.0F, 0.07F, 0.92F * alpha);
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        Vector3f view = new Vector3f(c).negate();
        if (view.lengthSquared() > 1.0E-6F) {
            view.normalize();
            ParentChildClient.band(glow, m, c, view, r * 0.9F, r * 1.08F, 0.85F, 0.6F, 1.0F, 0.0F, 0.9F * alpha);
            ParentChildClient.band(glow, m, c, view, r * 1.08F, r * 1.9F, 0.6F, 0.25F, 0.95F, 0.45F * alpha, 0.0F);
        }
        Vec3 v = e.m_20184_();
        if (v.m_82556_() > 0.04D) {
            Vector3f vel = new Vector3f((float) v.f_82479_, (float) v.f_82480_, (float) v.f_82481_);
            ParentChildClient.streaks(glow, m, c, r, vel, e.f_19797_ + partial);
        }
        pose.m_85849_();
        super.m_7392_(e, yaw, partial, pose, buffers, light);
    }
}
