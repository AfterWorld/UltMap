package com.ultpanda.ultmap.screen;

import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.npc.Npcs;
import com.ultpanda.ultmap.party.Party;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.UltMap;
import com.ultpanda.ultmap.hud.Clusters;
import com.ultpanda.ultmap.data.Palette;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.hud.Draw;
import com.ultpanda.ultmap.map.SmoothPainter;
import com.ultpanda.ultmap.share.ChatShare;
import com.ultpanda.ultmap.map.MapTexture;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Full-screen map. Drag to move, scroll to zoom. Outline safe zones by clicking corners,
 * reshape them by dragging corners, and right-click anywhere to add a waypoint.
 */
public final class MapScreen extends UltScreen {
    private enum Mode { VIEW, OUTLINE, NAMING, EDIT_SHAPE }

    private static final float[] ZOOMS = {0.0625f, 0.125f, 0.25f, 0.5f, 1f, 2f, 4f, 8f};
    private static final int TEX_MARGIN = 128;
    private static final int TEX_MAX = 2048;
    private static final SmoothPainter PAINTER = new SmoothPainter();
    private static final int ROW2_Y = 30;
    private static final int HEADER_H = 56;
    private static final int HANDLE = 4;

    /** View state is remembered between openings. */
    private static int zoomIndex = 5; // 2 GUI pixels per block
    private static double centerX, centerZ;
    private static Object pendingFocus;

    private static final MapTexture TEXTURE = new MapTexture(UltMap.id("worldmap"));
    private double paintedOriginX, paintedOriginZ, paintedBpt;
    private int ticksSincePaint;
    private boolean mapDirty = true;
    private int paintedVersion = -1;

    private Mode mode = Mode.VIEW;
    private final List<SafeZone.Point> draft = new ArrayList<>();
    private String draftName = "";
    private int draftColor = Palette.DEFAULT;
    private SafeZone selected;
    private boolean confirmDelete;
    private List<SafeZone.Point> editPoints;
    private int dragHandle = -1;

    private boolean dragging, dragMoved;
    private double dragTotal;
    private int mouseX, mouseY;

    private static String search = "";
    private EditBox searchBox;
    /** Waypoints and zones matching the search box, shown as a dropdown under it. */
    private final List<Object> results = new ArrayList<>();
    /** The NPC list the search results were built from; rebuilt when a new scan replaces it. */
    private List<Npcs.Npc> resultsNpcs = List.of();
    private static final int RESULT_H = 12, MAX_RESULTS = 6;

    public MapScreen() {
        super("Map");
        if (pendingFocus instanceof SafeZone zone) {
            double[] c = zone.center();
            centerX = c[0];
            centerZ = c[1];
            selected = zone;
        } else if (pendingFocus instanceof Waypoint w) {
            centerX = w.x + 0.5;
            centerZ = w.z + 0.5;
        } else if (pendingFocus instanceof AbstractClientPlayer player) {
            centerX = player.getX();
            centerZ = player.getZ();
        } else {
            centerOnPlayer();
        }
        pendingFocus = null;
    }

    /** Opens the map centered on a zone (selected), a waypoint or a loaded player. */
    public static void openFocused(Object zoneOrWaypoint) {
        pendingFocus = zoneOrWaypoint;
        UltScreen.open(Tab.MAP);
    }

    @Override
    protected Tab tab() {
        return Tab.MAP;
    }

    // ------------------------------------------------------------------ widgets

