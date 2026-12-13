package com.hideandseek.ui;

import com.hideandseek.HnsConfig;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Mod settings (from ModMenu, or the Hide & Seek menu): relay, HUD layout, game presets. */
public class ConfigScreen extends com.hideandseek.compat.CompatScreen {
    private final Screen parent;
    private TextFieldWidget broker;

    public ConfigScreen(Screen parent) {
        super(Text.literal("Hide & Seek settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = 240, x = width / 2 - w / 2, y = 50;
        broker = new TextFieldWidget(textRenderer, x, y, w, 20, Text.literal("Relay"));
        broker.setMaxLength(200);
        broker.setText(HnsConfig.get().broker);
        broker.setTooltip(Tooltip.of(Text.literal("MQTT relay everyone in a room connects to. tcp://, ssl://, ws:// and wss:// work. "
                + "Everyone in the room must use the same one. Takes effect the next time you host or join.")));
        addDrawableChild(broker);
        y += 24;
        addDrawableChild(ButtonWidget.builder(Text.literal("Default relay (HiveMQ public)"), b -> broker.setText("tcp://broker.hivemq.com:1883"))
                .dimensions(x, y, w, 20).build());
        y += 30;
        addDrawableChild(ButtonWidget.builder(Text.literal("Move HUD pieces..."), b -> client.setScreen(new HudLayoutScreen(this)))
                .dimensions(x, y, w, 20).build());
        y += 24;
        ButtonWidget presets = ButtonWidget.builder(Text.literal("Game setting presets..."), b -> client.setScreen(HostSettingsScreen.presets(this)))
                .dimensions(x, y, w, 20).tooltip(Tooltip.of(Text.literal("Save and load sets of game rules. Works best while hosting a room."))).build();
        addDrawableChild(presets);
        y += 24;
        addDrawableChild(ButtonWidget.builder(Text.literal("About Hide & Seek..."), b -> client.setScreen(new AboutScreen(this)))
                .dimensions(x, y, w, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close()).dimensions(width / 2 - 75, height - 28, 150, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Hide & Seek settings", width / 2, 14, 0xFFFFFFFF);
        ctx.drawTextWithShadow(textRenderer, "Relay:", width / 2 - 120, 39, 0xFFAAAAAA);
        if (Session.get() != null) {
            ctx.drawCenteredTextWithShadow(textRenderer, "You're in a room: a new relay is used from the next room on.", width / 2, height - 44, 0xFF888888);
        }
    }

    @Override
    public void close() {
        String b = broker.getText().trim();
        if (!b.isEmpty() && !b.equals(HnsConfig.get().broker)) {
            HnsConfig.get().broker = b;
            HnsConfig.save();
        }
        if (client != null) client.setScreen(parent);
    }
}
