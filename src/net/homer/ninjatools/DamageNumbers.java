package net.homer.ninjatools;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Floating damage numbers: damage a player deals (after armor and /playerdamage) pops out of the target as a text
 * display that rises and vanishes after a second. Hits on the same target in the same tick add up into one number;
 * the color and size grow with the damage. Seen by everyone nearby. Off together with fist combat.
 *
 * Leftover numbers (server stopped mid-float) carry a tag and are refused when they load again.
 *
 * SRG names: f_268607_ TEXT_DISPLAY, m_20642_ create(tag, level), m_129359_ parseTag, m_6034_ setPos,
 * m_146870_ discard, m_19880_ getTags, m_217043_ getRandom, m_188500_ nextDouble.
 */
final class DamageNumbers {
    private static final String TAG = "ninjatools_damage_number";
    private static final long LIFETIME = 20L;
    private static final double RISE_PER_TICK = 0.04D;

    private record Live(Entity entity, long until) {
    }

    private static final Map<LivingEntity, Float> PENDING = new WeakHashMap<>();
    private static final List<Live> LIVE = new ArrayList<>();
    private static final Set<Entity> OURS = Collections.newSetFromMap(new WeakHashMap<>());

    private DamageNumbers() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(DamageNumbers::onDamage);
        MinecraftForge.EVENT_BUS.addListener(DamageNumbers::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(DamageNumbers::onJoin);
    }

    private static void onDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target.m_9236_().m_5776_() || event.getAmount() <= 0.0F || !NinjaCombat.enabled.get()
                || !(event.getSource().m_7639_() instanceof ServerPlayer attacker) || attacker == target) {
            return;
        }
        PENDING.merge(target, event.getAmount(), Float::sum);
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (Map.Entry<LivingEntity, Float> e : PENDING.entrySet()) {
            spawn(e.getKey(), e.getValue());
        }
        PENDING.clear();
        Iterator<Live> it = LIVE.iterator();
        while (it.hasNext()) {
            Live l = it.next();
            Entity e = l.entity();
            if (e.m_213877_() || e.m_9236_().m_46467_() >= l.until()) {
                e.m_146870_();
                it.remove();
            } else {
                e.m_6034_(e.m_20185_(), e.m_20186_() + RISE_PER_TICK, e.m_20189_());
            }
        }
    }

    /** Numbers left over from a stopped server shouldn't come back. */
    private static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (!event.getLevel().m_5776_() && e.m_19880_().contains(TAG) && !OURS.contains(e)) {
            event.setCanceled(true);
        }
    }

    private static void spawn(LivingEntity target, float amount) {
        ServerLevel level = (ServerLevel) target.m_9236_();
        String text = amount < 10.0F ? String.format(Locale.ROOT, "%.1f", amount) : String.valueOf(Math.round(amount));
        String color = amount >= 14.0F ? "#FF3333" : amount >= 8.0F ? "#FFAA00" : amount >= 4.0F ? "#FFFF55" : "#FFFFFF";
        boolean big = amount >= 14.0F;
        float scale = big ? 1.8F : amount >= 8.0F ? 1.4F : 1.1F;
        String nbt = "{id:\"minecraft:text_display\",Tags:[\"" + TAG + "\"],billboard:\"center\",see_through:1b,shadow:1b,"
                + "background:0,brightness:{sky:15,block:15},"
                + "text:'{\"text\":\"" + text + "\",\"color\":\"" + color + "\",\"bold\":" + big + "}',"
                + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],"
                + "scale:[" + scale + "f," + scale + "f," + scale + "f]}}";
        CompoundTag tag;
        try {
            tag = TagParser.m_129359_(nbt);
        } catch (CommandSyntaxException ex) {
            return;
        }
        EntityType.m_20642_(tag, level).ifPresent(e -> {
            double dx = (target.m_217043_().m_188500_() - 0.5D) * 0.8D;
            double dz = (target.m_217043_().m_188500_() - 0.5D) * 0.8D;
            e.m_6034_(target.m_20185_() + dx, target.m_20186_() + target.m_20206_() + 0.3D, target.m_20189_() + dz);
            OURS.add(e);
            if (level.m_7967_(e)) {
                LIVE.add(new Live(e, level.m_46467_() + LIFETIME));
            }
        });
    }
}
