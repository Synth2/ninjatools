package net.homer.ninjatools;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/**
 * Water walking, done properly (the user: ShinobiCraft's "feels like shit"). ShinobiCraft's BasicNinjaSkills only stops
 * your sinking once your feet are inside the top water block, so you wade in it with water's drag and no sprint, finds
 * that block with (int) y (a whole block off below y 0, so in a flat world you walk a block deep), and sets your rise to
 * 0.01 every tick. Here you stand ON the surface (its real height) with land movement: run, sprint, jump, dash, air
 * jump; landing on water from any height catches you (no fall damage); sneak to dive in, as in ShinobiCraft.
 * The client moves its own player (WaterWalkClient); the server only clears the fall you build up up there. Shared:
 * where the surface under someone is.
 *
 * SRG names: m_6425_ getFluidState, m_205070_ is (tag), m_76155_ getHeight, m_280555_ blocksMotion, m_183634_
 * resetFallDistance, m_6144_ isShiftKeyDown, m_20159_ isPassenger, m_5833_ isSpectator, m_21255_ isFallFlying.
 */
final class WaterWalk {
    /** How far under the surface your feet may be and still get stood back on top (plus your fall speed). */
    static final double CATCH = 0.6D;

    private WaterWalk() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(WaterWalk::onPlayerTick);
    }

    /**
     * The water surface under (x, feet, z): the top of the highest water block whose block above isn't water, looked
     * for from just over your feet down to 2.5 below; NaN if there's ground first, or no water.
     */
    static double surface(Level level, double x, double feet, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int top = (int) Math.floor(feet + 0.3D);
        int bottom = (int) Math.floor(feet - 2.5D);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int by = top; by >= bottom; by--) {
            pos.m_122178_(bx, by, bz);
            FluidState f = level.m_6425_(pos);
            if (f.m_205070_(FluidTags.f_13131_)) {
                pos.m_122178_(bx, by + 1, bz);
                if (level.m_6425_(pos).m_205070_(FluidTags.f_13131_)) {
                    // Deeper than the top: the top is above you, you're under water.
                    return Double.NaN;
                }
                pos.m_122178_(bx, by, bz);
                return by + f.m_76155_(level, pos);
            }
            if (level.m_8055_(pos).m_280555_()) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    /** Someone who walks on water right now: not diving (sneak), flying, gliding, riding or spectating. */
    static boolean walker(Player p) {
        return p.m_6084_() && !p.m_5833_() && !p.m_6144_() && !p.m_20159_() && !p.m_21255_() && !p.m_150110_().f_35935_;
    }

    /** Standing on the surface (within 0.06 of it)? */
    static boolean onSurface(Player p) {
        double s = surface(p.m_9236_(), p.m_20185_(), p.m_20186_(), p.m_20189_());
        return !Double.isNaN(s) && Math.abs(p.m_20186_() - s) < 0.06D;
    }

    /** Server: the fall you built up before landing on water never hurts you later on land. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.m_9236_().f_46443_) {
            return;
        }
        Player p = event.player;
        if (p.f_19789_ > 0.0F && walker(p) && !(p instanceof net.minecraft.server.level.ServerPlayer sp && SharkForm.active(sp)) && onSurface(p)) {
            p.m_183634_();
        }
    }
}
