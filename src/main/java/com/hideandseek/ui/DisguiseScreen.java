package com.hideandseek.ui;

import com.hideandseek.game.Props;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Prop hunt (P): pick what you look like to everyone with the mod. The short list by default; with the host's
 * "Disguise as anything" setting, a search over every block and mob in the game.
 */
public class DisguiseScreen extends com.hideandseek.compat.CompatScreen {
    private static String query = "";
    private static boolean mobsTab;
    private static int page;
    private TextFieldWidget search;
    private int pages = 1, matches;

    public DisguiseScreen() {
        super(Text.literal("Disguise"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static boolean any() {
        Session s = Session.get();
        return s != null && s.state.settings.propsAny;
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
        int cols = 4, bw = Math.min(110, (width - 20) / cols - 4), bh = 18;
        int x0 = width / 2 - (cols * (bw + 4)) / 2, y = 34;
        addDrawableChild(ButtonWidget.builder(Text.literal("Be yourself"), b -> pick(null)).dimensions(width / 2 - 60, y, 120, bh).build());
        y += 24;
        if (!any()) {
            int i = 0;
            for (String b : Props.BLOCKS) grid("block:" + b, i++, x0, y, bw, bh, cols);
            y += ((Props.BLOCKS.size() + cols - 1) / cols) * (bh + 3) + 14;
            i = 0;
            for (String mob : Props.MOBS) grid("mob:" + mob, i++, x0, y, bw, bh, cols);
            return;
        }
        // anything: tabs, a search box and pages
        int tw = cols * (bw + 4) - 4;
        addDrawableChild(ButtonWidget.builder(Text.literal((mobsTab ? "" : "▶ ") + "Blocks"), b -> {
            mobsTab = false;
            page = 0;
            clearAndInit();
        }).dimensions(x0, y, 70, bh).build());
        addDrawableChild(ButtonWidget.builder(Text.literal((mobsTab ? "▶ " : "") + "Mobs"), b -> {
            mobsTab = true;
            page = 0;
            clearAndInit();
        }).dimensions(x0 + 74, y, 70, bh).build());
        search = new TextFieldWidget(textRenderer, x0 + 148, y, tw - 148, bh, Text.literal("Search"));
        search.setMaxLength(40);
        search.setText(query);
        search.setPlaceholder(Text.literal("Search, e.g. dragon").formatted(net.minecraft.util.Formatting.DARK_GRAY));
        search.setChangedListener(t -> {
            if (!t.equals(query)) {
                query = t;
                page = 0;
                clearAndInit();
            }
        });
        addDrawableChild(search);
        setInitialFocus(search);
        y += bh + 8;

        List<String> found = new ArrayList<>();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (String id : mobsTab ? Props.allMobs() : Props.allBlocks()) {
            if (q.isEmpty() || id.contains(q.replace(' ', '_')) || Props.label(id).toLowerCase(Locale.ROOT).contains(q)) found.add(id);
        }
        matches = found.size();
        int rows = Math.max(1, (height - y - 34) / (bh + 3)), per = rows * cols;
        pages = Math.max(1, (found.size() + per - 1) / per);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < per && page * per + i < found.size(); i++) grid(found.get(page * per + i), i, x0, y, bw, bh, cols);
        int by = height - 26;
        addDrawableChild(ButtonWidget.builder(Text.literal("◀"), b -> {
            page = Math.max(0, page - 1);
            clearAndInit();
        }).dimensions(width / 2 - 70, by, 30, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal("▶"), b -> {
            page = Math.min(pages - 1, page + 1);
            clearAndInit();
        }).dimensions(width / 2 + 40, by, 30, 20).build()).active = page < pages - 1;
    }

    private void grid(String id, int i, int x0, int y, int bw, int bh, int cols) {
        String label = textRenderer.trimToWidth(Props.label(id), bw - 6);
        addDrawableChild(ButtonWidget.builder(Text.literal(label), btn -> pick(id))
                .dimensions(x0 + (i % cols) * (bw + 4), y + (i / cols) * (bh + 3), bw, bh).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Prop hunt: what do you want to look like?", width / 2, 12, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Your hitbox stays a player: seekers can still tag you.", width / 2, 22, 0xFFAAAAAA);
        if (any()) {
            ctx.drawCenteredTextWithShadow(textRenderer, matches == 0 ? "Nothing found" : (page + 1) + " / " + pages + "  (" + matches + ")",
                    width / 2, height - 20, 0xFFAAAAAA);
        }
    }
}
