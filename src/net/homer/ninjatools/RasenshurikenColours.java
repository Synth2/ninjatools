package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.narutomod.client.renderer.RenderRasenshuriken;
import net.narutomod.entity.EntityRasenshuriken;

import java.lang.reflect.Field;

/**
 * ShinobiCraft's Rasenshuriken renderer, registered for its Rasenshuriken in place of its own, drawing the Lava and
 * Magnet Release Rasenshurikens (told apart by their ball colour, LavaShuriken.BALL_COLOUR / MagnetShuriken.BALL_COLOUR)
 * in the Naruto Expansion addon's colours: ShinobiCraft's model draws straight away with one fixed texture
 * (narutomod:textures/rasenshuriken.png), so for just that draw its texture object points at ours
 * (textures/entity/{lava,magnet}_rasenshuriken.png from tools/rasenshuriken_colours.py). Every other Rasenshuriken is
 * drawn exactly as ShinobiCraft draws it. Client only.
 *
 * SRG names: m_7392_ render, m_91097_ getTextureManager, m_118506_ getTexture, m_117963_ getId, f_117950_ id.
 */
final class RasenshurikenColours extends RenderRasenshuriken {
    private static final ResourceLocation SC_TEXTURE = new ResourceLocation("narutomod", "textures/rasenshuriken.png");
    private static final ResourceLocation LAVA = new ResourceLocation("ninjatools", "textures/entity/lava_rasenshuriken.png");
    private static final ResourceLocation MAGNET = new ResourceLocation("ninjatools", "textures/entity/magnet_rasenshuriken.png");
    private static Field id;

    RasenshurikenColours(EntityRendererProvider.Context context) {
        super(context);
    }

    /**
     * ShinobiCraft's model draws through a GPU display list that ignores the buffer it is given, so for the balls we draw
     * ourselves its draw is skipped here (it showed as a solid ball in the ball's colour, opaque for Lava).
     */
    @Override
    protected void renderModel(EntityRasenshuriken.EC entity, PoseStack pose, MultiBufferSource buffers, float age, float alpha) {
        if (RegularShurikenLook.eligible(entity)) {
            return;
        }
        super.renderModel(entity, pose, buffers, age, alpha);
    }

    @Override
    public void m_7392_(EntityRasenshuriken.EC entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (RegularShurikenLook.eligible(entity)) {
            if (!entity.isLaunched() && entity.getImpactTicks() == 0 && entity.m_19749_() instanceof net.minecraft.world.entity.player.Player) {
                // ShinobiCraft's renderer is what measures the hand and sends it to the server; run it into the void.
                super.m_7392_(entity, yaw, partial, pose, RegularShurikenLook.VOID, light);
            }
            RegularShurikenLook.draw(entity, partial);
            return;
        }
        int colour = entity.getBallColor();
        ResourceLocation ours = colour == LavaShuriken.BALL_COLOUR ? LAVA : colour == MagnetShuriken.BALL_COLOUR ? MAGNET : null;
        if (ours == null) {
            super.m_7392_(entity, yaw, partial, pose, buffers, light);
            return;
        }
        TextureManager textures = Minecraft.m_91087_().m_91097_();
        AbstractTexture sc = textures.m_118506_(SC_TEXTURE);
        int own = textures.m_118506_(ours).m_117963_();
        int was = sc.m_117963_();
        try {
            if (id == null) {
                id = AbstractTexture.class.getDeclaredField("f_117950_");
                id.setAccessible(true);
            }
            id.setInt(sc, own);
            super.m_7392_(entity, yaw, partial, pose, buffers, light);
        } catch (ReflectiveOperationException ex) {
            super.m_7392_(entity, yaw, partial, pose, buffers, light);
        } finally {
            try {
                id.setInt(sc, was);
            } catch (ReflectiveOperationException | NullPointerException ignored) {
                // Never swapped.
            }
        }
    }
}
