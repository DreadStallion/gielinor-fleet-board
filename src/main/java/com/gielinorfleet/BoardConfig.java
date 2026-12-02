package com.gielinorfleet;

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup("gielinorfleetboard")
public interface BoardConfig extends Config {
    @ConfigItem(keyName = "worldOverlay", name = "World map", description = "Show the fleet board over the world map.", position = 1)
    default boolean worldOverlay() { return true; }

    @ConfigItem(keyName = "groundBorders", name = "Border tiles", description = "Mark nearby section boundaries as ground tiles.", position = 2)
    default boolean groundBorders() { return true; }

    @ConfigItem(keyName = "borderColor", name = "Border color", description = "Color of the marked ground tiles.", position = 3)
    default Color borderColor() { return new Color(246, 191, 99); }
}
