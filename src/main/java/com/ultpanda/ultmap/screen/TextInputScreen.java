package com.ultpanda.ultmap.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** A small "type a name" dialog that returns to the screen it came from. */
public final class TextInputScreen extends Screen {
    private final Screen parent;
    private final String prompt;
    private final Consumer<String> onSave;
    private String value;
    private EditBox box;

    public TextInputScreen(Screen parent, String prompt, String initial, Consumer<String> onSave) {
        super(Component.literal(prompt));
        this.parent = parent;
        this.prompt = prompt;
        this.value = initial == null ? "" : initial;
        this.onSave = onSave;
    }

    @Override
    protected void init() {
        int cx = width / 2, cy = height / 2;
        box = new EditBox(font, cx - 100, cy - 10, 200, 20, Component.literal(prompt));
        box.setMaxLength(32);
        box.setValue(value);
        box.setResponder(v -> value = v);
        addRenderableWidget(box);
        setFocused(box);
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> save()).bounds(cx - 100, cy + 16, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> back()).bounds(cx + 2, cy + 16, 98, 20).build());
    }

    private void save() {
        String v = value.trim();
        if (!v.isEmpty()) onSave.accept(v);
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
        g.text(font, prompt, width / 2 - font.width(prompt) / 2, height / 2 - 28, 0xFFFFFFFF, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
