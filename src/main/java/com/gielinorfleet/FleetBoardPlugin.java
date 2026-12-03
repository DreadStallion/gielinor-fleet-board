package com.gielinorfleet;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.inject.Inject;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.ChatMessageType;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldType;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Filepath;
import net.runelite.http.api.loottracker.LootRecordType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
    name = "Gielinor Fleet Board",
    internalName = "gielinor-fleet-board",
    description = "Play the fleet board on the world map and see section borders on ground tiles.",
    tags = {"map", "sailing", "tiles", "loot", "board"}
)
public class FleetBoardPlugin extends Plugin {
    private static final Logger LOG = LoggerFactory.getLogger(FleetBoardPlugin.class);
    private static final Set<String> SPECIAL_WORLDS = Set.of(
        "SEASONAL", "DEADMAN", "TOURNAMENT_WORLD", "BETA_WORLD", "FRESH_START_WORLD", "QUEST_SPEEDRUNNING");
    // The chunk RuneLite's Loot Tracker uses for the Wintertodt Reward Cart.
    private static final int WINTERTODT_CHUNK = 6461;
    static Function<FleetBoardPlugin, BoardView> developmentView;
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private OverlayManager overlayManager;
    @Inject private WorldBoard worldBoard;
    @Inject private GroundBorders groundBorders;
    @Inject private ClientToolbar toolbar;
    @Inject private ItemManager items;
    @Inject private Gson gson;
    @Inject private ConfigManager configurations;
    private volatile BoardData data;
    private volatile BoardGame game;
    private LootMatcher loot;
    private ExecutorService io;
    private BoardView boardView;
    private NavigationButton button;
    private String profile;
    private volatile boolean ready;
    private volatile String profileStatus = "Log in to play.";
    private int generation;
    private long pendingAccount = -1;
    private int phoenixTicks;

    @Provides
    BoardConfig provideConfig(ConfigManager manager) {
        return manager.getConfig(BoardConfig.class);
    }

    @Override
    protected synchronized void startUp() {
        int started = ++generation;
        io = Executors.newSingleThreadExecutor(job -> {
            Thread worker = new Thread(job, "gielinor-fleet-data");
            worker.setDaemon(true);
            return worker;
        });
        overlayManager.add(groundBorders);
        overlayManager.add(worldBoard);
        io.execute(() -> {
            try (Reader boardReader = BoardData.resource("loot.json")) {
                BoardData loaded = BoardData.load(gson);
                JsonObject index = gson.fromJson(boardReader, JsonObject.class);
                loaded.loadLogs(index);
                BufferedImage background;
                try (InputStream map = BoardData.class.getResourceAsStream("/gielinor-map.jpg")) {
                    if (map == null) throw new IOException("Missing Gielinor map");
                    background = ImageIO.read(map);
                    if (background == null) throw new IOException("Could not decode the Gielinor map");
                }
                synchronized (this) {
                    if (started != generation) return;
                    loot = new LootMatcher(loaded, index);
                    game = new BoardGame(loaded);
                    data = loaded;
                }
                LOG.info("Gielinor Fleet Board loaded {} sections and {} port markers.", loaded.regions.size(), loaded.ports.size());
                SwingUtilities.invokeLater(() -> installPanel(started, loaded, background));
                clientThread.invoke(this::refreshProfile);
            } catch (IOException | RuntimeException error) {
                LOG.warn("Could not load the fleet board catalog", error);
            }
        });
    }

    private synchronized void installPanel(int started, BoardData loaded, BufferedImage background) {
        if (started != generation) return;
        boardView = developmentView == null ? new BoardWindow(this, loaded, items, background) : developmentView.apply(this);
        button = NavigationButton.builder().tooltip("Gielinor Fleet Board").priority(8).icon(icon())
            .onClick(() -> showPanel(null, null, -1)).build();
        toolbar.addNavigation(button);
    }

    @Override
    protected synchronized void shutDown() {
        generation++;
        ready = false;
        profile = null;
        pendingAccount = -1;
        phoenixTicks = 0;
        data = null;
        game = null;
        loot = null;
        io.shutdown();
        io = null;
        overlayManager.remove(worldBoard);
        overlayManager.remove(groundBorders);
        NavigationButton old = button;
        BoardView oldView = boardView;
        button = null;
        boardView = null;
        if (old != null) SwingUtilities.invokeLater(() -> toolbar.removeNavigation(old));
        if (oldView != null) SwingUtilities.invokeLater(oldView::dispose);
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event) {
        GameState state = event.getGameState();
        if (state == GameState.LOGGED_IN || state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR) {
            refreshProfile();
        }
    }

    @Subscribe
    public void onGameTick(GameTick event) {
        if (!ready && pendingAccount == -1 && client.getGameState() == GameState.LOGGED_IN) refreshProfile();
        if (phoenixTicks > 0) {
            phoenixTicks--;
            NPC follower = client.getFollower();
            if (follower != null && follower.getId() == NpcID.PHOENIX_PET) {
                phoenixTicks = 0;
                change(() -> game.recordLoot(Set.of("Phoenix")));
            }
        }
    }

