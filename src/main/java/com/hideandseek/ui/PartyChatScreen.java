package com.hideandseek.ui;

import com.hideandseek.game.PartyChat;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import org.lwjgl.glfw.GLFW;

/**
 * The vanilla chat box, but Enter sends the line to the Hide &amp; Seek room instead of the server.
 * Party lines show up in the normal chat window with a [Party] prefix.
 */
public class PartyChatScreen extends ChatScreen {
    public PartyChatScreen() {
        super("");
    }

    @Override
    protected void init() {
        super.init();
        chatField.setMaxLength(PartyChat.MAX_LEN);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            String text = chatField.getText();
            if (!text.isBlank()) client.inGameHud.getChatHud().addToMessageHistory(text);
            PartyChat.send(text);
            client.setScreen(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        String hint = "Party chat: only players in your Hide & Seek room see this";
        int w = textRenderer.getWidth(hint) + 6;
        ctx.fill(2, height - 27, 2 + w, height - 16, 0x80000000);
        ctx.drawTextWithShadow(textRenderer, hint, 5, height - 25, 0xFF55FFFF);
    }
}
