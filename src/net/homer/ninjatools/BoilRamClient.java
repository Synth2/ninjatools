package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.narutomod.client.model.ModelFiveTails;
import net.narutomod.client.renderer.ScrollingTextureConsumer;
import net.narutomod.client.renderer.UnlitTranslucentType;
import net.narutomod.entity.EntityFiveTails;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Kokuo's Boil Ram on screen (BoilRam): Kokuo round the caster, ShinobiCraft's own ModelFiveTails in fivetails.png
 * (a little see-through, full bright) with white steam wisps scrolling over it (our wind_streaks.png, ScrollingTextureConsumer
 * like the Two-Tails' flames). It grows in (FORM), gallops (CHARGE: the model's own walk, driven by a stand-in Five-Tails
 * that never joins the world), tosses its horns (TOSS: its own attack swing, attackTime 0..1) and fades (END). Faint in
 * your own first person view. And the steam geysers along the trail: white streaked columns shooting up, then spreading
 * and fading.
 *
 * SRG names: f_102608_ attackTime, m_6973_ setupAnim, m_7695_ renderToBuffer, m_20206_ getBbHeight, m_20318_ getPosition,
 * m_110473_ entityTranslucent, m_6815_ getEntity, m_92176_ getCameraType, m_90612_ isFirstPerson.
 */
final class BoilRamClient {
    private static final ResourceLocation KOKUO = new ResourceLocation("narutomod", "textures/fivetails.png");
    private static final ResourceLocation STEAM = new ResourceLocation("ninjatools", "textures/entity/wind_streaks.png");
    private static final int FULL_BRIGHT = 15728880;
    private static final float GEYSER_H = 14.0F;
    private static final int AROUND = 16;

    private static final class Ram {
        int phase;
        double phaseStart;
        float yaw;
        double end;
    }

    private record Geyser(double x, double y, double z, double start, int life) {
    }

    private static final Map<Integer, Ram> RAMS = new HashMap<>();
    private static final List<Geyser> GEYSERS = new ArrayList<>();
    private static ModelFiveTails<EntityFiveTails.EC> model;
    private static EntityFiveTails.EC standIn;
    private static boolean animBroken;