    @Override
    protected void addContent() {
        addSearchBox();
        int x = 6, y = ROW2_Y;
        switch (mode) {
            case VIEW -> {
                x = add(x, y, 104, "New Safe Zone", this::startOutline);
                x = add(x, y, 84, "Center on Me", this::centerOnPlayer);
                x = add(x, y, 62, "Grid: " + (Settings.get().mapChunkGrid ? "ON" : "OFF"), () -> {
                    Settings.get().mapChunkGrid = !Settings.get().mapChunkGrid;
                    Settings.save();
                    refresh();
                });
                Button npcs = button(x, y, Math.max(40, Math.min(76, width - x - 4)), "NPCs: " + Settings.get().npcFilter.label, () -> {
                    Settings.get().npcFilter = Settings.get().npcFilter.next();
                    Settings.save();
                    refresh();
                });
                npcs.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "NPCs near you: All, Quest only (green gem) or OFF. Also on the minimap.")));
                x += 80;
                if (selected != null) {
                    x += 8;
                    x = add(x, y, 76, "Edit Shape", this::startEditShape);
                    x = add(x, y, 56, "Rename", this::renameSelected);
                    x = add(x, y, 84, "Color: " + Palette.nameOf(selected.color), this::cycleSelectedColor);
                    SafeZone zone = selected;
                    x = add(x, y, 50, "Share", () -> Minecraft.getInstance().gui.setScreen(
                            new ShareScreen(this, "safe zone \"" + zone.name + "\"", ChatShare.messageFor(zone))));
                    add(x, y, 64, confirmDelete ? "Sure?" : "Delete", this::deleteSelected);
                }
            }
            case OUTLINE -> {
                x = add(x, y, 110, "Add My Position", this::addPlayerPoint);
                x = add(x, y, 80, "Undo Point", this::undoPoint);
                Button finish = button(x, y, 80, "Finish (" + draft.size() + ")", this::finishOutline);
                finish.active = draft.size() >= 3;
                x += 84;
                add(x, y, 70, "Cancel", this::cancelOutline);
            }
            case NAMING -> {
                EditBox name = new EditBox(font, x, y, 140, BUTTON_H, Component.literal("Zone name"));
                name.setMaxLength(32);
                name.setValue(draftName);
                name.setResponder(v -> draftName = v);
                addRenderableWidget(name);
                setFocused(name);
                x += 144;
                x = add(x, y, 90, "Color: " + Palette.nameOf(draftColor), () -> {
                    draftColor = Palette.next(draftColor);
                    refresh();
                });
                x = add(x, y, 80, "Save Zone", this::saveDraft);
                add(x, y, 70, "Back", () -> setMode(Mode.OUTLINE));
            }
            case EDIT_SHAPE -> {
                x = add(x, y, 90, "Save Shape", this::saveShape);
                add(x, y, 70, "Cancel", () -> {
                    editPoints = null;
                    setMode(Mode.VIEW);
                });
            }
        }
    }

    private void addSearchBox() {
        int w = 130, x = width - 56 - 6 - w;
        searchBox = new EditBox(font, x, TAB_Y, w, BUTTON_H, Component.literal("Search"));
        searchBox.setMaxLength(32);
        searchBox.setValue(search);
        searchBox.setResponder(v -> {
            search = v;
            updateResults();
        });
        addRenderableWidget(searchBox);
        updateResults();
    }

    private void updateResults() {
        results.clear();
        String q = search.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return;
        for (Waypoint w : MapState.WAYPOINTS.inDimension(MapState.dimension)) {
            if (w.name.toLowerCase(Locale.ROOT).contains(q)) results.add(w);
        }
        for (SafeZone z : MapState.ZONES.inDimension(MapState.dimension)) {
            if (z.name.toLowerCase(Locale.ROOT).contains(q)) results.add(z);
        }
        // Up to 3 matching NPCs go right after players, so waypoints and zones can't push them out.
        List<Object> npcs = new ArrayList<>();
        for (Npcs.Npc n : Npcs.shown()) {
            if (npcs.size() < 3 && n.name().toLowerCase(Locale.ROOT).contains(q)) npcs.add(n);
        }
        results.addAll(0, npcs);
        resultsNpcs = Npcs.all();
        // Players the game has loaded near you (party first). Nobody further away can be found: fair play.
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && Settings.get().showPlayers) {
            List<AbstractClientPlayer> players = new ArrayList<>();
            for (AbstractClientPlayer p : mc.level.players()) {
                if (p == mc.player || p.isSpectator() || (mc.player != null && p.isInvisibleTo(mc.player))) continue;
                if (p.getGameProfile().name().toLowerCase(Locale.ROOT).contains(q)) players.add(p);
            }
            players.sort(java.util.Comparator.comparing((AbstractClientPlayer p) -> Party.colorOf(p) == 0));
            results.addAll(0, players);
        }
        while (results.size() > MAX_RESULTS) results.remove(results.size() - 1);
    }

    private void jumpTo(Object target) {
        if (target instanceof AbstractClientPlayer p) {
            centerX = p.getX();
            centerZ = p.getZ();
        } else if (target instanceof Npcs.Npc n) {
            centerX = n.x();
            centerZ = n.z();
        } else if (target instanceof Waypoint w) {
            centerX = w.x + 0.5;
            centerZ = w.z + 0.5;
        } else if (target instanceof SafeZone z) {
            double[] c = z.center();
            centerX = c[0];
            centerZ = c[1];
            selected = z;
            if (mode == Mode.VIEW) refresh();
        }
        if (searchBox != null) searchBox.setFocused(false);
        setFocused(null);
    }

    private int resultsTop() {
        return TAB_Y + BUTTON_H + 2;
    }

    private int resultsLeft() {
        return width - 56 - 6 - 130;
    }

    private int add(int x, int y, int w, String label, Runnable action) {
        button(x, y, w, label, action);
        return x + w + 4;
    }

    private void setMode(Mode newMode) {
        mode = newMode;
        confirmDelete = false;
        refresh();
    }

    // ------------------------------------------------------------------ zone actions

    private void startOutline() {
        selected = null;
        draft.clear();
        setMode(Mode.OUTLINE);
    }

    private void addPlayerPoint() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) addPoint(Mth.floor(p.getX()), Mth.floor(p.getZ()));
    }

    private void addPoint(int bx, int bz) {
        if (!draft.isEmpty()) {
            SafeZone.Point first = draft.get(0), last = draft.get(draft.size() - 1);
            if (last.x == bx && last.z == bz) return;
            if (draft.size() >= 3 && first.x == bx && first.z == bz) {
                finishOutline(); // clicking the first corner closes the shape
                return;
            }
        }
        draft.add(new SafeZone.Point(bx, bz));
        refresh();
    }

    private void undoPoint() {
        if (!draft.isEmpty()) draft.remove(draft.size() - 1);
        refresh();
    }

    private void finishOutline() {
        if (draft.size() < 3) return;
        if (draftName.isBlank()) draftName = "Safe Zone " + (MapState.ZONES.all().size() + 1);
        setMode(Mode.NAMING);
    }

    private void cancelOutline() {
        draft.clear();
        draftName = "";
        setMode(Mode.VIEW);
    }

    private void saveDraft() {
        SafeZone zone = new SafeZone();
        zone.name = draftName.isBlank() ? "Safe Zone" : draftName.trim();
        zone.dimension = MapState.dimension;
        zone.color = draftColor;
        zone.points = new ArrayList<>(draft);
        MapState.ZONES.add(zone);
        MapState.markersChanged();
        MapState.showBanner("Saved safe zone: " + zone.name, 0xFF000000 | zone.color);
        draft.clear();
        draftName = "";
        selected = zone;
        setMode(Mode.VIEW);
    }

    private void startEditShape() {
        if (selected == null) return;
        editPoints = selected.copyPoints();
        setMode(Mode.EDIT_SHAPE);
    }

    private void saveShape() {
        if (selected != null && editPoints != null && editPoints.size() >= 3) {
            selected.points = editPoints;
            selected.invalidateBounds();
            MapState.ZONES.save();
            MapState.markersChanged();
            MapState.showBanner("Updated shape of " + selected.name, 0xFF000000 | selected.color);
        }
        editPoints = null;
        setMode(Mode.VIEW);
    }

    private void renameSelected() {
        if (selected == null) return;
        SafeZone zone = selected;
        Minecraft.getInstance().gui.setScreen(new TextInputScreen(this, "Rename safe zone", zone.name, newName -> {
            zone.name = newName;
            MapState.ZONES.save();
            MapState.markersChanged();
        }));
    }

    private void cycleSelectedColor() {
        if (selected == null) return;
        selected.color = Palette.next(selected.color);
        MapState.ZONES.save();
        MapState.markersChanged();
        refresh();
    }

    private void deleteSelected() {
        if (selected == null) return;
        if (!confirmDelete) {
            confirmDelete = true;
            refresh();
            return;
        }
        MapState.ZONES.remove(selected);
        MapState.markersChanged();
        MapState.showBanner("Deleted safe zone: " + selected.name, 0xFFFF8A80);
        selected = null;
        setMode(Mode.VIEW);
    }

    private void centerOnPlayer() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            centerX = p.getX();
            centerZ = p.getZ();
        }
    }

    private void newWaypointAt(int bx, int bz) {
        Waypoint w = new Waypoint();
        int count = MapState.WAYPOINTS.all().size();
        w.name = "Waypoint " + (count + 1);
        w.dimension = MapState.dimension;
        w.x = bx;
        w.z = bz;
        int ground = MapState.CACHE.surfaceY(bx, bz);
        LocalPlayer p = Minecraft.getInstance().player;
        w.y = ground != Integer.MIN_VALUE ? ground : (p != null ? Mth.floor(p.getY()) : 64);
        w.color = Palette.byIndex(count + 1);
        Minecraft.getInstance().gui.setScreen(new WaypointEditScreen(this, w, true));
    }

    // ------------------------------------------------------------------ coordinates

    private float zoom() {
        return ZOOMS[zoomIndex];
    }

    private double screenX(double worldX) { return width / 2.0 + (worldX - centerX) * zoom(); }
    private double screenY(double worldZ) { return height / 2.0 + (worldZ - centerZ) * zoom(); }
    private double worldX(double sx) { return centerX + (sx - width / 2.0) / zoom(); }
    private double worldZ(double sy) { return centerZ + (sy - height / 2.0) / zoom(); }

    private List<SafeZone.Point> shownPoints(SafeZone zone) {
        return mode == Mode.EDIT_SHAPE && zone == selected && editPoints != null ? editPoints : zone.points;
    }

    // ------------------------------------------------------------------ map texture

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            onClose();
            return;
        }
        if (!search.isBlank() && resultsNpcs != Npcs.all()) updateResults();
        double halfW = width / 2.0 / zoom(), halfH = height / 2.0 / zoom();
        int radius = Math.min(40, (int) Math.ceil(Math.max(halfW, halfH) / 16.0) + 1);
        boolean changed = MapState.CACHE.refresh(mc.level, Mth.floor(centerX) >> 4, Mth.floor(centerZ) >> 4,
                radius, 24, MapState.caveMode, Mth.floor(mc.player.getY()) + 1);
        if (changed) mapDirty = true;
        ticksSincePaint++;
    }

    private void repaintIfNeeded() {
        float zoom = zoom();
        // Zoomed in: one texel per GUI pixel, blended smoothly. Zoomed out: half resolution is plenty.
        double texPerGuiPx = zoom >= 2 ? 1.0 : 0.5;
        double bpt = 1.0 / (zoom * texPerGuiPx);
        double viewW = width / (double) zoom, viewH = height / (double) zoom;
        double left = centerX - viewW / 2, top = centerZ - viewH / 2;

        boolean covers = TEXTURE.ready() && bpt == paintedBpt
                && left >= paintedOriginX && top >= paintedOriginZ
                && left + viewW <= paintedOriginX + TEXTURE.width() * bpt
                && top + viewH <= paintedOriginZ + TEXTURE.height() * bpt;
        // Disk loads and new scans arrive over time; zone tints change when zones do.
        boolean refreshDue = (mapDirty && ticksSincePaint >= 40) || paintedVersion != MapState.version;
        if (covers && !refreshDue) return;

        int texW = Math.min(TEX_MAX, (int) Math.ceil(width * texPerGuiPx) + 2 * TEX_MARGIN);
        int texH = Math.min(TEX_MAX, (int) Math.ceil(height * texPerGuiPx) + 2 * TEX_MARGIN);
        double originX = centerX - texW / 2.0 * bpt;
        double originZ = centerZ - texH / 2.0 * bpt;

        TEXTURE.ensureSize(texW, texH);
        PAINTER.paint(TEXTURE, MapState.CACHE, MapState.ZONES.inDimension(MapState.dimension),
                originX, originZ, bpt, SmoothPainter.Mask.NONE, false);
        paintedOriginX = originX;
        paintedOriginZ = originZ;
        paintedBpt = bpt;
        paintedVersion = MapState.version;
        mapDirty = false;
        ticksSincePaint = 0;
    }

    // ------------------------------------------------------------------ drawing

    /** The map is the background; drawn in extractRenderState so it works whatever order the game calls these. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        drawMap(g, mouseX, mouseY, partialTick);
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        int lineH = Draw.LINE_H + 2;
        int y = height - 6 - lineH;
        for (String line : helpLines()) {
            g.text(font, line, 7, y, 0xFFE6E9EF, true);
            y -= lineH;
        }

        String readout = readoutText();
        g.fill(readoutX() - 3, height - 9 - lineH, width - 4, height - 6, 0x90000000);
        g.text(font, readout, readoutX(), height - 6 - lineH, 0xFFE6E9EF, false);
        drawScaleBar(g);
        drawResults(g, mouseX, mouseY);

        if (mouseY > HEADER_H && mode == Mode.VIEW && drawGroupNames(g, mouseX, mouseY)) {
            return;
        }
        if (mouseY > HEADER_H && mode == Mode.VIEW) {
            Waypoint hoverWp = waypointAt(mouseX, mouseY);
            Npcs.Npc hoverNpc = hoverWp == null ? npcAt(mouseX, mouseY, partialTick) : null;
            SafeZone hover = MapState.ZONES.zoneAt(MapState.dimension, worldX(mouseX) - 0.5, worldZ(mouseY) - 0.5);
            String tip = hoverWp != null ? hoverWp.name + "  (" + hoverWp.x + ", " + hoverWp.y + ", " + hoverWp.z + ")"
                    : hoverNpc != null ? hoverNpc.name() + (hoverNpc.quest() ? "  (quest)" : "  (NPC)")
                    : hover != null ? hover.name : null;
            int color = hoverWp != null ? hoverWp.color : hoverNpc != null ? (hoverNpc.quest() ? Npcs.QUEST_COLOR : Npcs.COLOR)
                    : hover != null ? hover.color : 0;
            if (tip != null) {
                int tw = font.width(tip);
                g.fill(mouseX + 8, mouseY - 6, mouseX + 14 + tw, mouseY + 6, 0xC0000000);
                g.text(font, tip, mouseX + 11, mouseY - 4, 0xFF000000 | color, false);
            }
        }
    }

    private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xFF0B0C0F);
        repaintIfNeeded();
        if (TEXTURE.ready()) {
            float zoom = zoom();
            int x = (int) Math.round(screenX(paintedOriginX));
            int y = (int) Math.round(screenY(paintedOriginZ));
            int w = (int) Math.round(TEXTURE.width() * paintedBpt * zoom);
            int h = (int) Math.round(TEXTURE.height() * paintedBpt * zoom);
            g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE.id, x, y, 0f, 0f, w, h,
                    TEXTURE.width(), TEXTURE.height(), TEXTURE.width(), TEXTURE.height(), 0xFFFFFFFF);
        }

        if (Settings.get().mapChunkGrid) drawGrid(g);

        for (SafeZone zone : MapState.ZONES.inDimension(MapState.dimension)) {
            List<SafeZone.Point> pts = shownPoints(zone);
            drawOutline(g, pts, 0xFF000000 | zone.color, zone == selected ? 3 : 2, true);
            double[] c = zone.center();
            String label = zone.name;
            int lx = (int) screenX(c[0]) - font.width(label) / 2;
            int ly = (int) screenY(c[1]) - 4;
            g.fill(lx - 3, ly - 2, lx + font.width(label) + 3, ly + Draw.LINE_H + 1, 0xA0000000);
            g.text(font, label, lx, ly, 0xFF000000 | zone.color, false);
        }

        if (mode == Mode.EDIT_SHAPE && editPoints != null) drawEditHandles(g, mouseX, mouseY);

        if ((mode == Mode.OUTLINE || mode == Mode.NAMING) && !draft.isEmpty()) {
            int color = 0xFF000000 | draftColor;
            drawOutline(g, draft, color, 2, mode == Mode.NAMING);
            if (mode == Mode.OUTLINE) {
                SafeZone.Point last = draft.get(draft.size() - 1);
                Draw.line(g, (float) screenX(last.x + 0.5), (float) screenY(last.z + 0.5), mouseX, mouseY, 1, 0x90FFFFFF);
            }
            for (int i = 0; i < draft.size(); i++) {
                SafeZone.Point p = draft.get(i);
                square(g, (int) screenX(p.x + 0.5), (int) screenY(p.z + 0.5), i == 0 ? 4 : 3, i == 0 ? 0xFFFFFFFF : color);
            }
        }

        for (Waypoint w : MapState.WAYPOINTS.visibleIn(MapState.dimension)) {
            Draw.waypointIcon(g, font, w, (int) screenX(w.x + 0.5), (int) screenY(w.z + 0.5));
        }

        for (int pass = 0; pass < 2; pass++) { // quest givers on top
            for (Npcs.Npc n : Npcs.shown()) {
                if (n.quest() != (pass == 1)) continue;
                double[] p = Npcs.position(n, partialTick);
                Draw.npc(g, (int) screenX(p[0]), (int) screenY(p[1]), n.quest());
            }
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self != null && mc.level != null) {
            List<Clusters.Group<AbstractClientPlayer>> groups = playerGroups(self);
            for (int i = groups.size() - 1; i >= 0; i--) {
                Clusters.Group<AbstractClientPlayer> group = groups.get(i);
                int party = Party.groupColor(group.members()); // 0 = nobody in the group is in your party
                if (Settings.get().playerIcons == Settings.PlayerIcons.DOTS) {
                    Draw.dot(g, (int) group.x(), (int) group.y(), 3, party != 0 ? party : 0xFFFFFFFF);
                } else {
                    Draw.head(g, group.first(), (int) group.x(), (int) group.y(), 10, party != 0 ? party : 0xFF000000);
                }
            }
            if (Settings.get().showPlayerNames) {
                boolean distance = Settings.get().showPlayerDistance;
                com.ultpanda.ultmap.hud.NameLabels.draw(g, font, groups,
                        p -> com.ultpanda.ultmap.hud.MinimapHud.label(p, horizontalDistance(self, p), distance), 10,
                        new int[]{0, HEADER_H, width, height},
                        com.ultpanda.ultmap.hud.MinimapHud::labelColor,
                        new int[]{(int) screenX(self.getX()) - 7, (int) screenY(self.getZ()) - 7,
                                (int) screenX(self.getX()) + 8, (int) screenY(self.getZ()) + 8});
            }
            Draw.playerArrow(g, (float) screenX(self.getX()), (float) screenY(self.getZ()), self.getViewYRot(partialTick), 1.0f);
        }

        // Darken behind the two button rows so they stay readable over bright terrain.
        g.fill(0, 0, width, HEADER_H, 0x90000000);
    }

    /** Other players' heads, grouped where they would overlap, nearest group first. */
    private List<Clusters.Group<AbstractClientPlayer>> playerGroups(LocalPlayer self) {
        List<AbstractClientPlayer> others = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return List.of();
        for (AbstractClientPlayer other : mc.level.players()) {
            if (other == self || other.isSpectator() || other.isInvisibleTo(self)) continue;
            others.add(other);
        }
        others.sort(Comparator.comparingDouble(p -> horizontalDistance(self, p)));
        return Clusters.group(others, p -> screenX(p.getX()), p -> screenY(p.getZ()), 16);
    }

    private static double horizontalDistance(LocalPlayer self, AbstractClientPlayer other) {
        return Math.hypot(other.getX() - self.getX(), other.getZ() - self.getZ());
    }

    /** Chunk lines (every 16 blocks), or region lines (every 512) when zoomed far out. */
    private void drawGrid(GuiGraphicsExtractor g) {
        int step = zoom() >= 0.5f ? 16 : 512;
        double left = worldX(0), right = worldX(width), top = worldZ(HEADER_H), bottom = worldZ(height);
        for (long bx = (long) Math.floor(left / step) * step; bx <= right; bx += step) {
            int sx = (int) Math.round(screenX(bx));
            boolean region = Math.floorMod(bx, 512) == 0;
            g.fill(sx, HEADER_H, sx + 1, height, region ? 0x50FFFFFF : 0x22FFFFFF);
        }
        for (long bz = (long) Math.floor(top / step) * step; bz <= bottom; bz += step) {
            int sy = (int) Math.round(screenY(bz));
            if (sy < HEADER_H) continue;
            boolean region = Math.floorMod(bz, 512) == 0;
            g.fill(0, sy, width, sy + 1, region ? 0x50FFFFFF : 0x22FFFFFF);
        }
    }

    /** A "50 blocks" bar sized to a round number at the current zoom. */
    private void drawScaleBar(GuiGraphicsExtractor g) {
        double target = 90 / zoom(); // blocks that fit in about 90 GUI pixels
        double pow = Math.pow(10, Math.floor(Math.log10(target)));
        double blocks = target / pow >= 5 ? 5 * pow : target / pow >= 2 ? 2 * pow : pow;
        int px = (int) Math.round(blocks * zoom());
        int x = width - px - 12, y = HEADER_H + 18; // top-right, under the buttons
        g.fill(x - 4, y - 12, x + px + 4, y + 5, 0x90000000);
        g.fill(x, y, x + px, y + 2, 0xFFFFFFFF);
        g.fill(x, y - 3, x + 1, y + 2, 0xFFFFFFFF);
        g.fill(x + px - 1, y - 3, x + px, y + 2, 0xFFFFFFFF);
        String label = (blocks >= 1000 ? Math.round(blocks / 1000) + "k" : String.valueOf(Math.round(blocks))) + " blocks";
        g.text(font, label, x + px / 2 - font.width(label) / 2, y - 11, 0xFFFFFFFF, false);
    }

    /** "X Y Z" of the block under the mouse; Y comes from the saved map when known. */
    private String coordsAt(double sx, double sy) {
        int bx = Mth.floor(worldX(sx)), bz = Mth.floor(worldZ(sy));
        int ground = MapState.CACHE.surfaceY(bx, bz);
        return bx + " " + (ground == Integer.MIN_VALUE ? "~" : String.valueOf(ground)) + " " + bz;
    }

    private void copyCoords(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        MapState.showBanner("Copied " + text, 0xFF8FE08F);
    }

    private int readoutX() {
        return width - font.width(readoutText()) - 7;
    }

    private String readoutText() {
        return coordsAt(mouseX, mouseY) + "   (C to copy)";
    }

    private void drawEditHandles(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int n = editPoints.size();
        for (int i = 0; i < n; i++) {
            SafeZone.Point a = editPoints.get(i), b = editPoints.get((i + 1) % n);
            int mx = (int) ((screenX(a.x + 0.5) + screenX(b.x + 0.5)) / 2);
            int my = (int) ((screenY(a.z + 0.5) + screenY(b.z + 0.5)) / 2);
            g.fill(mx - 3, my - 3, mx + 4, my + 4, 0xFF000000);
            g.fill(mx - 2, my - 2, mx + 3, my + 3, 0x80FFFFFF);
        }
        for (int i = 0; i < n; i++) {
            SafeZone.Point p = editPoints.get(i);
            int sx = (int) screenX(p.x + 0.5), sy = (int) screenY(p.z + 0.5);
            boolean hot = i == dragHandle || Math.abs(sx - mouseX) <= HANDLE + 1 && Math.abs(sy - mouseY) <= HANDLE + 1;
            square(g, sx, sy, HANDLE, hot ? 0xFFFFFFFF : 0xFF000000 | selected.color);
        }
    }

    private static void square(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        g.fill(cx - r, cy - r, cx + r + 1, cy + r + 1, 0xFF000000);
        g.fill(cx - r + 1, cy - r + 1, cx + r, cy + r, color);
    }

    private void drawOutline(GuiGraphicsExtractor g, List<SafeZone.Point> pts, int color, int thickness, boolean closed) {
        int n = pts.size();
        int segments = closed ? n : n - 1;
        for (int i = 0; i < segments; i++) {
            SafeZone.Point a = pts.get(i), b = pts.get((i + 1) % n);
            Draw.line(g, (float) screenX(a.x + 0.5), (float) screenY(a.z + 0.5),
                    (float) screenX(b.x + 0.5), (float) screenY(b.z + 0.5), thickness, color);
        }
    }

    private void drawResults(GuiGraphicsExtractor g, int mx, int my) {
        if (results.isEmpty() || searchBox == null || !searchBox.isFocused()) return;
        int x = resultsLeft(), y = resultsTop(), w = 130;
        g.fill(x - 1, y - 1, x + w + 1, y + results.size() * RESULT_H + 1, 0xFF000000);
        for (int i = 0; i < results.size(); i++) {
            Object r = results.get(i);
            int ry = y + i * RESULT_H;
            boolean hot = mx >= x && mx < x + w && my >= ry && my < ry + RESULT_H;
            g.fill(x, ry, x + w, ry + RESULT_H, hot ? 0xFF3A4150 : 0xFF22262D);
            String label;
            int color;
            if (r instanceof AbstractClientPlayer p) {
                label = p.getGameProfile().name() + " (player)";
                color = com.ultpanda.ultmap.hud.MinimapHud.labelColor(p);
            } else if (r instanceof Npcs.Npc n) {
                label = n.name() + (n.quest() ? " (quest)" : " (NPC)");
                color = n.quest() ? Npcs.QUEST_COLOR : Npcs.COLOR;
            } else if (r instanceof Waypoint w2) {
                label = w2.name;
                color = 0xFF000000 | w2.color;
            } else {
                label = ((SafeZone) r).name + " (zone)";
                color = 0xFF000000 | ((SafeZone) r).color;
            }
            g.text(font, label, x + 4, ry + 2, color, false);
        }
    }

    /** The NPC marker under the mouse, nearest to it, if any. */
    private Npcs.Npc npcAt(int mx, int my, float partial) {
        Npcs.Npc best = null;
        double bestD = 6 * 6;
        for (Npcs.Npc n : Npcs.shown()) {
            double[] p = Npcs.position(n, partial);
            double dx = screenX(p[0]) - mx, dy = screenY(p[1]) - my, d = dx * dx + dy * dy;
            if (d <= bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    /** Hovering a grouped head lists everyone in the group. Returns true if it drew something. */
    private boolean drawGroupNames(GuiGraphicsExtractor g, int mx, int my) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self == null) return false;
        for (Clusters.Group<AbstractClientPlayer> group : playerGroups(self)) {
            if (Math.abs(group.x() - mx) > 7 || Math.abs(group.y() - my) > 7) continue;
            List<String> names = new ArrayList<>();
            for (AbstractClientPlayer p : group.members()) {
                if (names.size() == 8) {
                    names.add("and " + (group.members().size() - 8) + " more");
                    break;
                }
                names.add(com.ultpanda.ultmap.hud.MinimapHud.label(p, horizontalDistance(self, p), Settings.get().showPlayerDistance));
            }
            int w = 0;
            for (String n : names) w = Math.max(w, font.width(n));
            int x = mx + 10, y = my - 4;
            g.fill(x - 3, y - 3, x + w + 3, y + names.size() * (Draw.LINE_H + 1) + 1, 0xD0000000);
            for (String n : names) {
                g.text(font, n, x, y, 0xFFFFFFFF, false);
                y += Draw.LINE_H + 1;
            }
            return true;
        }
        return false;
    }

    private List<String> helpLines() {
        List<String> lines = new ArrayList<>();
        switch (mode) {
            case VIEW -> {
                lines.add("Drag to move  |  Scroll to zoom  |  Click a zone to select it  |  Right-click: add a waypoint  |  Middle-click: party rally  |  C copies coordinates");
                lines.add("Only areas you have been near are shown.");
            }
            case OUTLINE -> {
                lines.add("Right-click or Backspace: undo  |  Enter or click the first corner: finish");
                lines.add("Click the map to place the corners of your safe zone (" + draft.size() + " placed, need 3+).");
            }
            case NAMING -> lines.add("Type a name, pick a color, then press Save Zone.");
            case EDIT_SHAPE -> {
                lines.add("Drag a corner to move it  |  Drag a small middle square to add a corner  |  Right-click a corner to remove it");
            }
        }
        return lines;
    }

    // ------------------------------------------------------------------ input

    private int cornerAt(double mx, double my) {
        if (editPoints == null) return -1;
        for (int i = editPoints.size() - 1; i >= 0; i--) {
            SafeZone.Point p = editPoints.get(i);
            if (Math.abs(screenX(p.x + 0.5) - mx) <= HANDLE + 1 && Math.abs(screenY(p.z + 0.5) - my) <= HANDLE + 1) return i;
        }
        return -1;
    }

    private int midpointAt(double mx, double my) {
        if (editPoints == null) return -1;
        int n = editPoints.size();
        for (int i = 0; i < n; i++) {
            SafeZone.Point a = editPoints.get(i), b = editPoints.get((i + 1) % n);
            double sx = (screenX(a.x + 0.5) + screenX(b.x + 0.5)) / 2, sy = (screenY(a.z + 0.5) + screenY(b.z + 0.5)) / 2;
            if (Math.abs(sx - mx) <= 4 && Math.abs(sy - my) <= 4) return i;
        }
        return -1;
    }

    private Waypoint waypointAt(double mx, double my) {
        List<Waypoint> list = MapState.WAYPOINTS.visibleIn(MapState.dimension);
        for (int i = list.size() - 1; i >= 0; i--) {
            Waypoint w = list.get(i);
            if (Math.abs(screenX(w.x + 0.5) - mx) <= 7 && Math.abs(screenY(w.z + 0.5) - my) <= 7) return w;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (searchBox != null && searchBox.isFocused() && !results.isEmpty()) {
            int x = resultsLeft(), y = resultsTop();
            if (event.x() >= x && event.x() < x + 130 && event.y() >= y && event.y() < y + results.size() * RESULT_H) {
                jumpTo(results.get((int) ((event.y() - y) / RESULT_H)));
                return true;
            }
        }
        int lineH = Draw.LINE_H + 2;
        if (event.y() >= height - 9 - lineH && event.y() <= height - 6 && event.x() >= readoutX() - 3) {
            copyCoords(coordsAt(mouseX, mouseY));
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.y() <= HEADER_H) return false;
        if (searchBox != null && searchBox.isFocused()) { // clicking the map closes the search
            searchBox.setFocused(false);
            setFocused(null);
        }
        double mx = event.x(), my = event.y();

        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (mode == Mode.EDIT_SHAPE) {
                int corner = cornerAt(mx, my);
                if (corner >= 0) {
                    dragHandle = corner;
                    return true;
                }
                int mid = midpointAt(mx, my);
                if (mid >= 0) {
                    editPoints.add(mid + 1, new SafeZone.Point(Mth.floor(worldX(mx)), Mth.floor(worldZ(my))));
                    dragHandle = mid + 1;
                    return true;
                }
            }
            if (mode == Mode.VIEW) {
                Waypoint w = waypointAt(mx, my);
                if (w != null) {
                    Minecraft.getInstance().gui.setScreen(new WaypointEditScreen(this, w, false));
                    return true;
                }
            }
            dragging = true;
            dragMoved = false;
            dragTotal = 0;
            return true;
        }

        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && mode == Mode.VIEW) {
            int bx = Mth.floor(worldX(mx)), bz = Mth.floor(worldZ(my));
            int ground = MapState.CACHE.surfaceY(bx, bz);
            LocalPlayer p = Minecraft.getInstance().player;
            int by = ground != Integer.MIN_VALUE ? ground + 1 : (p != null ? Mth.floor(p.getY()) : 64);
            com.ultpanda.ultmap.party.Rally.send(bx, by, bz);
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            switch (mode) {
                case OUTLINE -> undoPoint();
                case EDIT_SHAPE -> {
                    int corner = cornerAt(mx, my);
                    if (corner >= 0 && editPoints.size() > 3) editPoints.remove(corner);
                }
                case VIEW -> newWaypointAt(Mth.floor(worldX(mx)), Mth.floor(worldZ(my)));
                default -> { }
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragHandle >= 0 && editPoints != null && dragHandle < editPoints.size()) {
            SafeZone.Point p = editPoints.get(dragHandle);
            p.x = Mth.floor(worldX(event.x()));
            p.z = Mth.floor(worldZ(event.y()));
            return true;
        }
        if (dragging) {
            dragTotal += Math.abs(dx) + Math.abs(dy);
            if (dragTotal > 3) dragMoved = true;
            if (dragMoved) {
                centerX -= dx / zoom();
                centerZ -= dy / zoom();
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragHandle >= 0) {
            dragHandle = -1;
            return true;
        }
        if (dragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = false;
            if (!dragMoved) clickMap(event.x(), event.y());
            return true;
        }
        return super.mouseReleased(event);
    }

    private void clickMap(double sx, double sy) {
        if (mode == Mode.OUTLINE) {
            addPoint(Mth.floor(worldX(sx)), Mth.floor(worldZ(sy)));
        } else if (mode == Mode.VIEW) {
            selected = MapState.ZONES.zoneAt(MapState.dimension, worldX(sx) - 0.5, worldZ(sy) - 0.5);
            confirmDelete = false;
            refresh();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        double wx = worldX(mouseX), wz = worldZ(mouseY);
        int next = Mth.clamp(zoomIndex + (scrollY > 0 ? 1 : -1), 0, ZOOMS.length - 1);
        if (next == zoomIndex) return true;
        zoomIndex = next;
        // Keep the block under the cursor in place while zooming.
        centerX = wx - (mouseX - width / 2.0) / zoom();
        centerZ = wz - (mouseY - height / 2.0) / zoom();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (searchBox != null && searchBox.isFocused()) {
            if (enter && !results.isEmpty()) {
                jumpTo(results.get(0));
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                searchBox.setFocused(false);
                setFocused(null);
                return true;
            }
            return super.keyPressed(event);
        }
        if (key == GLFW.GLFW_KEY_C && mode != Mode.NAMING) {
            Waypoint w = waypointAt(mouseX, mouseY);
            copyCoords(w != null ? w.x + " " + w.y + " " + w.z : coordsAt(mouseX, mouseY));
            return true;
        }
        switch (mode) {
            case NAMING -> {
                if (enter) { saveDraft(); return true; }
                if (key == GLFW.GLFW_KEY_ESCAPE) { setMode(Mode.OUTLINE); return true; }
            }
            case OUTLINE -> {
                if (enter) { finishOutline(); return true; }
                if (key == GLFW.GLFW_KEY_BACKSPACE) { undoPoint(); return true; }
                if (key == GLFW.GLFW_KEY_ESCAPE) { cancelOutline(); return true; }
            }
            case EDIT_SHAPE -> {
                if (enter) { saveShape(); return true; }
                if (key == GLFW.GLFW_KEY_ESCAPE) { editPoints = null; setMode(Mode.VIEW); return true; }
            }
            case VIEW -> {
                if (key == GLFW.GLFW_KEY_DELETE && selected != null) { deleteSelected(); return true; }
            }
        }
        return super.keyPressed(event);
    }
}
