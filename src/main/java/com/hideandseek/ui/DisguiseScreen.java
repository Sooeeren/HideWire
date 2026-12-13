package com.hideandseek.ui;

import com.hideandseek.game.Props;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.HashMap;
import java.util.Map;

/** Prop hunt (P): pick what you look like to everyone with the mod. */
public class DisguiseScreen extends com.hideandseek.compat.CompatScreen {
    public DisguiseScreen() {
        super(Text.literal("Disguise"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void pick(String id) {
        Session s = Session.get();
        if (s == null) return;
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        s.request(Msg.DISGUISE, body);
        Hud.toast("You now look like: " + Props.label(id), 0xFF81C784);
        close();
    }

    @Override
    protected void init() {
        int cols = 4, bw = Math.min(100, (width - 20) / cols - 4), bh = 18;
        int x0 = width / 2 - (cols * (bw + 4)) / 2, y = 34;
        addDrawableChild(ButtonWidget.builder(Text.literal("Be yourself"), b -> pick(null)).dimensions(width / 2 - 60, y, 120, bh).build());
        y += 26;
        int i = 0;
        for (String b : Props.BLOCKS) {
            String id = "block:" + b;
            addDrawableChild(ButtonWidget.builder(Text.literal(Props.label(id)), btn -> pick(id))
                    .dimensions(x0 + (i % cols) * (bw + 4), y + (i / cols) * (bh + 3), bw, bh).build());
            i++;
        }
        y += ((Props.BLOCKS.size() + cols - 1) / cols) * (bh + 3) + 14;
        i = 0;
        for (String mob : Props.MOBS) {
            String id = "mob:" + mob;
            addDrawableChild(ButtonWidget.builder(Text.literal(Props.label(id)), btn -> pick(id))
                    .dimensions(x0 + (i % cols) * (bw + 4), y + (i / cols) * (bh + 3), bw, bh).build());
            i++;
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Prop hunt: what do you want to look like?", width / 2, 12, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Your hitbox stays a player: seekers can still tag you.", width / 2, 22, 0xFFAAAAAA);
    }
}
