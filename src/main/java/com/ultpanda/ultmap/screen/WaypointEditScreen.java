package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.hud.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Create or edit one waypoint: name, position and color. */
public final class WaypointEditScreen extends Screen {
    private final Screen parent;
    private final Waypoint target;
    private final boolean isNew;

    private String name, xs, ys, zs;
    private int color;
    private boolean web;
    private String icon;
    private boolean confirmDelete;
    private String error;

    public WaypointEditScreen(Screen parent, Waypoint target, boolean isNew) {
        super(Component.literal(isNew ? "New Waypoint" : "Edit Waypoint"));
        this.parent = parent;
        this.target = target;
        this.isNew = isNew;
        this.name = target.name;
        this.xs = String.valueOf(target.x);
        this.ys = String.valueOf(target.y);
        this.zs = String.valueOf(target.z);
        this.color = target.color;
        this.web = target.web;
        this.icon = Waypoint.validIcon(target.icon);
    }

    @Override
    protected void init() {
        int cx = width / 2, y = height / 2 - 60;
        EditBox nameBox = box(cx - 100, y, 200, name, v -> name = v);
        nameBox.setMaxLength(32);
        setFocused(nameBox);
        y += 34;
        box(cx - 100, y, 64, xs, v -> xs = v);
        box(cx - 32, y, 64, ys, v -> ys = v);
        box(cx + 36, y, 64, zs, v -> zs = v);
        y += 28;
        addRenderableWidget(Button.builder(Component.literal("Color: " + Palette.nameOf(color)), b -> {
            color = Palette.next(color);
            clearWidgets();
            init();
        }).bounds(cx - 100, y, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Web map: " + (web ? "ON" : "OFF")), b -> {
            web = !web;
            clearWidgets();
            init();
        }).bounds(cx + 2, y, 98, 20).build());
        y += 24;
        addRenderableWidget(Button.builder(Component.literal("Icon: " + Waypoint.iconLabel(icon)), b -> {
            icon = Waypoint.nextIcon(icon);
            clearWidgets();
            init();
        }).bounds(cx - 100, y, 200, 20).build());
        y += 28;
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> save()).bounds(cx - 100, y, 64, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> back()).bounds(cx - 32, y, 64, 20).build());
        Button delete = Button.builder(Component.literal(confirmDelete ? "Sure?" : "Delete"), b -> delete())
                .bounds(cx + 36, y, 64, 20).build();
        delete.active = !isNew;
        addRenderableWidget(delete);
    }

    private EditBox box(int x, int y, int w, String value, java.util.function.Consumer<String> responder) {
        EditBox box = new EditBox(font, x, y, w, 20, Component.literal(""));
        box.setMaxLength(12);
        box.setValue(value);
        box.setResponder(responder);
        addRenderableWidget(box);
        return box;
    }

    private void save() {
        int x, y, z;
        try {
            x = Integer.parseInt(xs.trim());
            y = Integer.parseInt(ys.trim());
            z = Integer.parseInt(zs.trim());
        } catch (NumberFormatException e) {
            error = "X, Y and Z must be whole numbers.";
            return;
        }
        target.name = name.isBlank() ? "Waypoint" : name.trim();
        target.x = x;
        target.y = y;
        target.z = z;
        target.color = color;
        target.web = web;
        target.icon = icon;
        if (isNew) {
            MapState.WAYPOINTS.add(target);
        } else {
            MapState.WAYPOINTS.save();
        }
        MapState.markersChanged();
        back();
    }

    private void delete() {
        if (!confirmDelete) {
            confirmDelete = true;
            clearWidgets();
            init();
            return;
        }
        MapState.WAYPOINTS.remove(target);
        MapState.markersChanged();
        back();
    }

    private void back() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int cx = width / 2, y = height / 2 - 60;
        String title = isNew ? "New Waypoint" : "Edit Waypoint";
        g.text(font, title, cx - font.width(title) / 2, y - 30, 0xFFFFFFFF, true);
        g.text(font, "Name", cx - 100, y - 11, 0xFFB8BEC8, false);
        g.text(font, "X", cx - 100, y + 23, 0xFFB8BEC8, false);
        g.text(font, "Y", cx - 32, y + 23, 0xFFB8BEC8, false);
        g.text(font, "Z", cx + 36, y + 23, 0xFFB8BEC8, false);
        Waypoint preview = new Waypoint();
        preview.name = name;
        preview.color = color;
        preview.icon = icon;
        Draw.waypointIcon(g, font, preview, cx + 112, y + 10);
        if (error != null) g.text(font, error, cx - font.width(error) / 2, y + 144, 0xFFFF6B6B, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
