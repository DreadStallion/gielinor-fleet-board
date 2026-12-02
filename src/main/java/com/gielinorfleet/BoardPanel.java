package com.gielinorfleet;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.Filepath;

final class BoardPanel extends PluginPanel {
    private static final Color GOLD = new Color(236, 192, 116);
    private static final Map<String, String> TABLES = Map.of("Pre-roll", "Pre-roll drops", "Rare", "Rare and unique drops",
        "Tertiary", "Tertiary drops", "Armour", "Armour and weapons");
    private final FleetBoardPlugin plugin;
    private final BoardData data;
    private final ItemManager icons;
    private final JLabel status = new JLabel();
    private final JLabel sectionStatus = new JLabel();
    private final JLabel cash = new JLabel();
    private final JLabel carry = new JLabel();
    private final JLabel portSummary = new JLabel();
    private final JLabel fleetLocation = new JLabel("Choose a fleet");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JComboBox<String> sections = new JComboBox<>();
    private final JComboBox<String> ports = new JComboBox<>();
    private final JComboBox<String> tables = new JComboBox<>(new String[]{"All drop tables", "Pre-roll", "Rare", "Tertiary", "Armour"});
    private final JTextField search = new JTextField();
    private final JPanel drops = column();
    private final JPanel routes = column();
    private final JPanel roster = column();
    private final JScrollPane dropScroll = new JScrollPane(drops);
    private final JButton unlock = new JButton();
    private final JTextField gp = new JTextField();
    private final JButton addGp = new JButton("Add GP");
    private final JButton importGame = new JButton("Import browser game");
    private final JButton reset = new JButton("Reset game");
    private final List<JToggleButton> fleetButtons = new ArrayList<>();
    private final List<String> sortedPorts;
    private Set<String> reachablePorts = Set.of();
    private int selectedFleet = -1;
    private String previousProfileStatus;

