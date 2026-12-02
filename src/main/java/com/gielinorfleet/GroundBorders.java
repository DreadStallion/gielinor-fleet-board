package com.gielinorfleet;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Stroke;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

final class GroundBorders extends Overlay {
    private static final int RADIUS = 24;
    private static final Stroke STROKE = new BasicStroke(1.25f);
    private final Client client;
    private final FleetBoardPlugin plugin;
    private final BoardConfig config;

    @Inject
    GroundBorders(Client client, FleetBoardPlugin plugin, BoardConfig config) {
        this.client = client;
        this.plugin = plugin;
        this.config = config;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_SCENE);
        setPriority(PRIORITY_LOW);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        if (!config.groundBorders() || client.getGameState() != GameState.LOGGED_IN || plugin.data() == null) return null;
        Player player = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (player == null || view == null || view.isInstance() || view.getPlane() != 0) return null;
        WorldPoint position = ScenePosition.worldPoint(client, player.getLocalLocation());
        if (position == null) return null;
        Color color = config.borderColor();
        Color fill = new Color(color.getRed(), color.getGreen(), color.getBlue(), 42);
        int x = position.getX(), y = position.getY();
        BoardData data = plugin.data();
        for (int rx = (x - RADIUS) >> 6; rx <= ((x + RADIUS) >> 6); rx++) {
            for (int ry = (y - RADIUS) >> 6; ry <= ((y + RADIUS) >> 6); ry++) {
                int[] tiles = data.tiles.get(rx * 256 + ry);
                if (tiles == null) continue;
                for (int encoded : tiles) {
                    int tx = (rx << 6) + (encoded >> 6);
                    int ty = (ry << 6) + (encoded & 63);
                    if (Math.abs(tx - x) > RADIUS || Math.abs(ty - y) > RADIUS) continue;
                    LocalPoint local = LocalPoint.fromWorld(view, new WorldPoint(tx, ty, 0));
                    if (local == null) continue;
                    Polygon tile = Perspective.getCanvasTilePoly(client, local);
                    if (tile != null) OverlayUtil.renderPolygon(graphics, tile, color, fill, STROKE);
                }
            }
        }
        return null;
    }
}
