package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.Chakra;
import net.narutomod.entity.EntityLightningArc;
import net.narutomod.entity.EntitySusanooBase;
import net.narutomod.item.ItemJutsu;
import net.narutomod.registry.ModEffects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Itachi's Susanoo (riding ShinobiCraft's Susanoo with Itachi's Mangekyo on):
 * - It always holds the Totsuka Sword in its right hand and the Yata Mirror on its left (keepGear). ShinobiCraft takes
 *   its own Totsuka out of a Susanoo's hand unless you hold one yourself, so the Susanoo holds ninjatools:susanoo_totsuka
 *   (ShinobiCraft's Totsuka model) instead; the mirror is ninjatools:yata_mirror (shinobiaddon's model, tools/yata_mirror.py).
 *   Both are drawn by ShinobiCraft's own Susanoo renderers, scaled to the Susanoo. Its Perfect (winged) Susanoo empties
 *   both hands every tick, so the client also puts them back right before drawing (NinjaToolsClient.itachiGear).
 * - Totsuka Sealing (Jutsu 1 in the Susanoo, after shinobiaddon's TotsukaBladeSealing): the sword drives at the nearest
 *   foe ahead of you (within REACH, MadaraSusanoo.inFront); after WINDUP the Totsuka's spirit takes them. A mob is drawn into the blade over DRAW ticks
 *   and sealed away for good (gone), unless it's too strong (more than SEAL_MAX_HEALTH): then it's hurt (MOB_SHARE) and
 *   paralysed. A player's soul can't be sealed whole: PLAYER_SHARE of their max health and ShinobiCraft's Paralysis for
 *   PARALYSIS ticks - but a player downed (KO) is sealed for good: finished. SEAL_CHAKRA, SEAL_COOLDOWN.
 * - Yata Mirror (always, in the Susanoo): projectiles that would hit you or your Susanoo are turned back at whoever
 *   threw them; any other attack, once it has struck you, the mirror adapts to: the same kind of attack (damage type)
 *   does nothing for ADAPT ticks.
 * Logged as "[ninjatools/itachi]".
 *
 * SRG names: m_6844_ getItemBySlot, m_8061_ setItemSlot, m_41720_ getItem, m_20202_ getVehicle, m_19385_ getMsgId, m_20197_ getPassengers,
 * m_7639_ getEntity, m_7640_ getDirectEntity, m_19749_ getOwner, m_5602_ setOwner, m_20256_ setDeltaMovement,
 * m_20184_ getDeltaMovement, f_19864_ hurtMarked, m_146870_ discard, m_21233_ getMaxHealth, m_7292_ addEffect.
 */
final class ItachiSusanoo {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> TOTSUKA = ITEMS.register("susanoo_totsuka", () -> new Item(new Item.Properties().m_41487_(1)));
    static final RegistryObject<Item> YATA = ITEMS.register("yata_mirror", () -> new Item(new Item.Properties().m_41487_(1)));
    private static final double REACH = 40.0D;
    private static final int WINDUP = 8;
    private static final int DRAW = 25;
    private static final float SEAL_MAX_HEALTH = 300.0F;
    private static final float MOB_SHARE = 0.35F;
    private static final float PLAYER_SHARE = 0.25F;
    private static final int PARALYSIS = 60;
    private static final double SEAL_CHAKRA = 0.25D;
    private static final long SEAL_COOLDOWN = 2400L;
    private static final long ADAPT = 200L;
    private static final int ITACHI = 0xFF4A1C;
    private static final ParticleOptions FLAME = new DustParticleOptions(new Vector3f(1.0F, 0.29F, 0.11F), 2.5F);
    private static final ParticleOptions SAKE = new DustParticleOptions(new Vector3f(1.0F, 0.85F, 0.6F), 1.6F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/itachi");

    private static final class Seal {
        final ServerPlayer p;
        final EntitySusanooBase sus;
        final LivingEntity target;
        int t;
        boolean sealing;

        Seal(ServerPlayer p, EntitySusanooBase sus, LivingEntity target) {
            this.p = p;
            this.sus = sus;
            this.target = target;
        }
    }

    private static final List<Seal> SEALS = new ArrayList<>();
    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    /** Per Itachi: damage types the mirror has adapted to, and until when. */
    private static final Map<UUID, Map<String, Long>> ADAPTED = new HashMap<>();

    private ItachiSusanoo() {
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(ItachiSusanoo::keepGear);
        MinecraftForge.EVENT_BUS.addListener(ItachiSusanoo::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, ItachiSusanoo::mirror);
    }

    static boolean wearing(LivingEntity e) {
        return e.m_6844_(EquipmentSlot.HEAD).m_41720_() instanceof ItachiMangekyo;
    }

    /** Itachi in a Susanoo: that Susanoo, else null. */
    static EntitySusanooBase susanoo(LivingEntity e) {
        return wearing(e) && e.m_20202_() instanceof EntitySusanooBase s ? s : null;
    }

    /** The rider ticks after their Susanoo: the sword and mirror go back in its hands after ShinobiCraft's own update. */
    private static void keepGear(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.m_9236_().f_46443_) {
            return;
        }
        EntitySusanooBase sus = susanoo(event.player);
        if (sus == null) {
            return;
        }
        if (sus.m_6844_(EquipmentSlot.MAINHAND).m_41720_() != TOTSUKA.get()) {
            sus.m_8061_(EquipmentSlot.MAINHAND, new ItemStack(TOTSUKA.get()));
        }
        if (sus.m_6844_(EquipmentSlot.OFFHAND).m_41720_() != YATA.get()) {
            sus.m_8061_(EquipmentSlot.OFFHAND, new ItemStack(YATA.get()));
        }
    }

    // ---- Totsuka Sealing --------------------------------------------------------------------------------

    static void seal(ServerPlayer p) {
        EntitySusanooBase sus = susanoo(p);
        if (sus == null) {
            return;
        }
        long now = p.m_9236_().m_46467_();
        Long ready = READY_AT.get(p.m_20148_());
        if (ready != null && now < ready) {
            p.m_5661_(Component.m_237113_("Totsuka Sealing: " + (ready - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        // Nearest foe ahead of the Susanoo (aiming from inside it, the nearest thing in sight is the Susanoo itself).
        LivingEntity target = MadaraSusanoo.inFront(p, sus, REACH);
        if (target == null) {
            p.m_5661_(Component.m_237113_("Totsuka Sealing: no one to seal").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        double cost = chakra.getMax() * SEAL_CHAKRA;
        if (chakra.getAmount() < cost) {
            p.m_5661_(Component.m_237113_("Totsuka Sealing: not enough chakra").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        chakra.set(chakra.getAmount() - cost);
        READY_AT.put(p.m_20148_(), now + SEAL_COOLDOWN);
        Cooldowns.startFixed(p, "Totsuka Sealing", SEAL_COOLDOWN);
        NinjaCombat.animate(sus, "ninjatools:susanoo_chop", 0.8F);
        sus.m_6674_(InteractionHand.MAIN_HAND);
        NinjaSounds.at(sus, NinjaSounds.SUSANOO_ATTACK, 4.0F, 0.7F);
        SEALS.add(new Seal(p, sus, target));
        p.m_5661_(Component.m_237113_("TOTSUKA SWORD").m_130944_(ChatFormatting.RED, ChatFormatting.BOLD), true);
        LOG.info("Totsuka Sealing: {} at {}", p.m_7755_().getString(), target);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SEALS.isEmpty()) {
            return;
        }
        for (Iterator<Seal> it = SEALS.iterator(); it.hasNext(); ) {
            Seal s = it.next();
            s.t++;
            if (!s.target.m_6084_() || s.target.m_213877_() || !s.p.m_6084_() || tick(s)) {
                it.remove();
            }
        }
    }

    /** Where the sword's tip is: in front of the Susanoo at chest height. */
    private static Vec3 tip(Seal s) {
        Vec3 look = s.p.m_20154_();
        return s.sus.m_20182_().m_82520_(0.0D, s.sus.m_20206_() * 0.6D, 0.0D).m_82549_(look.m_82490_(s.sus.m_20205_() * 0.8D + 2.0D));
    }

    /** True when it's over. */
    private static boolean tick(Seal s) {
        ServerLevel level = (ServerLevel) s.p.m_9236_();
        Vec3 tip = tip(s);
        Vec3 at = s.target.m_20182_().m_82520_(0.0D, s.target.m_20206_() * 0.5D, 0.0D);
        if (s.t < WINDUP) {
            level.m_8767_(FLAME, tip.f_82479_, tip.f_82480_, tip.f_82481_, 6, 0.6D, 0.6D, 0.6D, 0.0D);
            return false;
        }
        if (s.t == WINDUP) {
            // The Totsuka's spirit lashes out to them: a stream of sake-coloured chakra and the sword's flames.
            level.m_7967_(new EntityLightningArc.Base(level, tip, at, ITACHI, 8, 2.0F, 2.0F));
            level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11852_, SoundSource.PLAYERS, 2.0F, 0.6F);
            HitSounds.heavy(s.target, 0.8F);
            boolean downed = s.target instanceof ServerPlayer sp && KO.downed(sp);
            boolean sealable = !(s.target instanceof Player) && s.target.m_21233_() <= SEAL_MAX_HEALTH;
            if (downed) {
                ServerPlayer victim = (ServerPlayer) s.target;
                victim.m_5661_(Component.m_237113_("Sealed in the Totsuka Sword").m_130940_(ChatFormatting.DARK_RED), false);
                KO.finish(victim, ItemJutsu.causeJutsuDamageBypassArmor(s.p, s.p));
                burst(level, at);
                LOG.info("Totsuka Sealing: {} sealed {} (downed)", s.p.m_7755_().getString(), victim.m_7755_().getString());
                return true;
            }
            if (!sealable) {
                float share = s.target instanceof Player ? PLAYER_SHARE : MOB_SHARE;
                s.target.f_19802_ = 0;
                s.target.m_6469_(ItemJutsu.causeJutsuDamageBypassArmor(s.p, s.p), Math.max(4.0F, PvpMelee.share(s.target, share)));
                s.target.m_7292_(new MobEffectInstance(ModEffects.PARALYSIS.get(), PARALYSIS, 0, false, true));
                s.target.m_7292_(new MobEffectInstance(MobEffects.f_19613_, PARALYSIS * 2, 1, false, true));
                if (s.target instanceof ServerPlayer sp) {
                    sp.m_5661_(Component.m_237113_("The Totsuka Sword tears at your soul - it can't hold a human soul whole")
                            .m_130940_(ChatFormatting.DARK_RED), true);
                }
                burst(level, at);
                LOG.info("Totsuka Sealing: {} cut {} (not sealable)", s.p.m_7755_().getString(), s.target);
                return true;
            }
            s.sealing = true;
            s.target.m_7292_(new MobEffectInstance(ModEffects.PARALYSIS.get(), DRAW + 10, 0, false, false));
            return false;
        }
        // A mob being drawn into the blade, spinning, wrapped in the sword's chakra.
        int d = s.t - WINDUP;
        Vec3 pull = tip.m_82546_(at);
        s.target.m_20256_(pull.m_82490_(0.12D + 0.2D * d / DRAW));
        s.target.f_19864_ = true;
        for (int i = 0; i < 6; i++) {
            double a = d * 0.6D + i * Math.PI / 3.0D;
            level.m_8767_(i % 2 == 0 ? SAKE : FLAME, at.f_82479_ + Math.cos(a) * 1.2D, at.f_82480_ + (i - 3) * 0.3D, at.f_82481_ + Math.sin(a) * 1.2D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (d % 4 == 0) {
            level.m_7967_(new EntityLightningArc.Base(level, tip, at, ITACHI, 3, 1.2F, 1.0F));
        }
        if (d < DRAW && pull.m_82553_() > 1.5D) {
            return false;
        }
        burst(level, at);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, SoundEvents.f_11852_, SoundSource.PLAYERS, 2.5F, 1.4F);
        LOG.info("Totsuka Sealing: {} sealed {}", s.p.m_7755_().getString(), s.target);
        s.target.m_146870_();
        return true;
    }

    private static void burst(ServerLevel level, Vec3 at) {
        level.m_8767_(FLAME, at.f_82479_, at.f_82480_, at.f_82481_, 50, 0.8D, 0.8D, 0.8D, 0.0D);
        level.m_8767_(SAKE, at.f_82479_, at.f_82480_, at.f_82481_, 30, 0.6D, 0.6D, 0.6D, 0.0D);
        level.m_8767_(ParticleTypes.f_123760_, at.f_82479_, at.f_82480_, at.f_82481_, 40, 0.5D, 0.5D, 0.5D, 0.6D);
    }

    // ---- Yata Mirror --------------------------------------------------------------------------------------

    /** Itachi riding, or Itachi's Susanoo itself: the one the mirror guards; else null. */
    private static Player guarded(Entity e) {
        if (e instanceof Player p && susanoo(p) != null) {
            return p;
        }
        if (e instanceof EntitySusanooBase sus) {
            for (Entity rider : sus.m_20197_()) {
                if (rider instanceof Player p && wearing(p)) {
                    return p;
                }
            }
        }
        return null;
    }

    private static void mirror(LivingAttackEvent event) {
        LivingEntity hit = event.getEntity();
        if (hit.m_9236_().f_46443_) {
            return;
        }
        Player itachi = guarded(hit);
        if (itachi == null) {
            return;
        }
        DamageSource src = event.getSource();
        Entity by = src.m_7639_();
        if (by == itachi || by == hit || by instanceof EntitySusanooBase) {
            return;
        }
        ServerLevel level = (ServerLevel) hit.m_9236_();
        Vec3 at = hit.m_20182_().m_82520_(0.0D, hit.m_20206_() * 0.5D, 0.0D);
        // Projectiles are turned back at whoever threw them.
        if (src.m_7640_() instanceof Projectile shot) {
            event.setCanceled(true);
            Entity owner = shot.m_19749_();
            Vec3 back = owner != null ? owner.m_20182_().m_82520_(0.0D, owner.m_20206_() * 0.5D, 0.0D).m_82546_(shot.m_20182_()).m_82541_()
                    : shot.m_20184_().m_82490_(-1.0D).m_82541_();
            shot.m_20256_(back.m_82490_(Math.max(1.0D, shot.m_20184_().m_82553_())));
            shot.f_19864_ = true;
            shot.m_5602_(itachi);
            flash(level, at, 1.0F);
            LOG.info("Yata Mirror: turned back {}", shot);
            return;
        }
        String type = src.m_19385_();
        long now = level.m_46467_();
        Map<String, Long> adapted = ADAPTED.computeIfAbsent(itachi.m_20148_(), k -> new HashMap<>());
        Long until = adapted.get(type);
        if (until != null && now < until) {
            event.setCanceled(true);
            flash(level, at, 0.7F);
            return;
        }
        adapted.put(type, now + ADAPT);
        if (itachi instanceof ServerPlayer sp) {
            sp.m_5661_(Component.m_237113_("Yata Mirror: adapted to " + type).m_130940_(ChatFormatting.GOLD), true);
        }
        LOG.info("Yata Mirror: {} adapts to {}", itachi.m_7755_().getString(), type);
    }

    private static void flash(ServerLevel level, Vec3 at, float volume) {
        level.m_8767_(FLAME, at.f_82479_, at.f_82480_, at.f_82481_, 20, 1.2D, 1.2D, 1.2D, 0.0D);
        level.m_8767_(ParticleTypes.f_123747_, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, NinjaCombat.GUARD_PERFECT, SoundSource.PLAYERS, volume, 1.0F);
    }
}
