package net.homer.ninjatools;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client only: afterimages, see-through copies of a player left where they just were, fading out. The server asks for
 * one (NinjaNet.Afterimage) halfway through each Hidden Lotus strike, to show once the player flickers away.
 *
 * The copy is the player drawn by its real renderer (outfit, armor, held item, and ShinobiCraft's punch/kick animation,
 * which it only applies between RenderLivingEvent.Pre and Post), recorded instead of drawn: every entity-format quad
 * goes into a list per render type. Each frame those quads are replayed at the copy's spot with the same textures and
 * shaders, tinted and faded through the shader color. A depth-only pass first means only the front-most surface shows,
 * so the skin doesn't show through the outfit.
 *
 * SRG names: m_91087_ getInstance, f_91073_ level, m_6815_ getEntity, m_91290_ getEntityRenderDispatcher,
 * m_114382_ getRenderer, m_7392_ EntityRenderer.render, m_91296_ getFrameTime, m_146908_ getYRot, m_46467_ getGameTime,
 * m_110508_ RenderType.format, m_173186_ mode, f_85812_ DefaultVertexFormat.NEW_ENTITY, m_110185_/m_110188_
 * setup/clearRenderState, m_6299_ getBuffer, m_109912_ endBatch, m_91269_ renderBuffers, m_110104_ bufferSource,
 * m_90583_ Camera.getPosition, m_85836_/m_85849_ push/popPose, m_85837_ translate, m_85850_ last, m_252922_ pose,
 * m_252943_ normal, f_173040_ FULL_BRIGHT; VertexConsumer: m_5483_ vertex, m_6122_ color, m_7421_ uv, m_7122_
 * overlayCoords, m_7120_ uv2, m_5601_ normal, m_5752_ endVertex, m_7404_ defaultColor, m_141991_ unsetDefaultColor,
 * m_5954_ vertex (all at once).
 */
final class Afterimages {
    private static final int GHOST_TICKS = 16;
    private static final float GHOST_ALPHA = 0.55F;
    /** The Yellow Flash copies stay up through a whole Celestial Air Slice. */
    private static final int YELLOW_TICKS = 44;
    private static final int SMEAR_TICKS = 9;
    private static final int MAX_GHOSTS = 32;
    /** Floats per recorded vertex: position, color, uv, overlay and light (int bits), normal. */
    private static final int STRIDE = 14;

    /** One render type's worth of a copy: a depth-only pass, the see-through color pass, and the vertices. */
    private record Batch(RenderType depth, RenderType color, float[] vertices) {
    }

    private static final class Ghost {
        final Vec3 pos;
        final long showAt;
        final List<Batch> batches = new ArrayList<>();
        /** Read by the color pass's render state, set each frame before drawing. */
        float alpha;
        /** A super's deep blue copy. */
        boolean blue;
        /** Minato's Yellow Flash: a golden copy that lingers (Celestial Air Slice). */
        boolean yellow;
        /** The Body Flicker: a dark copy smearing into vertical streaks as it fades (the user's Shisui gif). */
        boolean smear;

        Ghost(Vec3 pos, long showAt) {
            this.pos = pos;
            this.showAt = showAt;
        }
    }

    private static final List<Ghost> GHOSTS = new ArrayList<>();

