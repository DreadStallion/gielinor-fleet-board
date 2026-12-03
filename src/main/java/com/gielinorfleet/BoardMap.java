package com.gielinorfleet;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

final class BoardMap extends JComponent {
    private static final Color GOLD = new Color(248, 203, 125);
    private static final Color COVERED = new Color(105, 76, 43, 107);
    private static final Color PERMANENT = new Color(128, 77, 161, 133);
    private static final int SHIP = 33;
    private final FleetBoardPlugin plugin;
    private final BoardPanel panel;
    private final BoardData data;
    private final BufferedImage background;
    private final Rectangle2D bounds;
    private final Map<Integer, Rectangle> shipMarkers = new LinkedHashMap<>();
    private final Map<BoardData.Port, Rectangle> portMarkers = new LinkedHashMap<>();
    private double centerX;
    private double centerY;
    private double zoom = 1;
    private Point press;
    private Point last;
    private boolean dragged;

    BoardMap(FleetBoardPlugin plugin, BoardPanel panel, BoardData data, BufferedImage background) {
        this.plugin = plugin;
        this.panel = panel;
        this.data = data;
        this.background = background;
        bounds = (Rectangle2D) data.regions.get(0).shape.getBounds2D().clone();
        data.regions.forEach(region -> bounds.add(region.shape.getBounds2D()));
        setOpaque(true);
        setBackground(new Color(24, 30, 39));
        setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        setPreferredSize(new Dimension(900, 650));
        setFocusable(true);
        setToolTipText("Gielinor");
        getAccessibleContext().setAccessibleName("Map of Gielinor. Use the arrow keys to pan and + or - to zoom.");
        fit();

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event)) return;
                requestFocusInWindow();
                press = last = event.getPoint();
                dragged = false;
            }

            @Override
            public void mouseDragged(MouseEvent event) {
                if (press == null || (!dragged && press.distance(event.getPoint()) < 4)) return;
                dragged = true;
                pan(event.getX() - last.x, event.getY() - last.y);
                last = event.getPoint();
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (press == null || !SwingUtilities.isLeftMouseButton(event)) return;
                if (!dragged) selectAt(event.getPoint());
                press = last = null;
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(event -> zoomAt(Math.pow(1.2, -event.getPreciseWheelRotation()), event.getPoint()));
        bind("LEFT", () -> pan(65, 0));
        bind("RIGHT", () -> pan(-65, 0));
        bind("UP", () -> pan(0, 65));
        bind("DOWN", () -> pan(0, -65));
        bind("typed +", () -> zoom(1.25));
        bind("typed =", () -> zoom(1.25));
        bind("typed -", () -> zoom(.8));
        bind("HOME", this::fit);
    }

    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {};
        return accessibleContext;
    }

    void fit() {
        zoom = 1;
        centerX = bounds.getCenterX();
        centerY = bounds.getCenterY();
        repaint();
    }

    void zoom(double factor) {
        zoomAt(factor, new Point(getWidth() / 2, getHeight() / 2));
    }

    void locate(BoardData.Region region) {
        Rectangle2D section = region.shape.getBounds2D();
        centerX = section.getCenterX();
        centerY = section.getCenterY();
        double targetScale = .68 * Math.min(getWidth() / section.getWidth(), getHeight() / section.getHeight());
        zoom = Math.max(1, Math.min(7, targetScale / baseScale()));
        keepInView();
    }

    void locate(BoardData.Port port) {
        centerX = port.xy[0];
        centerY = port.xy[1];
        zoom = Math.max(zoom, 3.2);
        keepInView();
    }

    private double baseScale() {
        return Math.max(.001, Math.min(getWidth() / bounds.getWidth(), getHeight() / bounds.getHeight()));
    }

    private AffineTransform projection() {
        double scale = baseScale() * zoom;
        return new AffineTransform(scale, 0, 0, -scale,
            getWidth() / 2.0 - centerX * scale, getHeight() / 2.0 + centerY * scale);
    }

    private Point2D world(Point point) {
        double scale = baseScale() * zoom;
        return new Point2D.Double(centerX + (point.x - getWidth() / 2.0) / scale,
            centerY - (point.y - getHeight() / 2.0) / scale);
    }

    private void zoomAt(double factor, Point point) {
        Point2D anchor = world(point);
        zoom = Math.max(1, Math.min(8, zoom * factor));
        Point2D shifted = world(point);
        centerX += anchor.getX() - shifted.getX();
        centerY += anchor.getY() - shifted.getY();
        keepInView();
    }

    private void pan(int x, int y) {
        double scale = baseScale() * zoom;
        centerX -= x / scale;
        centerY += y / scale;
        keepInView();
    }

    private void keepInView() {
        double scale = baseScale() * zoom;
        double marginX = Math.min(bounds.getWidth() / 2, getWidth() / (2 * scale));
        double marginY = Math.min(bounds.getHeight() / 2, getHeight() / (2 * scale));
        centerX = Math.max(bounds.getMinX() + marginX, Math.min(centerX, bounds.getMaxX() - marginX));
        centerY = Math.max(bounds.getMinY() + marginY, Math.min(centerY, bounds.getMaxY() - marginY));
        repaint();
    }

    private void bind(String key, Runnable action) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), key);
        getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void selectAt(Point point) {
        BoardGame game = plugin.game();
        if (game == null) return;
        for (Map.Entry<Integer, Rectangle> marker : shipMarkers.entrySet()) {
            if (!marker.getValue().contains(point)) continue;
            int index = marker.getKey();
            panel.selectFleet(index);
            panel.selectPort(game.fleets().get(index).portId);
            return;
        }
        for (Map.Entry<BoardData.Port, Rectangle> marker : portMarkers.entrySet()) {
            if (!marker.getValue().contains(point)) continue;
            panel.selectPort(marker.getKey().id);
            return;
        }
        Point2D tile = world(point);
        BoardData.Region region = data.regionAt(tile.getX(), tile.getY());
        if (region != null) panel.selectRegion(region.id);
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        Point point = event.getPoint();
        for (Map.Entry<Integer, Rectangle> marker : shipMarkers.entrySet()) {
            if (marker.getValue().contains(point)) return "Fleet " + (marker.getKey() + 1);
        }
        for (Map.Entry<BoardData.Port, Rectangle> marker : portMarkers.entrySet()) {
            if (marker.getValue().contains(point)) return marker.getKey().name;
        }
        Point2D tile = world(point);
        BoardData.Region region = data.regionAt(tile.getX(), tile.getY());
        BoardGame game = plugin.game();
        return game == null || region == null ? null : region.name + " · " + BoardPanel.sectionState(game, region);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            BoardGame game = plugin.game();
            if (game == null) return;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            AffineTransform projection = projection();
            AffineTransform image = new AffineTransform(projection);
            image.translate(bounds.getMinX(), bounds.getMaxY());
            image.scale(bounds.getWidth() / background.getWidth(), -bounds.getHeight() / background.getHeight());
            g.drawImage(background, image, null);
            for (BoardData.Region region : data.regions) {
                if (region.alwaysOpen || game.unlocked(region.id)) g.setColor(PERMANENT);
                else if (!game.isOpen(region)) g.setColor(COVERED);
                else continue;
                g.fill(projection.createTransformedShape(region.shape));
            }
            java.awt.Shape borders = projection.createTransformedShape(data.boundaries);
            g.setColor(new Color(48, 34, 20, 220));
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(borders);
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(1.15f));
            g.draw(borders);
            paintPorts(g, game, projection);
            paintFleets(g, game, projection);
            paintLabels(g, projection);
        } finally {
            g.dispose();
        }
    }

    private void paintPorts(Graphics2D g, BoardGame game, AffineTransform view) {
        Set<String> reachable = game.destinations(panel.selectedFleet());
        portMarkers.clear();
        Rectangle visible = getVisibleRect();
        List<BoardData.Port> ports = new ArrayList<>(data.ports);
        ports.sort(java.util.Comparator.comparing(port -> !port.id.equals(panel.selectedPort()) && !reachable.contains(port.id)));
        for (BoardData.Port port : ports) {
            Point2D point = view.transform(new Point2D.Double(port.xy[0], port.xy[1]), null);
            int x = (int) Math.round(point.getX()), y = (int) Math.round(point.getY());
            int radius = port.id.equals(panel.selectedPort()) ? 9 : port.gated ? 7 : 5;
            Rectangle hit = new Rectangle(x - radius - 2, y - radius - 2, radius * 2 + 4, radius * 2 + 4);
            if (!visible.intersects(hit) || portMarkers.values().stream().anyMatch(hit::intersects)) continue;
            portMarkers.put(port, hit);
            boolean board = "board".equals(port.kind);
            java.awt.Shape mark = board || port.isolated()
                ? new java.awt.Polygon(new int[]{x, x + radius, x, x - radius}, new int[]{y - radius, y, y + radius, y}, 4)
                : new java.awt.geom.Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2);
            g.setColor(board ? new Color(89, 61, 38) : port.isolated() ? new Color(83, 58, 111) : new Color(35, 69, 76));
            g.fill(mark);
            g.setColor(board || reachable.contains(port.id) ? GOLD
                : port.isolated() ? new Color(212, 178, 242) : new Color(182, 232, 241));
            g.setStroke(new BasicStroke(reachable.contains(port.id) ? 2f : 1.25f));
            g.draw(mark);
        }
    }

    private void paintFleets(Graphics2D g, BoardGame game, AffineTransform view) {
        shipMarkers.clear();
        Map<String, List<Integer>> stationed = new LinkedHashMap<>();
        List<BoardGame.Fleet> fleets = game.fleets();
        for (int i = 0; i < fleets.size(); i++) stationed.computeIfAbsent(fleets.get(i).portId, key -> new ArrayList<>()).add(i);
        Rectangle visible = getVisibleRect();
        int step = SHIP + 3;
        stationed.forEach((id, group) -> {
            BoardData.Port port = data.byPort.get(id);
            Point2D anchor = view.transform(new Point2D.Double(port.xy[0], port.xy[1]), null);
            if (!visible.contains(anchor)) return;
            int width = group.size() * step - 3;
            int left = Math.max(visible.x + 2, Math.min((int) anchor.getX() - width / 2, visible.x + visible.width - width - 2));
            int y = (int) anchor.getY();
            for (int top : new int[]{y - SHIP - 12, y + 12, y - SHIP * 2 - 15, y + SHIP + 15}) {
                Rectangle row = new Rectangle(left, top, width, SHIP);
                if (!visible.contains(row) || shipMarkers.values().stream().anyMatch(row::intersects)) continue;
                for (int offset = 0; offset < group.size(); offset++) {
                    int index = group.get(offset);
                    Rectangle marker = new Rectangle(left + offset * step, top, SHIP, SHIP);
                    shipMarkers.put(index, marker);
                    g.drawImage(FleetIcons.ship(index), marker.x, marker.y, SHIP, SHIP, null);
                    if (index == panel.selectedFleet()) {
                        g.setColor(new Color(255, 242, 197));
                        g.setStroke(new BasicStroke(1.7f));
                        g.drawRoundRect(marker.x, marker.y, SHIP, SHIP, 10, 10);
                    }
                }
                break;
            }
        });
    }

    private void paintLabels(Graphics2D g, AffineTransform view) {
        FontMetrics font = g.getFontMetrics(getFont());
        g.setFont(getFont());
        List<Rectangle> labels = new ArrayList<>();
        Rectangle visible = getVisibleRect();
        for (BoardData.Region region : data.regions) {
            Point2D point = region.label == null
                ? view.transform(new Point2D.Double(region.shape.getBounds2D().getCenterX(), region.shape.getBounds2D().getCenterY()), null)
                : view.transform(new Point2D.Double(region.label[0], region.label[1]), null);
            String name = region.shortName == null ? region.name : region.shortName;
            int width = font.stringWidth(name) + 10;
            Rectangle box = new Rectangle((int) point.getX() - width / 2, (int) point.getY() - 9, width, 18);
            if (!visible.contains(box) || labels.stream().anyMatch(box::intersects) || shipMarkers.values().stream().anyMatch(box::intersects)
                || portMarkers.values().stream().anyMatch(box::intersects)) continue;
            labels.add(box);
            g.setColor(new Color(39, 29, 18, 230));
            g.fillRoundRect(box.x, box.y, box.width, box.height, 6, 6);
            g.setColor(new Color(255, 233, 186));
            g.drawString(name, box.x + 5, box.y + 13);
        }
    }
}
