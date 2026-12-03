package com.gielinorfleet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class LootMatcher {
    private static final Map<String, List<String>> ALIASES = Map.ofEntries(
        Map.entry("barrows", List.of("Chest (Barrows)")),
        Map.entry("barrows chest", List.of("Chest (Barrows)")),
        Map.entry("chambers of xeric", List.of("Ancient chest")),
        Map.entry("theatre of blood", List.of("Monumental chest")),
        Map.entry("tombs of amascut", List.of("Chest (Tombs of Amascut)", "Sarcophagus (Osmumten)")),
        Map.entry("the fractured archive", List.of("Chest (The Fractured Archive)")),
        Map.entry("gauntlet", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("the gauntlet", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("corrupted gauntlet", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("the corrupted gauntlet", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("crystalline hunllef", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("corrupted hunllef", List.of("Reward Chest (The Gauntlet)")),
        Map.entry("fortis colosseum", List.of("Rewards Chest (Fortis Colosseum)")),
        Map.entry("moons of peril", List.of("Lunar Chest")),
        Map.entry("perilous moons", List.of("Lunar Chest")),
        Map.entry("tempoross", List.of("Tempoross reward pool")),
        Map.entry("soul wars", List.of("Spoils of war")),
        Map.entry("wintertodt", List.of("Reward Cart", "Wintertodt/Rewards")),
        Map.entry("reward cart (wintertodt)", List.of("Reward Cart"))
    );
    private final BoardData board;
    private final JsonObject index;
    private final Map<String, String> names = new HashMap<>();
    private final Map<String, Set<String>> sources = new HashMap<>();
    private final Map<String, Map<String, Set<String>>> eligible = new HashMap<>();

    LootMatcher(BoardData board, JsonObject index) {
        this.board = board;
        this.index = index;
        board.logs.forEach((region, log) -> log.items.forEach((name, categories) -> {
            names.put(key(name), name);
            categories.values().forEach(entries -> entries.forEach(source -> {
                sources.computeIfAbsent(key(source), ignore -> new LinkedHashSet<>()).add(source);
                String base = key(source).replaceFirst(" \\((?:monster|thieving|pickpocket)\\)$", "");
                sources.computeIfAbsent(base, ignore -> new LinkedHashSet<>()).add(source);
                eligible.computeIfAbsent(source, ignore -> new HashMap<>())
                    .computeIfAbsent(name, ignore -> new LinkedHashSet<>()).add(region);
            }));
        }));
    }

    String match(String source, Integer npc, int itemId, String name, int x, int y) {
        List<String> itemNames = array(index.getAsJsonObject("itemIds"), Integer.toString(itemId));
        String normalized = names.get(key(name));
        if (itemNames.isEmpty() || itemNames.contains(normalized)) {
            if (normalized == null) return null;
            itemNames = List.of(normalized);
        }
        Set<String> sourceNames = new LinkedHashSet<>();
        if (npc != null) sourceNames.addAll(array(index.getAsJsonObject("npcIds"), npc.toString()));
        if (sourceNames.isEmpty()) sourceNames.addAll(identifySources(source));
        String chunk = Integer.toString((x >> 6) * 256 + (y >> 6));
        List<String> surface = array(index.getAsJsonObject("surface"), chunk);
        BoardData.Region location = board.regionAt(x + .5, y + .5);
        Set<String> matched = new LinkedHashSet<>();
        for (String article : sourceNames) {
            List<String> spawns = array(index.getAsJsonObject("spawns").getAsJsonObject(article), chunk);
            List<String> known = array(index.getAsJsonObject("knownAreas"), article);
            for (String item : itemNames) {
                Set<String> candidates = eligible.getOrDefault(article, Map.of()).getOrDefault(item, Set.of());
                if (!spawns.isEmpty() ? spawns.stream().anyMatch(candidates::contains)
                    : location != null ? candidates.contains(location.id) && surface.contains(location.id)
                    : known.size() == 1 && candidates.contains(known.get(0))) {
                    matched.add(item);
                }
            }
        }
        return matched.size() == 1 ? matched.iterator().next() : null;
    }

    String matchHistory(String source, int itemId) {
        Set<String> matched = new LinkedHashSet<>();
        for (String article : identifySources(source)) {
            List<String> areas = array(index.getAsJsonObject("knownAreas"), article);
            if (areas.isEmpty()) continue;
            Map<String, Set<String>> rewards = eligible.getOrDefault(article, Map.of());
            for (String item : array(index.getAsJsonObject("itemIds"), Integer.toString(itemId))) {
                if (rewards.getOrDefault(item, Set.of()).containsAll(areas)) matched.add(item);
            }
        }
        return matched.size() == 1 ? matched.iterator().next() : null;
    }

    private Set<String> identifySources(String source) {
        String exact = key(source);
        String base = exact.replaceFirst("(?:\\s*[:\\-]\\s*|\\s*\\()(?:challenge mode|hard mode|entry mode|normal mode|expert mode|expert|normal)\\)?$", "");
        Set<String> result = new LinkedHashSet<>(ALIASES.getOrDefault(base, List.of()));
        result.addAll(array(index.getAsJsonObject("sourceAliases"), base));
        result.addAll(sources.getOrDefault(exact, sources.getOrDefault(base, Set.of())));
        return result;
    }

    private static List<String> array(JsonObject map, String key) {
        if (map == null || !map.has(key)) return List.of();
        JsonArray values = map.getAsJsonArray(key);
        List<String> result = new ArrayList<>(values.size());
        for (JsonElement value : values) result.add(value.getAsString());
        return result;
    }

    private static String key(String value) {
        return Normalizer.normalize(value.replace('’', '\'').replace('_', ' '), Normalizer.Form.NFKD)
            .replaceAll("\\p{M}+", "").strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