    private BoilRamClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, BoilRamClient::onRender);
    }

    static void ram(int entity, int phase, float yaw, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        Ram r = RAMS.computeIfAbsent(entity, k -> new Ram());
        r.phase = phase;
        r.phaseStart = now;
        r.yaw = yaw;
        r.end = now + ticks;
    }

    static void geyser(double x, double y, double z, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            GEYSERS.add(new Geyser(x, y, z, mc.f_91073_.m_46467_(), ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || RAMS.isEmpty() && GEYSERS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            RAMS.clear();
            GEYSERS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType body = RenderType.m_110473_(KOKUO);
        RenderType wisps = UnlitTranslucentType.of(STEAM);
        RenderType steam = RenderType.m_110473_(STEAM);
        try {
            for (Iterator<Map.Entry<Integer, Ram>> it = RAMS.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Ram> en = it.next();
                Ram r = en.getValue();
                Entity e = mc.f_91073_.m_6815_(en.getKey());
                if (e == null || now > r.end + 1.0F || now < r.phaseStart - 200.0F) {
                    it.remove();
                    continue;
                }
                boolean firstPerson = e == mc.f_91074_ && mc.f_91066_.m_92176_().m_90612_();
                drawKokuo(mc, stack, buffers, body, wisps, cam, e, r, now, partial, firstPerson);
            }
            for (Iterator<Geyser> it = GEYSERS.iterator(); it.hasNext(); ) {
                Geyser g = it.next();
                float age = EffectTime.age(g.start, now);
                if (age > g.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                stack.m_85836_();
                try {
                    stack.m_85837_(g.x - cam.f_82479_, g.y - cam.f_82480_, g.z - cam.f_82481_);
                    drawGeyser(buffers.m_6299_(steam), stack.m_85850_().m_252922_(), stack.m_85850_().m_252943_(), g, age);
                } finally {
                    stack.m_85849_();
                }
            }
        } finally {
            buffers.m_109912_(body);
            buffers.m_109912_(wisps);
            buffers.m_109912_(steam);
        }
    }

    private static void drawKokuo(Minecraft mc, PoseStack stack, MultiBufferSource.BufferSource buffers, RenderType body, RenderType wisps,
                                  Vec3 cam, Entity e, Ram r, double now, float partial, boolean firstPerson) {
        if (model == null) {
            model = new ModelFiveTails<>(ModelFiveTails.createBodyLayer().m_171564_());
        }
        float age = EffectTime.age(r.phaseStart, now);
        float scale = BoilRam.SCALE;
        float alpha = 0.88F;
        float swing = 0.0F;
        float limb = 0.0F;
        float amount = 0.0F;
        switch (r.phase) {
            case BoilRam.FORM -> {
                float g = Math.min(1.0F, age / BoilRam.FORM_TICKS);
                g = 1.0F - (1.0F - g) * (1.0F - g) * (1.0F - g);
                scale *= g;
                alpha *= Math.min(1.0F, 0.3F + g);
            }
            case BoilRam.CHARGE -> {
                limb = (float) ((now - r.phaseStart) * 0.9D);
                amount = 1.0F;
            }
            case BoilRam.TOSS -> swing = Math.min(1.0F, age / BoilRam.TOSS_TICKS);
            default -> {
                float k = Math.min(1.0F, age / BoilRam.END_TICKS);
                scale *= 1.0F + 0.15F * k;
                alpha *= 1.0F - k;
            }
        }
        if (scale <= 0.01F || alpha <= 0.01F) {
            return;
        }
        if (firstPerson) {
            alpha *= 0.2F;
        }
        pose(mc, limb, amount, EffectTime.age(r.phaseStart, now), swing);
        Vec3 pos = e.m_20318_(partial);
        for (int pass = 0; pass < (firstPerson ? 1 : 2); pass++) {
            float s = pass == 0 ? scale : scale * 1.03F;
            stack.m_85836_();
            try {
                stack.m_85837_(pos.f_82479_ - cam.f_82479_, pos.f_82480_ - cam.f_82480_, pos.f_82481_ - cam.f_82481_);
                stack.m_252781_(new Quaternionf().rotationY((float) Math.toRadians(180.0F - r.yaw)));
                stack.m_85841_(-1.0F, -1.0F, 1.0F);
                stack.m_85841_(s, s, s);
                stack.m_85837_(0.0D, -1.501D, 0.0D);
                if (pass == 0) {
                    model.m_7695_(stack, buffers.m_6299_(body), FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, alpha);
                } else {
                    VertexConsumer out = ScrollingTextureConsumer.vScroll(buffers.m_6299_(wisps), (float) ((now * 0.03D) % 1.0D));
                    model.m_7695_(stack, out, FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, alpha * 0.7F);
                }
            } finally {
                stack.m_85849_();
            }
        }
    }

    /** Poses the model with its own animation (walk from limb/amount, horn swing from `swing`) through a stand-in Five-Tails. */
    private static void pose(Minecraft mc, float limb, float amount, float now, float swing) {
        if (animBroken) {
            return;
        }
        try {
            if (standIn == null || standIn.m_9236_() != mc.f_91073_) {
                standIn = new EntityFiveTails.EC(mc.f_91073_);
            }
            model.f_102608_ = swing;
            // ShinobiCraft divides the walk by half the beast's height: undo that so ours steps at our pace.
            float h = Math.max(0.1F, standIn.m_20206_());
            model.m_6973_(standIn, limb * h / 2.0F, amount, now, 0.0F, 0.0F);
        } catch (Throwable ex) {
            animBroken = true;
        }
    }

    /** A steam geyser: white streaked column shooting up, then spreading out and fading. */
    private static void drawGeyser(VertexConsumer out, Matrix4f pose, Matrix3f normal, Geyser g, float age) {
        float up = Math.min(1.0F, age / 4.0F);
        float k = age / g.life;
        float h = GEYSER_H * (1.0F - (1.0F - up) * (1.0F - up)) * (1.0F + 0.3F * k);
        float r = 1.4F + 2.4F * k;
        float alpha = (1.0F - k) * (1.0F - k) * 0.9F;
        float scroll = -age * 0.12F;
        for (int layer = 0; layer < 2; layer++) {
            float rr = layer == 0 ? r : r * 1.35F;
            float a = layer == 0 ? alpha : alpha * 0.5F;
            float turn = (layer == 0 ? 1.0F : -0.7F) * age * 0.15F;
            int steps = (int) Math.ceil(h / 1.5F);
            for (int i = 0; i < steps; i++) {
                float ya = i * 1.5F;
                float yb = Math.min(h, ya + 1.5F);
                // Wider toward the top, like a plume.
                float ra = rr * (1.0F + ya / h * 0.6F);
                float rb = rr * (1.0F + yb / h * 0.6F);
                for (int j = 0; j < AROUND; j++) {
                    float a0 = turn + (float) (j * Math.PI * 2.0D / AROUND);
                    float a1 = turn + (float) ((j + 1) * Math.PI * 2.0D / AROUND);
                    float u0 = j / (float) AROUND * 2.0F;
                    float u1 = (j + 1) / (float) AROUND * 2.0F;
                    float va = ya / 6.0F + scroll;
                    float vb = yb / 6.0F + scroll;
                    float fa = a * (1.0F - ya / h * 0.7F);
                    float fb = a * (1.0F - yb / h * 0.7F);
                    vertex(out, pose, normal, ra, a0, ya, u0, va, fa);
                    vertex(out, pose, normal, ra, a1, ya, u1, va, fa);
                    vertex(out, pose, normal, rb, a1, yb, u1, vb, fb);
                    vertex(out, pose, normal, rb, a0, yb, u0, vb, fb);
                }
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float rad, float a, float y, float u, float v, float alpha) {
        float cx = (float) Math.cos(a);
        float cz = (float) Math.sin(a);
        out.m_252986_(pose, cx * rad, y, cz * rad).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_)
                .m_85969_(FULL_BRIGHT).m_252939_(normal, cx, 0.0F, cz).m_5752_();
    }
}
