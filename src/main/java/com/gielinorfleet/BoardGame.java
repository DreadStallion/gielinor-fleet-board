package com.gielinorfleet;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class BoardGame {
    static final long GP_PER_MOVE = 500_000;
    static final int FLEET_COUNT = 4;
    static final String HOME_PORT = "etceteria";
    static final String HOME_REGION = "fremennik-isles";
    private final BoardData data;
    private State state = fresh();

    BoardGame(BoardData data) { this.data = data; }

    static State fresh() {
        State result = new State();
        result.fleets.addAll(Collections.nCopies(FLEET_COUNT, new Fleet(HOME_PORT, HOME_REGION, null)));
        return result;
    }

    synchronized boolean isOpen(BoardData.Region region) {
        return region.alwaysOpen || state.unlocked.contains(region.id)
            || state.fleets.stream().anyMatch(fleet -> region.id.equals(fleet.regionId));
    }

    synchronized long credits() { return state.credits; }
    synchronized long remainder() { return state.remainderGp; }
    synchronized List<Fleet> fleets() { return List.copyOf(state.fleets); }
    synchronized boolean recorded(String item) { return state.items.contains(item); }
    synchronized boolean automatic(String item) { return state.automatic.contains(item); }
    synchronized boolean unlocked(String id) { return state.unlocked.contains(id); }

    synchronized boolean deposit(long gp) {
        if (gp <= 0 || state.remainderGp > Long.MAX_VALUE - gp) return false;
        long total = state.remainderGp + gp;
        if (state.credits > Long.MAX_VALUE - total / GP_PER_MOVE) return false;
        state.credits += total / GP_PER_MOVE;
        state.remainderGp = total % GP_PER_MOVE;
        return true;
    }

    synchronized boolean record(String id, String item, boolean obtained) {
        if (!data.logs.get(id).items.containsKey(item)) return false;
        if (obtained) return state.items.add(item);
        if (state.automatic.contains(item) || state.unlocked.stream().anyMatch(r -> data.logs.get(r).items.containsKey(item))) {
            return false;
        }
        return state.items.remove(item);
    }

    synchronized boolean recordLoot(Set<String> items) {
        boolean changed = false;
        for (String item : items) {
            if (data.itemNames.contains(item)) {
                state.items.add(item);
                changed |= state.automatic.add(item);
            }
        }
        return changed;
    }

    synchronized boolean canUnlock(String id) {
        BoardData.Log log = data.logs.get(id);
        return log != null && !data.byRegion.get(id).alwaysOpen && !state.unlocked.contains(id)
            && (log.items.isEmpty() ? log.emptyVerified : state.items.containsAll(log.items.keySet()));
    }

    synchronized boolean unlock(String id) {
        return canUnlock(id) && state.unlocked.add(id);
    }

    synchronized List<Move> arrivals(String portId, int index) {
        Map<String, Move> routes = new LinkedHashMap<>();
        for (Move move : moves(index)) {
            if (portId.equals(move.to.portId)) routes.putIfAbsent(move.to.regionId, move);
        }
        return new ArrayList<>(routes.values());
    }

    synchronized Set<String> destinations(int index) {
        Set<String> ports = new LinkedHashSet<>();
        for (Move move : moves(index)) ports.add(move.to.portId);
        return ports;
    }

    List<String> borderConnections(String portId) {
        BoardData.Port port = data.byPort.get(portId);
        if (port == null) return List.of();
        Set<String> neighbors = new LinkedHashSet<>();
        for (String id : port.routes) {
            BoardData.Region current = data.byRegion.get(id);
            for (String neighborId : current.neighbors) {
                BoardData.Region neighbor = data.byRegion.get(neighborId);
                if (!canStationFleets(neighbor)) continue;
                if (usesUntamedSeaRoute(current, neighbor)) {
                    if (current.seaNeighbors.contains(neighborId)) neighbors.add(neighborId);
                } else if (!port.isolated() && data.amuletTargets.stream()
                    .noneMatch(target -> target.isolated() && target.routes.contains(neighborId))) {
                    neighbors.add(neighborId);
                }
            }
        }
        neighbors.removeAll(port.routes);
        return new ArrayList<>(neighbors);
    }

    private static boolean usesUntamedSeaRoute(BoardData.Region from, BoardData.Region to) {
        return from.usesUntamedSeaRoutes() && to.usesUntamedSeaRoutes();
    }

    private static boolean canStationFleets(BoardData.Region region) {
        return !region.alwaysOpen || !region.portIds.isEmpty();
    }

    synchronized boolean move(Move choice) {
        if (state.credits == 0 || choice.index < 0 || choice.index >= state.fleets.size()) return false;
        for (Move option : moves(choice.index)) {
            if (option.amulet == choice.amulet && option.from.samePosition(choice.from) && option.to.samePosition(choice.to)) {
                state.fleets.set(choice.index, option.to);
                state.credits--;
                return true;
            }
        }
        return false;
    }

    private List<Move> moves(int index) {
        if (index < 0 || index >= state.fleets.size()) return List.of();
        Fleet fleet = state.fleets.get(index);
        BoardData.Region current = data.byRegion.get(fleet.regionId);
        BoardData.Port from = data.byPort.get(fleet.portId);
        Set<String> reachable = new LinkedHashSet<>();
        reachable.add(current.id);
        reachable.addAll(current.neighbors);
        String currentGateway = data.gateways.get(current.group);
        List<Move> result = new ArrayList<>();
        for (String id : reachable) {
            BoardData.Region section = data.byRegion.get(id);
            if (!canStationFleets(section)) continue;
            boolean untamedRoute = usesUntamedSeaRoute(current, section);
            if (from.isolated() && !untamedRoute) continue;
            String gateway = data.gateways.get(section.group);
            Set<String> docks = new LinkedHashSet<>(section.portIds);
            String access = gateway != null ? gateway : section.accessPortId;
            if (access != null) docks.add(access);
            for (String dock : docks) {
                if (dock.equals(from.id) && id.equals(current.id)) continue;
                if (data.byPort.get(dock).isolated() && !untamedRoute) continue;
                if (untamedRoute && !dock.equals(from.id) && !id.equals(current.id)
                    && !current.seaNeighbors.contains(id)) continue;
                String returnPort = gateway != null && gateway.equals(currentGateway) ? fleet.returnPortId : null;
                result.add(new Move(index, fleet, new Fleet(dock, id, returnPort), false));
            }
        }
        if (current.hasAmuletReturn()) {
            for (BoardData.Port port : data.ports) {
                if (port.amulet) result.add(amuletReturn(index, fleet, port));
            }
        } else if ((currentGateway != null || from.isolated()) && isAmuletOrigin(fleet.returnPortId)) {
            result.add(amuletReturn(index, fleet, data.byPort.get(fleet.returnPortId)));
        }
        if (from.amulet) {
            for (BoardData.Port port : data.amuletTargets) {
                for (String id : port.routes) {
                    result.add(new Move(index, fleet, new Fleet(port.id, id, from.id), true));
                }
            }
        }
        return result;
    }

    private static Move amuletReturn(int index, Fleet fleet, BoardData.Port port) {
        return new Move(index, fleet, new Fleet(port.id, port.routes.get(0), null), true);
    }

    private boolean isAmuletOrigin(String port) {
        return port != null && data.byPort.containsKey(port) && data.byPort.get(port).amulet;
    }

    synchronized boolean load(State incoming) {
        if (incoming == null || incoming.credits < 0 || incoming.remainderGp < 0 || incoming.remainderGp >= GP_PER_MOVE
            || incoming.fleets == null || incoming.fleets.size() != FLEET_COUNT || incoming.items == null
            || incoming.automatic == null || incoming.unlocked == null) return false;
        for (Fleet fleet : incoming.fleets) {
            if (fleet == null) return false;
            BoardData.Port port = data.byPort.get(fleet.portId);
            BoardData.Region region = data.byRegion.get(fleet.regionId);
            if (port == null || region == null || !(port.routes.contains(region.id) || port.id.equals(region.accessPortId))) {
                return false;
            }
            boolean seaArrival = region.usesUntamedSeaRoutes() && fleet.returnPortId == null;
            if (port.isolated() && !seaArrival && !isAmuletOrigin(fleet.returnPortId)) return false;
        }
        incoming.items.retainAll(data.itemNames);
        incoming.automatic.retainAll(incoming.items);
        incoming.unlocked.retainAll(data.byRegion.keySet());
        state = incoming;
        return true;
    }

    synchronized String save(Gson gson) { return gson.toJson(state); }

    synchronized JsonObject snapshot(Gson gson) { return gson.toJsonTree(state).getAsJsonObject(); }

    synchronized String exportBrowser(Gson gson) {
        JsonObject export = new JsonObject();
        export.addProperty("version", 7);
        export.addProperty("map", "Gielinor");
        export.add("fleetState", snapshot(gson));
        JsonArray sections = new JsonArray();
        for (BoardData.Region region : data.regions) {
            JsonObject section = new JsonObject();
            section.addProperty("id", region.id);
            section.addProperty("permanentlyUnlocked", unlocked(region.id));
            JsonArray recorded = new JsonArray();
            data.logs.get(region.id).items.keySet().stream().filter(state.items::contains).forEach(recorded::add);
            JsonObject log = new JsonObject();
            log.add("recorded", recorded);
            section.add("dropLog", log);
            sections.add(section);
        }
        export.add("regions", sections);
        return gson.toJson(export);
    }

    static State importBrowser(Gson gson, JsonObject browser, BoardData board) {
        if (!browser.has("version") || browser.get("version").getAsInt() != 7
            || !browser.has("map") || !"Gielinor".equals(browser.get("map").getAsString())) {
            throw new IllegalArgumentException("Select a Gielinor v7 game export.");
        }
        State next = gson.fromJson(browser.get("fleetState"), State.class);
        for (JsonElement row : browser.getAsJsonArray("regions")) {
            JsonObject region = row.getAsJsonObject();
            String id = region.get("id").getAsString();
            BoardData.Log log = board.logs.get(id);
            if (log == null) continue;
            if (region.get("permanentlyUnlocked").getAsBoolean()) next.unlocked.add(id);
            for (JsonElement entry : region.getAsJsonObject("dropLog").getAsJsonArray("recorded")) {
                if (log.items.containsKey(entry.getAsString())) next.items.add(entry.getAsString());
            }
        }
        return next;
    }

    static final class State {
        List<Fleet> fleets = new ArrayList<>();
        long credits;
        long remainderGp;
        Set<String> items = new LinkedHashSet<>();
        Set<String> automatic = new LinkedHashSet<>();
        Set<String> unlocked = new LinkedHashSet<>();
    }

    static final class Fleet {
        final String portId;
        final String regionId;
        final String returnPortId;

        Fleet(String portId, String regionId, String returnPortId) {
            this.portId = portId;
            this.regionId = regionId;
            this.returnPortId = returnPortId;
        }

        boolean samePosition(Fleet other) {
            return portId.equals(other.portId) && regionId.equals(other.regionId)
                && Objects.equals(returnPortId, other.returnPortId);
        }
    }

    static final class Move {
        final int index;
        final Fleet from;
        final Fleet to;
        final boolean amulet;

        Move(int index, Fleet from, Fleet to, boolean amulet) {
            this.index = index;
            this.from = from;
            this.to = to;
            this.amulet = amulet;
        }
    }
}
