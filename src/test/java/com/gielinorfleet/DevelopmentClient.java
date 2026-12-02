package com.gielinorfleet;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public final class DevelopmentClient {
    public static void main(String[] args) throws Exception {
        ExternalPluginManager.loadBuiltin(FleetBoardPlugin.class);
        RuneLite.main(args);
    }
}
