package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Flow's aura on screen: the user's reference aura (textures/entity/flow_aura.png, tools/flow_aura.py) as a glowing
 * sprite that always faces the camera, drawn additive: a full one just behind the player (their body stays in front of
 * it) and a faint one just in front, flickering, pulsing and flipping side to side. The server says who is in flow
 * (NinjaNet.FlowAura) and spawns the rising sparkles.
 *
 * SRG names: m_110488_ RenderType.eyes, m_109153_ getMainCamera, m_90583_ Camera.getPosition, m_253208_
 * cameraOrientation, m_91290_ getEntityRenderDispatcher, f_91063_ gameRenderer, m_20318_ getPosition(partial),
 * m_252781_ mulPose, m_85836_ pushPose, m_85849_ popPose, m_85837_ translate, m_85850_ last, m_252922_ pose,
 * m_252943_ normal, m_252986_ vertex, m_85950_ color, m_7421_ uv, m_86008_ overlayCoords, m_85969_ uv2, m_252939_
 * normal, m_5752_ endVertex.
 */
final class FlowClient {
    private static final ResourceLocation TEX = new ResourceLocation("ninjatools", "textures/entity/flow_aura.png");
    private static final int FULL_BRIGHT = 0xF000F0;
    /** Half width and half height of the sprite, in blocks; its centre sits this high on the body. */
    private static final float HALF_W = 0.72F;
    private static final float HALF_H = 1.38F;
    private static final double CENTRE = 0.95D;
    /** How far behind / in front of the player the two sprites sit, toward or away from the camera. */
    private static final double DEPTH = 0.4D;
    /** entity id -> {ticks left, ticks shown}. */
    private static final Map<Integer, int[]> ACTIVE = new HashMap<>();

    private FlowClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, RenderPlayerEvent.Post.class, FlowClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(FlowClient::onClientTick);
    }

    /** From the server: ticks 0 takes it off. */
    static void set(int entity, int ticks) {
        if (ticks <= 0) {
            ACTIVE.remove(entity);
        } else {
            int[] a = ACTIVE.get(entity);
            if (a == null) {
                ACTIVE.put(entity, new int[]{ticks, 0});
            } else {
                a[0] = ticks;
            }
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
            return;
        }
        if (Minecraft.m_91087_().f_91073_ == null) {
            ACTIVE.clear();
            return;
        }
        Iterator<Map.Entry<Integer, int[]>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            int[] a = it.next().getValue();
            if (a[0] <= 1) {
                it.remove();
            } else {
                a[0]--;
                a[1]++;
            }
        }
    }

    private static void onRender(RenderPlayerEvent.Post event) {
        Player player = event.getEntity();
        int[] a = ACTIVE.get(player.m_19879_());
        if (a == null) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        float partial = event.getPartialTick();
        float age = player.f_19797_ + partial;
        // Fades in over its first 8 ticks, out over its last second; flickers a little all the time.
        float fade = Math.min(1.0F, Math.min((a[1] + partial) / 8.0F, a[0] / 20.0F));
        float flicker = 0.85F + 0.1F * (float) Math.sin(age * 0.5F) + 0.05F * (float) Math.sin(age * 1.9F);
        float pulse = 1.0F + 0.03F * (float) Math.sin(age * 0.7F);
        boolean flip = ((int) age / 3) % 2 == 1;

        Vec3 cam = mc.f_91063_.m_109153_().m_90583_();
        Vec3 centre = player.m_20318_(partial).m_82520_(0.0D, CENTRE, 0.0D);
        Vec3 away = centre.m_82546_(cam);
        away = away.m_82556_() < 1.0E-4D ? Vec3.f_82478_ : away.m_82541_();

        PoseStack pose = event.getPoseStack();
        VertexConsumer out = event.getMultiBufferSource().m_6299_(RenderType.m_110488_(TEX));
        sprite(pose, out, mc, away.m_82490_(DEPTH), fade * flicker, pulse, flip);
        sprite(pose, out, mc, away.m_82490_(-DEPTH), fade * flicker * 0.14F, pulse, !flip);
    }

    /** One camera-facing sprite at the body's centre, shifted by offset (world space), at this brightness. */
    private static void sprite(PoseStack pose, VertexConsumer out, Minecraft mc, Vec3 offset, float bright, float pulse, boolean flip) {
        pose.m_85836_();
        pose.m_85837_(offset.f_82479_, CENTRE + offset.f_82480_, offset.f_82481_);
        pose.m_252781_(mc.m_91290_().m_253208_());
        Matrix4f m = pose.m_85850_().m_252922_();
        Matrix3f n = pose.m_85850_().m_252943_();
        float w = HALF_W * pulse;
        float h = HALF_H * (2.0F - pulse);
        float u0 = flip ? 1.0F : 0.0F;
        float u1 = flip ? 0.0F : 1.0F;
        // Same corner order as a particle, so it faces the camera.
        vertex(out, m, n, -w, -h, u1, 1.0F, bright);
        vertex(out, m, n, -w, h, u1, 0.0F, bright);
        vertex(out, m, n, w, h, u0, 0.0F, bright);
        vertex(out, m, n, w, -h, u0, 1.0F, bright);
        pose.m_85849_();
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Matrix3f n, float x, float y, float u, float v, float bright) {
        out.m_252986_(m, x, y, 0.0F).m_85950_(bright, bright, bright, 1.0F).m_7421_(u, v)
                .m_86008_(OverlayTexture.f_118083_).m_85969_(FULL_BRIGHT).m_252939_(n, 0.0F, 1.0F, 0.0F).m_5752_();
    }
}
