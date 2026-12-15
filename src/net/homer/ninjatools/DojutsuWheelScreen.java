package net.homer.ninjatools;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * Dojutsu wheel: every eye in your inventory around a ring, plus Close Eyes on top. Hold the key, point, let go;
 * or tap the key and click.
 *
 * SRG names: m_7933_ keyPressed, m_7920_ keyReleased, m_6375_ mouseClicked, m_6348_ mouseReleased,
 * m_90832_ matches, m_90830_ matchesMouse, m_280203_ renderFakeItem, m_280168_ pose, m_280137_ drawCenteredString,
 * m_7379_ onClose, m_41786_ getHoverName, m_7043_ isPauseScreen, m_7856_ init.
 */
final class DojutsuWheelScreen extends Screen {
    private static final int INNER = 34;
    private static final int OUTER = 96;
    private static final int ICON_RADIUS = 66;
    private static final float ICON_SCALE = 1.75F;
    private static final int SEGMENTS = 96;
    /** Let go sooner than this with nothing picked: it was a tap, so the wheel stays open for a click. */
    private static final long TAP_MS = 250L;

    private record Option(int slot, ItemStack stack, Component name) {
    }

    private final KeyMapping key;
    private final List<Option> options = new ArrayList<>();
    private final long openedAt = System.currentTimeMillis();
    private int hovered = -1;

    DojutsuWheelScreen(KeyMapping key) {
        super(Component.m_237113_("Dojutsu"));
        this.key = key;
    }

    @Override
    protected void m_7856_() {
        options.clear();
        options.add(new Option(-1, ItemStack.f_41583_, Component.m_237113_("Close Eyes")));
        // Dojutsu slots (EyeSlots): your Left and Right eye.
        EyeSlotsClient.Eyes e = EyeSlotsClient.mine();
        if (e != null) {
            ItemStack head = this.f_96541_.f_91074_.m_6844_(EquipmentSlot.HEAD);
            ItemStack l = e.active() == EyeSlots.LEFT ? head : e.left();
            ItemStack r = e.active() == EyeSlots.RIGHT ? head : e.right();
            if (!l.m_41619_()) {
                options.add(new Option(-10, l, Component.m_237113_("Left eye: ").m_7220_(l.m_41786_())));
            }
            if (!r.m_41619_()) {
                options.add(new Option(-11, r, Component.m_237113_("Right eye: ").m_7220_(r.m_41786_())));
            }
        }
        // Using the slots: only Left / Right / Close (inventory eyes here were worn the old way, on both eyes: user confused).
        if (options.size() > 1) {
            return;
        }
        Inventory inv = this.f_96541_.f_91074_.m_150109_();
        for (int i = 0; i < inv.f_35974_.size(); i++) {
            ItemStack stack = inv.m_8020_(i);
            if (DojutsuWheel.isEye(stack)) {
                options.add(new Option(i, stack, stack.m_41786_()));
            }
        }
    }

    private int centerX() {
        return this.f_96543_ / 2;
    }

    private int centerY() {
        return this.f_96544_ / 2;
    }

    private double step() {
        return Math.PI * 2.0D / options.size();
    }

    /** Top of the ring is option 0, going clockwise. */
    private double angleOf(int option) {
        return option * step() - Math.PI / 2.0D;
    }

    /** The option the mouse points at from the middle, however far out, or -1 in the middle. */
    private int optionAt(double mouseX, double mouseY) {
        double dx = mouseX - centerX();
        double dy = mouseY - centerY();
        if (dx * dx + dy * dy < INNER * INNER / 4.0D) {
            return -1;
        }
        double a = Math.atan2(dy, dx) + Math.PI / 2.0D + step() / 2.0D;
        a = (a % (Math.PI * 2.0D) + Math.PI * 2.0D) % (Math.PI * 2.0D);
        return Math.min((int) (a / step()), options.size() - 1);
    }

