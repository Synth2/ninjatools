package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.registries.ForgeRegistries;
import net.narutomod.item.ItemJutsu;
import net.narutomod.item.ItemKunai;
import net.narutomod.item.ItemShuriken;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Shurikenjutsu, with ShinobiCraft's shuriken in hand (it counts as barehanded, like a kunai, so you still punch):
 * - Shadow Shuriken (sneak + use): two shuriken, the second hidden in the first's shadow; it breaks off and curves
 *   in on whoever you aim at from the side.
 * - Shuriken Shadow Clone (the barrage key): one shuriken that bursts in a puff of smoke into SWARM of them.
 * - Windmill Shuriken (a heavy attack): a huge spinning shuriken (ShinobiCraft's, as an item display) that cuts
 *   through everyone in its path, out WINDMILL_OUT ticks, then back to your hand like a boomerang.
 * - Manipulated Shuriken (the grab key): three shuriken curve round them trailing wires that bind them for BIND
 *   ticks; with Fire Release, a dragon flame runs down the wires and sets them alight.
 * - Twin Rising Dragons (Tenten's, an Ultimate): two scrolls spiral up round you, you're carried up between them and
 *   rain ShinobiCraft's kunai and shuriken down on them.
 * The shuriken they throw are ShinobiCraft's own (picked back up: never), but their own hits are replaced by the
 * technique's (SHOTS, onAttacked). Logged as "[ninjatools/shuriken]".
 *
 * SRG names: m_21205_ getMainHandItem, m_41720_ getItem, m_41774_ shrink, m_7500_ isCreative, m_6144_ isShiftKeyDown,
 * m_6686_ shoot, f_36705_ pickup, m_20256_ setDeltaMovement, m_20184_ getDeltaMovement, f_268643_ ITEM_DISPLAY,
 * m_20615_ create, m_20240_ saveWithoutId, m_20258_ load, m_41739_ ItemStack.save, m_6021_ teleportTo, m_146922_
 * setYRot, m_7967_ addFreshEntity, m_146870_ discard, m_213877_ isRemoved, m_6469_ hurt, f_19802_ invulnerableTime,
 * m_21233_ getMaxHealth, m_20254_ setSecondsOnFire, m_45976_ getEntitiesOfClass, m_8767_ sendParticles.
 */
final class Shurikenjutsu {
    private static final long SHADOW_COOLDOWN = 30L;
    private static final long SWARM_COOLDOWN = 300L;
    private static final long WINDMILL_COOLDOWN = 160L;
    private static final long WIRE_COOLDOWN = 300L;
    private static final double AIM = 30.0D;
    private static final int SWARM = 24;
    private static final int WINDMILL_OUT = 20;
    private static final int BIND = 50;
    private static final float SHADOW_SHARE = 0.05F;
    private static final float SWARM_SHARE = 0.01F;
    private static final float WINDMILL_SHARE = 0.07F;
    private static final float WIRE_SHARE = 0.04F;
    private static final float FLAME_SHARE = 0.1F;
    private static final float RAIN_TOTAL = 0.45F;
    private static final int RAIN_FROM = 20;
    private static final int RAIN_TO = 70;
    /** Weapons a tick in the rain, and each one's share (the total stays capped at RAIN_TOTAL). */
    private static final int RAIN_PER_TICK = 6;
    private static final float RAIN_SHARE = RAIN_TOTAL / 120.0F;
    private static final ParticleOptions WIRE = new DustParticleOptions(new Vector3f(0.85F, 0.85F, 0.9F), 0.4F);
    private static final Logger LOG = LogManager.getLogger("ninjatools/shuriken");

    /** One of our thrown shuriken or kunai: who threw it, its share of a target's max health, and what it's for. */
    private record Shot(ServerPlayer by, float share, Rain rain) {
    }

    private static final Map<Entity, Shot> SHOTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Map<String, Long>> READY = new WeakHashMap<>();
    /** Things to do a few ticks from now (server ticks counted down). */
    private record Later(int[] left, Runnable run) {
    }

    private static final List<Later> LATER = new ArrayList<>();
    private static final List<Homing> HOMING = new ArrayList<>();
    private static final List<Windmill> WINDMILLS = new ArrayList<>();
    private static final List<Wire> WIRES = new ArrayList<>();
    private static final List<Rain> RAINS = new ArrayList<>();
    private static boolean dealing;

    private Shurikenjutsu() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Shurikenjutsu::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, LivingAttackEvent.class, Shurikenjutsu::onAttacked);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.RightClickItem.class, Shurikenjutsu::onUse);
    }

    static boolean holding(LivingEntity p) {
        return p.m_21205_().m_41720_() instanceof ItemShuriken.RangedItem;
    }

    /** For Twin Rising Dragons: a shuriken or a kunai in hand. */
    static boolean armed(ServerPlayer p) {
        return holding(p) || NinjaCombat.holdingBlade(p) && p.m_21205_().m_41720_() instanceof ItemKunai.RangedItem;
    }

    static boolean busy(LivingEntity e) {
        for (Rain r : RAINS) {
            if (r.p == e) {
                return true;
            }
        }
        return false;
    }

    /** Off cooldown (and now on it); else says how long. */
    private static boolean ready(ServerPlayer p, String move, long cooldown, String name) {
        long now = p.m_9236_().m_46467_();
        Map<String, Long> m = READY.computeIfAbsent(p, k -> new HashMap<>());
        Long at = m.get(move);
        if (at != null && now < at && at - now <= cooldown) {
            p.m_5661_(Component.m_237113_(name + ": " + (at - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        m.put(move, now + cooldown);
        Cooldowns.start(p, name, cooldown);
        return true;
    }

    /** /resetcd and /nocd. */
    static void resetCooldown(ServerPlayer p) {
        READY.remove(p);
    }

    private static void later(int ticks, Runnable run) {
        LATER.add(new Later(new int[] {ticks}, run));
    }

    private static void consume(ServerPlayer p, int n) {
        if (!p.m_7500_() && holding(p)) {
            p.m_21205_().m_41774_(n);
        }
    }

    private static Vec3 hand(ServerPlayer p) {
        return p.m_146892_().m_82549_(p.m_20154_().m_82490_(0.6D)).m_82520_(0.0D, -0.3D, 0.0D);
    }

    private static Vec3 mid(Entity e) {
        return e.m_20182_().m_82520_(0.0D, e.m_20206_() * 0.5D, 0.0D);
    }

    private static Vec3 aimAt(ServerPlayer p, LivingEntity target, Vec3 from) {
        return target != null ? mid(target).m_82546_(from).m_82541_() : p.m_20154_();
    }

    /** One of ShinobiCraft's shuriken (or kunai), thrown from `from` along `dir`, never picked back up. */
    private static AbstractArrow throwOne(ServerPlayer p, Vec3 from, Vec3 dir, float speed, float share, boolean kunai, Rain rain) {
        return throwOne(p, from, dir, speed, share, kunai ? 1 : 0, rain);
    }

    /** kind: 0 shuriken, 1 kunai, 2 senbon (ShinobiCraft's). */
    private static AbstractArrow throwOne(ServerPlayer p, Vec3 from, Vec3 dir, float speed, float share, int kind, Rain rain) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        AbstractArrow a = kind == 1 ? new ItemKunai.EntityArrowCustom(level, p)
                : kind == 2 ? new net.narutomod.item.ItemSenbon.EntityArrowCustom(level, p)
                : new ItemShuriken.EntityArrowCustom(level, p);
        a.m_6034_(from.f_82479_, from.f_82480_, from.f_82481_);
        a.m_6686_(dir.f_82479_, dir.f_82480_, dir.f_82481_, speed, 0.0F);
        a.f_36705_ = AbstractArrow.Pickup.DISALLOWED;
        level.m_7967_(a);
        SHOTS.put(a, new Shot(p, share, rain));
        return a;
    }

    /** Their hits are the technique's: a share of max health, once, and the shuriken's gone. */
    private static void onAttacked(LivingAttackEvent event) {
        // Server side only: in single player the client's copy of a shuriken matches ours (same entity id, which is
        // what Entity.equals compares) and the client runs the hit too.
        if (dealing || event.getEntity().m_9236_().m_5776_()) {
            return;
        }
        Entity direct = event.getSource().m_7640_();
        Shot shot = direct == null ? null : SHOTS.remove(direct);
        if (shot == null) {
            return;
        }
        event.setCanceled(true);
        LivingEntity target = event.getEntity();
        if (target == shot.by() || target.m_7307_(shot.by())) {
            return;
        }
        float share = shot.share();
        if (shot.rain() != null) {
            share = Math.min(share, RAIN_TOTAL - shot.rain().dealt);
            if (share <= 0.0F) {
                direct.m_146870_();
                return;
            }
            shot.rain().dealt += share;
        }
        hurt(shot.by(), target, share);
        direct.m_146870_();
        NinjaCombat.scSound(target, "ting", SoundEvents.f_12316_, 0.8F, 1.2F);
    }

    private static void hurt(ServerPlayer by, LivingEntity target, float share) {
        target.f_19802_ = 0;
        dealing = true;
        try {
            target.m_6469_(ItemJutsu.causeJutsuDamage(by, by), Math.max(1.0F, PvpMelee.share(target, share)));
        } finally {
            dealing = false;
        }
    }

    // ---- Shadow Shuriken ----

    private static final class Homing {
        final AbstractArrow shot;
        final LivingEntity target;
        int t;

        Homing(AbstractArrow shot, LivingEntity target) {
            this.shot = shot;
            this.target = target;
        }
    }

    /** Sneak + use with a shuriken: the Shadow Shuriken instead of a plain throw. */
    private static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.m_6144_() || !holding(p) || !NinjaCombat.enabled.get()) {
            return;
        }
        event.setCanceled(true);
        if (!ready(p, "shadow", SHADOW_COOLDOWN, "Shadow Shuriken")) {
            return;
        }
        LivingEntity target = NinjaCombat.findTarget(p, AIM);
        Vec3 from = hand(p);
        Vec3 dir = aimAt(p, target, from);
        throwOne(p, from, dir, 2.5F, SHADOW_SHARE, false, null);
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 1.2F);
        NinjaCombat.scSound(p, "shuriken1", SoundEvents.f_12317_, 1.0F, 1.0F);
        consume(p, 2);
        // The hidden one, in the first one's shadow; it breaks off and curves in.
        later(3, () -> {
            if (!p.m_6084_()) {
                return;
            }
            AbstractArrow hidden = throwOne(p, from, dir, 2.5F, SHADOW_SHARE, false, null);
            if (target != null) {
                HOMING.add(new Homing(hidden, target));
            }
        });
    }

    private static void tickHoming() {
        for (Iterator<Homing> it = HOMING.iterator(); it.hasNext(); ) {
            Homing h = it.next();
            h.t++;
            if (h.shot.m_213877_() || !h.target.m_6084_() || h.t > 40) {
                it.remove();
                continue;
            }
            if (h.t < 5) {
                continue;
            }
            // Out to the side first, then in on them.
            Vec3 to = mid(h.target).m_82546_(h.shot.m_20182_());
            Vec3 side = new Vec3(-to.f_82481_, 0.0D, to.f_82479_).m_82541_().m_82490_(h.t < 9 ? 1.0D : 0.0D);
            Vec3 v = to.m_82541_().m_82549_(side).m_82541_().m_82490_(2.2D);
            h.shot.m_20256_(v);
            h.shot.f_19864_ = true;
        }
    }

    // ---- Shuriken Shadow Clone ----

    /** The barrage key with a shuriken: one shuriken bursts into a swarm. */
    static void swarm(ServerPlayer p) {
        if (!ready(p, "swarm", SWARM_COOLDOWN, "Shuriken Shadow Clone")) {
            return;
        }
        LivingEntity target = NinjaCombat.findTarget(p, AIM);
        Vec3 from = hand(p);
        Vec3 dir = aimAt(p, target, from);
        AbstractArrow first = throwOne(p, from, dir, 1.6F, SWARM_SHARE, false, null);
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 1.0F);
        NinjaCombat.scSound(p, "shuriken1", SoundEvents.f_12317_, 1.0F, 0.9F);
        consume(p, 1);
        p.m_5661_(Component.m_237113_("SHURIKEN SHADOW CLONE!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        later(6, () -> {
            if (first.m_213877_()) {
                return;
            }
            Vec3 at = first.m_20182_();
            first.m_146870_();
            ServerLevel level = (ServerLevel) p.m_9236_();
            level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 40, 0.8D, 0.8D, 0.8D, 0.05D);
            NinjaCombat.scSound(first, "poof", SoundEvents.f_12317_, 1.5F, 1.0F);
            for (int i = 0; i < SWARM; i++) {
                Vec3 base = target != null && target.m_6084_() ? mid(target).m_82546_(at).m_82541_() : dir;
                Vec3 spread = base.m_82520_((Math.random() - 0.5D) * 0.25D, (Math.random() - 0.5D) * 0.2D, (Math.random() - 0.5D) * 0.25D)
                        .m_82541_();
                Vec3 start = at.m_82520_((Math.random() - 0.5D) * 1.5D, (Math.random() - 0.5D) * 1.0D, (Math.random() - 0.5D) * 1.5D);
                throwOne(p, start, spread, 2.0F, SWARM_SHARE, false, null);
            }
        });
    }

    // ---- Windmill Shuriken ----

    private static final class Windmill {
        final ServerPlayer p;
        final Display.ItemDisplay e;
        final Vec3 dir;
        final double size;
        final Set<Entity> hitOut = new HashSet<>();
        final Set<Entity> hitBack = new HashSet<>();
        int t;
        float spin;

        Windmill(ServerPlayer p, Display.ItemDisplay e, Vec3 dir, double size) {
            this.p = p;
            this.e = e;
            this.dir = dir;
            this.size = size;
        }
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.m_128566_(v));
        }
        return list;
    }

    /** One of ShinobiCraft's items shown in the world (`scale` big, laid flat if `flat`). */
    private static Display.ItemDisplay showItem(ServerLevel level, Vec3 at, String item, float scale, boolean flat) {
        Display.ItemDisplay d = EntityType.f_268643_.m_20615_(level);
        if (d == null) {
            return null;
        }
        d.m_6034_(at.f_82479_, at.f_82480_, at.f_82481_);
        CompoundTag tag = d.m_20240_(new CompoundTag());
        net.minecraft.world.item.Item it = ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(item));
        tag.m_128365_("item", new ItemStack(it).m_41739_(new CompoundTag()));
        tag.m_128359_("item_display", "fixed");
        CompoundTag t = new CompoundTag();
        Quaternionf lay = flat ? new Quaternionf().rotateX((float) Math.PI / 2.0F) : new Quaternionf();
        t.m_128365_("translation", floats(0.0F, 0.0F, 0.0F));
        t.m_128365_("left_rotation", floats(lay.x, lay.y, lay.z, lay.w));
        t.m_128365_("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        t.m_128365_("scale", floats(scale, scale, scale));
        tag.m_128365_("transformation", t);
        d.m_20258_(tag);
        level.m_7967_(d);
        return d;
    }

    /** A heavy attack with a shuriken: the Windmill Shuriken. */
    static void windmill(ServerPlayer p, float charge) {
        if (!ready(p, "windmill", WINDMILL_COOLDOWN, "Windmill Shuriken")) {
            return;
        }
        ServerLevel level = (ServerLevel) p.m_9236_();
        Vec3 look = p.m_20154_();
        Vec3 dir = new Vec3(look.f_82479_, look.f_82480_ * 0.3D, look.f_82481_).m_82541_();
        double size = 3.0D + 2.0D * charge;
        Display.ItemDisplay e = showItem(level, hand(p), "narutomod:shuriken", (float) size, true);
        if (e == null) {
            return;
        }
        WINDMILLS.add(new Windmill(p, e, dir, size));
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 0.8F);
        NinjaCombat.scSound(p, "shuriken1", SoundEvents.f_12317_, 1.5F, 0.6F);
        p.m_5661_(Component.m_237113_("WINDMILL SHURIKEN!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        LOG.info("Windmill shuriken: {}", p.m_7755_().getString());
    }

    private static void tickWindmills() {
        for (Iterator<Windmill> it = WINDMILLS.iterator(); it.hasNext(); ) {
            Windmill w = it.next();
            w.t++;
            if (!w.p.m_6084_() || w.e.m_213877_() || w.t > WINDMILL_OUT * 4) {
                w.e.m_146870_();
                it.remove();
                continue;
            }
            boolean back = w.t > WINDMILL_OUT;
            Vec3 pos = w.e.m_20182_();
            Vec3 next;
            if (!back) {
                next = pos.m_82549_(w.dir.m_82490_(1.2D));
            } else {
                Vec3 to = hand(w.p).m_82546_(pos);
                if (to.m_82553_() < 1.5D) {
                    w.e.m_146870_();
                    it.remove();
                    NinjaCombat.scSound(w.p, "ting", SoundEvents.f_12316_, 1.0F, 0.8F);
                    continue;
                }
                next = pos.m_82549_(to.m_82541_().m_82490_(Math.min(1.5D, to.m_82553_())));
            }
            w.spin += 45.0F;
            w.e.m_146922_(w.spin);
            w.e.m_6021_(next.f_82479_, next.f_82480_, next.f_82481_);
            ServerLevel level = (ServerLevel) w.p.m_9236_();
            if (w.t % 4 == 0) {
                NinjaCombat.scSound(w.e, "swoosh", SoundEvents.f_12317_, 1.0F, 1.4F);
            }
            double r = w.size * 0.45D;
            Set<Entity> hit = back ? w.hitBack : w.hitOut;
            for (LivingEntity e : level.m_45976_(LivingEntity.class, new AABB(next, next).m_82400_(r))) {
                if (e == w.p || !e.m_6084_() || e.m_7307_(w.p) || hit.contains(e) || mid(e).m_82554_(next) > r + 0.8D) {
                    continue;
                }
                hit.add(e);
                hurt(w.p, e, WINDMILL_SHARE);
                Vec3 away = new Vec3(e.m_20185_() - next.f_82479_, 0.0D, e.m_20189_() - next.f_82481_);
                away = away.m_165925_() < 1.0E-4D ? w.dir : away.m_82541_();
                e.m_20256_(new Vec3(away.f_82479_ * 0.8D, 0.35D, away.f_82481_ * 0.8D));
                e.f_19864_ = true;
                level.m_8767_(ParticleTypes.f_123797_, e.m_20185_(), e.m_20186_() + 1.0D, e.m_20189_(), 15, 0.3D, 0.4D, 0.3D, 0.3D);
                NinjaCombat.scSound(e, "ting", SoundEvents.f_12316_, 1.0F, 1.0F);
            }
        }
    }

    // ---- Manipulated Shuriken (wires) ----

    private static final class Wire {
        final ServerPlayer p;
        final LivingEntity target;
        final Vec3 pin;
        final List<Display.ItemDisplay> spinners = new ArrayList<>();
        final boolean flame;
        int t;

        Wire(ServerPlayer p, LivingEntity target, boolean flame) {
            this.p = p;
            this.target = target;
            this.flame = flame;
            pin = target.m_20182_();
        }
    }

    /** The grab key with a shuriken: Manipulated Shuriken, wires and all. */
    static void wire(ServerPlayer p) {
        LivingEntity target = NinjaCombat.findTarget(p, 25.0D);
        if (target == null) {
            p.m_5661_(Component.m_237113_("Manipulated Shuriken: look at someone").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        if (!ready(p, "wire", WIRE_COOLDOWN, "Manipulated Shuriken")) {
            return;
        }
        Wire w = new Wire(p, target, ElementUlts.fire(p));
        ServerLevel level = (ServerLevel) p.m_9236_();
        for (int i = 0; i < 3; i++) {
            Display.ItemDisplay d = showItem(level, hand(p), "narutomod:shuriken", 0.8F, true);
            if (d != null) {
                w.spinners.add(d);
            }
        }
        WIRES.add(w);
        NinjaCombat.animate(p, "ninjatools:kunai_fan_throw", 1.0F);
        NinjaCombat.scSound(p, "shuriken1", SoundEvents.f_12317_, 1.0F, 1.1F);
        consume(p, 3);
        LOG.info("Manipulated shuriken: {} on {}", p.m_7755_().getString(), target);
    }

    private static void line(ServerLevel level, Vec3 a, Vec3 b, ParticleOptions particle, double step) {
        Vec3 d = b.m_82546_(a);
        int n = Math.max(1, (int) (d.m_82553_() / step));
        for (int i = 0; i <= n; i++) {
            Vec3 at = a.m_82549_(d.m_82490_(i / (double) n));
            level.m_8767_(particle, at.f_82479_, at.f_82480_, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static void tickWires() {
        for (Iterator<Wire> it = WIRES.iterator(); it.hasNext(); ) {
            Wire w = it.next();
            w.t++;
            ServerLevel level = (ServerLevel) w.p.m_9236_();
            if (!w.p.m_6084_() || !w.target.m_6084_() || w.t > 12 + BIND) {
                w.spinners.forEach(Entity::m_146870_);
                it.remove();
                continue;
            }
            Vec3 m = mid(w.target);
            // They fly out and wind round them (12 ticks), then hold them there.
            double f = Math.min(1.0D, w.t / 12.0D);
            for (int i = 0; i < w.spinners.size(); i++) {
                Display.ItemDisplay d = w.spinners.get(i);
                double a = w.t * 0.6D + i * Math.PI * 2.0D / 3.0D;
                double r = 3.0D * (1.0D - f) + 0.7D;
                Vec3 orbit = m.m_82520_(Math.cos(a) * r, (i - 1) * 0.4D, Math.sin(a) * r);
                Vec3 at = hand(w.p).m_82549_(orbit.m_82546_(hand(w.p)).m_82490_(f));
                d.m_146922_(w.t * 50.0F);
                d.m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
                if (w.t % 2 == 0) {
                    line(level, hand(w.p), at, WIRE, 0.35D);
                }
            }
            if (w.t < 12) {
                continue;
            }
            int bound = w.t - 12;
            w.target.m_20256_(w.pin.m_82546_(w.target.m_20182_()).m_82490_(0.5D));
            w.target.f_19864_ = true;
            if (bound == 0) {
                hurt(w.p, w.target, WIRE_SHARE);
                NinjaCombat.scSound(w.target, "chains", SoundEvents.f_12317_, 1.2F, 1.4F);
                w.p.m_5661_(Component.m_237113_(w.flame ? "BOUND - DRAGON FLAME!" : "BOUND!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
            }
            if (w.flame && bound >= 10 && bound <= 20) {
                // The dragon flame runs down the wires.
                Vec3 from = hand(w.p);
                Vec3 along = from.m_82549_(m.m_82546_(from).m_82490_((bound - 10) / 10.0D));
                level.m_8767_(ParticleTypes.f_123744_, along.f_82479_, along.f_82480_, along.f_82481_, 12, 0.25D, 0.25D, 0.25D, 0.02D);
                if (bound == 10) {
                    NinjaCombat.scSound(w.p, "flamethrow", SoundEvents.f_11705_, 2.0F, 1.0F);
                }
                if (bound == 20) {
                    hurt(w.p, w.target, FLAME_SHARE);
                    w.target.m_20254_(5);
                    level.m_8767_(ParticleTypes.f_123744_, m.f_82479_, m.f_82480_, m.f_82481_, 80, 0.6D, 0.8D, 0.6D, 0.05D);
                    NinjaCombat.shakeBoth(w.p, w.target, 1.5F);
                }
            }
        }
    }

    // ---- Twin Rising Dragons ----

    private static final class Rain {
        final ServerPlayer p;
        final LivingEntity target;
        final Vec3 pin;
        final Vec3 start;
        Display.ItemDisplay[] scrolls = new Display.ItemDisplay[2];
        float dealt;
        int t;

        Rain(ServerPlayer p, LivingEntity target) {
            this.p = p;
            this.target = target;
            pin = target.m_20182_();
            start = p.m_20182_();
        }
    }

    /** Tenten's Ultimate. */
    static void twinRisingDragons(ServerPlayer p, LivingEntity target) {
        Rain r = new Rain(p, target);
        RAINS.add(r);
        ServerLevel level = (ServerLevel) p.m_9236_();
        for (int i = 0; i < 2; i++) {
            r.scrolls[i] = showItem(level, p.m_20182_(), "narutomod:scroll_rasengan", 1.6F, false);
        }
        p.m_20242_(true);
        NinjaCombat.scSound(p, "paperflip", SoundEvents.f_12317_, 2.0F, 0.8F);
        for (ServerPlayer sp : new ServerPlayer[] {p, target instanceof ServerPlayer tp ? tp : null}) {
            if (sp != null) {
                sp.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(0, 30, 10));
                sp.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_("TWIN RISING DRAGONS")
                        .m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD)));
            }
        }
        LOG.info("Twin Rising Dragons: {} on {}", p.m_7755_().getString(), target);
    }

    /**
     * Weapons that missed vanish once they're stuck in the ground (ShinobiCraft's AbstractArrow.inGround), or after
     * SHOT_LIFE ticks at most: the rain throws hundreds.
     */
    private static final int SHOT_LIFE = 60;
    private static java.lang.reflect.Field inGround;

    private static boolean stuck(Entity shot) {
        try {
            if (inGround == null) {
                inGround = AbstractArrow.class.getDeclaredField("f_36703_");
                inGround.setAccessible(true);
            }
            return inGround.getBoolean(shot);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    private static void sweepShots() {
        for (Iterator<Map.Entry<Entity, Shot>> it = SHOTS.entrySet().iterator(); it.hasNext(); ) {
            Entity shot = it.next().getKey();
            if (shot.m_213877_() || shot.f_19797_ > SHOT_LIFE || stuck(shot)) {
                shot.m_146870_();
                it.remove();
            }
        }
    }

    private static void tickRains() {
        for (Iterator<Rain> it = RAINS.iterator(); it.hasNext(); ) {
            Rain r = it.next();
            r.t++;
            ServerLevel level = (ServerLevel) r.p.m_9236_();
            boolean over = !r.p.m_6084_() || !r.target.m_6084_() || r.t > RAIN_TO + 10;
            if (over) {
                for (Display.ItemDisplay s : r.scrolls) {
                    if (s != null) {
                        s.m_146870_();
                    }
                }
                r.p.m_20242_(false);
                r.p.m_183634_();
                it.remove();
                continue;
            }
            r.target.m_20256_(r.pin.m_82546_(r.target.m_20182_()).m_82490_(0.5D));
            r.target.f_19864_ = true;
            r.target.m_183634_();
            // The scrolls spiral up round you like two dragons, and carry you up between them.
            double rise = Math.min(1.0D, r.t / (double) RAIN_FROM);
            Vec3 above = r.start.m_82520_(0.0D, 9.0D * rise, 0.0D);
            for (int i = 0; i < 2; i++) {
                if (r.scrolls[i] == null) {
                    continue;
                }
                double a = r.t * 0.5D + i * Math.PI;
                Vec3 at = above.m_82520_(Math.cos(a) * 1.6D, 0.5D + Math.sin(r.t * 0.2D) * 0.3D, Math.sin(a) * 1.6D);
                r.scrolls[i].m_146922_((float) Math.toDegrees(a));
                r.scrolls[i].m_6021_(at.f_82479_, at.f_82480_, at.f_82481_);
                level.m_8767_(ParticleTypes.f_123796_, at.f_82479_, at.f_82480_, at.f_82481_, 2, 0.1D, 0.1D, 0.1D, 0.01D);
            }
            r.p.m_20256_(above.m_82546_(r.p.m_20182_()).m_82490_(0.5D));
            r.p.f_19864_ = true;
            if (r.t == RAIN_FROM) {
                NinjaCombat.scSound(r.p, "movement", SoundEvents.f_12317_, 2.0F, 1.0F);
            }
            if (r.t >= RAIN_FROM && r.t < RAIN_TO) {
                // The rain of weapons, from all round above you down onto them: shuriken, kunai and senbon.
                for (int i = 0; i < RAIN_PER_TICK; i++) {
                    Vec3 from = r.p.m_20182_().m_82520_((Math.random() - 0.5D) * 7.0D, 1.0D + Math.random() * 2.5D, (Math.random() - 0.5D) * 7.0D);
                    Vec3 on = mid(r.target).m_82520_((Math.random() - 0.5D) * 2.0D, (Math.random() - 0.5D) * 1.0D, (Math.random() - 0.5D) * 2.0D);
                    throwOne(r.p, from, on.m_82546_(from).m_82541_(), 2.4F + (float) Math.random() * 0.6F, RAIN_SHARE, (r.t + i) % 3, r);
                }
                if (r.t % 3 == 0) {
                    NinjaCombat.scSound(r.p, "shuriken1", SoundEvents.f_12317_, 1.0F, 0.9F + (float) Math.random() * 0.3F);
                }
            }
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Later l : new ArrayList<>(LATER)) {
            if (--l.left()[0] <= 0) {
                LATER.remove(l);
                l.run().run();
            }
        }
        tickHoming();
        tickWindmills();
        tickWires();
        tickRains();
        sweepShots();
    }
}