    BoardPanel(FleetBoardPlugin plugin, BoardData data, ItemManager icons) {
        this.plugin = plugin;
        this.data = data;
        this.icons = icons;
        setLayout(new BorderLayout(0, 7));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel header = column();
        JLabel title = new JLabel("Gielinor Fleet Board");
        title.setForeground(GOLD);
        title.setFont(title.getFont().deriveFont(15f));
        header.add(title);
        header.add(status);
        add(header, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);

        data.regions.stream().sorted(Comparator.comparing(region -> region.name)).forEach(r -> sections.addItem(r.id));
        sortedPorts = data.ports.stream().sorted(Comparator.comparing(port -> port.name)).map(p -> p.id)
            .collect(java.util.stream.Collectors.toList());
        sortedPorts.forEach(ports::addItem);
        sections.setRenderer(named(id -> data.byRegion.get(id).name));
        ports.setRenderer(named(id -> (reachablePorts.contains(id) ? "• " : "") + data.byPort.get(id).name));
        ports.getAccessibleContext().setAccessibleName("Destination port");
        sections.setPrototypeDisplayValue(BoardGame.HOME_REGION);
        ports.setPrototypeDisplayValue(BoardGame.HOME_PORT);
        tables.setRenderer(named(label -> TABLES.getOrDefault(label, label)));

        JPanel log = new JPanel(new BorderLayout(0, 6));
        JPanel filters = new JPanel(new GridLayout(0, 1, 0, 4));
        filters.add(sections);
        filters.add(sectionStatus);
        filters.add(search);
        filters.add(tables);
        search.setToolTipText("Search by item name");
        search.getAccessibleContext().setAccessibleName("Search items");
        dropScroll.setBorder(BorderFactory.createEmptyBorder());
        dropScroll.setPreferredSize(new Dimension(165, 310));
        dropScroll.getVerticalScrollBar().setUnitIncrement(28);
        log.add(filters, BorderLayout.NORTH);
        log.add(dropScroll, BorderLayout.CENTER);
        log.add(unlock, BorderLayout.SOUTH);
        tabs.addTab("Log", log);

        JPanel portTab = new JPanel(new BorderLayout(0, 6));
        JPanel portHeader = column();
        JPanel fleetPicker = new JPanel(new GridLayout(1, BoardGame.FLEET_COUNT, 3, 0));
        for (int index = 0; index < BoardGame.FLEET_COUNT; index++) {
            int choice = index;
            JToggleButton ship = new JToggleButton(FleetIcons.button(index));
            ship.setMargin(new java.awt.Insets(2, 0, 2, 0));
            ship.addActionListener(event -> selectFleet(ship.isSelected() ? choice : -1));
            fleetButtons.add(ship);
            fleetPicker.add(ship);
        }
        fleetLocation.setAlignmentX(LEFT_ALIGNMENT);
        fleetPicker.setAlignmentX(LEFT_ALIGNMENT);
        ports.setAlignmentX(LEFT_ALIGNMENT);
        portSummary.setAlignmentX(LEFT_ALIGNMENT);
        portHeader.add(fleetLocation);
        portHeader.add(fleetPicker);
        portHeader.add(ports);
        portHeader.add(portSummary);
        JScrollPane routeScroll = new JScrollPane(routes);
        routeScroll.setPreferredSize(new Dimension(165, 310));
        routeScroll.setBorder(BorderFactory.createEmptyBorder());
        portTab.add(portHeader, BorderLayout.NORTH);
        portTab.add(routeScroll, BorderLayout.CENTER);
        tabs.addTab("Ports", portTab);

        JPanel bag = column();
        bag.add(cash);
        bag.add(carry);
        bag.add(roster);
        bag.add(new JLabel("Miscellania deposit (GP)"));
        bag.add(gp);
        bag.add(addGp);
        bag.add(importGame);
        bag.add(reset);
        tabs.addTab("Bag", bag);
        sections.setSelectedItem(BoardGame.HOME_REGION);
        ports.setSelectedItem(BoardGame.HOME_PORT);
        sections.addActionListener(event -> renderLog(false));
        ports.addActionListener(event -> renderRoutes());
        tables.addActionListener(event -> renderLog(false));
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { renderLog(false); }
            public void removeUpdate(DocumentEvent event) { renderLog(false); }
            public void changedUpdate(DocumentEvent event) { renderLog(false); }
        });
        unlock.addActionListener(event -> {
            String id = (String) sections.getSelectedItem();
            if (plugin.change(() -> plugin.game().unlock(id))) message("Section permanently unlocked.");
        });
        addGp.addActionListener(event -> deposit());
        gp.addActionListener(event -> deposit());
        importGame.addActionListener(event -> selectImport());
        reset.addActionListener(event -> {
            if (JOptionPane.showConfirmDialog(this, "Reset fleets, the movement bag and drop logs for this character?",
                "Reset game", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                if (plugin.change(() -> plugin.game().load(BoardGame.fresh()))) message("Game reset.");
            }
        });
        refresh();
    }

    void selectRegion(String id) {
        sections.setSelectedItem(id);
        tabs.setSelectedIndex(0);
    }

    void selectPort(String id) {
        ports.setSelectedItem(id);
        tabs.setSelectedIndex(1);
    }

    void selectFleet(int index) {
        selectedFleet = index;
        refreshFleetPicker(plugin.game());
        renderRoutes();
        tabs.setSelectedIndex(1);
    }

    private void refreshFleetPicker(BoardGame game) {
        if (game == null) return;
        List<BoardGame.Fleet> fleets = game.fleets();
        for (int index = 0; index < fleetButtons.size(); index++) {
            JToggleButton ship = fleetButtons.get(index);
            String label = fleetLabel(fleets.get(index), index);
            ship.setSelected(index == selectedFleet);
            ship.setToolTipText(label);
            ship.getAccessibleContext().setAccessibleName(label);
        }
        String selection = selectedFleet < 0 ? "Choose a fleet" : fleetLabel(fleets.get(selectedFleet), selectedFleet);
        fleetLocation.setText(selection);
        fleetLocation.setToolTipText(selection);
        Set<String> eligible = game.destinations(selectedFleet);
        if (eligible.equals(reachablePorts)) return;
        reachablePorts = eligible;
        Object inspected = ports.getSelectedItem();
        List<String> ordered = new ArrayList<>(sortedPorts);
        ordered.sort(Comparator.comparing(id -> !reachablePorts.contains(id)));
        DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>(ordered.toArray(new String[0]));
        model.setSelectedItem(inspected);
        ports.setModel(model);
    }

    private String fleetLabel(BoardGame.Fleet fleet, int index) {
        BoardData.Port port = data.byPort.get(fleet.portId);
        String location = port.routes.size() > 1 || !port.routes.get(0).equals(fleet.regionId)
            ? data.byRegion.get(fleet.regionId).name : port.name;
        return "Fleet " + (index + 1) + " · " + location;
    }

    void refresh() {
        BoardGame game = plugin.game();
        if (game == null) return;
        String currentStatus = plugin.profileStatus();
        if (!currentStatus.equals(previousProfileStatus)) {
            previousProfileStatus = currentStatus;
            message(currentStatus);
            selectedFleet = -1;
        }
        cash.setText(String.format(Locale.ENGLISH, "%,d moves in bag", game.credits()));
        carry.setText(String.format(Locale.ENGLISH, "%,d GP carried forward", game.remainder()));
        roster.removeAll();
        int index = 0;
        for (BoardGame.Fleet fleet : game.fleets()) {
            JLabel label = new JLabel(fleetLabel(fleet, index), FleetIcons.button(index), JLabel.LEFT);
            roster.add(label);
            index++;
        }
        roster.revalidate();
        roster.repaint();
        addGp.setEnabled(plugin.ready());
        importGame.setEnabled(plugin.ready());
        reset.setEnabled(plugin.ready());
        refreshFleetPicker(game);
        renderLog(true);
        renderRoutes();
    }

    void message(String text) {
        status.setText(text);
        status.setToolTipText(text);
    }

    private void renderLog(boolean preserveScroll) {
        BoardGame game = plugin.game();
        String id = (String) sections.getSelectedItem();
        if (game == null || id == null) return;
        BoardData.Region region = data.byRegion.get(id);
        BoardData.Log log = data.logs.get(id);
        int position = preserveScroll ? dropScroll.getVerticalScrollBar().getValue() : 0;
        drops.removeAll();
        String query = search.getText().strip().toLowerCase(Locale.ROOT);
        String category = (String) tables.getSelectedItem();
        int recorded = 0;
        int visible = 0;
        for (Map.Entry<String, Map<String, Set<String>>> item : log.items.entrySet()) {
            String name = item.getKey();
            boolean checked = game.recorded(name);
            if (checked) recorded++;
            if (!name.toLowerCase(Locale.ROOT).contains(query)
                || (!"All drop tables".equals(category) && !item.getValue().containsKey(category))) continue;
            visible++;
            JPanel row = new JPanel(new BorderLayout(2, 0));
            row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ColorScheme.DARKER_GRAY_COLOR));
            JCheckBox checkbox = new JCheckBox();
            checkbox.setSelected(checked);
            checkbox.setEnabled(plugin.ready() && !game.unlocked(id) && !game.automatic(name));
            checkbox.getAccessibleContext().setAccessibleName(name);
            checkbox.addActionListener(event -> {
                if (!plugin.change(() -> game.record(id, name, checkbox.isSelected()))) checkbox.setSelected(game.recorded(name));
            });
            JLabel title = new JLabel(name);
            title.setToolTipText(game.automatic(name) ? name + " · RuneLite" : name);
            Integer itemId = data.iconIds.get(name);
            if (itemId != null) icons.getImage(itemId).addTo(title);
            JPanel itemHead = new JPanel(new BorderLayout());
            itemHead.add(title, BorderLayout.CENTER);
            itemHead.add(checkbox, BorderLayout.WEST);
            row.add(itemHead, BorderLayout.CENTER);
            JButton details = new JButton("…");
            details.setToolTipText("Drop tables and sources");
            details.addActionListener(event -> viewSources(name, item.getValue()));
            row.add(details, BorderLayout.EAST);
            drops.add(row);
        }
        if (visible == 0) drops.add(new JLabel(log.items.isEmpty() ? "No qualifying drops" : "No matching items"));
        sectionStatus.setText((region.alwaysOpen || game.unlocked(id) ? "Permanent" : game.isOpen(region) ? "Open" : "Covered")
            + " · " + recorded + "/" + log.items.size() + " recorded");
        unlock.setText(log.items.isEmpty() && log.emptyVerified ? "Confirm OSRS visit and unlock" : "Unlock permanently");
        unlock.setEnabled(plugin.ready() && game.canUnlock(id));
        drops.revalidate();
        drops.repaint();
        javax.swing.SwingUtilities.invokeLater(() -> dropScroll.getVerticalScrollBar().setValue(position));
    }

    private void viewSources(String name, Map<String, Set<String>> sources) {
        List<String> content = new ArrayList<>();
        sources.forEach((key, articles) -> content.add(TABLES.getOrDefault(key, key) + "\n" + String.join("\n", articles)));
        JTextArea text = new JTextArea(String.join("\n\n", content), 12, 27);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        JOptionPane.showMessageDialog(this, new JScrollPane(text), name, JOptionPane.PLAIN_MESSAGE);
    }

    private void renderRoutes() {
        BoardGame game = plugin.game();
        String selected = (String) ports.getSelectedItem();
        if (game == null || selected == null) return;
        BoardData.Port port = data.byPort.get(selected);
        long count = game.fleets().stream().filter(fleet -> port.id.equals(fleet.portId)).count();
        portSummary.setText(count + " stationed · " + game.credits() + " moves");
        routes.removeAll();
        if ("board".equals(port.kind)) routes.add(new JLabel("Board mooring"));
        List<BoardGame.Move> moves = game.arrivals(port.id, selectedFleet);
        if (moves.isEmpty()) routes.add(new JLabel(selectedFleet < 0 ? "Choose a fleet" : "No route for Fleet " + (selectedFleet + 1)));
        for (BoardGame.Move move : moves) {
            BoardData.Region destination = data.byRegion.get(move.to.regionId);
            String region = destination.name;
            if (port.routes.size() > 1 || !port.routes.get(0).equals(move.to.regionId)) {
                JLabel heading = new JLabel(region);
                heading.setToolTipText(region);
                routes.add(heading);
            }
            String label = "Move Fleet " + (move.index + 1) + " here";
            JButton route = new JButton(label);
            route.setToolTipText(region + (move.amulet ? " · Sailor’s amulet" : " · Sailing"));
            route.setEnabled(plugin.ready() && game.credits() > 0);
            route.addActionListener(event -> {
                if (plugin.change(() -> game.move(move))) message("Fleet " + (move.index + 1) + " moved to " + port.name + ".");
            });
            JPanel line = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 3));
            route.setPreferredSize(new Dimension(174, route.getPreferredSize().height));
            line.add(route);
            routes.add(line);
        }
        routeSections(game, port.routes.size() == 1 ? "Port section" : "Port sections", port.routes);
        List<String> borders = game.borderConnections(port.id);
        if (!borders.isEmpty()) {
            routeSections(game, borders.size() == 1 ? "1 bordering section" : borders.size() + " bordering sections", borders);
        }
        routes.revalidate();
        routes.repaint();
    }

    private void routeSections(BoardGame game, String heading, List<String> sectionIds) {
        JLabel title = new JLabel(heading);
        title.setForeground(GOLD);
        routes.add(title);
        for (String id : sectionIds) {
            BoardData.Region region = data.byRegion.get(id);
            JLabel name = new JLabel(region.name);
            name.setToolTipText(region.name);
            JLabel status = new JLabel(region.alwaysOpen || game.unlocked(id) ? "Permanent"
                : game.isOpen(region) ? "Open" : "Covered");
            status.setForeground(Color.LIGHT_GRAY);
            JPanel row = new JPanel(new BorderLayout(4, 0));
            row.add(name, BorderLayout.CENTER);
            row.add(status, BorderLayout.EAST);
            routes.add(row);
        }
    }

    private void deposit() {
        try {
            String raw = gp.getText().strip().toLowerCase(Locale.ROOT);
            if (!raw.matches("(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,3}(?: [0-9]{3})+)[km]?")) {
                throw new NumberFormatException();
            }
            long factor = raw.endsWith("m") ? 1_000_000 : raw.endsWith("k") ? 1_000 : 1;
            long amount = Math.multiplyExact(Long.parseLong(raw.replaceAll("[, km]", "")), factor);
            if (!plugin.change(() -> plugin.game().deposit(amount))) throw new NumberFormatException();
            gp.setText("");
            message("Miscellania deposit added.");
        } catch (ArithmeticException | NumberFormatException error) {
            message("Enter a positive GP amount.");
        }
    }

    private void selectImport() {
        if (JOptionPane.showConfirmDialog(this, "Replace this character’s current board with the selected browser export?",
            "Import browser game", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        List<Filepath> files = new Filepath.Chooser().setIsOpen().setAcceptsFiles()
            .setDialogTitle("Open Gielinor board export").addExtensionFilter("Gielinor JSON", "json").showDialog(this);
        if (files != null && !files.isEmpty()) plugin.importSave(files.get(0));
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static DefaultListCellRenderer named(java.util.function.Function<String, String> label) {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, value == null ? "" : label.apply(value.toString()), index, selected, focus);
            }
        };
    }
}
