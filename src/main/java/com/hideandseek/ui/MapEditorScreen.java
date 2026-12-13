package com.hideandseek.ui;

import com.google.gson.reflect.TypeToken;
import com.hideandseek.map.*;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Graphical editor: record the map, then draw zones (polygons/rectangles) on it. */
public class MapEditorScreen extends com.hideandseek.compat.CompatScreen {
    private enum Tool { SELECT, POLYGON, RECT, CIRCLE }

    private static final Type ZONE_LIST = new TypeToken<ArrayList<Zone>>() { }.getType();

    private final Screen parent;
    private final MapPack pack;
    private final MapView view = new MapView();
    private Tool tool = Tool.SELECT;
    private Zone selected;
    private final List<int[]> drawing = new ArrayList<>();
    private int[] rectStart, rectEnd;
    private int dragVertex = -1;
    private int[] circleCenter;
    private double circleRadius;
    private int[] moveLast; // while dragging a whole zone
    private boolean panning, moved, centered, unsaved;
    private double pressX, pressY;
    private int listScroll;
    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    public MapEditorScreen(Screen parent, MapPack pack) {
        super(Text.literal("Map editor"));
        this.parent = parent;
        this.pack = pack;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private TileStore tiles() {
        return PackManager.tiles(pack.name);
    }

    // ------------------------------------------------------------------ widgets

    @Override
    protected void init() {
        int panelW = width < 520 ? 120 : 150;
        view.setBounds(4, 28, width - panelW - 12, height - 28 - 16);
        if (!centered) {
            centered = true;
            if (client != null && client.player != null) {
                view.centerOn(client.player.getX(), client.player.getZ());
                view.zoom = 2;
            } else {
                view.fit(pack.zones);
            }
        }

        // toolbar: widths shrink to fit the space left of the side panel
        int avail = width - panelW - 16;
        int[] rel = {46, 46, 52, 44, 52, 36, 36, 38};
        int sum = 0;
        for (int v : rel) sum += v + 2;
        float k = Math.min(1f, avail / (float) sum);
        int x = 4;
        tbw = new int[rel.length];
        for (int i = 0; i < rel.length; i++) tbw[i] = Math.max(24, (int) (rel[i] * k));
        boolean narrow = k < 1f;
        addTool(x, tbw[0], "Select", Tool.SELECT);
        addTool(x += tbw[0] + 2, tbw[1], narrow ? "Poly" : "Polygon", Tool.POLYGON);
        addTool(x += tbw[1] + 2, tbw[2], narrow ? "Rect" : "Rectangle", Tool.RECT);
        addTool(x += tbw[2] + 2, tbw[3], narrow ? "Circ" : "Circle", Tool.CIRCLE);
        x += tbw[3] + 2;
        String rec = TileRecorder.isActive() ? (narrow ? "\u25CF Rec" : "\u25CF Rec ON") : (narrow ? "Rec" : "Rec OFF");
        addDrawableChild(ButtonWidget.builder(Text.literal(rec), b -> {
            if (!TileRecorder.isActive()) PackManager.setActive(pack.name);
            TileRecorder.toggle();
            clearAndInit();
        }).dimensions(x, 4, tbw[4], 20).build());
        x += tbw[4] + 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("Undo"), b -> undo()).dimensions(x, 4, tbw[5], 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Redo"), b -> redo()).dimensions(x += tbw[5] + 2, 4, tbw[6], 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal(unsaved ? "Save*" : "Save"), b -> save()).dimensions(x += tbw[6] + 2, 4, tbw[7], 20).build());

        // right panel
        int px = width - panelW - 4, y = 28;
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close()).dimensions(px, 4, panelW, 20).build());
        List<Zone> zones = pack.zones;
        int listRows = selected == null ? Math.max(1, (height - 110) / 20) : Math.max(1, (height - 200) / 20);
        listScroll = Math.max(0, Math.min(listScroll, zones.size() - listRows));
        for (int i = listScroll; i < Math.min(zones.size(), listScroll + listRows); i++) {
            Zone z = zones.get(i);
            ButtonWidget b = ButtonWidget.builder(Text.literal(textRenderer.trimToWidth((z == selected ? "> " : "") + z.label(), panelW - 8)), btn -> {
                select(z);
                double[] c = z.center();
                view.centerOn(c[0], c[1]);
            }).dimensions(px, y, panelW, 18).build();
            addDrawableChild(b);
            y += 20;
        }
        if (selected == null) { // auto layout, at the bottom of the panel
            int ay = height - 62, half = (panelW - 2) / 2;
            addDrawableChild(ButtonWidget.builder(Text.literal("Auto layout"), b -> autoLayout())
                    .dimensions(px, ay, panelW, 18)
                    .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(
                            "Fill the space around you with " + autoCount + " areas of about " + autoSize + " blocks, in mixed shapes. "
                                    + "Skips ocean, names them after the biome and turns map recording on. "
                                    + "Press again for a new layout (only auto-made areas are replaced).")))
                    .build());
            addDrawableChild(ButtonWidget.builder(Text.literal(autoCount + " areas"), b -> {
                autoCount = autoCount == 4 ? 6 : autoCount == 6 ? 9 : autoCount == 9 ? 12 : 4;
                clearAndInit();
            }).dimensions(px, ay + 20, half, 18).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(autoSize + " blocks"), b -> {
                autoSize = autoSize == 40 ? 60 : autoSize == 60 ? 80 : autoSize == 80 ? 120 : autoSize == 120 ? 160 : 40;
                clearAndInit();
            }).dimensions(px + half + 2, ay + 20, panelW - half - 2, 18).build());
        }
        if (selected != null) {
            y += 6;
            Zone z = selected;
            TextFieldWidget name = new TextFieldWidget(textRenderer, px, y + 10, panelW, 16, Text.literal("Name"));
            name.setMaxLength(32);
            name.setText(z.name);
            name.setChangedListener(t -> {
                if (!t.equals(z.name)) {
                    z.name = t;
                    unsaved = true;
                }
            });
            addDrawableChild(name);
            y += 30;
            addDrawableChild(ButtonWidget.builder(Text.literal("Color"), b -> {
                snapshot();
                int idx = 0;
                for (int i = 0; i < Zone.PALETTE.length; i++) if (Zone.PALETTE[i] == z.color) idx = i + 1;
                z.color = Zone.PALETTE[idx % Zone.PALETTE.length];
            }).dimensions(px, y, panelW / 2 - 2, 18).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Number"), b -> renumber(z))
                    .dimensions(px + panelW / 2 + 2, y, panelW / 2 - 2, 18).build());
            y += 22;
            TextFieldWidget yMin = new TextFieldWidget(textRenderer, px, y + 10, panelW / 2 - 2, 16, Text.literal("Y min"));
            yMin.setText(z.yMin == null ? "" : String.valueOf(z.yMin));
            yMin.setChangedListener(t -> {
                z.yMin = parseInt(t);
                unsaved = true;
            });
            TextFieldWidget yMax = new TextFieldWidget(textRenderer, px + panelW / 2 + 2, y + 10, panelW / 2 - 2, 16, Text.literal("Y max"));
            yMax.setText(z.yMax == null ? "" : String.valueOf(z.yMax));
            yMax.setChangedListener(t -> {
                z.yMax = parseInt(t);
                unsaved = true;
            });
            addDrawableChild(yMin);
            addDrawableChild(yMax);
            y += 30;
            addDrawableChild(ButtonWidget.builder(Text.literal("Waypoint: here"), b -> {
                if (client == null || client.player == null) return;
                snapshot();
                z.waypoint = new int[]{client.player.getBlockX(), client.player.getBlockY(), client.player.getBlockZ()};
                Hud.toast("Waypoint set for " + z.name, 0xFF81C784);
            }).dimensions(px, y, panelW, 18).build());
            y += 20;
            addDrawableChild(ButtonWidget.builder(Text.literal("\u00A7cDelete zone"), b -> {
                snapshot();
                pack.zones.remove(z);
                selected = null;
                clearAndInit();
            }).dimensions(px, y, panelW, 18).build());
        }
    }

    private int[] tbw;
    private static int autoCount = 6, autoSize = 80;

    /** Auto layout: areas around the player, replacing earlier auto-made ones. */
    public void autoLayout() {
        if (client == null || client.player == null || client.world == null) return;
        var world = client.world;
        snapshot();
        pack.zones.removeIf(z -> z.auto);
        java.util.function.Function<int[], net.minecraft.registry.entry.RegistryEntry<net.minecraft.world.biome.Biome>> biomeAt = c -> {
            if (!world.getChunkManager().isChunkLoaded(c[0] >> 4, c[1] >> 4)) return null; // unknown out there
            int y = world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, c[0], c[1]);
            return world.getBiome(new net.minecraft.util.math.BlockPos(c[0], y, c[1]));
        };
        List<Zone> made = com.hideandseek.map.AutoLayout.generate((int) client.player.getX(), (int) client.player.getZ(),
                autoCount, autoSize, System.nanoTime(),
                c -> {
                    var b = biomeAt.apply(c);
                    return b == null || !(b.isIn(net.minecraft.registry.tag.BiomeTags.IS_OCEAN) || b.isIn(net.minecraft.registry.tag.BiomeTags.IS_DEEP_OCEAN));
                },
                c -> {
                    var b = biomeAt.apply(c);
                    if (b == null) return null;
                    return b.getKey().map(k -> Text.translatable("biome." + k.getValue().getNamespace() + "." + k.getValue().getPath()).getString()).orElse(null);
                }, new java.util.ArrayList<>(pack.zones)); // keep clear of the areas you drew
        for (Zone z : made) {
            z.id = pack.nextId++;
            pack.zones.add(z);
        }
        if (!TileRecorder.isActive()) {
            PackManager.setActive(pack.name);
            TileRecorder.setActive(true);
        }
        view.fit(pack.zones);
        Hud.toast(made.size() + " areas made. Walk or fly around to record the map; Save when you like it.", 0xFF81C784);
        clearAndInit();
    }

    private void addTool(int x, int w, String label, Tool t) {
        ButtonWidget b = ButtonWidget.builder(Text.literal(tool == t ? "\u00A7e" + label : label), btn -> {
            tool = t;
            drawing.clear();
            rectStart = null;
            circleCenter = null;
            clearAndInit();
        }).dimensions(x, 4, w, 20).build();
        addDrawableChild(b);
    }

    private static Integer parseInt(String s) {
        try {
            return s.isBlank() ? null : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ editing

    private void snapshot() {
        undo.push(Session.GSON.toJson(pack.zones));
        while (undo.size() > 60) undo.removeLast();
        redo.clear();
        unsaved = true;
    }

    private void restore(String json) {
        int sel = selected == null ? -1 : selected.id;
        pack.zones = Session.GSON.fromJson(json, ZONE_LIST);
        selected = null;
        for (Zone z : pack.zones) if (z.id == sel) selected = z;
        unsaved = true;
        clearAndInit();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        redo.push(Session.GSON.toJson(pack.zones));
        restore(undo.pop());
    }

    private void redo() {
        if (redo.isEmpty()) return;
        undo.push(Session.GSON.toJson(pack.zones));
        restore(redo.pop());
    }

    // --- used only by the test-only video recorder (DevVideo) ---
    public double demoSx(double wx) { return view.sx(wx); }
    public double demoSy(double wz) { return view.sy(wz); }
    /** Center of the toolbar button whose label starts with one of the given texts, or null. */
    public double[] demoButton(String... labels) {
        for (var el : children()) {
            if (el instanceof ButtonWidget b) {
                String m = b.getMessage().getString().replaceAll("\u00A7.", "");
                for (String l : labels) if (m.startsWith(l)) return new double[]{b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0};
            }
        }
        return null;
    }

    private void select(Zone z) {
        selected = z;
        clearAndInit();
    }

    private void renumber(Zone z) {
        // swap with the next number so numbers stay unique
        snapshot();
        int target = z.id + 1;
        if (target >= pack.nextId) target = 1;
        for (Zone o : pack.zones) {
            if (o != z && o.id == target) {
                o.id = z.id;
                break;
            }
        }
        z.id = target;
        pack.zones.sort((a, b) -> Integer.compare(a.id, b.id));
        clearAndInit();
    }

    private Zone newZone(List<int[]> pts) {
        snapshot();
        Zone z = new Zone();
        z.id = pack.nextId++;
        z.name = "Zone " + z.id;
        z.color = Zone.PALETTE[(z.id - 1) % Zone.PALETTE.length];
        z.points = new ArrayList<>(pts);
        pack.zones.add(z);
        return z;
    }

    private void finishPolygon() {
        if (drawing.size() < 3) return;
        Zone z = newZone(drawing);
        drawing.clear();
        select(z);
    }

    private int[] snap(double sx, double sy) {
        return new int[]{(int) Math.round(view.wx(sx)), (int) Math.round(view.wz(sy))};
    }

    private int vertexNear(Zone z, double mx, double my) {
        for (int i = 0; i < z.points.size(); i++) {
            int[] p = z.points.get(i);
            if (Math.hypot(view.sx(p[0]) - mx, view.sy(p[1]) - my) < 6) return i;
        }
        return -1;
    }

    /** Index of the edge whose midpoint "+" handle is under the mouse, or -1. */
    private int edgeHandleNear(Zone z, double mx, double my) {
        int n = z.points.size();
        for (int i = 0; i < n; i++) {
            int[] a = z.points.get(i), b = z.points.get((i + 1) % n);
            double hx = view.sx((a[0] + b[0]) / 2.0), hy = view.sy((a[1] + b[1]) / 2.0);
            if (Math.hypot(hx - mx, hy - my) < 6) return i;
        }
        return -1;
    }

    /** Polygon approximating a circle; more corners for bigger circles. */
    private static List<int[]> circlePoints(int[] c, double r) {
        int n = Math.max(12, Math.min(64, (int) Math.round(2 * Math.PI * r / 4)));
        List<int[]> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            int[] p = {(int) Math.round(c[0] + r * Math.cos(a)), (int) Math.round(c[1] + r * Math.sin(a))};
            if (pts.isEmpty() || pts.get(pts.size() - 1)[0] != p[0] || pts.get(pts.size() - 1)[1] != p[1]) pts.add(p);
        }
        return pts;
    }

    private void save() {
        PackManager.save(pack);
        TileStore t = tiles();
        if (t != null) t.save();
        unsaved = false;
        Hud.toast("Map pack \"" + pack.name + "\" saved.", 0xFF81C784);
        Session s = Session.get();
        if (s != null && s.isHost) s.host.setPack(pack);
        clearAndInit();
    }

    // ------------------------------------------------------------------ input

    private boolean typing() {
        return getFocused() instanceof TextFieldWidget;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (!view.contains(mx, my)) return false;
        setFocused(null);
        pressX = mx;
        pressY = my;
        moved = false;
        if (button == 1 && tool == Tool.POLYGON && !drawing.isEmpty()) {
            drawing.remove(drawing.size() - 1);
            return true;
        }
        if (button == 1 && tool == Tool.SELECT && selected != null) {
            int idx = vertexNear(selected, mx, my);
            if (idx >= 0) {
                if (selected.points.size() > 3) {
                    snapshot();
                    selected.points.remove(idx);
                } else {
                    Hud.toast("An area needs at least 3 corners.", 0xFFFFAA00);
                }
                return true;
            }
        }
        if (button != 0) {
            panning = true;
            return true;
        }
        int[] w = snap(mx, my);
        switch (tool) {
            case POLYGON -> {
                if (drawing.size() >= 3) {
                    int[] f = drawing.get(0);
                    if (Math.hypot(view.sx(f[0]) - mx, view.sy(f[1]) - my) < 8) {
                        finishPolygon();
                        return true;
                    }
                }
                drawing.add(w);
            }
            case RECT -> {
                rectStart = w;
                rectEnd = w;
            }
            case CIRCLE -> {
                circleCenter = w;
                circleRadius = 0;
            }
            case SELECT -> {
                if (selected != null) {
                    int idx = vertexNear(selected, mx, my);
                    if (idx >= 0) {
                        snapshot();
                        dragVertex = idx;
                        return true;
                    }
                    int edge = edgeHandleNear(selected, mx, my);
                    if (edge >= 0) {
                        // "+" handle: add a new corner in the middle of this edge and start dragging it
                        snapshot();
                        selected.points.add(edge + 1, w);
                        dragVertex = edge + 1;
                        return true;
                    }
                    if (com.hideandseek.map.Geometry.contains(selected.points, view.wx(mx), view.wz(my))) {
                        snapshot();
                        moveLast = w;
                        return true;
                    }
                }
                panning = true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (Math.hypot(mx - pressX, my - pressY) > 3) moved = true;
        if (dragVertex >= 0 && selected != null) {
            selected.points.set(dragVertex, snap(mx, my));
            return true;
        }
        if (rectStart != null) {
            rectEnd = snap(mx, my);
            return true;
        }
        if (circleCenter != null) {
            circleRadius = Math.hypot(view.wx(mx) - circleCenter[0], view.wz(my) - circleCenter[1]);
            return true;
        }
        if (moveLast != null && selected != null) {
            int[] cur = snap(mx, my);
            int ddx = cur[0] - moveLast[0], ddz = cur[1] - moveLast[1];
            if (ddx != 0 || ddz != 0) {
                for (int[] p : selected.points) {
                    p[0] += ddx;
                    p[1] += ddz;
                }
                if (selected.waypoint != null) {
                    selected.waypoint[0] += ddx;
                    selected.waypoint[2] += ddz;
                }
                moveLast = cur;
            }
            return true;
        }
        if (panning) {
            view.pan(dx, dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (rectStart != null) {
            int[] a = rectStart, b = rectEnd;
            rectStart = null;
            if (a[0] != b[0] && a[1] != b[1]) {
                List<int[]> pts = new ArrayList<>();
                pts.add(new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1])});
                pts.add(new int[]{Math.max(a[0], b[0]), Math.min(a[1], b[1])});
                pts.add(new int[]{Math.max(a[0], b[0]), Math.max(a[1], b[1])});
                pts.add(new int[]{Math.min(a[0], b[0]), Math.max(a[1], b[1])});
                select(newZone(pts));
            }
            return true;
        }
        if (circleCenter != null) {
            int[] c = circleCenter;
            circleCenter = null;
            if (circleRadius >= 2) select(newZone(circlePoints(c, circleRadius)));
            return true;
        }
        if (moveLast != null) {
            moveLast = null;
            if (!moved) undo.pop(); // just a click inside the zone, nothing moved
            return true;
        }
        if (dragVertex >= 0) {
            dragVertex = -1;
            return true;
        }
        if (panning) {
            panning = false;
            if (!moved && button == 0 && tool == Tool.SELECT) {
                Zone z = view.zoneAt(pack.zones, mx, my);
                if (z != selected) select(z);
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    protected boolean onScroll(double mx, double my, double v) {
        if (view.contains(mx, my)) {
            view.zoomAt(mx, my, v > 0 ? 1.25 : 0.8);
        } else {
            listScroll = Math.max(0, listScroll - (int) Math.signum(v));
            clearAndInit();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (key == GLFW.GLFW_KEY_ESCAPE && (!drawing.isEmpty() || rectStart != null || circleCenter != null)) {
            circleCenter = null;
            drawing.clear();
            rectStart = null;
            return true;
        }
        if (!typing()) {
            if (ctrl && key == GLFW.GLFW_KEY_Z) {
                undo();
                return true;
            }
            if (ctrl && key == GLFW.GLFW_KEY_Y) {
                redo();
                return true;
            }
            if (ctrl && key == GLFW.GLFW_KEY_S) {
                save();
                return true;
            }
            switch (key) {
                case GLFW.GLFW_KEY_ENTER -> {
                    finishPolygon();
                    return true;
                }
                case GLFW.GLFW_KEY_BACKSPACE -> {
                    if (!drawing.isEmpty()) drawing.remove(drawing.size() - 1);
                    return true;
                }
                case GLFW.GLFW_KEY_DELETE -> {
                    if (selected != null) {
                        snapshot();
                        pack.zones.remove(selected);
                        selected = null;
                        clearAndInit();
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_P -> {
                    if (client != null && client.player != null) {
                        if (tool != Tool.POLYGON) {
                            tool = Tool.POLYGON;
                            clearAndInit();
                        }
                        drawing.add(new int[]{client.player.getBlockX(), client.player.getBlockZ()});
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_C -> {
                    if (client != null && client.player != null) view.centerOn(client.player.getX(), client.player.getZ());
                    return true;
                }
                default -> { }
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    // ------------------------------------------------------------------ rendering

    @Override
    protected void drawBehind(DrawContext ctx, int mouseX, int mouseY, float delta) {
        view.beginClip(ctx);
        view.renderBase(ctx, tiles());
        Zone hover = tool == Tool.SELECT && view.contains(mouseX, mouseY) ? view.zoneAt(pack.zones, mouseX, mouseY) : null;
        view.renderZones(ctx, textRenderer, pack.zones, hover == null ? -1 : hover.id,
                selected == null ? -1 : selected.id, Zone::label);
        if (selected != null) {
            for (int[] p : selected.points) {
                float x = (float) view.sx(p[0]), y = (float) view.sy(p[1]);
                ctx.fill((int) x - 3, (int) y - 3, (int) x + 4, (int) y + 4, 0xFF000000);
                ctx.fill((int) x - 2, (int) y - 2, (int) x + 3, (int) y + 3, 0xFFFFFFFF);
            }
        }
        // polygon in progress
        for (int i = 0; i < drawing.size(); i++) {
            int[] p = drawing.get(i);
            float x = (float) view.sx(p[0]), y = (float) view.sy(p[1]);
            if (i > 0) {
                int[] q = drawing.get(i - 1);
                RenderUtil.line(ctx, (float) view.sx(q[0]), (float) view.sy(q[1]), x, y, 2, 0xFFFFEB3B);
            }
            ctx.fill((int) x - 2, (int) y - 2, (int) x + 3, (int) y + 3, i == 0 ? 0xFF00E676 : 0xFFFFEB3B);
        }
        if (!drawing.isEmpty() && view.contains(mouseX, mouseY)) {
            int[] last = drawing.get(drawing.size() - 1);
            RenderUtil.line(ctx, (float) view.sx(last[0]), (float) view.sy(last[1]), mouseX, mouseY, 1, 0x99FFEB3B);
        }
        if (selected != null && tool == Tool.SELECT) {
            int n = selected.points.size();
            for (int i = 0; i < n; i++) {
                int[] a = selected.points.get(i), b = selected.points.get((i + 1) % n);
                int hx = (int) view.sx((a[0] + b[0]) / 2.0), hy = (int) view.sy((a[1] + b[1]) / 2.0);
                boolean hot = Math.hypot(hx - mouseX, hy - mouseY) < 6;
                ctx.fill(hx - 3, hy - 3, hx + 4, hy + 4, hot ? 0xFF00E676 : 0xC0000000);
                ctx.fill(hx - 2, hy, hx + 3, hy + 1, 0xFFB9F6CA);
                ctx.fill(hx, hy - 2, hx + 1, hy + 3, 0xFFB9F6CA);
            }
        }
        if (circleCenter != null && circleRadius >= 1) {
            List<int[]> pts = circlePoints(circleCenter, circleRadius);
            for (int i = 0; i < pts.size(); i++) {
                int[] a = pts.get(i), b = pts.get((i + 1) % pts.size());
                RenderUtil.line(ctx, (float) view.sx(a[0]), (float) view.sy(a[1]), (float) view.sx(b[0]), (float) view.sy(b[1]), 2, 0xFFFFEB3B);
            }
            ctx.drawCenteredTextWithShadow(textRenderer, "r = " + (int) Math.round(circleRadius), (int) view.sx(circleCenter[0]),
                    (int) view.sy(circleCenter[1]) - 4, 0xFFFFEB3B);
        }
        if (rectStart != null && rectEnd != null) {
            int x0 = (int) view.sx(Math.min(rectStart[0], rectEnd[0])), x1 = (int) view.sx(Math.max(rectStart[0], rectEnd[0]));
            int y0 = (int) view.sy(Math.min(rectStart[1], rectEnd[1])), y1 = (int) view.sy(Math.max(rectStart[1], rectEnd[1]));
            ctx.fill(x0, y0, x1, y1, 0x40FFEB3B);
        }
        view.renderSelf(ctx);
        view.endClip(ctx);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        if (selected != null) {
            int px = width - (width < 520 ? 120 : 150) - 4;
            // labels above the text fields (positions mirror init())
            int y = 28 + Math.min(pack.zones.size() - listScroll, Math.max(1, (height - 200) / 20)) * 20 + 6;
            ctx.drawTextWithShadow(textRenderer, "Name", px, y, 0xFFAAAAAA);
            ctx.drawTextWithShadow(textRenderer, "Y min / Y max (optional)", px, y + 52, 0xFFAAAAAA);
        }
        String help = switch (tool) {
            case SELECT -> selected == null ? "Click an area to select it \u2022 drag: pan \u2022 scroll: zoom"
                    : "Drag dots: move corner \u2022 drag +: add corner \u2022 right-click dot: remove \u2022 drag inside: move area";
            case POLYGON -> "Click: add corner \u2022 green dot/Enter: finish \u2022 P: my position \u2022 right-click: undo";
            case RECT -> "Drag to draw a rectangle (then add corners with + for L shapes)";
            case CIRCLE -> "Drag from the center outwards to draw a circle";
        };
        ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(help, width - 8), 4, height - 12, 0xFFAAAAAA);
        if (view.contains(mouseX, mouseY)) {
            String c = "X " + (int) Math.round(view.wx(mouseX)) + "  Z " + (int) Math.round(view.wz(mouseY));
            ctx.drawTextWithShadow(textRenderer, c, view.x + 4, view.y + view.h - 12, 0xFFFFFFFF);
        }
        TileStore t = tiles();
        if ((t == null || t.knownTiles().isEmpty()) && !TileRecorder.isActive()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "No map recorded yet: press \"Rec OFF\" to start recording, then walk/fly around.",
                    view.x + view.w / 2, view.y + 8, 0xFFFFEB3B);
        }
        if (client != null && client.world != null && !TileRecorder.dimensionMatches(client, pack)) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Recording only works in " + pack.dimension,
                    view.x + view.w / 2, view.y + 20, 0xFFFF8A80);
        }
    }

    @Override
    public void close() {
        if (unsaved) save();
        if (client != null) client.setScreen(parent);
    }
}
