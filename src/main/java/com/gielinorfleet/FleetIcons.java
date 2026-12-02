package com.gielinorfleet;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.ImageIcon;
import net.runelite.client.util.ImageUtil;

final class FleetIcons {
    private static final List<BufferedImage> SHIPS = loadShips();
    private static final List<ImageIcon> BUTTONS = buttonIcons();

    private FleetIcons() {
    }

    static BufferedImage ship(int index) {
        return SHIPS.get(index);
    }

    static ImageIcon button(int index) {
        return BUTTONS.get(index);
    }

    private static List<BufferedImage> loadShips() {
        List<BufferedImage> ships = new ArrayList<>();
        for (int index = 0; index < BoardGame.FLEET_COUNT; index++) {
            ships.add(ImageUtil.loadImageResource(FleetIcons.class, "/fleet-" + (index + 1) + ".png"));
        }
        return ships;
    }

    private static List<ImageIcon> buttonIcons() {
        List<ImageIcon> buttons = new ArrayList<>();
        for (BufferedImage ship : SHIPS) {
            buttons.add(new ImageIcon(ImageUtil.resizeImage(ship, 28, 28)));
        }
        return buttons;
    }
}
