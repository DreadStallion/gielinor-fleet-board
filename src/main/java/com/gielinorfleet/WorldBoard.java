package com.gielinorfleet;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class WorldBoard extends Overlay {
    private static final Color BOUNDARY = new Color(240, 190, 110, 228);
    private static final Color OPEN = new Color(118, 167, 127, 48);
    private static final Color COVERED = new Color(34, 28, 20, 84);
    private static final Color PERMANENT = new Color(155, 103, 210, 105);
    private final Client client;
    private final FleetBoardPlugin plugin;
    private final BoardConfig config;

    @Inject
    WorldBoard(Client client, FleetBoardPlugin plugin, BoardConfig config) {
        this.client = client;
        this.plugin = plugin;
        this.config = config;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.MANUAL);
        setPriority(PRIORITY_HIGH);
        drawAfterInterface(InterfaceID.WORLDMAP);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Projection view = projection();
        BoardData data = plugin.data();
        BoardGame game = plugin.game();
        if (view == null || data == null || game == null) return null;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.clip(view.clip);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            AffineTransform before = g.getTransform();
            g.transform(view.transform());
            Rectangle visible = g.getClipBounds();
            for (BoardData.Region region : data.regions) {
                if (!visible.intersects(region.shape.getBounds2D())) continue;
                g.setColor(region.alwaysOpen || game.unlocked(region.id) ? PERMANENT : game.isOpen(region) ? OPEN : COVERED);
                g.fill(region.shape);
            }
            g.setStroke(new BasicStroke((float) (2.8 / view.scale)));
            g.setColor(new Color(44, 30, 14, 215));
            g.draw(data.boundaries);
            g.setStroke(new BasicStroke((float) (1.35 / view.scale)));
            g.setColor(BOUNDARY);
            g.draw(data.boundaries);
            g.setTransform(before);
            Map<String, Integer> stationed = new HashMap<>();
            for (BoardGame.Fleet fleet : game.fleets()) stationed.merge(fleet.portId, 1, Integer::sum);
            for (BoardData.Port port : data.ports) {
                Point2D spot = view.canvas(port.xy[0], port.xy[1]);
                if (!view.clip.contains(spot)) continue;
                int fleetCount = stationed.getOrDefault(port.id, 0);
                int r = fleetCount > 0 ? 8 : view.scale >= 3 ? 5 : 3;
                int x = (int) Math.round(spot.getX()), y = (int) Math.round(spot.getY());
                g.setColor(new Color(29, 34, 34, 235));
                g.fillOval(x - r, y - r, r * 2, r * 2);
                g.setColor(fleetCount > 0 ? BOUNDARY : new Color(135, 211, 221));
                g.setStroke(new BasicStroke(1.25f));
                g.drawOval(x - r, y - r, r * 2, r * 2);
                if (fleetCount > 0) g.drawString(Integer.toString(fleetCount), x - 3, y + 4);
            }
        } finally {
            g.dispose();
        }
        return null;
    }

    BoardData.Port portAt(Point mouse, Projection view) {
        BoardData.Port nearest = null;
        double closest = 100;
        for (BoardData.Port port : plugin.data().ports) {
            Point2D point = view.canvas(port.xy[0], port.xy[1]);
            double distance = point.distanceSq(mouse.getX(), mouse.getY());
            if (distance < closest && view.clip.contains(point)) {
                nearest = port;
                closest = distance;
            }
        }
        return nearest;
    }

    Projection projection() {
        if (!config.worldOverlay()) return null;
        Widget widget = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
        WorldMap map = client.getWorldMap();
        if (widget == null || widget.isHidden() || map == null || map.getWorldMapData() == null
            || map.getWorldMapRenderer() == null || !map.getWorldMapRenderer().isLoaded()
            || !map.getWorldMapData().surfaceContainsPosition(3222, 3218)) return null;
        Rectangle bounds = widget.getBounds();
        double zoom = map.getWorldMapZoom();
        Point center = map.getWorldMapPosition();
        if (center == null || zoom <= 0 || bounds.isEmpty()) return null;
        Area clip = new Area(bounds);
        exclude(clip, InterfaceID.Worldmap.OVERVIEW_CONTAINER);
        exclude(clip, InterfaceID.Worldmap.MAPLIST_BOX_GRAPHIC0);
        return new Projection(clip, bounds, center, zoom);
    }

    private void exclude(Area clip, int id) {
        Widget widget = client.getWidget(id);
        if (widget != null && !widget.isHidden()) clip.subtract(new Area(widget.getBounds()));
    }

    static final class Projection {
        final Area clip;
        final double scale;
        final double originX;
        final double originY;

        Projection(Area clip, Rectangle bounds, Point mapCenter, double scale) {
            this.clip = clip;
            this.scale = scale;
            int columns = (int) Math.ceil(bounds.width / scale);
            int rows = (int) Math.ceil(bounds.height / scale);
            // Same tile anchor as RuneLite's native world map icons; edges use fractional tiles.
            originX = bounds.x + (columns / 2 - mapCenter.getX()) * scale;
            originY = bounds.y + bounds.height - (rows / 2 - mapCenter.getY()) * scale;
        }

        AffineTransform transform() { return new AffineTransform(scale, 0, 0, -scale, originX, originY); }
        Point2D canvas(double x, double y) { return new Point2D.Double(originX + (x + .5) * scale, originY - (y + .5) * scale); }
        Point2D world(Point point) { return new Point2D.Double((point.getX() - originX) / scale, (originY - point.getY()) / scale); }
    }
}
