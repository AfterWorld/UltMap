package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.hud.Draw;
import com.ultpanda.ultmap.hud.MinimapLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Drag the real minimap anywhere on screen. The game stays visible behind this screen,
 * so you see exactly where it will sit. Snaps to the screen's edges and center.
 */
public final class LayoutScreen extends Screen {
    private static final int SNAP = 6;
    private final Screen parent;
    private boolean dragging;
    private double grabDx, grabDy;

    public LayoutScreen(Screen parent) {
        super(Component.literal("Move minimap"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        addRenderableWidget(btn(cx - 104, cy - 10, 50, "Size -", () -> resize(-10)));
        addRenderableWidget(btn(cx - 50, cy - 10, 100, "Done", this::back));
        addRenderableWidget(btn(cx + 54, cy - 10, 50, "Size +", () -> resize(10)));
        addRenderableWidget(btn(cx - 104, cy + 14, 102, "Top left", () -> place(0, 0)));
        addRenderableWidget(btn(cx + 2, cy + 14, 102, "Top right", () -> place(1, 0)));
        addRenderableWidget(btn(cx - 104, cy + 38, 102, "Bottom left", () -> place(0, 1)));
        addRenderableWidget(btn(cx + 2, cy + 38, 102, "Bottom right", () -> place(1, 1)));
    }

    private Button btn(int x, int y, int w, String label, Runnable action) {
        return Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build();
    }

    private void resize(int delta) {
        Settings s = Settings.get();
        s.size = Math.max(Settings.MIN_SIZE, Math.min(Settings.MAX_SIZE, s.size + delta));
        Settings.save();
    }

    private void place(double fx, double fy) {
        Settings s = Settings.get();
        s.posX = fx;
        s.posY = fy;
        Settings.save();
    }

    private MinimapLayout layout() {
        return MinimapLayout.compute(width, height, Settings.get());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        MinimapLayout l = layout();
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && l.contains(event.x(), event.y())) {
            dragging = true;
            grabDx = event.x() - l.x();
            grabDy = event.y() - l.y();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
        MinimapLayout l = layout();
        int nx = (int) Math.round(event.x() - grabDx);
        int ny = (int) Math.round(event.y() - grabDy);
        // Snap to the horizontal and vertical center lines.
        int centerX = (width - l.size()) / 2, centerY = (height - l.size()) / 2;
        if (Math.abs(nx - centerX) <= SNAP) nx = centerX;
        if (Math.abs(ny - centerY) <= SNAP) ny = centerY;
        double[] f = l.toFractions(nx, ny);
        // Snap to the edges.
        if (f[0] < 0.02) f[0] = 0;
        if (f[0] > 0.98) f[0] = 1;
        if (f[1] < 0.02) f[1] = 0;
        if (f[1] > 0.98) f[1] = 1;
        Settings s = Settings.get();
        s.posX = f[0];
        s.posY = f[1];
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            Settings.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    /** No background: the game and the real minimap stay visible while you move it. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        MinimapLayout l = layout();
        int color = dragging || l.contains(mouseX, mouseY) ? 0xFFFFD866 : 0xC0FFFFFF;
        Draw.frame(g, l.x() - 6, l.y() - 7, l.x() + l.size() + 7, l.y() + l.size() + l.infoHeight() + 1, color);
        if (dragging) {
            g.fill(width / 2, 0, width / 2 + 1, height, 0x40FFFFFF);
            g.fill(0, height / 2, width, height / 2 + 1, 0x40FFFFFF);
        }
        int cx = width / 2, cy = height / 2;
        g.fill(cx - 112, cy - 40, cx + 112, cy + 64, 0xB0000000);
        String hint = "Drag the minimap anywhere";
        g.text(font, hint, cx - font.width(hint) / 2, cy - 30, 0xFFFFFFFF, true);
        String size = "Size: " + Settings.get().size;
        g.text(font, size, cx - font.width(size) / 2, cy - 21 + Draw.LINE_H - 9, 0xFFB8BEC8, false);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void back() {
        Settings.save();
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