    @Subscribe
    public void onChatMessage(ChatMessage event) {
        if (!ready || event.getType() != ChatMessageType.GAMEMESSAGE || !standardWorld()) return;
        Player player = client.getLocalPlayer();
        if (player == null || player.getWorldLocation().getRegionID() != WINTERTODT_CHUNK) return;
        if (event.getMessage().equals("You have a funny feeling like you're being followed.")) phoenixTicks = 4;
        if (phoenixTicks > 0 && event.getMessage().contains("New item added to your collection log: Phoenix")) {
            phoenixTicks = 0;
            change(() -> game.recordLoot(Set.of("Phoenix")));
        }
    }

    private boolean standardWorld() {
        for (WorldType type : client.getWorldType()) {
            if (SPECIAL_WORLDS.contains(type.name())) return false;
        }
        return true;
    }

    private synchronized void refreshProfile() {
        if (game == null) return;
        if (client.getGameState() != GameState.LOGGED_IN) {
            profile = null;
            pendingAccount = -1;
            phoenixTicks = 0;
            ready = false;
            profileStatus = "Log in to play.";
            game.load(BoardGame.fresh());
            refreshPanel();
            return;
        }
        long account = client.getAccountHash();
        if (account == -1 || account == pendingAccount) return;
        pendingAccount = account;
        String selected = Long.toUnsignedString(account);
        int started = generation;
        ready = false;
        profileStatus = "Loading your board…";
        refreshPanel();
        io.execute(() -> loadProfile(started, account, selected));
    }

    private void loadProfile(int started, long account, String selected) {
        BoardGame.State saved = BoardGame.fresh();
        String status = "Ready";
        try {
            Filepath path = getPluginDirectory().join(selected + ".json");
            if (path.exists()) {
                try (Reader reader = path.openReader()) {
                    saved = gson.fromJson(reader, BoardGame.State.class);
                }
            }
        } catch (IOException | RuntimeException error) {
            LOG.warn("Could not read the fleet board save", error);
            status = "The saved game could not be read.";
        }
        synchronized (this) {
            if (generation != started || pendingAccount != account) return;
            if (!game.load(saved)) {
                game.load(BoardGame.fresh());
                status = "The saved game could not be read.";
            }
            profile = selected;
            profileStatus = status;
            ready = true;
            refreshPanel();
        }
    }

    @Subscribe
    public synchronized void onLootReceived(LootReceived event) {
        if (!ready || loot == null || client.getGameState() != GameState.LOGGED_IN || !standardWorld()) return;
        LootRecordType type = event.getType();
        if (type != LootRecordType.NPC && type != LootRecordType.EVENT && type != LootRecordType.PICKPOCKET) return;
        Player player = client.getLocalPlayer();
        if (player == null) return;
        Set<String> obtained = new LinkedHashSet<>();
        for (ItemStack item : event.getItems()) {
            if (item.getQuantity() <= 0) continue;
            int id = items.canonicalize(item.getId());
            LocalPoint local = item.getLocation();
            WorldPoint point = ScenePosition.worldPoint(client,
                type == LootRecordType.NPC && local != null ? local : player.getLocalLocation());
            if (point == null) continue;
            String name = items.getItemComposition(id).getName();
            Integer npc = null;
            if (event.getMetadata() instanceof java.util.Map) {
                Object value = ((java.util.Map<?, ?>) event.getMetadata()).get("id");
                if (value instanceof Number) npc = ((Number) value).intValue();
            }
            String tracked = loot.match(event.getName(), npc, id, name, point.getX(), point.getY());
            if (tracked != null) obtained.add(tracked);
        }
        change(() -> game.recordLoot(obtained));
    }

    @Subscribe
    public void onMenuOpened(MenuOpened event) {
        if (data == null) return;
        WorldBoard.Projection view = worldBoard.projection();
        Point mouse = client.getMouseCanvasPosition();
        if (view == null || !view.clip.contains(mouse.getX(), mouse.getY())) return;
        int fleet = worldBoard.fleetAt(mouse, view);
        if (fleet >= 0) {
            client.createMenuEntry(-1).setOption("Select Fleet " + (fleet + 1)).setType(MenuAction.RUNELITE)
                .onClick(ignored -> showPanel(null, null, fleet));
            return;
        }
        BoardData.Port port = worldBoard.portAt(mouse, view);
        Point2D tile = view.world(mouse);
        BoardData.Region region = data.regionAt(tile.getX(), tile.getY());
        if (region != null) {
            client.createMenuEntry(-1).setOption("Open drop log").setTarget(region.name).setType(MenuAction.RUNELITE)
                .onClick(ignored -> showPanel(region.id, null, -1));
        }
        if (port != null) {
            client.createMenuEntry(-1).setOption("Fleet board").setTarget(port.name).setType(MenuAction.RUNELITE)
                .onClick(ignored -> showPanel(null, port.id, -1));
        }
    }

    private void showPanel(String region, String port, int fleet) {
        SwingUtilities.invokeLater(() -> {
            if (boardView != null) boardView.open(region, port, fleet);
        });
    }

