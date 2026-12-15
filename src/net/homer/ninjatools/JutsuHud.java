package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.narutomod.Chakra;
import net.narutomod.client.KeyBinds;
import net.narutomod.item.ItemDojutsu;
import net.narutomod.item.ItemJutsu;
import net.narutomod.procedure.GlobalWorldTick;

import java.util.ArrayList;
import java.util.List;

/**
 * Bottom-left jutsu panel (user 2026-11-12, after Jujutsu Craft's technique display, adapted to ShinobiCraft):
 * - Holding a release item (ItemJutsu.Base): its icon, chakra, the selected jutsu (rank), cost per power, cooldown,
 *   mastery, a power bar while you charge (hold right click), and the keys (Cycle Jutsu to change).
 * - Wearing an eye (ItemDojutsu.Base) with the main hand not on a release: chakra and what Jutsu 1/2/3 do, read from
 *   the eye's own tooltip ("Jutsu 1: Amaterasu..."), with your real key names.
 * Client only, drawn from NinjaToolsClient.onRenderGui.
 *
 * SRG names: m_21205_ getMainHandItem, m_6844_ getItemBySlot, m_6117_ isUsingItem, m_21211_ getUseItem, m_21212_
 * getUseItemRemainingTicks, m_41651_ getTooltipLines, f_256752_ TooltipFlag NORMAL, m_90863_ getTranslatedKeyMessage,
 * m_126649_ stripFormatting, m_280480_ renderItem, m_280056_ drawString, m_280509_ fill, m_92895_ width, f_91062_ font,
 * m_85445_ / m_85446_ scaled width / height, m_46467_ getGameTime, m_41720_ getItem, m_41619_ isEmpty.
 */
final class JutsuHud {
    private static final int TEXT = 0xFFFF55;
    private static final int DIM = 0x9A9A9A;
    private static final int LINE = 10;
    /** The dial sits this far above the bottom edge (user: "it should be higher"). */
    private static final int RAISE = 40;

    /** The eye's Jutsu lines, read from its tooltip at most every 20 ticks (tooltips are built fresh each call). */
    private static ItemStack eyeCached = ItemStack.f_41583_;
    private static List<String> eyeLines = List.of();
    private static long eyeReadAt;
    /**
     * ShinobiCraft's real charge: the server sends it as an action bar number ("10.0", IJutsuCallback.onUsingTick).
     * getPower on the client uses client-side chakra / mastery modifiers that are not synced, so it lagged behind
     * (user 2026-11-18: SC "10.0" while our bar said 8.6 / 10). The bar shows the server's number while it is fresh.
     */
    private static float serverPower = -1.0F;
    private static long serverPowerAt = Long.MIN_VALUE;

