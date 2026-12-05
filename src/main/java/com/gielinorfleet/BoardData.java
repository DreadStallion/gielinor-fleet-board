package com.gielinorfleet;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class BoardData {
    List<Region> regions;
    List<Port> ports;
    double[][][] edges;
    Map<Integer, int[]> tiles;
    transient Map<String, Region> byRegion = new LinkedHashMap<>();
    transient Map<String, Port> byPort = new LinkedHashMap<>();
    transient Map<String, String> gateways = new LinkedHashMap<>();
    transient List<Port> amuletTargets = new ArrayList<>();
    transient Map<String, Log> logs = new LinkedHashMap<>();
    transient Map<String, Integer> iconIds = new LinkedHashMap<>();
    transient Set<String> itemNames = new LinkedHashSet<>();
    transient Path2D.Double boundaries = new Path2D.Double();

    static BoardData load(Gson gson) throws IOException {
        BoardData data;
        try (Reader reader = resource("board.json")) {
            data = gson.fromJson(reader, BoardData.class);
        }
        for (Region region : data.regions) {
            data.byRegion.put(region.id, region);
            region.shape = new Path2D.Double(Path2D.WIND_EVEN_ODD);
            for (double[][] ring : region.rings) {
                region.shape.moveTo(ring[0][0], ring[0][1]);
                for (int i = 1; i < ring.length; i++) {
                    region.shape.lineTo(ring[i][0], ring[i][1]);
                }
                region.shape.closePath();
            }
        }
        for (Port port : data.ports) {
            data.byPort.put(port.id, port);
            if (port.gated || port.isolated()) data.amuletTargets.add(port);
            if (port.gated) {
                for (String id : port.routes) data.gateways.put(data.byRegion.get(id).group, port.id);
            }
        }
        for (double[][] edge : data.edges) {
            data.boundaries.moveTo(edge[0][0], edge[0][1]);
            for (int i = 1; i < edge.length; i++) data.boundaries.lineTo(edge[i][0], edge[i][1]);
        }
        return data;
    }

    void loadLogs(JsonObject loot) {
        for (Map.Entry<String, JsonElement> section : loot.getAsJsonObject("catalog").entrySet()) {
            JsonObject entry = section.getValue().getAsJsonObject();
            Log log = new Log(entry.get("emptyVerified").getAsBoolean());
            for (JsonElement row : entry.getAsJsonArray("items")) {
                String name = row.getAsJsonArray().get(0).getAsString();
                JsonObject categories = row.getAsJsonArray().get(1).getAsJsonObject();
                Map<String, Set<String>> sources = new LinkedHashMap<>();
                categories.entrySet().forEach(category -> {
                    Set<String> names = new LinkedHashSet<>();
                    for (JsonElement index : category.getValue().getAsJsonArray()) {
                        names.add(entry.getAsJsonArray("sources").get(index.getAsInt()).getAsJsonArray().get(0).getAsString());
                    }
                    sources.put(category.getKey(), names);
                });
                log.items.put(name, sources);
                itemNames.add(name);
            }
            logs.put(section.getKey(), log);
        }
        loot.getAsJsonObject("itemIds").entrySet().forEach(entry -> {
            for (JsonElement item : entry.getValue().getAsJsonArray()) {
                iconIds.putIfAbsent(item.getAsString(), Integer.parseInt(entry.getKey()));
            }
        });
    }

    static Reader resource(String name) {
        return new InputStreamReader(Objects.requireNonNull(BoardData.class.getResourceAsStream("/" + name)),
            StandardCharsets.UTF_8);
    }

    Region regionAt(double x, double y) {
        for (Region region : regions) {
            if (region.shape.contains(x, y)) return region;
        }
        return null;
    }

    static final class Region {
        String id;
        String name;
        @SerializedName("short")
        String shortName;
        String group;
        boolean alwaysOpen;
        String accessPortId;
        List<String> portIds;
        List<String> neighbors;
        List<String> seaNeighbors;
        double[] label;
        double[][][] rings;
        transient Path2D.Double shape;

        boolean hasAmuletReturn() {
            return "morytania".equals(group) || "wilderness".equals(group);
        }

        boolean usesUntamedSeaRoutes() {
            return hasAmuletReturn() || "untamed".equals(group);
        }
    }

    static final class Port {
        String id;
        String name;
        String kind;
        boolean amulet;
        boolean gated;
        int[] xy;
        List<String> routes;

        boolean isolated() { return "amulet-access".equals(kind); }
    }

    static final class Log {
        final boolean emptyVerified;
        final Map<String, Map<String, Set<String>>> items = new LinkedHashMap<>();

        Log(boolean emptyVerified) {
            this.emptyVerified = emptyVerified;
        }
    }
}