    BoardData data() { return data; }
    BoardGame game() { return game; }
    boolean ready() { return ready; }
    String profileStatus() { return profileStatus; }

    synchronized String boardSnapshot() {
        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("ready", ready);
        snapshot.addProperty("status", profileStatus);
        snapshot.add("state", game == null ? gson.toJsonTree(BoardGame.fresh()) : game.snapshot(gson));
        return gson.toJson(snapshot);
    }

    synchronized String exportGame() {
        return ready ? game.exportBrowser(gson) : null;
    }

    synchronized boolean change(BooleanSupplier mutation) {
        if (!ready || game == null || !mutation.getAsBoolean()) return false;
        String save = game.save(gson);
        String selected = profile;
        io.execute(() -> saveProfile(selected, save));
        refreshPanel();
        return true;
    }

    void importSave(Filepath file) {
        synchronized (this) {
            if (!ready) return;
            String selected = profile;
            BoardData currentData = data;
            int started = generation;
            io.execute(() -> {
                try {
                    if (file.size() > 5_000_000) throw new IOException("The export exceeds 5 MB.");
                    BoardGame.State incoming;
                    try (Reader reader = file.openReader()) {
                        incoming = BoardGame.importBrowser(gson, gson.fromJson(reader, JsonObject.class), currentData);
                    }
                    synchronized (this) {
                        if (generation != started || !selected.equals(profile)) return;
                        if (!change(() -> game.load(incoming))) throw new IOException("The exported fleet state is invalid.");
                        message("Browser game imported.");
                    }
                } catch (RuntimeException | IOException error) {
                    message("Could not import that Gielinor game export.");
                    LOG.debug("Invalid fleet board import", error);
                }
            });
        }
    }

    void syncLootTracker() {
        clientThread.invoke(() -> {
            synchronized (this) {
                if (!ready || !standardWorld()) {
                    message("Log in on a regular world to sync Loot Tracker.");
                    return;
                }
                String rsProfile = configurations.getRSProfileKey();
                if (rsProfile == null) {
                    message("No Loot Tracker profile is available for this character.");
                    return;
                }
                int started = generation;
                String selected = profile;
                LootMatcher matcher = loot;
                io.execute(() -> readTrackedLoot(started, selected, rsProfile, matcher));
            }
        });
    }

    private void readTrackedLoot(int started, String selected, String rsProfile, LootMatcher matcher) {
        Set<String> history = new LinkedHashSet<>();
        for (String key : configurations.getRSProfileConfigurationKeys("loottracker", rsProfile, "drops_")) {
            String saved = configurations.getConfiguration("loottracker", rsProfile, key);
            if (saved == null) continue;
            try {
                JsonObject record = gson.fromJson(saved, JsonObject.class);
                if (record == null || !record.has("type") || !record.has("name") || !record.has("drops")) continue;
                if (!Set.of("NPC", "EVENT", "PICKPOCKET").contains(record.get("type").getAsString())) continue;
                String source = record.get("name").getAsString();
                JsonArray drops = record.getAsJsonArray("drops");
                for (int i = 0; i + 1 < drops.size(); i += 2) {
                    JsonElement quantity = drops.get(i + 1);
                    if (quantity.getAsInt() <= 0) continue;
                    String item = matcher.matchHistory(source, drops.get(i).getAsInt());
                    if (item != null) history.add(item);
                }
            } catch (RuntimeException error) {
                LOG.debug("Ignored an unreadable Loot Tracker record.");
            }
        }
        synchronized (this) {
            if (generation != started || !selected.equals(profile) || !ready) return;
            long added = history.stream().filter(item -> !game.recorded(item)).count();
            change(() -> game.recordLoot(history));
            message(added == 0 ? "No new items to check off."
                : "Checked off " + added + (added == 1 ? " item." : " items."));
        }
    }

    private void saveProfile(String selected, String contents) {
        try {
            Filepath directory = getPluginDirectory();
            directory.createDirectories();
            Filepath file = directory.join(selected + ".json");
            Filepath staging = directory.createTempFile("gielinor-", ".json");
            try {
                staging.write(contents);
                try {
                    staging.moveTo(file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException error) {
                    staging.moveTo(file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                staging.deleteIfExists();
            }
        } catch (IOException | RuntimeException error) {
            LOG.warn("Could not save your fleet board", error);
            message("Could not save your board on this device.");
        }
    }

    private void refreshPanel() {
        SwingUtilities.invokeLater(() -> {
            if (boardView != null) boardView.refresh();
        });
    }

    private void message(String text) {
        SwingUtilities.invokeLater(() -> {
            if (boardView != null) boardView.message(text);
        });
    }

    interface BoardView {
        void open(String region, String port, int fleet);
        void refresh();
        void message(String text);
        void dispose();
    }

    private static BufferedImage icon() {
        BufferedImage icon = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = icon.createGraphics();
        g.setColor(new Color(234, 187, 105));
        g.fillPolygon(new int[]{9, 12, 17, 12, 9, 6, 1, 6}, new int[]{0, 6, 9, 12, 18, 12, 9, 6}, 8);
        g.dispose();
        return icon;
    }
}
