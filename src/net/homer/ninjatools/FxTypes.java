package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * Two ways of drawing coloured quads for drawn effects (ShurikenFx), neither writing depth, neither culling:
 * SOFT = ordinary see-through, sorted far to near; GLOW = added light. Vanilla's lightning type writes depth, so
 * two glows lying in the same plane fight each other (the striped heart of the first pinwheel) and one hides the
 * next; with no depth written, layers simply stack. Both are still hidden behind blocks and entities. Client only.
 *
 * SRG names: m_173215_ RenderType.create, m_110628_ CompositeState.builder, m_173292_ setShaderState, m_110685_
 * setTransparencyState, m_110661_ setCullState, m_110687_ setWriteMaskState, m_110691_ createCompositeState,
 * f_173104_ POSITION_COLOR_SHADER, f_110139_ TRANSLUCENT_TRANSPARENCY, f_110136_ LIGHTNING_TRANSPARENCY, f_110110_
 * NO_CULL, f_110115_ COLOR_WRITE, f_85815_ POSITION_COLOR.
 */
final class FxTypes extends RenderStateShard {
    static final RenderType SOFT = RenderType.m_173215_("ninjatools_fx_soft", DefaultVertexFormat.f_85815_, VertexFormat.Mode.QUADS, 8192,
            false, true, RenderType.CompositeState.m_110628_().m_173292_(f_173104_).m_110685_(f_110139_).m_110661_(f_110110_)
                    .m_110687_(f_110115_).m_110691_(false));
    static final RenderType GLOW = RenderType.m_173215_("ninjatools_fx_glow", DefaultVertexFormat.f_85815_, VertexFormat.Mode.QUADS, 8192,
            false, false, RenderType.CompositeState.m_110628_().m_173292_(f_173104_).m_110685_(f_110136_).m_110661_(f_110110_)
                    .m_110687_(f_110115_).m_110691_(false));

    private FxTypes() {
        super("ninjatools_fx", () -> {
        }, () -> {
        });
    }
}
