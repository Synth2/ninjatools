package net.homer.ninjatools;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * What's recharging, bottom right: name, seconds left, a shrinking bar. Counted down here from the server's Cooldown
 * packet (Cooldowns).
 *
 * SRG names: m_21224_ isDeadOrDying, f_92062_ hideGui, m_85445_ getGuiScaledWidth, m_85446_ getGuiScaledHeight.
 */
final class CooldownHud {
    private static final int ROW = 13;
    private static final int WIDTH = 104;

    private static final class Entry {
        int left;
        final int total;
        final boolean fixed;

        Entry(int total, boolean fixed) {
            this.left = total;
            this.total = total;
            this.fixed = fixed;
        }
    }

    private static final Map<String, Entry> ROWS = new LinkedHashMap<>();

    private CooldownHud() {
    }

    static void set(String name, int ticks, boolean fixed) {
        if (name.isEmpty()) {
            ROWS.values().removeIf(e -> !e.fixed);
            return;
        }
        ROWS.put(name, new Entry(ticks, fixed));
    }

    static void tick(Minecraft mc) {
        if (mc.f_91074_ == null || mc.f_91074_.m_21224_()) {
            ROWS.clear();
            return;
        }
        for (Iterator<Entry> it = ROWS.values().iterator(); it.hasNext();) {
            if (--it.next().left <= 0) {
                it.remove();
            }
        }
    }

    static void draw(GuiGraphics g, Minecraft mc) {
        if (ROWS.isEmpty() || mc.f_91066_.f_92062_) {
            return;
        }
        int right = mc.m_91268_().m_85445_() - 4;
        int y = mc.m_91268_().m_85446_() - 4 - ROWS.size() * ROW;
        for (Map.Entry<String, Entry> row : ROWS.entrySet()) {
            Entry e = row.getValue();
            String time = (e.left + 19) / 20 + "s";
            g.m_280509_(right - WIDTH, y, right, y + ROW - 1, 0x90000000);
            g.m_280509_(right - WIDTH, y + ROW - 2, right - WIDTH + WIDTH * e.left / e.total, y + ROW - 1, 0xFFFF5533);
            g.m_280056_(mc.f_91062_, row.getKey(), right - WIDTH + 2, y + 2, 0xDDDDDD, false);
            g.m_280056_(mc.f_91062_, time, right - 2 - mc.f_91062_.m_92895_(time), y + 2, 0xFFFFFF, false);
            y += ROW;
        }
    }
}
