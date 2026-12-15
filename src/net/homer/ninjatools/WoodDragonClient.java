package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.model.ModelDragonHead;
import net.narutomod.procedure.ProcedureUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Wood Dragon on screen (WoodDragon; the user's clip: Hashirama's dragon wrapping round Kurama). ShinobiCraft's own
 * dragon model (ModelDragonHead, the Water Dragon's: head with horns, whiskers, mane, jaw; spine segments) with
 * textures/entity/wood_dragon.png (tools/wood_dragon_tex.py: its texture in dark bark), eyes glowing yellow.
 * A long serpent: out of the ground on your side, up and over, down behind them, coiling round their body from the
 * shoulders down, then its neck comes out and the head hangs by theirs, jaws working. The coil tightens on every
 * squeeze, hard on the crush; then it slides back the way it came into the ground.
 * Follows WoodDragon's timeline (RISE, CRUSH_AT, SINK_AT, END).
 *
 * SRG names: m_85836_ pushPose, m_85849_ popPose, m_85837_ translate, m_252781_ mulPose, m_85841_ scale, m_252977_
 * rotationDegrees, f_252436_ YP, f_252529_ XP, m_104227_ setPos, f_104203_ xRot, m_104315_ copyFrom, m_104306_ render,
 * m_171324_ getChild, m_171564_ bakeRoot, m_110458_ entityCutoutNoCull, m_110488_ eyes, m_109541_ getLightColor.
 */
final class WoodDragonClient {
    private static final ResourceLocation TEX = new ResourceLocation("ninjatools", "textures/entity/wood_dragon.png");
    private static ModelDragonHead model;

    private static final class Fx {
        final int target;
        final Vec3 toCaster;
        final long start;
        /** Where they stood: the tail stays in the ground there while it lifts them. */
        Vec3 ground;

        Fx(int target, Vec3 toCaster, long start) {
            this.target = target;
            this.toCaster = toCaster;
            this.start = start;
        }
    }



    private static final List<Fx> FX = new ArrayList<>();

    private WoodDragonClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, WoodDragonClient::onRender);
    }

    static void add(int target, double dx, double dz) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            Vec3 d = new Vec3(dx, 0.0D, dz);
            FX.add(new Fx(target, d.m_82556_() < 1.0E-4D ? new Vec3(0, 0, 1) : d.m_82541_(), mc.f_91073_.m_46467_()));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FX.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FX.clear();
            return;
        }
        if (model == null) {
            model = new ModelDragonHead(ModelDragonHead.createBodyLayer().m_171564_());
        }
        float partial = event.getPartialTick();
        long now = mc.f_91073_.m_46467_();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType body = RenderType.m_110458_(TEX);
        RenderType glow = RenderType.m_110488_(TEX);
        try {
            for (Iterator<Fx> it = FX.iterator(); it.hasNext(); ) {
                Fx f = it.next();
                float age = EffectTime.age(f.start, now, partial);
                if (age > WoodDragon.END || age < -40.0F) {
                    it.remove();
                    continue;
                }
                Entity e = mc.f_91073_.m_6815_(f.target);
                if (e == null) {
                    continue;
                }
                if (f.ground == null) {
                    f.ground = e.m_20318_(partial);
                }
                if (age >= WoodDragon.BURST) {
                    draw(mc, stack, buffers, body, glow, f, e.m_20206_(), e.m_20205_(), age, cam);
                }
            }
        } finally {
            buffers.m_109912_(body);
            buffers.m_109912_(glow);
        }
    }

    private static void draw(Minecraft mc, PoseStack stack, MultiBufferSource buffers, RenderType bodyType, RenderType glowType, Fx f,
                             double H, double W, float age, Vec3 cam) {
        WoodDragonPath path = WoodDragonPath.build(f.ground, H, W, f.toCaster, WoodDragonPath.grip(age));
        double s = path.s;
        double head = path.head(age);
        if (head < 0.5D) {
            return;
        }
        double tail = Math.max(0.0D, head - path.body);
        VertexConsumer vc = buffers.m_6299_(bodyType);
        double spacing = 0.55D * s;
        int seg = 0;
        double tailLen = path.body * 0.22D;
        for (double a = head - spacing * 1.2D; a > tail; a -= spacing, seg++) {
            Vec3 p = path.along(a);
            Vec3 q = path.along(a + 0.4D * s);
            double fromTail = a - (head - path.body);
            double taper = fromTail < tailLen ? 0.4D + 0.6D * Math.max(0.0D, fromTail / tailLen) : 1.0D;
            float sc = (float) (s * taper * (1.0D + 0.06D * Math.sin(seg * 0.9D)));
            int light = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(p.f_82479_, p.f_82480_, p.f_82481_));
            ProcedureUtils.Vec2f rot = ProcedureUtils.getYawPitchFromVec(q.m_82546_(p));
            stack.m_85836_();
            stack.m_85837_(p.f_82479_ - cam.f_82479_, p.f_82480_ - cam.f_82480_, p.f_82481_ - cam.f_82481_);
            stack.m_252781_(Axis.f_252436_.m_252977_(-rot.x));
            stack.m_252781_(Axis.f_252529_.m_252977_(rot.y - 180.0F));
            // A little roll so the bark doesn't line up segment to segment.
            stack.m_252781_(Axis.f_252403_.m_252977_(seg * 37.0F));
            stack.m_85841_(sc, sc, sc);
            model.spine.m_104227_(0.0F, 0.0F, -7.0F);
            model.spine.f_104205_ = 0.0F;
            model.spine.m_104306_(stack, vc, light, OverlayTexture.f_118083_, 0.82F, 0.84F, 0.8F, 1.0F);
            if (seg % 3 == 1 && taper > 0.6D) {
                // The spiky mane down its back.
                ModelPart flair = model.head.m_171324_("flair");
                stack.m_85841_(0.7F, 0.7F, 0.7F);
                stack.m_252781_(Axis.f_252403_.m_252977_(-seg * 37.0F));
                flair.m_104306_(stack, vc, light, OverlayTexture.f_118083_, 0.7F, 0.72F, 0.68F, 1.0F);
            }
            stack.m_85849_();
        }
        // The head.
        Vec3 hp = path.along(head);
        ProcedureUtils.Vec2f rot = ProcedureUtils.getYawPitchFromVec(path.facing(head));
        float hs = (float) path.hs;
        float grip = WoodDragonPath.grip(age);
        int light = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(hp.f_82479_, hp.f_82480_, hp.f_82481_));
        model.setupAnim(0.0F, false);
        // Jaws: shut while it travels, roaring open as it closes on them, biting on every squeeze, wide at the crush.
        float jaw;
        if (age < WoodDragon.BURST + 6) {
            jaw = 0.9F;
        } else if (age < WoodDragon.RISE - 6) {
            jaw = 0.15F;
        } else if (age < WoodDragon.BITE_AT) {
            jaw = 0.25F + 0.9F * grip;
        } else if (age < WoodDragon.FLY_AT - 1) {
            jaw = 1.1F;
        } else if (age < WoodDragon.CRUSH_AT) {
            jaw = 0.45F;
        } else {
            jaw = 0.8F;
        }
        model.jaw.f_104203_ = jaw;
        model.teethLowerJaw.m_104315_(model.jaw);
        stack.m_85836_();
        stack.m_85837_(hp.f_82479_ - cam.f_82479_, hp.f_82480_ - cam.f_82480_, hp.f_82481_ - cam.f_82481_);
        stack.m_252781_(Axis.f_252436_.m_252977_(-rot.x));
        stack.m_252781_(Axis.f_252529_.m_252977_(rot.y - 180.0F));
        stack.m_85841_(hs, hs, hs);
        model.spine.m_104227_(0.0F, 0.0F, 7.0F);
        model.head.m_104306_(stack, vc, light, OverlayTexture.f_118083_, 0.82F, 0.84F, 0.8F, 1.0F);
        model.teeth.m_104306_(stack, vc, light, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
        model.spine.m_104306_(stack, vc, light, OverlayTexture.f_118083_, 0.82F, 0.84F, 0.8F, 1.0F);
        VertexConsumer eyes = buffers.m_6299_(glowType);
        model.eyes.m_104306_(stack, eyes, 15728880, OverlayTexture.f_118083_, 1.0F, 0.85F, 0.2F, 1.0F);
        stack.m_85849_();
    }
}
