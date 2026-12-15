package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws EdoCoffin: the Eden Addon's ModelEdoCoffin rebuilt as ModelParts (its texture, edo_coffin.png, 128 x 128 UV):
 * a back, two sides, a floor and a roof, the ends filled with an arched run of boards (ARCH: x, z, y turn), and a lid
 * of the same arched boards hinged at the top (pivot y HEIGHT) that swings up and back. The whole coffin sits HEIGHT
 * lower while sunk and eases up as it rises. Drawn like the original: lifted 2.625, turned to face its yaw, flipped.
 *
 * SRG names: m_7392_ render, m_5478_ getTextureLocation, m_85836_ pushPose, m_85849_ popPose, m_85837_ translate,
 * m_85841_ scale, m_252781_ mulPose, f_252436_ YP, m_252977_ rotationDegrees, m_110452_ entityCutout, m_104301_ render,
 * f_104201_ y, f_104203_ xRot, f_104204_ yRot, m_146908_ getYRot.
 */
final class EdoCoffinRenderer extends EntityRenderer<EdoCoffin> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("ninjatools", "textures/entity/edo_coffin.png");
    private static final float HEIGHT = 42.0F;
    private static final float[][] ARCH = {{-9.5989F, -0.9026F, 0.5285F}, {-6.5874F, -2.3239F, 0.3534F},
            {6.5874F, -2.3239F, -0.3534F}, {9.5989F, -0.9026F, -0.5285F}};
    private final ModelPart coffin;
    private final ModelPart lid;

    EdoCoffinRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        List<ModelPart.Cube> walls = new ArrayList<>();
        walls.add(cube(0, 0, -11.0F, 0.0F, 7.0F, 22, 42, 2, 0.0F, false));
        walls.add(cube(48, 0, -11.0F, 0.0F, -5.0F, 2, 42, 14, 0.0F, false));
        walls.add(cube(48, 0, 9.0F, 0.0F, -5.0F, 2, 42, 14, 0.0F, true));
        walls.add(cube(0, 58, -9.0F, 0.0F, -5.0F, 18, 2, 14, 0.0F, false));
        walls.add(cube(0, 58, -9.0F, 40.0F, -5.0F, 18, 2, 14, 0.0F, true));
        Map<String, ModelPart> parts = new HashMap<>();
        for (float y : new float[] {0.0F, 40.0F}) {
            parts.put("fill" + parts.size(), board(24, 76, 0.0F, y, -5.0F - 3.5F, 0.0F, -5.0F, 0.0F, 0.0F, 10, 2, 5, 0.0F));
            for (float[] a : ARCH) {
                parts.put("fill" + parts.size(), board(0, 76, a[0], y, -5.0F + a[1], a[2], -2.0F, 0.0F, 0.0F, 4, 2, 5, 0.0F));
            }
        }
        Map<String, ModelPart> lidBoards = new HashMap<>();
        lidBoards.put("b" + lidBoards.size(), board(82, 0, 0.0F, 0.0F, -3.5F, 0.0F, -5.0F, -42.0F, -1.0F, 10, 42, 1, 0.05F));
        for (float[] a : ARCH) {
            lidBoards.put("b" + lidBoards.size(), board(106, 0, a[0], 0.0F, a[1], a[2], -2.0F, -42.0F, -1.0F, 4, 42, 1, 0.05F));
        }
        lid = new ModelPart(new ArrayList<>(), lidBoards);
        lid.f_104201_ = HEIGHT;
        lid.f_104202_ = -5.0F;
        parts.put("lid", lid);
        coffin = new ModelPart(walls, parts);
    }

    private static ModelPart.Cube cube(int u, int v, float x, float y, float z, int w, int h, int d, float grow, boolean mirror) {
        return new ModelPart.Cube(u, v, x, y, z, w, h, d, grow, grow, grow, mirror, 128.0F, 128.0F, EnumSet.allOf(Direction.class));
    }

    /** One board on its own pivot (px, py, pz), turned yRot about y; the box at (x, y, z) from it. */
    private static ModelPart board(int u, int v, float px, float py, float pz, float yRot, float x, float y, float z, int w, int h,
                                   int d, float grow) {
        List<ModelPart.Cube> cubes = new ArrayList<>();
        cubes.add(cube(u, v, x, y, z, w, h, d, grow, false));
        ModelPart part = new ModelPart(cubes, new HashMap<>());
        part.f_104200_ = px;
        part.f_104201_ = py;
        part.f_104202_ = pz;
        part.f_104204_ = yRot;
        return part;
    }

    private static float ease(float f) {
        return f * f * (3.0F - 2.0F * f);
    }

    @Override
    public void m_7392_(EdoCoffin coffinEntity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        coffin.f_104201_ = HEIGHT * (1.0F - ease(coffinEntity.rise(partial)));
        float angle = (float) (Math.PI / 2.0D) * coffinEntity.lid(partial);
        lid.f_104203_ = angle;
        lid.f_104201_ = HEIGHT - 4.5F * (float) Math.sin(angle);
        pose.m_85836_();
        pose.m_85837_(0.0D, 2.625D, 0.0D);
        pose.m_252781_(Axis.f_252436_.m_252977_(180.0F - coffinEntity.m_146908_()));
        pose.m_85841_(-1.0F, -1.0F, 1.0F);
        coffin.m_104301_(pose, buffers.m_6299_(RenderType.m_110452_(TEXTURE)), light, OverlayTexture.f_118083_);
        pose.m_85849_();
        super.m_7392_(coffinEntity, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation m_5478_(EdoCoffin coffinEntity) {
        return TEXTURE;
    }
}
