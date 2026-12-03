package com.gielinorfleet;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import net.runelite.client.game.ItemManager;

final class BoardWindow implements FleetBoardPlugin.BoardView {
    private final FleetBoardPlugin plugin;
    private final BoardPanel panel;
    private final BoardMap map;
    private final BoardData data;
    private final JLabel count = new JLabel();
    private final JFrame frame = new JFrame("Gielinor Fleet Board");

    BoardWindow(FleetBoardPlugin plugin, BoardData data, ItemManager items, BufferedImage background) {
        this.plugin = plugin;
        this.data = data;
        panel = new BoardPanel(plugin, data, items);
        map = new BoardMap(plugin, panel, data, background);
        panel.bindMap(map::repaint, map::locate);
        JPanel mapPane = new JPanel(new BorderLayout());
        mapPane.add(map, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 5));
        footer.add(count, BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.TRAILING, 5, 0));
        controls.add(zoomButton("−", "Zoom out", () -> map.zoom(.8)));
        controls.add(zoomButton("+", "Zoom in", () -> map.zoom(1.25)));
        controls.add(zoomButton("Fit map", "Fit the entire map", map::fit));
        footer.add(controls, BorderLayout.EAST);
        mapPane.add(footer, BorderLayout.SOUTH);

        panel.setMinimumSize(new Dimension(275, 300));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mapPane, panel);
        split.setResizeWeight(1);
        split.setContinuousLayout(true);
        split.setBorder(BorderFactory.createEmptyBorder());
        frame.setContentPane(split);
        frame.setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);
        frame.setMinimumSize(new Dimension(720, 440));
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(1510, usable.width), Math.min(965, usable.height));
        split.setDividerLocation(frame.getWidth() - 355);
        frame.setLocationRelativeTo(null);
        refresh();
    }

    private static JButton zoomButton(String text, String description, Runnable action) {
        JButton button = new JButton(text);
        button.getAccessibleContext().setAccessibleName(description);
        button.setToolTipText(description);
        button.addActionListener(event -> action.run());
        return button;
    }

    @Override
    public void open(String region, String port, int fleet) {
        if (fleet >= 0) {
            panel.selectFleet(fleet);
            BoardGame game = plugin.game();
            if (port == null && game != null) port = game.fleets().get(fleet).portId;
        }
        if (port != null) panel.selectPort(port);
        if (region != null) panel.selectRegion(region);
        frame.setVisible(true);
        if (region != null) map.locate(data.byRegion.get(region));
        if (port != null) map.locate(data.byPort.get(port));
        frame.toFront();
    }

    @Override
    public void refresh() {
        BoardGame game = plugin.game();
        if (game == null) return;
        panel.refresh();
        long open = data.regions.stream().filter(game::isOpen).count();
        count.setText(open + " of " + data.regions.size() + " sections open");
        map.repaint();
    }

    @Override
    public void message(String text) {
        panel.message(text);
    }

    @Override
    public void dispose() {
        frame.dispose();
    }
}
