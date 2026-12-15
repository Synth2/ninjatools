package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.model.ModelSevenTails;
import net.narutomod.entity.EntitySevenTails;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Chomei's Scale Dive on screen (ScaleDive): Chomei round the caster, ShinobiCraft's own ModelSevenTails in seventails.png
 * (a little see-through, full bright), wings beating through its own animation (a client stand-in Seven-Tails that's never
 * on the ground). Grows in (FORM), flies (FLY), tips head down for the dive (DIVE), swells and fades (END). Faint in your
 * own first person view.
 *
 * SRG names: m_6973_ setupAnim, m_7695_ renderToBuffer, m_20318_ getPosition, m_110473_ entityTranslucent, m_6815_ getEntity.
 */
final class ScaleDiveClient {
    private static final ResourceLocation CHOMEI = new ResourceLocation("narutomod", "textures/seventails.png");
    private static final float SCALE = 7.0F;
    private static final int FULL_BRIGHT = 15728880;

    private static final class Fly {
        int phase;
        double phaseStart;
        float yaw;
        double end;
    }

    private static final Map<Integer, Fly> FLIES = new HashMap<>();
    private static ModelSevenTails model;
    private static EntitySevenTails.EC standIn;
    private static boolean animBroken;

    private ScaleDiveClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, ScaleDiveClient::onRender);
    }

    static void chomei(int entity, int phase, float yaw, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        Fly f = FLIES.computeIfAbsent(entity, k -> new Fly());
        f.phase = phase;
        f.phaseStart = now;
        f.yaw = yaw;
        f.end = now + ticks;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FLIES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FLIES.clear();
            return;
        }
        if (model == null) {
            model = new ModelSevenTails(ModelSevenTails.createBodyLayer().m_171564_());
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(CHOMEI);
        try {
            for (Iterator<Map.Entry<Integer, Fly>> it = FLIES.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Fly> en = it.next();
                Fly f = en.getValue();
                Entity e = mc.f_91073_.m_6815_(en.getKey());
                if (e == null || now > f.end + 1.0F || now < f.phaseStart - 200.0F) {
                    it.remove();
                    continue;
                }
                boolean firstPerson = e == mc.f_91074_ && mc.f_91066_.m_92176_().m_90612_();
                draw(mc, stack, buffers, type, cam, e, f, now, partial, firstPerson);
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    private static void draw(Minecraft mc, PoseStack stack, MultiBufferSource.BufferSource buffers, RenderType type, Vec3 cam, Entity e, Fly f,
                             double now, float partial, boolean firstPerson) {
        float age = EffectTime.age(f.phaseStart, now);
        float scale = SCALE;
        float alpha = 0.9F;
        float pitch = 0.0F;
        switch (f.phase) {
            case ScaleDive.FORM -> {
                float g = Math.min(1.0F, age / ScaleDive.FORM_TICKS);
                g = 1.0F - (1.0F - g) * (1.0F - g) * (1.0F - g);
                scale *= g;
                alpha *= Math.min(1.0F, 0.3F + g);
            }
            case ScaleDive.DIVE -> pitch = (float) (Math.PI / 2.0D * Math.min(1.0F, age / 3.0F));
            case ScaleDive.END -> {
                float k = Math.min(1.0F, age / ScaleDive.END_TICKS);
                scale *= 1.0F + 0.3F * k;
                alpha *= 1.0F - k;
                pitch = (float) (Math.PI / 2.0D * (1.0F - k));
            }
            default -> {
            }
        }
        if (scale <= 0.01F || alpha <= 0.01F) {
            return;
        }
        if (firstPerson) {
            alpha *= 0.2F;
        }
        pose(mc, EffectTime.age(f.phaseStart, now));
        Vec3 pos = e.m_20318_(partial);
        float centre = 0.65F * scale;
        stack.m_85836_();
        try {
            stack.m_85837_(pos.f_82479_ - cam.f_82479_, pos.f_82480_ - cam.f_82480_, pos.f_82481_ - cam.f_82481_);
            stack.m_252781_(new Quaternionf().rotationY((float) Math.toRadians(180.0F - f.yaw)));
            // Head down for the dive: tipped forward round its middle.
            stack.m_85837_(0.0D, centre, 0.0D);
            stack.m_252781_(new Quaternionf().rotationX(-pitch));
            stack.m_85837_(0.0D, -centre, 0.0D);
            stack.m_85841_(-1.0F, -1.0F, 1.0F);
            stack.m_85841_(scale, scale, scale);
            stack.m_85837_(0.0D, -1.501D, 0.0D);
            model.m_7695_(stack, buffers.m_6299_(type), FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, alpha);
        } finally {
            stack.m_85849_();
        }
    }

    /** Its own animation (wings beating while it's off the ground) through a stand-in Seven-Tails. */
    private static void pose(Minecraft mc, float now) {
        if (animBroken) {
            return;
        }
        try {
            if (standIn == null || standIn.m_9236_() != mc.f_91073_) {
                standIn = new EntitySevenTails.EC(mc.f_91073_);
            }
            model.m_6973_(standIn, 0.0F, 0.0F, now, 0.0F, 0.0F);
        } catch (Throwable ex) {
            animBroken = true;
        }
    }
}
