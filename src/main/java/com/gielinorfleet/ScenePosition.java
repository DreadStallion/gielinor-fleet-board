package com.gielinorfleet;

import net.runelite.api.Client;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

final class ScenePosition {
    private ScenePosition() {
    }

    static WorldPoint worldPoint(Client client, LocalPoint local) {
        if (local == null) return null;
        if (local.getWorldView() != WorldView.TOPLEVEL) {
            WorldView top = client.getTopLevelWorldView();
            if (top == null) return null;
            WorldEntity entity = top.worldEntities().byIndex(local.getWorldView());
            if (entity == null) return null;
            local = entity.transformToMainWorld(local);
            if (local == null) return null;
        }
        return WorldPoint.fromLocalInstance(client, local);
    }
}
