package net.homer.ninjatools;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * "Jutsu Pouch" button next to your inventory screen (E, survival or creative): opens the Jutsu Pouch inventory
 * (JutsuBar.openPouch, a chest-style screen you drag releases in and out of). No new key.
 *
 * SRG names: m_280509_ fill, m_280056_ drawString.
 */
final class PouchPanel {
    private static final int W = 70;
    private static final int H = 20;

    private PouchPanel() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Post.class, PouchPanel::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, ScreenEvent.MouseButtonPressed.Pre.class, PouchPanel::onClick);
    }

    private static int[] box(Screen screen) {
        if (!(screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen)
                || !(screen instanceof AbstractContainerScreen<?> s)) {
            return null;
        }
        int x = s.getGuiLeft() - W - 4;
        if (x < 2) {
            x = s.getGuiLeft() + s.getXSize() + 4;
        }
        return new int[] {x, s.getGuiTop()};
    }

    private static void onRender(ScreenEvent.Render.Post e) {
        int[] b = box(e.getScreen());
        if (b == null) {
            return;
        }
        GuiGraphics g = e.getGuiGraphics();
        Font font = Minecraft.m_91087_().f_91062_;
        boolean hot = e.getMouseX() >= b[0] && e.getMouseX() < b[0] + W && e.getMouseY() >= b[1] && e.getMouseY() < b[1] + H;
        g.m_280168_().m_85836_();
        g.m_280168_().m_252880_(0.0F, 0.0F, 400.0F);
        g.m_280509_(b[0], b[1], b[0] + W, b[1] + H, 0xFF000000);
        g.m_280509_(b[0] + 1, b[1] + 1, b[0] + W - 1, b[1] + H - 1, hot ? 0xFFDADADA : 0xFFC6C6C6);
        g.m_280056_(font, "Jutsu Pouch", b[0] + (W - font.m_92895_("Jutsu Pouch")) / 2, b[1] + 6, 0x303030, false);
        g.m_280168_().m_85849_();
    }

    private static void onClick(ScreenEvent.MouseButtonPressed.Pre e) {
        int[] b = box(e.getScreen());
        if (b == null || e.getButton() != 0
                || e.getMouseX() < b[0] || e.getMouseX() >= b[0] + W || e.getMouseY() < b[1] || e.getMouseY() >= b[1] + H) {
            return;
        }
        e.setCanceled(true);
        NinjaNet.sendAction(NinjaNet.OPEN_POUCH, 0.0F);
    }
}