    static void init() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false,
                net.minecraftforge.client.event.ClientChatReceivedEvent.System.class, e -> {
                    if (!e.isOverlay()) {
                        return;
                    }
                    String t = e.getMessage().getString().trim().replace(',', '.');
                    if (t.matches("\\d{1,6}(\\.\\d)?")) {
                        Minecraft mc = Minecraft.m_91087_();
                        serverPower = Float.parseFloat(t);
                        serverPowerAt = mc.f_91073_ != null ? mc.f_91073_.m_46467_() : 0L;
                    }
                });
    }

    /** The charge: the server's number if it came in the last few ticks of this hold, else the client's estimate. */
    private static float power(Minecraft mc, LocalPlayer p, ItemStack stack, ItemJutsu.Base item) {
        long now = mc.f_91073_ != null ? mc.f_91073_.m_46467_() : 0L;
        int held = stack.m_41779_() - p.m_21212_();
        if (serverPower >= 0.0F && now - serverPowerAt <= 6L && now - serverPowerAt <= held + 2L) {
            return serverPower;
        }
        return item.getPower(stack, p, p.m_21212_());
    }

    private JutsuHud() {
    }

    static void draw(GuiGraphics g, Minecraft mc) {
        LocalPlayer p = mc.f_91074_;
        if (p == null || mc.f_91066_.f_92062_ || mc.f_91080_ != null) {
            return;
        }
        ItemStack hand = p.m_21205_();
        ItemStack head = p.m_6844_(EquipmentSlot.HEAD);
        List<String[]> rows = new ArrayList<>();   // {text, colour}
        List<String> hints = new ArrayList<>();
        ItemStack icon;
        try {
            if (hand.m_41720_() instanceof ItemJutsu.Base jutsu && !JutsuBarClient.busy()) {
                icon = hand;
                held(mc, p, hand, jutsu, rows, hints);
            } else if (head.m_41720_() instanceof ItemDojutsu.Base) {
                icon = head;
                eye(mc, p, head, rows);
            } else {
                return;
            }
        } catch (RuntimeException ex) {
            return;   // a ShinobiCraft item in an odd state: just no panel this frame
        }
        if (rows.isEmpty()) {
            return;
        }
        Font font = mc.f_91062_;
        int h = mc.m_91268_().m_85446_();
        int lines = rows.size() + hints.size();
        int x = 30;
        int y = h - 8 - lines * LINE;
        int w = 0;
        for (String[] r : rows) {
            w = Math.max(w, font.m_92895_(r[0]));
        }
        for (String s : hints) {
            w = Math.max(w, font.m_92895_(s) + 12);
        }
        g.m_280509_(2, y - 4, x + w + 6, h - 4, 0x66000000);
        g.m_280480_(icon, 8, y + (rows.size() * LINE - 16) / 2);
        for (String[] r : rows) {
            if (r[0].startsWith("\u0000bar")) {
                bar(g, x, y + 1, Float.parseFloat(r[0].substring(4)), r[1]);
            } else {
                g.m_280056_(font, r[0], x, y, Integer.parseInt(r[1]), true);
            }
            y += LINE;
        }
        for (String s : hints) {
            g.m_280056_(font, s, x + 12, y, DIM, true);
            y += LINE;
        }
    }

    /**
     * The jutsu roulette (user 2026-11-12 picked the "dial" mockup, "it shouldnt obstruct my vision"): bottom-left,
     * no hint lines, no box behind the icons. Five icons on a flat arc, the active one on top in a gold frame, the
     * others smaller and dimmer; under it two lines (release: jutsu (rank) / chakra + ready + mastery) and a power bar
     * while charging. Mouse 5 turns it (JutsuBarClient.cycle).
     */
    private static void dial(GuiGraphics g, Minecraft mc, LocalPlayer p, ItemStack stack, ItemJutsu.Base item) {
        ItemJutsu.JutsuEnum j = item.getCurrentJutsu(stack);
        Font font = mc.f_91062_;
        int h = mc.m_91268_().m_85446_();
        // text lines, bottom up
        String l1 = JutsuBarClient.releaseName(stack) + (j != null ? ": " + j.getName() + " (" + j.rank + ")" : "");
        String l2 = chakra(p);
        int c2 = 0xFFFFFF;
        float charge = -1.0F;
        if (j != null) {
            long ready = item.getJutsuCooldown(stack, j);
            long now = GlobalWorldTick.getTotalWorldTime();
            if (now <= 0L && mc.f_91073_ != null) {
                now = mc.f_91073_.m_46467_();
            }
            l2 += ready < 0L ? "   locked" : ready > now ? "   " + (ready - now + 19L) / 20L + "s" : "   ready";
            if (ready > now || ready < 0L) {
                c2 = 0xFF7755;
            }
            if (p.m_6117_() && p.m_21211_() == stack) {
                charge = Math.min(1.0F, power(mc, p, stack, item) / Math.max(0.01F, item.getMaxPower(stack, p)));
            }
        }
        int x = 6;
        int y2 = h - 6 - LINE - RAISE;
        int y1 = y2 - LINE;
        int w = Math.max(font.m_92895_(l1), font.m_92895_(l2));
        g.m_280509_(x - 3, y1 - 3, x + w + 3, y2 + LINE + 2, 0x50000000);
        g.m_280056_(font, l1, x, y1, TEXT, true);
        g.m_280056_(font, l2, x, y2, c2, true);
        if (charge >= 0.0F) {
            g.m_280509_(x, y1 - 6, x + w, y1 - 4, 0x80000000);
            g.m_280509_(x, y1 - 6, x + Math.round(w * charge), y1 - 4, 0xFF55DDFF);
        }
        // the dial
        List<Integer> slots = JutsuBarClient.slots(p);
        int at = slots.indexOf(JutsuBarClient.activeSlot(p));
        int n = slots.size();
        int cx = x + 40;
        int top = y1 - 30;
        float r = 40.0F;
        for (int k = -2; k <= 2; k++) {
            if (n == 0 || (k != 0 && n < 2) || (Math.abs(k) == 2 && n < 5)) {
                continue;
            }
            ItemStack it = k == 0 ? stack : JutsuBarClient.stackAt(slots.get(Math.floorMod(Math.max(at, 0) + k, n)));
            double a = Math.toRadians(k * 26.0);
            float ix = (float) (cx + r * Math.sin(a));
            float iy = (float) (top + 8 + r * (1.0 - Math.cos(a)));
            float sc = k == 0 ? 1.0F : 0.75F;
            g.m_280168_().m_85836_();
            g.m_280168_().m_252880_(ix, iy, 0.0F);
            g.m_280168_().m_85841_(sc, sc, 1.0F);
            if (k == 0) {
                g.m_280509_(-9, -9, 9, 9, 0xFFFFD040);
                g.m_280509_(-8, -8, 8, 8, 0xCC202020);
            }
            g.m_280480_(it, -8, -8);
            if (k != 0) {
                g.m_280168_().m_252880_(0.0F, 0.0F, 300.0F);
                g.m_280509_(-8, -8, 8, 8, Math.abs(k) == 1 ? 0x50000000 : 0x90000000);
            }
            g.m_280168_().m_85849_();
        }
    }

    private static String chakra(LocalPlayer p) {
        Chakra.PathwayPlayer c = Chakra.pathway(p);
        return "Chakra: " + Math.round(c.getAmount()) + " / " + Math.round(c.getMax());
    }

    private static String key(net.minecraft.client.KeyMapping k) {
        return k.m_90863_().getString().toUpperCase();
    }

    private static void held(Minecraft mc, LocalPlayer p, ItemStack stack, ItemJutsu.Base item, List<String[]> rows, List<String> hints) {
        ItemJutsu.JutsuEnum j = item.getCurrentJutsu(stack);
        if (j == null) {
            return;
        }
        rows.add(new String[] {chakra(p), String.valueOf(TEXT)});
        String release = stack.m_41786_().getString();
        rows.add(new String[] {release + ": " + j.getName() + "  (" + j.rank + ")", String.valueOf(TEXT)});
        double cost = item.getChakraUsage(stack, j, p);
        long ready = item.getJutsuCooldown(stack, j);
        long now = GlobalWorldTick.getTotalWorldTime();
        if (now <= 0L && mc.f_91073_ != null) {
            now = mc.f_91073_.m_46467_();
        }
        String cd = ready < 0L ? "locked" : ready > now ? "cooldown " + (ready - now + 19L) / 20L + "s" : "ready";
        int mastery = Math.round(Math.min(1.0F, item.getXpRatio(stack, j)) * 100.0F);
        rows.add(new String[] {"Cost: " + Math.round(cost) + " x power   " + cd + "   Mastery " + mastery + "%",
                String.valueOf(ready > now || ready < 0L ? 0xFF7755 : TEXT)});
        if (p.m_6117_() && p.m_21211_() == stack) {
            float power = power(mc, p, stack, item);
            float max = Math.max(0.01F, item.getMaxPower(stack, p));
            rows.add(new String[] {"\u0000bar" + Math.min(1.0F, power / max),
                    String.format("%.1f / %.0f   %d chakra", power, max, Math.round(cost * power))});
        }
        if (p.m_21205_() == stack) {
            hints.add(key(KeyBinds.CYCLE_JUTSU) + ": Change");
            hints.add("Hold Right Button: Charge, let go: Use");
        } else {
            hints.add(JutsuBarClient.cycleKey() + ": tap = next jutsu, hold = release wheel");
            hints.add("Hold right click (empty hand): Charge, let go: Cast");
        }
    }

    private static void eye(Minecraft mc, LocalPlayer p, ItemStack head, List<String[]> rows) {
        long t = p.f_19797_;
        if (head != eyeCached || t - eyeReadAt >= 20L || t < eyeReadAt) {
            eyeCached = head;
            eyeReadAt = t;
            eyeLines = readEye(p, head);
        }
        if (eyeLines.isEmpty()) {
            return;
        }
        rows.add(new String[] {head.m_41786_().getString(), String.valueOf(TEXT)});
        rows.add(new String[] {chakra(p), String.valueOf(TEXT)});
        for (String s : eyeLines) {
            rows.add(new String[] {s, String.valueOf(0xFFFFFF)});
        }
    }

    /** "Jutsu 1: Amaterasu, [SHIFT] Extinguish" -> "[Z] Amaterasu, [SHIFT] Extinguish" (and the same for 2, 3). */
    private static List<String> readEye(LocalPlayer p, ItemStack head) {
        List<String> out = new ArrayList<>();
        net.minecraft.client.KeyMapping[] keys = {KeyBinds.JUTSU_KEY_1, KeyBinds.JUTSU_KEY_2, KeyBinds.JUTSU_KEY_3};
        String[] labels = {Component.m_237115_("key.mcreator.specialjutsu1").getString(),
                Component.m_237115_("key.mcreator.specialjutsu2").getString(),
                Component.m_237115_("key.mcreator.specialjutsu3").getString()};
        for (Component line : head.m_41651_(p, TooltipFlag.f_256752_)) {
            String s = ChatFormatting.m_126649_(line.getString());
            if (s == null) {
                continue;
            }
            s = s.trim();
            for (int i = 0; i < 3; i++) {
                if (s.startsWith(labels[i] + ":")) {
                    String what = s.substring(labels[i].length() + 1).trim();
                    if (what.length() > 48) {
                        what = what.substring(0, 46) + "...";
                    }
                    out.add("[" + key(keys[i]) + "] " + what);
                }
            }
            if (s.startsWith("Super (full meter):")) {
                out.add(s);
            }
        }
        return out;
    }

    private static void bar(GuiGraphics g, int x, int y, float share, String label) {
        int w = 80;
        g.m_280509_(x, y, x + w, y + 6, 0xAA202020);
        g.m_280509_(x, y, x + Math.round(w * share), y + 6, share >= 1.0F ? 0xFFFFD040 : 0xFF55C8FF);
        Minecraft mc = Minecraft.m_91087_();
        g.m_280056_(mc.f_91062_, label, x + w + 4, y - 1, 0xFFFFFF, true);
    }
}
