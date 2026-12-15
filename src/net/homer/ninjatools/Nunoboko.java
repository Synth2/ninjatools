package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.entity.EntityBijuManager;
import net.narutomod.item.ItemJutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The Sword of Nunoboko (user's Ten Tails pick, 2026-11-05): Hagoromo's black blade, model and texture ported from the
 * 1.12 Naruto Expansion add-on (models/item/custom/nunoboko.json, 213 elements; textures/item/nunoboko_texture.png;
 * there a plain sword, 26 damage). The user wanted all of:
 * - WHO: only a Ten Tails jinchuriki or someone in Six Paths Mode can wield it (worthy). In anyone else's hand it's dead
 *   weight: slowed and weakened, its hits do next to nothing, none of its powers.
 * - ERASES JUTSU: every swing deletes enemy jutsu in front of you (ShinobiCraft's IJutsu entities, and anything shot
 *   at you), and its hits go through armor.
 * - WORLD-CUTTING SLASH: hold use to charge (up to CHARGE_FULL), let go: a huge black crescent (drawn, NunobokoClient)
 *   flies out, carving a real trench and cutting everyone it passes; bigger and further with the charge.
 * - its Ultimate: the Divine Tree (DivineTree.java; was Creation of All Things, the land spiral, old/Creation.java.4198).
 * Logged as "[ninjatools/nunoboko]".
 *
 * SRG names: m_7203_ use, m_8105_ getUseDuration, m_6164_ getUseAnimation, m_5551_ releaseUsing, m_6883_ inventoryTick,
 * m_6672_ startUsingItem, m_21120_ getItemInHand, m_21205_ getMainHandItem, m_19096_ consume, m_19749_ getOwner,
 * f_20911_ swinging, f_20913_ swingTime, m_7731_ setBlock, m_8055_ getBlockState.
 */
final class Nunoboko {
    private static final Logger LOG = LogManager.getLogger("ninjatools/nunoboko");
    private static final Tier BLADE = new Tier() {
        @Override
        public int m_6609_() {
            return 0;
        }

        @Override
        public float m_6624_() {
            return 1.0F;
        }

        @Override
        public float m_6631_() {
            return 0.0F;
        }

        @Override
        public int m_6604_() {
            return 0;
        }

        @Override
        public int m_6601_() {
            return 22;
        }

        @Override
        public Ingredient m_6282_() {
            return Ingredient.f_43901_;
        }
    };
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> SWORD = ITEMS.register("sword_of_nunoboko", Sword::new);

    private static final int CHARGE_MIN = 8;
    private static final int CHARGE_FULL = 40;
    private static final double ERASE_REACH = 5.0D;
    private static final double ERASE_DOT = 0.2D;
    private static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.05F, 0.02F, 0.08F), 1.6F);

    /** The sword: charged with use (only for the worthy), the slash on release. */
    static final class Sword extends SwordItem {
        Sword() {
            super(BLADE, 25, -2.4F, new Item.Properties());
        }

        @Override
        public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
            player.m_6672_(hand);
            return InteractionResultHolder.m_19096_(player.m_21120_(hand));
        }

        @Override
        public int m_8105_(ItemStack stack) {
            return 72000;
        }

        @Override
        public UseAnim m_6164_(ItemStack stack) {
            return UseAnim.SPEAR;
        }

        @Override
        public void m_5551_(ItemStack stack, Level level, LivingEntity entity, int left) {
            if (level.m_5776_() || !(entity instanceof ServerPlayer p)) {
                return;
            }
            int held = m_8105_(stack) - left;
            if (held < CHARGE_MIN) {
                return;
            }
            if (!worthy(p)) {
                reject(p);
                return;
            }
            slash(p, Math.min(1.0F, held / (float) CHARGE_FULL));
        }

        @Override
        public void m_6883_(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
            super.m_6883_(stack, level, entity, slot, selected);
            if (!level.m_5776_() && selected && entity instanceof ServerPlayer p && !worthy(p) && p.f_19797_ % 10 == 0) {
                // Dead weight in the wrong hands.
                p.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 2, false, false));
                p.m_7292_(new MobEffectInstance(MobEffects.f_19613_, 20, 2, false, false));
                if (p.f_19797_ % 40 == 0) {
                    reject(p);
                }
            }
        }
    }

    private Nunoboko() {
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Nunoboko::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Nunoboko::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, Nunoboko::onAttack);
    }

    /** A Ten Tails jinchuriki WITH A FORM ON (user 2026-11-18: no Ten Tails abilities in base form), or Six Paths Mode. */
    static boolean worthy(Player p) {
        if (SixPaths.active(p)) {
            return true;
        }
        return EntityBijuManager.getTails(p) == 10 && (!(p instanceof net.minecraft.server.level.ServerPlayer sp) || TenTailsForms.active(sp));
    }

    static boolean holding(LivingEntity e) {
        return e.m_21205_().m_41720_() == SWORD.get();
    }

    private static void reject(ServerPlayer p) {
        p.m_5661_(Component.m_237113_("The Sword of Nunoboko rejects you...").m_130940_(ChatFormatting.DARK_GRAY), true);
    }

    // ---- Its hits: through armor (or next to nothing, unworthy) -----------------------------------------------------

    private static boolean dealing;

    private static void onAttack(LivingAttackEvent event) {
        if (dealing || !(event.getSource().m_7639_() instanceof ServerPlayer p) || event.getSource().m_7640_() != p || !holding(p)
                || event.getEntity() == p) {
            return;
        }
        event.setCanceled(true);
        LivingEntity t = event.getEntity();
        dealing = true;
        try {
            if (worthy(p)) {
                t.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(p, p), event.getAmount());
            } else {
                t.m_6469_(p.m_269291_().m_269075_(p), 1.0F);
            }
        } finally {
            dealing = false;
        }
    }

    // ---- Swings erase jutsu ------------------------------------------------------------------------------------------

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !holding(p)) {
            return;
        }
        if (p.f_20911_ && p.f_20913_ <= 1 && worthy(p)) {
            erase(p);
        }
    }

    /** Every jutsu that isn't yours in front of you, inside reach: gone. */
    private static void erase(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 eye = p.m_146892_();
        Vec3 look = p.m_20154_();
        int n = 0;
        for (Entity e : level.m_45933_(p, p.m_20191_().m_82400_(ERASE_REACH))) {
            boolean jutsu = e instanceof ItemJutsu.IJutsu || e instanceof Projectile;
            if (!jutsu || e instanceof LivingEntity || mine(p, e)) {
                continue;
            }
            Vec3 to = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D).m_82546_(eye);
            if (to.m_82553_() > ERASE_REACH + e.m_20205_() * 0.5D || to.m_82541_().m_82526_(look) < ERASE_DOT) {
                continue;
            }
            Vec3 at = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
            level.m_8767_(BLACK, at.f_82479_, at.f_82480_, at.f_82481_, 30, e.m_20205_() * 0.4D + 0.3D, e.m_20206_() * 0.4D + 0.3D,
                    e.m_20205_() * 0.4D + 0.3D, 0.0D);
            level.m_8767_(ParticleTypes.f_123813_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            e.m_146870_();
            n++;
        }
        if (n > 0) {
            level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.2F, 0.5F);
            p.m_5661_(Component.m_237113_("Jutsu erased").m_130940_(ChatFormatting.DARK_PURPLE), true);
            LOG.info("{} erased {} jutsu", p.m_7755_().getString(), n);
        }
    }

    /** Yours (owned by you, or one you're holding): left alone. */
    private static boolean mine(ServerPlayer p, Entity e) {
        if (e instanceof Projectile pr && pr.m_19749_() == p) {
            return true;
        }
        if (e == RasenganAssist.held(p) || e == ChidoriAssist.held(p)) {
            return true;
        }
        if (e instanceof net.narutomod.entity.EntityScalableProjectile.Base b && b.shootingEntity == p) {
            return true;
        }
        return e.m_20270_(p) < 1.2F;
    }

    // ---- The world-cutting slash -------------------------------------------------------------------------------------

    /** Bigger (user: "i still want a slash but a bigger slash"; the first was 6-16 wide, 20-60 far). */
    private static final double SPEED = 3.0D;

    private static final class Slash {
        final ServerPlayer p;
        final ServerLevel level;
        final Vec3 start;
        final Vec3 dir;
        final Vec3 side;
        final double width;
        final double height;
        final double range;
        final float raw;
        final int depth;
        final Set<LivingEntity> hit = new HashSet<>();
        double done;
        int carved;

        Slash(ServerPlayer p, float charge) {
            this.p = p;
            this.level = (ServerLevel) p.m_9236_();
            Vec3 look = p.m_20154_();
            Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
            this.dir = flat.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
            this.side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            this.start = p.m_20182_().m_82549_(dir.m_82490_(1.5D));
            this.width = 12.0D + 28.0D * charge;
            this.height = 6.0D + 10.0D * charge;
            this.range = 40.0D + 80.0D * charge;
            this.raw = 60.0F + 120.0F * charge;
            this.depth = 2 + (int) Math.round(4.0D * charge);
        }
    }

    private static final List<Slash> SLASHES = new ArrayList<>();

    private static void slash(ServerPlayer p, float charge) {
        Slash s = new Slash(p, charge);
        SLASHES.add(s);
        int ticks = (int) Math.ceil(s.range / SPEED) + 8;
        for (ServerPlayer o : s.level.m_6907_()) {
            if (o.m_20182_().m_82554_(s.start) < 192.0D) {
                NinjaNet.nunobokoSlash(o, s.start, s.dir, (float) s.width, (float) s.height, (float) SPEED, ticks, (float) s.range);
            }
        }
        NinjaCombat.animate(p, "ninjatools:lightning_chop_cross", 1.0F);
        s.level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 3.0F, 0.4F);
        NinjaCombat.scSound(p, "windblast", SoundEvents.f_12317_, 2.5F, 0.6F);
        NinjaNet.shake(p, 1.0F + charge);
        for (ServerPlayer o : s.level.m_6907_()) {
            double d = o.m_20182_().m_82554_(s.start);
            if (o != p && d < 96.0D) {
                NinjaNet.shake(o, (float) ((1.0D + 2.0D * charge) * (1.0D - d / 96.0D)));
            }
            if (d < 192.0D) {
                Hiraishin.flash(s.level, s.start);
            }
        }
        LOG.info("{} world-cutting slash, charge {}%, {} wide, {} far", p.m_7755_().getString(), Math.round(charge * 100.0F),
                (int) s.width, (int) s.range);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SLASHES.isEmpty()) {
            return;
        }
        for (Iterator<Slash> it = SLASHES.iterator(); it.hasNext(); ) {
            Slash s = it.next();
            double from = s.done;
            s.done = Math.min(s.range, s.done + SPEED);
            try {
                carve(s, from, s.done);
                cut(s, from, s.done);
            } catch (RuntimeException ex) {
                LOG.error("slash failed", ex);
                s.done = s.range;
            }
            if (s.done >= s.range) {
                LOG.info("slash done: {} blocks carved", s.carved);
                it.remove();
            }
        }
    }

    /** The trench: everything breakable in the blade's band, from 2 below its start up to its height. */
    private static void carve(Slash s, double d0, double d1) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int y0 = (int) Math.floor(s.start.f_82480_) - s.depth;
        int y1 = (int) Math.floor(s.start.f_82480_ + s.height);
        for (double d = d0; d < d1; d += 0.7D) {
            // The crescent: the middle leads, the tips trail and are shallower.
            for (double w = -s.width / 2.0D; w <= s.width / 2.0D; w += 0.7D) {
                double u = w / (s.width / 2.0D);
                Vec3 at = s.start.m_82549_(s.dir.m_82490_(d - (u * u) * s.width * 0.18D)).m_82549_(s.side.m_82490_(w));
                int top = y1 - (int) Math.round(Math.abs(u) * s.height * 0.5D);
                for (int y = y0; y <= top; y++) {
                    pos.m_122169_(at.f_82479_, y, at.f_82481_);
                    BlockState st = s.level.m_8055_(pos);
                    if (st.m_60795_() || !Planetoid.takeable(s.level, pos, st)) {
                        continue;
                    }
                    if ((s.carved & 7) == 0) {
                        s.level.m_8767_(new BlockParticleOption(ParticleTypes.f_123794_, st), pos.m_123341_() + 0.5D, pos.m_123342_() + 0.5D,
                                pos.m_123343_() + 0.5D, 3, 0.3D, 0.3D, 0.3D, 0.1D);
                    }
                    s.level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 2);
                    s.carved++;
                }
            }
        }
    }

    /** Everyone the blade passes is cut. */
    private static void cut(Slash s, double d0, double d1) {
        Vec3 mid = s.start.m_82549_(s.dir.m_82490_((d0 + d1) / 2.0D));
        AABB box = new AABB(mid, mid).m_82377_(s.width / 2.0D + 2.0D, s.height + 2.0D, s.width / 2.0D + 2.0D);
        for (LivingEntity e : s.level.m_45976_(LivingEntity.class, box)) {
            if (e == s.p || !e.m_6084_() || e.m_7307_(s.p) || s.hit.contains(e)) {
                continue;
            }
            Vec3 rel = e.m_20182_().m_82546_(s.start);
            double along = rel.m_82526_(s.dir);
            double across = Math.abs(rel.m_82526_(s.side));
            if (across > s.width / 2.0D + 0.5D || along < d0 - 2.0D || along > d1 + 1.0D
                    || e.m_20186_() < s.start.f_82480_ - 3.0D || e.m_20186_() > s.start.f_82480_ + s.height + 1.0D) {
                continue;
            }
            s.hit.add(e);
            e.f_19802_ = 0;
            dealing = true;
            try {
                e.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(s.p, s.p), PvpMelee.jutsuShare(e, s.raw));
            } finally {
                dealing = false;
            }
            NinjaCombat.freeze(e, 2, new Vec3(s.dir.f_82479_ * 1.2D, 0.5D, s.dir.f_82481_ * 1.2D));
            Vec3 at = e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
            s.level.m_8767_(BLACK, at.f_82479_, at.f_82480_, at.f_82481_, 25, 0.4D, 0.6D, 0.4D, 0.0D);
            NinjaNet.shake(e, 2.0F);
        }
    }
}
