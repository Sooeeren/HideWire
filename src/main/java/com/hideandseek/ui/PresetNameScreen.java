package com.hideandseek.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/** Asks for a name to save the current settings under. */
public class PresetNameScreen extends com.hideandseek.compat.CompatScreen {
    private final Screen parent;
    private final Consumer<String> onSave;
    private TextFieldWidget field;

    public PresetNameScreen(Screen parent, Consumer<String> onSave) {
        super(Text.literal("Save preset"));
        this.parent = parent;
        this.onSave = onSave;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        field = new TextFieldWidget(textRenderer, width / 2 - 100, height / 2 - 20, 200, 20, Text.literal("Name"));
        field.setMaxLength(32);
        addDrawableChild(field);
        setInitialFocus(field);
        addDrawableChild(ButtonWidget.builder(Text.literal("Save"), b -> save()).dimensions(width / 2 - 100, height / 2 + 6, 98, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Cancel"), b -> close()).dimensions(width / 2 + 2, height / 2 + 6, 98, 20).build());
    }

    private void save() {
        String name = field.getText().trim();
        if (name.isEmpty()) return;
        onSave.accept(name);
        close();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER) {
            save();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Name for this preset:", width / 2, height / 2 - 34, 0xFFFFFFFF);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
