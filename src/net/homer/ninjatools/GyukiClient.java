package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.model.ModelEightTails;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Gyuki's Tentacle Bomb on screen (Gyuki): Gyuki's own tentacles, the tail chains of ShinobiCraft's ModelEightTails
 * (Tail{i}_0..7, 8 segments of 7 pixels, thinning to the tip) in its eighttails.png, Gyuki.SCALE times size, rising out of
 * the ground (client heightmap MOTION_BLOCKING: the clients don't keep MOTION_BLOCKING_NO_LEAVES, it reads as the
 * bottom of the world, which made them black) in a ring round the target and bending toward the middle by Gyuki.theta (spread evenly along the chain, a
 * little wriggle on top), sunk by Gyuki.sink. Lit by the world where each one stands.
 *
 * SRG names: m_171564_ bakeRoot, f_104200_/f_104201_/f_104202_ x/y/z, f_104203_/f_104204_/f_104205_ x/y/zRot,
 * m_104306_ ModelPart.render, m_110458_ entityCutoutNoCull, m_109541_ getLightColor, m_6924_ getHeight,
 * m_85836_ pushPose, m_85849_ popPose, m_85837_ translate, m_85841_ scale, m_252781_ mulPose.
 */
final class GyukiClient {
    private static final ResourceLocation TEXTURE = new ResourceLocation("narutomod", "textures/eighttails.png");

    /** single: NaN = the Ultimate's ring of 8; else one tentacle (Gyuki's grab, BeastGrab) whose base is at that angle. */
    private record Ult(double x, double y, double z, long start, int life, float single) {
    }

    private static final List<Ult> ULTS = new ArrayList<>();
    private static ModelEightTails model;
    private static ModelPart[][] tails;

    private GyukiClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, GyukiClient::onRender);
    }

    static void add(double x, double y, double z, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            ULTS.add(new Ult(x, y, z, mc.f_91073_.m_46467_(), ticks, Float.NaN));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ULTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            ULTS.clear();
            return;
        }
        if (model == null) {
            model = new ModelEightTails(ModelEightTails.createBodyLayer().m_171564_());
            try {
                Field f = ModelEightTails.class.getDeclaredField("tail");
                f.setAccessible(true);
                tails = (ModelPart[][]) f.get(model);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                tails = null;
            }
        }
        if (tails == null) {
            ULTS.clear();
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110458_(TEXTURE);
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        try {
            for (Iterator<Ult> it = ULTS.iterator(); it.hasNext(); ) {
                Ult u = it.next();
                float age = EffectTime.age(u.start, now);
                if (age > u.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                for (int k = 0; k < (Float.isNaN(u.single) ? Gyuki.TENTACLES : 1); k++) {
                    double sink = Gyuki.sink(age, k);
                    if (sink >= 1.0D) {
                        continue;
                    }
                    tentacle(mc, stack, buffers.m_6299_(type), cam, u, k, age, sink);
                }
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    static void addSingle(double x, double y, double z, float angle, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            ULTS.add(new Ult(x, y, z, mc.f_91073_.m_46467_(), ticks, angle));
        }
    }

    private static void tentacle(Minecraft mc, PoseStack stack, VertexConsumer out, Vec3 cam, Ult u, int k, float age, double sink) {
        ModelPart[] chain = tails[k % tails.length];
        double a = Float.isNaN(u.single) ? k * Math.PI * 2.0D / Gyuki.TENTACLES : u.single;
        double dx = Math.cos(a);
        double dz = Math.sin(a);
        double bx = u.x + dx * Gyuki.RING;
        double bz = u.z + dz * Gyuki.RING;
        int ground = mc.f_91073_.m_6924_(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(bx), (int) Math.floor(bz));
        double by = ground - sink * Gyuki.LENGTH - 0.5D;
        // Bend evenly along the chain, plus a wriggle.
        float theta = (float) Gyuki.theta(age);
        for (int j = 0; j < chain.length; j++) {
            ModelPart part = chain[j];
            float wriggle = 0.07F * (float) Math.sin(age * 0.35F + j * 0.9F + k * 1.7F);
            part.f_104203_ = (j == 0 ? theta / 16.0F : theta / 8.0F) + wriggle;
            part.f_104204_ = 0.0F;
            part.f_104205_ = 0.05F * (float) Math.sin(age * 0.25F + j * 0.7F + k);
            if (j == 0) {
                part.f_104200_ = 0.0F;
                part.f_104201_ = 0.0F;
                part.f_104202_ = 0.0F;
            }
        }
        int light = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(bx, ground + 1.0D, bz));
        stack.m_85836_();
        try {
            stack.m_85837_(bx - cam.f_82479_, by - cam.f_82480_, bz - cam.f_82481_);
            // Turned over (the model's chain grows down) by a rotation, not a flipped scale, so its shading stays right;
            // it then bends toward its +z: turn that toward the middle.
            stack.m_252781_(new Quaternionf().rotationY((float) Math.atan2(-dx, -dz)));
            stack.m_252781_(new Quaternionf().rotationX((float) Math.PI));
            stack.m_85841_(Gyuki.SCALE, Gyuki.SCALE, Gyuki.SCALE);
            chain[0].m_104306_(stack, out, light, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
        } finally {
            stack.m_85849_();
        }
    }
}
