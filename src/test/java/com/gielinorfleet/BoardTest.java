package com.gielinorfleet;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.io.Reader;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Point;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BoardTest {
    private static final Gson GSON = new Gson();
    private static BoardData data;
    private static LootMatcher loot;

    @BeforeClass
    public static void loadBoard() throws Exception {
        data = BoardData.load(GSON);
        try (Reader reader = BoardData.resource("loot.json")) {
            JsonObject index = GSON.fromJson(reader, JsonObject.class);
            data.loadLogs(index);
            loot = new LootMatcher(data, index);
        }
    }

    @Test
    public void startsInFremennikAndMovesOneConnectedFleet() {
        BoardGame game = new BoardGame(data);
        assertEquals(72, data.regions.size());
        assertEquals(73, data.ports.size());
        assertEquals(4, game.fleets().stream().filter(f -> f.portId.equals("etceteria")).count());
        assertEquals(2, data.regions.stream().filter(game::isOpen).count());
        assertTrue(game.arrivals("waterbirth", -1).isEmpty());
        BoardGame.Move route = game.arrivals("waterbirth", 2).get(0);
        assertEquals(2, route.index);
        assertFalse(game.move(route));
        assertTrue(game.deposit(250_000));
        assertEquals(0, game.credits());
        assertTrue(game.deposit(1_100_000));
        assertEquals(350_000, game.remainder());
        assertTrue(game.move(route));
        assertEquals("waterbirth", game.fleets().get(2).portId);
        assertEquals("etceteria", game.fleets().get(0).portId);
        assertEquals("etceteria", game.fleets().get(1).portId);
        assertEquals("etceteria", game.fleets().get(3).portId);
        assertFalse(game.move(route));
        assertTrue(game.move(game.arrivals("lunar-dock", 2).get(0)));
        assertEquals(0, game.credits());
        assertTrue(game.isOpen(data.byRegion.get("lunar-isle")));
    }

    @Test
    public void baseStaysOpenAfterLastFleetLeavesAndCanBeReachedAgain() {
        BoardGame game = new BoardGame(data);
        BoardGame.State state = BoardGame.fresh();
        BoardGame.Fleet remote = new BoardGame.Fleet("grimstone", "grimstone", null);
        for (int i = 1; i < BoardGame.FLEET_COUNT; i++) state.fleets.set(i, remote);
        state.credits = 2;
        assertTrue(game.load(state));
        assertTrue(game.move(game.arrivals("piscatoris", 0).get(0)));
        assertTrue(game.fleets().stream().noneMatch(fleet -> BoardGame.HOME_REGION.equals(fleet.regionId)));

        BoardGame restored = new BoardGame(data);
        assertTrue(restored.load(GSON.fromJson(game.save(GSON), BoardGame.State.class)));
        assertTrue(restored.isOpen(data.byRegion.get(BoardGame.HOME_REGION)));
        assertTrue(restored.move(restored.arrivals(BoardGame.HOME_PORT, 0).get(0)));
        assertFalse(restored.isOpen(data.byRegion.get("kandarin-norte")));
    }

    @Test
    public void shipsHaveDistinctBundledIcons() {
        Set<Integer> sailColours = new java.util.HashSet<>();
        for (int index = 0; index < BoardGame.FLEET_COUNT; index++) {
            sailColours.add(FleetIcons.ship(index).getRGB(22, 28));
            assertEquals(28, FleetIcons.button(index).getIconWidth());
        }
        assertEquals(BoardGame.FLEET_COUNT, sailColours.size());
    }

    @Test
    public void boardMooringsUnlockOnlyTheirOwnSections() {
        int moorings = 0;
        for (BoardData.Region region : data.regions) {
            if (!region.alwaysOpen) assertFalse(region.name, region.portIds.isEmpty());
            for (String id : region.portIds) {
                if (!id.equals(region.id + "-mooring")) continue;
                BoardData.Port port = data.byPort.get(id);
                assertEquals("board", port.kind);
                assertEquals(List.of(region.id), port.routes);
                assertEquals(region, data.regionAt(port.xy[0], port.xy[1]));
                moorings++;
            }
        }
        assertEquals(12, moorings);

        BoardGame game = new BoardGame(data);
        BoardGame.State start = BoardGame.fresh();
        start.credits = 1;
        start.fleets.set(2, new BoardGame.Fleet("piscarilius", "kourend-costa", null));
        assertTrue(game.load(start));
        String mooring = "kourend-interior-mooring";
        assertTrue(game.arrivals(mooring, 0).isEmpty());
        assertTrue(game.move(game.arrivals(mooring, 2).get(0)));
        assertEquals(mooring, game.fleets().get(2).portId);
        assertEquals("etceteria", game.fleets().get(0).portId);
        assertEquals(0, game.credits());
        assertTrue(game.isOpen(data.byRegion.get("kourend-interior")));
        assertFalse(game.isOpen(data.byRegion.get("kourend-norte")));
    }

    @Test
    public void singleAmuletFleetCanEnterFourSectionsAndReturn() {
        BoardGame game = new BoardGame(data);
        BoardGame.State start = BoardGame.fresh();
        start.credits = 2;
        start.fleets.set(0, new BoardGame.Fleet("port-roberts", "port-roberts", null));
        assertTrue(game.load(start));
        assertEquals(4, game.arrivals("phasmatys", 0).size());
        assertTrue(game.arrivals("phasmatys", 1).isEmpty());
        assertTrue(game.move(game.arrivals("phasmatys", 0).get(0)));
        assertTrue(game.isOpen(data.byRegion.get(game.fleets().get(0).regionId)));
        assertEquals("port-roberts", game.fleets().get(0).returnPortId);
        assertTrue(game.move(game.arrivals("port-roberts", 0).get(0)));
        assertEquals("port-roberts", game.fleets().get(0).portId);
    }

    @Test
    public void untamedPortsAllowSailingBothWaysAcrossWaterBorders() {
        BoardGame game = new BoardGame(data);
        BoardGame.State start = BoardGame.fresh();
        start.credits = 6;
        start.fleets.set(0, new BoardGame.Fleet("phasmatys", "morytania-costa", null));
        assertTrue(game.load(start));
        assertEquals(Set.of("daemon-crater", "morytania-costa", "morytania-norte", "wilderness-noreste"),
            Set.copyOf(game.borderConnections("fossil-dock")));

        BoardGame.Move toFossil = game.arrivals("fossil-dock", 0).get(0);
        assertFalse(toFossil.amulet);
        assertTrue(game.move(toFossil));
        assertNull(game.fleets().get(0).returnPortId);

        BoardGame restored = new BoardGame(data);
        assertTrue(restored.load(GSON.fromJson(game.save(GSON), BoardGame.State.class)));
        assertFalse(restored.arrivals("phasmatys", 0).isEmpty());
        assertTrue(restored.move(restored.arrivals("daemon-dock", 0).get(0)));
        assertTrue(restored.move(restored.arrivals("pyre-cove", 0).get(0)));
        assertEquals("wilderness-noreste", restored.fleets().get(0).regionId);
        assertTrue(restored.arrivals("phasmatys", 0).isEmpty());
        assertTrue(restored.move(restored.arrivals("fossil-dock", 0).get(0)));
        BoardGame.Move back = restored.arrivals("phasmatys", 0).stream()
            .filter(move -> move.to.regionId.equals("morytania-costa")).findFirst().orElseThrow();
        assertFalse(back.amulet);
        assertTrue(restored.move(back));
        assertEquals(1, restored.credits());

        BoardGame.State amuletSave = BoardGame.fresh();
        amuletSave.fleets.set(0, new BoardGame.Fleet("fossil-dock", "fossil-island", "deepfin-point"));
        assertTrue(restored.load(amuletSave));
        assertTrue(restored.arrivals("deepfin-point", 0).get(0).amulet);
        assertFalse(restored.arrivals("pyre-cove", 0).get(0).amulet);
    }

    @Test
    public void morytaniaAndWildernessCanReturnToEveryAmuletPort() {
        List<String> destinations = List.of("port-roberts", "deepfin-point", "red-rock", "pandemonium");
        List<BoardGame.Fleet> starts = List.of(
            new BoardGame.Fleet("phasmatys", "morytania-norte", "port-roberts"),
            new BoardGame.Fleet("burgh-dock", "morytania-sur", null),
            new BoardGame.Fleet("pyre-cove", "wilderness-oeste", null));
        for (BoardGame.Fleet fleet : starts) {
            for (String port : destinations) {
                BoardGame game = new BoardGame(data);
                BoardGame.State start = BoardGame.fresh();
                start.credits = 1;
                start.fleets.set(0, fleet);
                assertTrue(game.load(start));
                BoardGame.Move teleport = game.arrivals(port, 0).get(0);
                assertTrue(teleport.amulet);
                assertTrue(game.move(teleport));
                assertEquals(port, game.fleets().get(0).portId);
                assertNull(game.fleets().get(0).returnPortId);
                assertEquals(0, game.credits());
            }
        }
    }

    @Test
    public void piscatorisAllowsEachSharedBorderInBothDirections() {
        BoardGame game = new BoardGame(data);
        assertEquals(Set.of("fremennik-isles", "kandarin-costa", "kandarin-interior", "lunar-isle",
            "tirannwn-norte", "tirannwn-prifddinas"), Set.copyOf(game.borderConnections("piscatoris")));
        List<BoardGame.Fleet> neighbors = List.of(
            new BoardGame.Fleet("etceteria", "fremennik-isles", null),
            new BoardGame.Fleet("catherby", "kandarin-costa", null),
            new BoardGame.Fleet("khazard", "kandarin-interior", null),
            new BoardGame.Fleet("lunar-dock", "lunar-isle", null),
            new BoardGame.Fleet("buccaneers", "tirannwn-norte", null),
            new BoardGame.Fleet("prifddinas", "tirannwn-prifddinas", null));
        for (BoardGame.Fleet neighbor : neighbors) {
            BoardGame.State state = BoardGame.fresh();
            state.fleets.add(0, neighbor);
            state.fleets.remove(BoardGame.FLEET_COUNT);
            state.credits = 2;
            assertTrue(game.load(state));
            BoardGame.Move arrival = game.arrivals("piscatoris", 0).get(0);
            assertEquals(0, arrival.index);
            assertEquals("kandarin-norte", arrival.to.regionId);
            assertTrue(game.move(arrival));
            assertEquals(3, data.regions.stream().filter(game::isOpen).count());
            assertTrue(game.isOpen(data.byRegion.get("kandarin-norte")));
            assertTrue(game.isOpen(data.byRegion.get("fremennik-isles")));
            assertTrue(game.isOpen(data.byRegion.get("grand-exchange")));
            BoardGame.Move back = game.arrivals(neighbor.portId, 0).stream()
                .filter(move -> move.to.regionId.equals(neighbor.regionId)).findFirst().orElseThrow();
            assertTrue(game.move(back));
            assertEquals(neighbor.portId, game.fleets().get(0).portId);
        }
        BoardGame.State remote = BoardGame.fresh();
        for (int i = 0; i < BoardGame.FLEET_COUNT; i++) {
            remote.fleets.set(i, new BoardGame.Fleet("grimstone", "grimstone", null));
        }
        assertTrue(game.load(remote));
        assertTrue(game.arrivals("piscatoris", 0).isEmpty());
        assertTrue(game.borderConnections("mos-dock").isEmpty());

        BoardGame.State emptyGateway = BoardGame.fresh();
        emptyGateway.credits = 1;
        emptyGateway.unlocked.add("kandarin-norte");
        assertTrue(game.load(emptyGateway));
        assertTrue(game.isOpen(data.byRegion.get("kandarin-norte")));
        assertTrue(game.arrivals("prifddinas", 0).isEmpty());
    }

    @Test
    public void preRollAndSharedLootUseTheSameCatalog() {
        assertTrue(data.logs.get("grimstone").items.get("Dragon metal sheet").containsKey("Pre-roll"));
        assertTrue(data.logs.get("kourend-norte").items.get("Phoenix").containsKey("Pre-roll"));
        assertEquals("Dragon axe", loot.match("Reward cart (Wintertodt)", null, 6739, "Dragon axe", 1630, 3940));
        assertEquals("Dragon metal sheet", loot.match("Frost dragon", 14922, 31996, "Dragon metal sheet", 2900, 4070));
        assertNull(loot.match("Frost dragon", 14922, 31996, "Dragon metal sheet", 3222, 3218));
        assertNull(loot.match("Frost dragon", 14922, 1155, "Bronze full helm", 2900, 4070));
        assertTrue(data.logs.get("fremennik-isles").items.containsKey("Draconic visage"));
        assertTrue(data.logs.get("grimstone").items.containsKey("Draconic visage"));
        assertEquals("Draconic visage", loot.match("Frost dragon", null, 11286, "Draconic visage", 2900, 4070));
        BoardGame game = new BoardGame(data);
        assertTrue(game.recordLoot(Set.of("Draconic visage")));
        assertTrue(game.recorded("Draconic visage"));
        assertFalse(game.record("fremennik-isles", "Draconic visage", false));
        assertFalse(game.unlock("grimstone"));
        assertTrue(game.unlock("the-graveyard"));
        assertTrue(game.isOpen(data.byRegion.get("the-graveyard")));
    }

    @Test
    public void activityUniquesUseRewardSourcesAndEventAliases() {
        assertTrue(data.logs.get("morytania-pantano").items.get("Dharok's helm").get("Rare").contains("Chest (Barrows)"));
        assertEquals("Dharok's helm", loot.match("Barrows", null, 4716, "Dharok's helm", 3552, 9695));
        assertEquals("Dharok's helm", loot.matchHistory("Barrows", 4716));
        assertEquals("Fish barrel", loot.matchHistory("Reward pool (Tempoross)", 25582));
        assertEquals("Draconic visage", loot.matchHistory("Frost dragon", 11286));
        assertNull(loot.matchHistory("Barrows", 25582));
        assertEquals("Fish barrel", loot.match("Reward pool (Tempoross)", null, 0, "Fish barrel", 3150, 2832));
        assertNull(loot.match("Reward pool (Tempoross)", null, 0, "Fish barrel", 3222, 3218));
        assertEquals("Abyssal needle", loot.match("Guardians of the Rift", null, 0, "Abyssal needle", 3610, 9479));
        assertEquals("Ring of endurance (uncharged)", loot.match("Hallowed Sepulchre Floor 5", null, 0,
            "Ring of endurance (uncharged)", 2272, 5853));
    }

    @Test
    public void browserExportImportsProgressAndValidatesPositions() {
        BoardGame.State old = BoardGame.fresh();
        old.credits = 7;
        old.remainderGp = 43;
        JsonObject export = new JsonObject();
        export.addProperty("version", 7);
        export.addProperty("map", "Gielinor");
        export.add("fleetState", GSON.toJsonTree(old));
        export.add("regions", GSON.toJsonTree(List.of(Map.of("id", "grimstone", "permanentlyUnlocked", false,
            "dropLog", Map.of("recorded", List.of("Dragon metal sheet", "Bronze full helm"))))));
        BoardGame game = new BoardGame(data);
        assertTrue(game.load(BoardGame.importBrowser(GSON, export, data)));
        assertEquals(7, game.credits());
        assertEquals(43, game.remainder());
        assertTrue(game.recorded("Dragon metal sheet"));
        assertFalse(game.recorded("Bronze full helm"));
        old.fleets.set(0, new BoardGame.Fleet("etceteria", "grimstone", null));
        assertFalse(game.load(old));
        BoardGame restored = new BoardGame(data);
        assertTrue(restored.load(GSON.fromJson(game.save(GSON), BoardGame.State.class)));
        assertTrue(restored.recorded("Dragon metal sheet"));
    }

    @Test
    public void releaseMapAndGameExportAreUsable() throws Exception {
        try (java.io.InputStream asset = BoardData.class.getResourceAsStream("/gielinor-map.jpg")) {
            assertNotNull(asset);
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(asset);
            assertEquals(590, image.getWidth());
            assertEquals(3638.0 / 2537, (double) image.getWidth() / image.getHeight(), .002);
        }
        assertTrue(data.regions.stream().allMatch(region -> region.label != null && !region.shortName.isEmpty()));
        BoardGame game = new BoardGame(data);
        assertTrue(game.deposit(1_000_000));
        assertTrue(game.move(game.arrivals("piscatoris", 2).get(0)));
        JsonObject export = GSON.fromJson(game.exportBrowser(GSON), JsonObject.class);
        BoardGame restored = new BoardGame(data);
        assertTrue(restored.load(BoardGame.importBrowser(GSON, export, data)));
        assertEquals(game.save(GSON), restored.save(GSON));
    }

    @Test
    public void wyrmscraigBoundaryContainsTheSouthernShore() {
        for (int[] point : new int[][]{{2543, 2181}, {2567, 2176}, {2602, 2177}, {2622, 2189}}) {
            assertEquals("unquiet-wyrmscraig", data.regionAt(point[0], point[1]).id);
            assertFalse(isBoundaryTile(point[0], point[1]));
        }
        assertFalse(isBoundaryTile(2538, 2196));
        assertTrue(isBoundaryTile(2569, 2166));
    }

    @Test
    public void worldMapUsesNativeTileScaleAndGroundTilesStayBesideTheSameBorders() {
        Rectangle bounds = new Rectangle(54, 7, 822, 442);
        Point center = new Point(3223, 3220);
        WorldBoard.Projection view = new WorldBoard.Projection(new Area(bounds), bounds, center, 4);
        Point2D screen = view.canvas(3224, 3218);
        assertEquals(472, screen.getX(), 0.1);
        assertEquals(235, screen.getY(), 0.1);
        Point2D world = view.world(new Point((int) screen.getX(), (int) screen.getY()));
        assertEquals(3224.5, world.getX(), 0.1);
        assertEquals(3218.5, world.getY(), 0.1);
        assertEquals("grand-exchange", data.regionAt(3173.5, 3491.5).id);
        assertEquals("morytania-pantano", data.regionAt(3567.5, 3291.5).id);
        assertEquals("morytania-sur", data.regionAt(3560.5, 3360.5).id);
        assertTrue(data.tiles.values().stream().mapToInt(tiles -> tiles.length).sum() > 40_000);
        int samples = 0;
        for (double[][] edge : data.edges) {
            if (edge.length < 2) continue;
            int x = (int) Math.floor((edge[0][0] + edge[1][0]) / 2);
            int y = (int) Math.floor((edge[0][1] + edge[1][1]) / 2);
            if (isBoundaryTile(x, y)) samples++;
        }
        assertTrue(samples > data.edges.length * .98);
    }

    private static boolean isBoundaryTile(int x, int y) {
        int[] chunk = data.tiles.get((x >> 6) * 256 + (y >> 6));
        return chunk != null && Arrays.binarySearch(chunk, ((x & 63) << 6) | (y & 63)) >= 0;
    }
}