    private Afterimages() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, Afterimages::onRenderLevel);
    }

    /** Records this player as it looks right now, to show at (x, y, z) in delay ticks. */
    static void add(int entityId, double x, double y, double z, int delay) {
        add(entityId, x, y, z, delay, false);
    }

    static void add(int entityId, double x, double y, double z, int delay, boolean blue) {
        add(entityId, x, y, z, delay, blue, false);
    }

    static void add(int entityId, double x, double y, double z, int delay, boolean blue, boolean yellow) {
        add(entityId, x, y, z, delay, blue, yellow, false);
    }

    static void add(int entityId, double x, double y, double z, int delay, boolean blue, boolean yellow, boolean smear) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null || !(mc.f_91073_.m_6815_(entityId) instanceof AbstractClientPlayer player)) {
            return;
        }
        Map<RenderType, Recorder> recorded = new LinkedHashMap<>();
        // Only entity-format quads (model, armor, items); name tag text, glints and the like are dropped.
        MultiBufferSource source = type -> type.m_110508_() == DefaultVertexFormat.f_85812_ && type.m_173186_() == VertexFormat.Mode.QUADS
                ? recorded.computeIfAbsent(type, t -> new Recorder()) : Recorder.IGNORE;
        try {
            EntityRenderer<? super AbstractClientPlayer> renderer = mc.m_91290_().m_114382_(player);
            renderer.m_7392_(player, player.m_146908_(), mc.m_91296_(), new PoseStack(), source, LightTexture.f_173040_);
        } catch (RuntimeException ex) {
            // Some renderer failed outside a normal frame: no afterimage this time.
            return;
        }
        Ghost ghost = new Ghost(new Vec3(x, y, z), mc.f_91073_.m_46467_() + delay);
        ghost.blue = blue;
        ghost.yellow = yellow;
        ghost.smear = smear;
        for (Map.Entry<RenderType, Recorder> e : recorded.entrySet()) {
            Recorder r = e.getValue();
            if (r.size > 0) {
                ghost.batches.add(new Batch(depthOnly(e.getKey()), seeThrough(e.getKey(), ghost), Arrays.copyOf(r.data, r.size)));
            }
        }
        if (ghost.batches.isEmpty()) {
            return;
        }
        if (GHOSTS.size() >= MAX_GHOSTS) {
            GHOSTS.remove(0);
        }
        GHOSTS.add(ghost);
    }

    /** Fills the depth buffer with the copy's shape without drawing any color. */
    private static RenderType depthOnly(RenderType original) {
        return new RenderType("ninjatools_afterimage_depth", original.m_110508_(), original.m_173186_(), 256, false, false,
                () -> {
                    original.m_110185_();
                    RenderSystem.colorMask(false, false, false, false);
                },
                () -> {
                    RenderSystem.colorMask(true, true, true, true);
                    original.m_110188_();
                }) {
        };
    }

    /** The original texture and shader, blended at the ghost's alpha and tinted a little blue. */
    private static RenderType seeThrough(RenderType original, Ghost ghost) {
        return new RenderType("ninjatools_afterimage", original.m_110508_(), original.m_173186_(), 256, false, false,
                () -> {
                    original.m_110185_();
                    RenderSystem.enableBlend();
                    RenderSystem.defaultBlendFunc();
                    if (ghost.smear) {
                        RenderSystem.setShaderColor(0.85F, 0.85F, 0.85F, ghost.alpha);
                    } else if (ghost.yellow) {
                        RenderSystem.setShaderColor(1.0F, 0.82F, 0.25F, ghost.alpha);
                    } else if (ghost.blue) {
                        RenderSystem.setShaderColor(0.25F, 0.4F, 1.0F, ghost.alpha);
                    } else {
                        RenderSystem.setShaderColor(0.8F, 0.9F, 1.0F, ghost.alpha);
                    }
                },
                () -> {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                    original.m_110188_();
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                }) {
        };
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || GHOSTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            GHOSTS.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Iterator<Ghost> it = GHOSTS.iterator();
        while (it.hasNext()) {
            Ghost g = it.next();
            float age = EffectTime.age(g.showAt, now, event.getPartialTick());
            // Gone, or left over from another world (a different clock).
            int life = g.yellow ? YELLOW_TICKS : g.smear ? SMEAR_TICKS : GHOST_TICKS;
            if (age >= life || age < -40.0F) {
                it.remove();
                continue;
            }
            if (age < 0.0F) {
                continue;
            }
            if (g.smear) {
                smear(g, age / life, stack, buffers, cam);
                continue;
            }
            g.alpha = g.yellow ? 0.7F * Math.min(1.0F, (life - age) / 10.0F) : GHOST_ALPHA * (1.0F - age / GHOST_TICKS);
            stack.m_85836_();
            try {
                stack.m_85837_(g.pos.f_82479_ - cam.f_82479_, g.pos.f_82480_ - cam.f_82480_, g.pos.f_82481_ - cam.f_82481_);
                Matrix4f pose = stack.m_85850_().m_252922_();
                Matrix3f normal = stack.m_85850_().m_252943_();
                for (Batch b : g.batches) {
                    replay(buffers, b.depth(), b.vertices(), pose, normal);
                }
                for (Batch b : g.batches) {
                    replay(buffers, b.color(), b.vertices(), pose, normal);
                }
            } catch (RuntimeException ex) {
                // Never let a copy break the frame: drop it.
                it.remove();
            } finally {
                stack.m_85849_();
            }
        }
    }

    /** Several copies, pulled up and down and stretched more as it fades: the body smearing into vertical lines. */
    private static void smear(Ghost g, float k, PoseStack stack, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        float spread = 0.3F + k * 1.6F;
        for (int i = -3; i <= 3; i++) {
            g.alpha = 0.7F * (1.0F - k) / (1.0F + Math.abs(i) * 0.5F);
            stack.m_85836_();
            try {
                stack.m_85837_(g.pos.f_82479_ - cam.f_82479_, g.pos.f_82480_ - cam.f_82480_ + i * 0.11F * spread, g.pos.f_82481_ - cam.f_82481_);
                float sx = 1.0F - k * 0.35F;
                stack.m_85841_(sx, 1.0F + Math.abs(i) * 0.07F * spread, sx);
                Matrix4f pose = stack.m_85850_().m_252922_();
                Matrix3f normal = stack.m_85850_().m_252943_();
                for (Batch b : g.batches) {
                    replay(buffers, b.color(), b.vertices(), pose, normal);
                }
            } finally {
                stack.m_85849_();
            }
        }
    }

    private static void replay(MultiBufferSource.BufferSource buffers, RenderType type, float[] v, Matrix4f pose, Matrix3f normal) {
        VertexConsumer out = buffers.m_6299_(type);
        Vector4f p = new Vector4f();
        Vector3f n = new Vector3f();
        for (int i = 0; i < v.length; i += STRIDE) {
            pose.transform(p.set(v[i], v[i + 1], v[i + 2], 1.0F));
            normal.transform(n.set(v[i + 11], v[i + 12], v[i + 13]));
            out.m_5954_(p.x(), p.y(), p.z(), v[i + 3], v[i + 4], v[i + 5], v[i + 6], v[i + 7], v[i + 8],
                    Float.floatToRawIntBits(v[i + 9]), Float.floatToRawIntBits(v[i + 10]), n.x(), n.y(), n.z());
        }
        buffers.m_109912_(type);
    }

    /** Collects the vertices drawn into one render type. */
    private static class Recorder implements VertexConsumer {
        /** Takes and drops everything (render types we don't copy). */
        static final Recorder IGNORE = new Recorder() {
            @Override
            public void m_5752_() {
            }
        };

        float[] data = new float[STRIDE * 64];
        int size;
        private final float[] vertex = new float[STRIDE];
        private boolean defaultColor;
        private final float[] fixedColor = new float[4];

        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            vertex[0] = (float) x;
            vertex[1] = (float) y;
            vertex[2] = (float) z;
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            vertex[3] = r / 255.0F;
            vertex[4] = g / 255.0F;
            vertex[5] = b / 255.0F;
            vertex[6] = a / 255.0F;
            return this;
        }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            vertex[7] = u;
            vertex[8] = v;
            return this;
        }

        @Override
        public VertexConsumer m_7122_(int u, int v) {
            vertex[9] = Float.intBitsToFloat(u & 0xFFFF | (v & 0xFFFF) << 16);
            return this;
        }

        @Override
        public VertexConsumer m_7120_(int u, int v) {
            vertex[10] = Float.intBitsToFloat(u & 0xFFFF | (v & 0xFFFF) << 16);
            return this;
        }

        @Override
        public VertexConsumer m_5601_(float x, float y, float z) {
            vertex[11] = x;
            vertex[12] = y;
            vertex[13] = z;
            return this;
        }

        @Override
        public void m_5752_() {
            if (defaultColor) {
                System.arraycopy(fixedColor, 0, vertex, 3, 4);
            }
            if (size + STRIDE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            System.arraycopy(vertex, 0, data, size, STRIDE);
            size += STRIDE;
        }

        @Override
        public void m_7404_(int r, int g, int b, int a) {
            defaultColor = true;
            fixedColor[0] = r / 255.0F;
            fixedColor[1] = g / 255.0F;
            fixedColor[2] = b / 255.0F;
            fixedColor[3] = a / 255.0F;
        }

        @Override
        public void m_141991_() {
            defaultColor = false;
        }
    }
}