    private void pick(int option) {
        if (option >= 0) {
            NinjaNet.sendAction(NinjaNet.DOJUTSU, options.get(option).slot());
        }
        m_7379_();
    }

    private void released() {
        if (hovered >= 0 || System.currentTimeMillis() - openedAt >= TAP_MS) {
            pick(hovered);
        }
    }

    @Override
    public boolean m_7920_(int keyCode, int scanCode, int modifiers) {
        if (key.m_90832_(keyCode, scanCode)) {
            released();
            return true;
        }
        return super.m_7920_(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean m_6348_(double mouseX, double mouseY, int button) {
        if (key.m_90830_(button)) {
            released();
            return true;
        }
        return super.m_6348_(mouseX, mouseY, button);
    }

    @Override
    public boolean m_6375_(double mouseX, double mouseY, int button) {
        if (button == 0) {
            pick(optionAt(mouseX, mouseY));
            return true;
        }
        return super.m_6375_(mouseX, mouseY, button);
    }

    @Override
    public void m_88315_(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hovered = optionAt(mouseX, mouseY);
        ring(g, 0, Math.PI * 2.0D, INNER, OUTER, 0xB0101014);
        if (hovered >= 0) {
            ring(g, angleOf(hovered) - step() / 2.0D, step(), INNER, OUTER, 0xC0B02020);
        }
        for (int i = 0; i < options.size(); i++) {
            double a = angleOf(i);
            int x = centerX() + (int) Math.round(Math.cos(a) * ICON_RADIUS);
            int y = centerY() + (int) Math.round(Math.sin(a) * ICON_RADIUS);
            Option o = options.get(i);
            if (o.slot() == -1) {
                g.m_280137_(this.f_96547_, "X", x, y - 4, i == hovered ? 0xFFFF55 : 0xFFFFFF);
                continue;
            }
            PoseStack pose = g.m_280168_();
            pose.m_85836_();
            pose.m_252880_(x, y, 0.0F);
            pose.m_85841_(ICON_SCALE, ICON_SCALE, 1.0F);
            g.m_280203_(o.stack(), -8, -8);
            pose.m_85849_();
        }
        ItemStack worn = this.f_96541_.f_91074_.m_6844_(EquipmentSlot.HEAD);
        if (hovered >= 0) {
            g.m_280653_(this.f_96547_, options.get(hovered).name(), centerX(), centerY() - 4, 0xFFFFFF);
        } else if (DojutsuWheel.isEye(worn)) {
            g.m_280203_(worn, centerX() - 8, centerY() - 8);
        }
    }

    /** A filled ring slice as a triangle strip; sweep 2 pi = the whole ring. */
    static void ring(GuiGraphics g, double start, double sweep, float inner, float outer, int argb) {
        float a = (argb >>> 24) / 255.0F;
        float r = (argb >> 16 & 255) / 255.0F;
        float gr = (argb >> 8 & 255) / 255.0F;
        float b = (argb & 255) / 255.0F;
        Matrix4f m = g.m_280168_().m_85850_().m_252922_();
        int cx = g.m_280182_() / 2;
        int cy = g.m_280206_() / 2;
        int n = Math.max(2, (int) Math.ceil(SEGMENTS * sweep / (Math.PI * 2.0D)));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::m_172811_);
        BufferBuilder buf = Tesselator.m_85913_().m_85915_();
        buf.m_166779_(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.f_85815_);
        for (int i = 0; i <= n; i++) {
            double t = start + sweep * i / n;
            float c = (float) Math.cos(t);
            float s = (float) Math.sin(t);
            buf.m_252986_(m, cx + c * outer, cy + s * outer, 0.0F).m_85950_(r, gr, b, a).m_5752_();
            buf.m_252986_(m, cx + c * inner, cy + s * inner, 0.0F).m_85950_(r, gr, b, a).m_5752_();
        }
        Tesselator.m_85913_().m_85914_();
        RenderSystem.disableBlend();
    }

    @Override
    public boolean m_7043_() {
        return false;
    }
}
