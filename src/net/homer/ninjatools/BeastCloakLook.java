package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.narutomod.item.ItemBijuCloak;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Custom tailed beast cloaks, the parts (the textures are tools/beast_cloaks.py, picked by the patched
 * ItemBijuCloak.getArmorTexture; the patched ModelBijuCloak keeps Kurama's fox ears for Kurama only): each beast's own
 * features on a player wearing its cloak (stage 1 or 2), drawn by the player layer in the cloak's own texture, glowing:
 * 2 Matatabi cat ears, 3 Isobu a shell with coral spikes on the back, 4 Son Goku horns curving back, 5 Kokuo horns
 * sweeping forward and a middle one, 6 Saiken slug eye-stalks, 7 Chomei four beating wings and a beetle horn, 8 Gyuki
 * bull horns. Model units are pixels on the player's head/body (head: y -8 top to 0 neck, front -z; body: y 0..12, back +z).
 *
 * SRG names: m_6168_ getArmorSlots, m_104299_ translateAndRotate, m_104301_ render, f_104200_..f_104205_ x/y/z/x/y/zRot,
 * f_102808_ head, f_102810_ body, m_110473_ entityTranslucent.
 */
final class BeastCloakLook {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/beastcloak");
    private static final int FULL_BRIGHT = 15728880;
    private static final float TEX_W = 64.0F;
    private static final float TEX_H = 32.0F;

    /** A beast's parts: what hangs off the head and off the body (either may be empty). */
    private record Parts(List<ModelPart> head, List<ModelPart> body) {
    }

    private static final Map<Integer, Parts> PARTS = new HashMap<>();

    private BeastCloakLook() {
    }

    /**
     * The cloak a player has on, if it's one of beasts 2-8 at stage 1 or 2 (else null). ShinobiCraft doesn't keep it in
     * an armor slot (the first try looked there and found nothing: no ears, no shell): it's an "on body" item, in the
     * player's inventory, synced to everyone's game by ItemOnBodyTracker (its private slotMap, read by reflection). Your
     * own inventory and the armor slots are checked too.
     */
    static ItemStack cloak(AbstractClientPlayer player) {
        ItemStack found = null;
        try {
            if (slotMap == null) {
                slotMap = net.narutomod.network.ItemOnBodyTracker.class.getDeclaredField("slotMap");
                slotMap.setAccessible(true);
            }
            @SuppressWarnings("unchecked")
            Map<Integer, ItemStack> worn = (Map<Integer, ItemStack>) slotMap.get(net.narutomod.network.ItemOnBodyTracker.getOrCreate(player));
            for (ItemStack s : worn.values()) {
                if (s != null && s.m_41720_() instanceof ItemBijuCloak) {
                    found = s;
                    break;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            // ShinobiCraft's tracker changed: fall back to the inventory.
        }
        if (found == null) {
            for (ItemStack s : player.m_150109_().f_35974_) {
                if (s.m_41720_() instanceof ItemBijuCloak) {
                    found = s;
                    break;
                }
            }
        }
        if (found == null) {
            for (ItemStack s : player.m_6168_()) {
                if (s.m_41720_() instanceof ItemBijuCloak) {
                    found = s;
                    break;
                }
            }
        }
        if (found == null) {
            return null;
        }
        int tails = ItemBijuCloak.getTails(found);
        int level = ItemBijuCloak.getCloakLevel(found);
        return tails >= 2 && tails <= 8 && level >= 1 && level <= 2 ? found : null;
    }

    private static java.lang.reflect.Field slotMap;

    static void draw(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers, ItemStack cloak, float age) {
        int tails = ItemBijuCloak.getTails(cloak);
        int level = ItemBijuCloak.getCloakLevel(cloak);
        Parts parts = PARTS.computeIfAbsent(tails, BeastCloakLook::build);
        animate(tails, parts, age);
        ResourceLocation tex = new ResourceLocation("ninjatools", "textures/cloak/b" + tails + "_l" + level + ".png");
        VertexConsumer out = buffers.m_6299_(RenderType.m_110473_(tex));
        float alpha = level == 1 ? 0.75F : 0.95F;
        attach(model.f_102808_, parts.head, pose, out, alpha);
        if (tails == 2) {
            matatabiEars(model.f_102808_, pose, buffers, age);
        }
        attach(model.f_102810_, parts.body, pose, out, alpha);
    }

    private static void attach(ModelPart on, List<ModelPart> parts, PoseStack pose, VertexConsumer out, float alpha) {
        if (parts.isEmpty()) {
            return;
        }
        pose.m_85836_();
        try {
            on.m_104299_(pose);
            for (ModelPart p : parts) {
                p.m_104306_(pose, out, FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, alpha);
            }
        } finally {
            pose.m_85849_();
        }
    }

    private static final ResourceLocation TWO_TAILS = new ResourceLocation("narutomod", "textures/twotails.png");
    private static final ResourceLocation TWO_TAILS_FLAMES = new ResourceLocation("narutomod", "textures/twotailsflames.png");
    /** Matatabi's ears at this fraction of the beast model's size (the pair is ~16 px wide there: ~11 px on your head). */
    private static final float EAR_SCALE = 0.7F;
    private static ModelPart ears;
    private static ModelPart earsFlamed;
    /** The ears' bounds in the beast model (pixels): centre x, bottom y, centre z. */
    private static float[] earBase;
    private static boolean earsBroken;

    /**
     * Matatabi's own ears, shrunk onto your head: ShinobiCraft's ModelTwoTails "ears" (dark swirl markings, twotails.png)
     * and "ears2" (the blue flame shell, twotailsflames.png scrolling, unlit see-through, like RenderTwoTails' flame layer).
     */
    private static void matatabiEars(ModelPart head, PoseStack pose, MultiBufferSource buffers, float age) {
        if (earsBroken) {
            return;
        }
        try {
            if (ears == null) {
                // By name (a reflection search through the children broke in game, likely Embeddium's changes to ModelPart).
                ModelPart root = net.narutomod.client.model.ModelTwoTails.createBodyLayer().m_171564_();
                ears = root.m_171324_("body").m_171324_("head").m_171324_("ears");
                earsFlamed = root.m_171324_("bodyFlamed").m_171324_("headFlamed").m_171324_("ears2");
                earBase = bounds(ears);
                LOG.info("Matatabi ears ready: base {} {} {}", earBase[0], earBase[1], earBase[2]);
            }
            pose.m_85836_();
            try {
                head.m_104299_(pose);
                pose.m_85837_(0.0D, -8.2D / 16.0D, 0.5D / 16.0D);
                pose.m_85841_(EAR_SCALE, EAR_SCALE, EAR_SCALE);
                pose.m_85837_(-earBase[0] / 16.0D, -earBase[1] / 16.0D, -earBase[2] / 16.0D);
                ears.m_104306_(pose, buffers.m_6299_(RenderType.m_110458_(TWO_TAILS)), FULL_BRIGHT, OverlayTexture.f_118083_,
                        1.0F, 1.0F, 1.0F, 1.0F);
                if (earsFlamed != null) {
                    VertexConsumer flames = net.narutomod.client.renderer.ScrollingTextureConsumer.vScroll(
                            buffers.m_6299_(net.narutomod.client.renderer.UnlitTranslucentType.of(TWO_TAILS_FLAMES)), (age * 0.01F) % 1.0F);
                    earsFlamed.m_104306_(pose, flames, FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 0.9F);
                }
            } finally {
                pose.m_85849_();
            }
        } catch (RuntimeException ex) {
            earsBroken = true;
            LOG.error("Matatabi ears failed", ex);
        }
    }

    /** Centre x, bottom (largest) y, centre z of a part as drawn, in pixels. */
    private static float[] bounds(ModelPart part) {
        float[] mn = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] mx = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        part.m_104301_(new PoseStack(), new VertexConsumer() {
            @Override
            public VertexConsumer m_5483_(double x, double y, double z) {
                float[] v = {(float) x * 16.0F, (float) y * 16.0F, (float) z * 16.0F};
                for (int i = 0; i < 3; i++) {
                    mn[i] = Math.min(mn[i], v[i]);
                    mx[i] = Math.max(mx[i], v[i]);
                }
                return this;
            }

            @Override
            public VertexConsumer m_6122_(int r, int g, int b, int a) {
                return this;
            }

            @Override
            public VertexConsumer m_7421_(float u, float v) {
                return this;
            }

            @Override
            public VertexConsumer m_7122_(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer m_7120_(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer m_5601_(float x, float y, float z) {
                return this;
            }

            @Override
            public void m_5752_() {
            }

            @Override
            public void m_7404_(int r, int g, int b, int a) {
            }

            @Override
            public void m_141991_() {
            }
        }, 0, 0);
        return new float[]{(mn[0] + mx[0]) / 2.0F, mx[1], (mn[2] + mx[2]) / 2.0F};
    }

    /** A little life: ears twitch, eye-stalks sway, wings beat. */
    private static void animate(int tails, Parts parts, float age) {
        switch (tails) {
            case 6 -> {
                float sway = 0.12F * (float) Math.sin(age * 0.12F);
                parts.head.get(0).f_104203_ = 0.35F + sway;
                parts.head.get(1).f_104203_ = 0.35F - sway;
            }
            case 7 -> {
                float beat = 0.35F * (float) Math.sin(age * 0.9F);
                for (int i = 0; i < 4; i++) {
                    ModelPart w = parts.body.get(i);
                    float side = i % 2 == 0 ? 1.0F : -1.0F;
                    w.f_104204_ = side * (-0.5F + beat);
                }
            }
            default -> {
            }
        }
    }

    private static Parts build(int tails) {
        List<ModelPart> head = new ArrayList<>();
        List<ModelPart> body = new ArrayList<>();
        switch (tails) {
            case 2 -> {
                // Matatabi: its own ears from ShinobiCraft's Two-Tails model (matatabiEars), not boxes (the box ears
                // looked like stair-step rabbit ears).
            }
            case 3 -> {
                // Isobu: shell plates on the back, coral spikes.
                // Wider than the body, shoulders to below the waist, domed (the first one was a thin plate the cloak hid).
                body.add(group(new float[][]{{-5.5F, -0.5F, 2.2F, 11, 13, 3}, {-4.5F, 0.5F, 5.2F, 9, 11, 2}, {-3.0F, 2.0F, 7.2F, 6, 7, 1.5F},
                        {-4.0F, 0.0F, 5.0F, 2, 2, 4}, {2.5F, 1.0F, 5.0F, 2, 2, 4}, {-1.0F, 10.0F, 7.0F, 2, 2, 3}, {3.5F, 8.0F, 5.0F, 2, 2, 3.5F},
                        {-5.0F, 7.0F, 5.0F, 2, 2, 3.5F}, {-0.8F, -1.5F, 6.0F, 1.6F, 1.6F, 4}}));
            }
            case 4 -> {
                // Son Goku: horns curving back.
                for (int s = 1; s >= -1; s -= 2) {
                    head.add(chain(s * 2.5F, -7.6F, -1.0F, -0.3F, 0.0F, s * 0.35F,
                            new float[][]{{3.0F, 4.0F, 3.0F, 0, 0}, {2.4F, 4.0F, 2.4F, -0.35F, 0}, {1.6F, 3.5F, 1.6F, -0.4F, 0},
                                    {1.0F, 2.5F, 1.0F, -0.3F, 0}}));
                }
            }
            case 5 -> {
                // Kokuo: two long horns sweeping forward, a short one in the middle.
                for (int s = 1; s >= -1; s -= 2) {
                    head.add(chain(s * 2.0F, -7.6F, -2.0F, 0.5F, 0.0F, s * 0.25F,
                            new float[][]{{3.0F, 4.0F, 3.0F, 0, 0}, {2.4F, 4.0F, 2.4F, 0.15F, 0}, {1.8F, 4.0F, 1.8F, 0.15F, 0},
                                    {1.2F, 3.5F, 1.2F, 0.15F, 0}, {0.7F, 2.5F, 0.7F, 0.1F, 0}}));
                }
                head.add(chain(0.0F, -7.6F, -3.0F, 0.7F, 0.0F, 0.0F, new float[][]{{2.0F, 3.0F, 2.0F, 0, 0}, {1.4F, 3.0F, 1.4F, 0.2F, 0}}));
            }
            case 6 -> {
                // Saiken: eye-stalks with a ball on top.
                for (int s = 1; s >= -1; s -= 2) {
                    ModelPart stalk = chain(s * 2.0F, -7.6F, -2.0F, 0.35F, 0.0F, s * 0.35F, new float[][]{{1.6F, 7.0F, 1.6F, 0, 0}});
                    ModelPart ball = cube(-1.5F, -2.5F, -1.5F, 3, 3, 3);
                    ball.f_104201_ = -7.0F;
                    child(stalk, ball);
                    head.add(stalk);
                }
            }
            case 7 -> {
                // Chomei: four wings off the upper back (beating), a beetle horn.
                for (int i = 0; i < 4; i++) {
                    float side = i % 2 == 0 ? 1.0F : -1.0F;
                    boolean upper = i < 2;
                    ModelPart wing = cube(side > 0 ? 0.0F : -13.0F, -1.5F, 0.0F, 13, upper ? 4 : 3, 0.4F);
                    wing.f_104200_ = side * 1.5F;
                    wing.f_104201_ = upper ? 2.0F : 4.5F;
                    wing.f_104202_ = 2.2F;
                    wing.f_104205_ = side * (upper ? -0.45F : 0.35F);
                    body.add(wing);
                }
                head.add(chain(0.0F, -7.6F, -3.0F, 0.5F, 0.0F, 0.0F, new float[][]{{1.2F, 3.0F, 1.2F, 0, 0}, {0.8F, 2.0F, 0.8F, -0.4F, 0}}));
            }
            case 8 -> {
                // Gyuki: bull horns out to the sides, curving up.
                for (int s = 1; s >= -1; s -= 2) {
                    head.add(chain(s * 4.0F, -6.0F, -1.0F, 0.0F, 0.0F, s * 1.45F,
                            new float[][]{{3.5F, 4.0F, 3.5F, 0, 0}, {2.8F, 4.0F, 2.8F, 0, -s * 0.5F}, {2.0F, 4.0F, 2.0F, 0, -s * 0.5F},
                                    {1.2F, 3.0F, 1.2F, 0, -s * 0.4F}}));
                }
            }
            default -> {
            }
        }
        return new Parts(head, body);
    }

    /**
     * A tapering horn/ear: segments {width, height, depth, extra xRot, extra zRot}, each growing up (-y) from the end of
     * the one before; the first is placed at (x, y, z) with rotations (xr, yr, zr).
     */
    private static ModelPart chain(float x, float y, float z, float xr, float yr, float zr, float[][] segs) {
        ModelPart first = null;
        ModelPart prev = null;
        float prevH = 0.0F;
        for (float[] s : segs) {
            ModelPart p = cube(-s[0] / 2.0F, -s[1], -s[2] / 2.0F, s[0], s[1], s[2]);
            if (prev == null) {
                p.f_104200_ = x;
                p.f_104201_ = y;
                p.f_104202_ = z;
                p.f_104203_ = xr;
                p.f_104204_ = yr;
                p.f_104205_ = zr;
                first = p;
            } else {
                p.f_104201_ = -prevH + 0.3F;
                p.f_104203_ = s[3];
                p.f_104205_ = s[4];
                child(prev, p);
            }
            prev = p;
            prevH = s[1];
        }
        return first;
    }

    /** Several boxes as one part: {x, y, z, w, h, d} each. */
    private static ModelPart group(float[][] boxes) {
        List<ModelPart.Cube> cubes = new ArrayList<>();
        for (float[] b : boxes) {
            cubes.add(new ModelPart.Cube(0, 0, b[0], b[1], b[2], b[3], b[4], b[5], 0.0F, 0.0F, 0.0F, false, TEX_W, TEX_H,
                    EnumSet.allOf(Direction.class)));
        }
        Map<String, ModelPart> kids = new HashMap<>();
        ModelPart part = new ModelPart(cubes, kids);
        KIDS.put(part, kids);
        return part;
    }

    private static ModelPart cube(float x, float y, float z, float w, float h, float d) {
        return group(new float[][]{{x, y, z, w, h, d}});
    }

    /** Each part's children map (ModelPart keeps it private; we made it, so we keep a handle on it). */
    private static final Map<ModelPart, Map<String, ModelPart>> KIDS = new java.util.IdentityHashMap<>();

    private static void child(ModelPart parent, ModelPart kid) {
        Map<String, ModelPart> kids = KIDS.get(parent);
        if (kids != null) {
            kids.put("c" + kids.size(), kid);
        }
    }
}
