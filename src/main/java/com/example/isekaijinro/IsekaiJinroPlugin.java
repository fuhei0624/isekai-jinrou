package com.example.isekaijinro;

import com.example.isekaijinro.combat.DeathManager;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.comm.DiscordVcBridge;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.core.DemonLordRaidManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.core.InvestigationLedger;
import com.example.isekaijinro.core.PlayerSessionListener;
import com.example.isekaijinro.core.RoomManager;
import com.example.isekaijinro.core.ScoreboardManager;
import com.example.isekaijinro.core.WorldInvasionManager;
import com.example.isekaijinro.economy.GuildAppraiserManager;
import com.example.isekaijinro.economy.GuildReceptionManager;
import com.example.isekaijinro.economy.MoneyTransferListener;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.gui.GuiListener;
import com.example.isekaijinro.gui.HostConfigGUI;
import com.example.isekaijinro.gui.LobbyMenuManager;
import com.example.isekaijinro.gui.OpMenuManager;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.magic.MagicManager;
import com.example.isekaijinro.mob.MobAppearanceManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestBoardGUI;
import com.example.isekaijinro.quest.QuestManager;
import com.example.isekaijinro.quest.QuestRegistry;
import com.example.isekaijinro.role.DarkMarketManager;
import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.MadmanActionManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import com.example.isekaijinro.world.ArenaType;
import com.example.isekaijinro.world.WaitingParkourManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

public class IsekaiJinroPlugin extends JavaPlugin {

    private ArenaBuilder arenaBuilder;
    private PlayerManager playerManager;
    private CommunicationManager communicationManager;
    private DiscordVcBridge discordVcBridge;
    private SpectatorCompassManager spectatorCompassManager;
    private GameManager gameManager;
    private MobAppearanceManager mobAppearanceManager;
    private QuestManager questManager;
    private QuestBoardGUI questBoardGUI;
    private RoomManager roomManager;
    private DeathManager deathManager;
    private DemonActionManager demonActionManager;
    private DarkMarketManager darkMarketManager;
    private DemonLordRaidManager demonLordRaidManager;
    private WorldInvasionManager worldInvasionManager;
    private PlayerSessionListener playerSessionListener;
    private InvestigationLedger investigationLedger;
    private LobbyMenuManager lobbyMenuManager;
    private OpMenuManager opMenuManager;
    private WaitingParkourManager waitingParkourManager;
    private MagicManager magicManager;
    private ArtifactManager artifactManager;
    private LegendaryWeaponManager legendaryWeaponManager;
    private MadmanActionManager madmanActionManager;

    private static final String LATEST_RELEASE_JAR_URL =
            "https://github.com/fuhei0624/isekai-jinrou/releases/latest/download/IsekaiJinro.jar";
    private volatile boolean updateDownloading = false;
    private long lastHandledUpdateMtime = -1L;
    private long lastNotifiedPendingMtime = -1L;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        ItemKeyUtil.init(this);

        // マネージャ初期化（依存順序）
        arenaBuilder            = new ArenaBuilder(this);
        playerManager           = new PlayerManager();
        communicationManager    = new CommunicationManager(this, playerManager);
        spectatorCompassManager = new SpectatorCompassManager(this, playerManager);
        gameManager             = new GameManager(this, playerManager);
        discordVcBridge         = new DiscordVcBridge(this, gameManager, playerManager, arenaBuilder);
        mobAppearanceManager    = new MobAppearanceManager(this, playerManager);
        questManager            = new QuestManager(this, gameManager, playerManager, arenaBuilder);
        questBoardGUI           = new QuestBoardGUI(this, gameManager, questManager);
        roomManager             = new RoomManager(this, playerManager, gameManager);
        deathManager            = new DeathManager(this, playerManager, gameManager, arenaBuilder, communicationManager);
        demonActionManager      = new DemonActionManager(this, gameManager, playerManager, deathManager, arenaBuilder);
        darkMarketManager       = new DarkMarketManager(this, playerManager, demonActionManager, communicationManager, arenaBuilder);
        demonLordRaidManager    = new DemonLordRaidManager(this, gameManager, playerManager, arenaBuilder);
        worldInvasionManager    = new WorldInvasionManager(this, gameManager, playerManager, arenaBuilder);
        playerSessionListener   = new PlayerSessionListener(this, gameManager, playerManager);
        investigationLedger     = new InvestigationLedger(this, playerManager);
        lobbyMenuManager        = new LobbyMenuManager(this, gameManager, playerManager);
        opMenuManager           = new OpMenuManager(this, gameManager, playerManager);
        waitingParkourManager   = new WaitingParkourManager(this, gameManager, arenaBuilder);
        magicManager            = new MagicManager(this, arenaBuilder);
        artifactManager         = new ArtifactManager(this, playerManager, communicationManager);
        legendaryWeaponManager  = new LegendaryWeaponManager(this, arenaBuilder);
        madmanActionManager     = new MadmanActionManager(gameManager, deathManager, arenaBuilder);

        new ScoreboardManager(this, playerManager);

        // リスナー登録
        var pm = getServer().getPluginManager();
        pm.registerEvents(roomManager, this);
        pm.registerEvents(questManager, this);
        pm.registerEvents(questManager.getGimmickEngine(), this);
        pm.registerEvents(questBoardGUI, this);
        pm.registerEvents(lobbyMenuManager, this);
        pm.registerEvents(opMenuManager, this);
        pm.registerEvents(waitingParkourManager, this);
        pm.registerEvents(deathManager, this);
        pm.registerEvents(communicationManager, this);
        pm.registerEvents(spectatorCompassManager, this);
        pm.registerEvents(demonLordRaidManager, this);
        pm.registerEvents(worldInvasionManager, this);
        pm.registerEvents(playerSessionListener, this);
        pm.registerEvents(investigationLedger, this);
        pm.registerEvents(mobAppearanceManager, this);
        pm.registerEvents(demonActionManager, this);
        pm.registerEvents(darkMarketManager, this);
        pm.registerEvents(magicManager, this);
        pm.registerEvents(artifactManager, this);
        pm.registerEvents(legendaryWeaponManager, this);
        pm.registerEvents(madmanActionManager, this);
        pm.registerEvents(new ShopManager(playerManager, gameManager), this);
        pm.registerEvents(new GuildReceptionManager(this), this);
        pm.registerEvents(new GuildAppraiserManager(playerManager, gameManager), this);
        pm.registerEvents(new MoneyTransferListener(playerManager, gameManager), this);
        pm.registerEvents(new GuiListener(gameManager), this);

        // 管理者コマンド＆内部クリック用コマンド登録（プレイヤー操作はすべてアイテム・NPC経由に一本化）
        String[] commands = {
                "gameconfig", "eco", "book",
                "spawnshop", "point", "spawnreception", "dropitem", "gamestop",
                "setstage", "artifact", "spawnappraiser", "opmenu", "debugquest", "qwand",
                "setupworld", "setlobby", "setarena", "shareinfo", "raidboss", "madmanitem",
                "triggerinvasion"
        };
        for (String c : commands) {
            if (getCommand(c) != null) getCommand(c).setExecutor(this::onAnyCommand);
        }

        boolean wasHotReload = !Bukkit.getOnlinePlayers().isEmpty();
        String ver = getPluginMeta().getVersion();
        for (Player p : Bukkit.getOnlinePlayers()) {
            playerManager.addPlayer(p);
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd == null || !pd.isSpectatorPreferred()) {
                p.setGameMode(GameMode.ADVENTURE);
            }
            lobbyMenuManager.giveLobbyItems(p);
            if (wasHotReload) {
                p.sendMessage(Component.text("✅ プラグインを v" + ver + " に無停止更新しました！（再接続不要）", NamedTextColor.GREEN));
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            }
        }

        arenaBuilder.repairArenaFloors();
        for (org.bukkit.World w : Bukkit.getWorlds()) {
            for (org.bukkit.entity.Entity e : w.getEntities()) {
                if (e instanceof org.bukkit.entity.Monster && e.customName() == null) {
                    e.remove();
                }
            }
        }
        startAutoUpdateWatcher();
        getLogger().info("異世界冒険者×人狼 v" + ver + " プラグインが有効になりました！");
    }

    @Override
    public void onDisable() {
        if (gameManager != null) {
            gameManager.getTimeManager().stopTimerSilent();
            gameManager.removeGuildGaugeBar();
        }
        if (questManager != null) questManager.resetAllQuests();
        if (demonLordRaidManager != null) demonLordRaidManager.cleanup();
        if (deathManager != null) deathManager.clearAllBarrels();
        if (communicationManager != null) communicationManager.cleanup();
        if (discordVcBridge != null) discordVcBridge.shutdown();
        if (mobAppearanceManager != null) mobAppearanceManager.cleanup();
        if (worldInvasionManager != null) worldInvasionManager.cleanup();
        if (playerSessionListener != null) playerSessionListener.cleanup();
        if (waitingParkourManager != null) waitingParkourManager.shutdown();
        if (investigationLedger != null) investigationLedger.shutdown();
        getLogger().info("異世界冒険者×人狼 プラグインが無効になりました。");
    }

    /**
     * plugins/update/IsekaiJinro.jar に新しいJARが配置されたら自動検知し、
     * 待機中(WAITING)ならサーバー再起動なしで即座にホットリロードする。
     */
    private void startAutoUpdateWatcher() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (updateDownloading) return;
                File updateJar = new File("plugins/update/IsekaiJinro.jar");
                if (!updateJar.isFile() || updateJar.length() < 100_000L) return;
                long mtime = updateJar.lastModified();
                if (mtime <= 0L || mtime == lastHandledUpdateMtime) return;
                // 書き込み完了を待つ（更新から1.5秒以上経過していることを確認）
                if (System.currentTimeMillis() - mtime < 1500L) return;

                if (gameManager != null && gameManager.getCurrentState() != GameState.WAITING) {
                    if (lastNotifiedPendingMtime != mtime) {
                        lastNotifiedPendingMtime = mtime;
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            if (p.isOp()) {
                                p.sendMessage(Component.text("📦 新しいプラグイン更新を検知しました！試合終了後に自動で無停止反映されます（主催者メニューから即時反映も可能）", NamedTextColor.AQUA));
                            }
                        }
                    }
                    return;
                }

                lastHandledUpdateMtime = mtime;
                triggerHotReload("自動検知アップデート");
            }
        }.runTaskTimer(this, 60L, 60L);
    }

    /**
     * GitHub Releases から最新の IsekaiJinro.jar を非同期取得し、再起動なしでホットリロードする。
     */
    public void downloadAndHotReloadFromGitHub(Player initiator) {
        if (updateDownloading) {
            if (initiator != null) {
                initiator.sendMessage(Component.text("⏳ 現在アップデートを取得中です...", NamedTextColor.YELLOW));
            }
            return;
        }
        updateDownloading = true;
        if (initiator != null) {
            initiator.sendMessage(Component.text("🌐 GitHub Releases から最新プラグインを取得中（サーバー再起動なしで反映します）...", NamedTextColor.AQUA));
        }

        try {
            Path updateDir = Path.of("plugins", "update");
            Files.createDirectories(updateDir);
            Path partFile = updateDir.resolve("IsekaiJinro.jar.part");
            Path finalFile = updateDir.resolve("IsekaiJinro.jar");

            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(LATEST_RELEASE_JAR_URL))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "IsekaiJinro-HotUpdater")
                    .GET()
                    .build();

            client.sendAsync(req, HttpResponse.BodyHandlers.ofFile(partFile))
                    .whenComplete((resp, err) -> {
                        try {
                            if (err != null || resp == null || resp.statusCode() != 200 || Files.size(partFile) < 100_000L) {
                                Files.deleteIfExists(partFile);
                                updateDownloading = false;
                                Bukkit.getScheduler().runTask(this, () -> {
                                    if (initiator != null && initiator.isOnline()) {
                                        String msg = err != null ? err.getMessage() : ("HTTP " + (resp != null ? resp.statusCode() : "ERR"));
                                        initiator.sendMessage(Component.text("❌ 最新版のダウンロードに失敗しました: " + msg, NamedTextColor.RED));
                                    }
                                });
                                return;
                            }
                            Files.move(partFile, finalFile, StandardCopyOption.REPLACE_EXISTING);
                            lastHandledUpdateMtime = finalFile.toFile().lastModified();
                            updateDownloading = false;
                            Bukkit.getScheduler().runTask(this, () -> triggerHotReload("GitHub最新版アップデート"));
                        } catch (Exception ex) {
                            updateDownloading = false;
                            Bukkit.getScheduler().runTask(this, () -> {
                                if (initiator != null && initiator.isOnline()) {
                                    initiator.sendMessage(Component.text("❌ 更新ファイル配置中にエラーが発生しました: " + ex.getMessage(), NamedTextColor.RED));
                                }
                            });
                        }
                    });
        } catch (Exception e) {
            updateDownloading = false;
            if (initiator != null) {
                initiator.sendMessage(Component.text("❌ アップデート開始エラー: " + e.getMessage(), NamedTextColor.RED));
            }
        }
    }

    public void triggerHotReload(String reason) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(Component.text("🔄 [" + reason + "] サーバー再起動なしでプラグインを更新しています...", NamedTextColor.YELLOW));
        }
        getLogger().info("[" + reason + "] Executing zero-restart plugin hot-reload...");
        Bukkit.reload();
    }

    public void runSetupWorld(Player player) {
        player.sendMessage(Component.text("🏗 天空の待機ロビー・豪華ギルド広場・8面アリーナ・魔王の玉座を自動建築中...", NamedTextColor.YELLOW));
        arenaBuilder.setupFullWorld(player);
        questManager.refreshAllQuests(1, "E", false);
        Location waitLoc = arenaBuilder.getWaitingLobbySpawn();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd == null || !pd.isSpectatorPreferred()) {
                p.setGameMode(GameMode.ADVENTURE);
            }
            lobbyMenuManager.giveLobbyItems(p);
            if (waitLoc != null && !p.equals(player)) p.teleport(waitLoc);
        }
        player.sendMessage(Component.text("✅ ワールド構築が完了しました！手元の『主催者メニュー』からゲーム設定・開始ができます！", NamedTextColor.GREEN));
    }

    public void spawnNpcAt(Player player, String name) {
        Villager v = (Villager) player.getWorld().spawnEntity(player.getLocation(), org.bukkit.entity.EntityType.VILLAGER);
        v.customName(Component.text(name, NamedTextColor.GREEN));
        v.setCustomNameVisible(false);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setProfession(Villager.Profession.LIBRARIAN);
        player.sendMessage(Component.text(name + " を召喚しました。", NamedTextColor.GREEN));
    }

    public ArenaBuilder getArenaBuilder()                   { return arenaBuilder; }
    public PlayerManager getPlayerManager()                 { return playerManager; }
    public CommunicationManager getCommunicationManager()   { return communicationManager; }
    public SpectatorCompassManager getSpectatorCompassManager() { return spectatorCompassManager; }
    public GameManager getGameManager()                     { return gameManager; }
    public MobAppearanceManager getMobAppearanceManager()   { return mobAppearanceManager; }
    public RoomManager getRoomManager()                     { return roomManager; }
    public QuestManager getQuestManager()                   { return questManager; }
    public QuestBoardGUI getQuestBoardGUI()                 { return questBoardGUI; }
    public DeathManager getDeathManager()                   { return deathManager; }
    public DemonActionManager getDemonActionManager()       { return demonActionManager; }
    public DarkMarketManager getDarkMarketManager()         { return darkMarketManager; }
    public DemonLordRaidManager getDemonLordRaidManager()   { return demonLordRaidManager; }
    public WorldInvasionManager getWorldInvasionManager()   { return worldInvasionManager; }
    public PlayerSessionListener getPlayerSessionListener() { return playerSessionListener; }
    public InvestigationLedger getInvestigationLedger()     { return investigationLedger; }
    public LobbyMenuManager getLobbyMenuManager()           { return lobbyMenuManager; }
    public OpMenuManager getOpMenuManager()                 { return opMenuManager; }
    public WaitingParkourManager getWaitingParkourManager() { return waitingParkourManager; }
    public MagicManager getMagicManager()                   { return magicManager; }
    public ArtifactManager getArtifactManager()             { return artifactManager; }
    public LegendaryWeaponManager getLegendaryWeaponManager() { return legendaryWeaponManager; }
    public MadmanActionManager getMadmanActionManager()     { return madmanActionManager; }

    private boolean onAnyCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("このコマンドはプレイヤーのみ実行できます。");
            return true;
        }
        String cmd = command.getName().toLowerCase();

        switch (cmd) {
            case "setupworld" -> {
                if (!player.isOp()) return true;
                runSetupWorld(player);
            }
            case "setlobby" -> {
                if (!player.isOp()) return true;
                arenaBuilder.setCustomLobby(player.getLocation());
                player.sendMessage(Component.text("✅ ギルド広場(ロビー)座標を現在地へ更新しました。", NamedTextColor.GREEN));
            }
            case "setarena" -> {
                if (!player.isOp()) return true;
                if (args.length < 1) {
                    player.sendMessage(Component.text("使い方: /setarena <MEADOW_RUINS|DARK_DUNGEON|VOLCANO_FORTRESS|FORBIDDEN_ALTAR|DEMON_LORD_THRONE>", NamedTextColor.RED));
                    return true;
                }
                ArenaType type = ArenaType.fromInput(args[0]);
                if (type == null || type == ArenaType.GUILD_LOBBY) {
                    player.sendMessage(Component.text("アリーナ種別が不正です。", NamedTextColor.RED));
                    return true;
                }
                arenaBuilder.setCustomArena(type, player.getLocation());
                player.sendMessage(Component.text("✅ アリーナ「" + type.getDisplayName() + "」の座標を現在地へ更新しました。", NamedTextColor.GREEN));
            }
            case "triggerinvasion" -> {
                if (!player.isOp()) return true;
                worldInvasionManager.triggerInvasion();
            }
            case "shareinfo" -> {
                if (args.length < 1) return true;
                communicationManager.handleShareCommand(player, args[0]);
            }
            case "raidboss" -> {
                if (!player.isOp()) return true;
                demonLordRaidManager.startRaid();
            }
            case "madmanitem" -> {
                if (!player.isOp()) return true;
                player.getInventory().addItem(
                        MadmanActionManager.createSmokeBomb(),
                        MadmanActionManager.createFakeBarrel(),
                        MadmanActionManager.createSnareTrap());
                player.sendMessage(Component.text("🃏 狂人用の妨害アイテム3種を入手しました。", NamedTextColor.GOLD));
            }
            case "gameconfig" -> {
                if (!player.isOp()) return true;
                HostConfigGUI.open(player, gameManager);
            }
            case "opmenu" -> {
                if (!player.isOp()) return true;
                opMenuManager.openMainMenu(player);
            }
            case "gamestop" -> {
                if (!player.isOp()) return true;
                gameManager.stopGame();
                player.sendMessage(Component.text("ゲームを強制終了しました。", NamedTextColor.RED));
            }
            case "eco" -> {
                if (!player.isOp()) return true;
                PlayerData d = playerManager.getPlayerData(player.getUniqueId());
                if (d == null) { playerManager.addPlayer(player); d = playerManager.getPlayerData(player.getUniqueId()); }
                int amt = args.length > 0 ? parseIntSafe(args[0], 1000) : 1000;
                d.addEmeralds(amt);
                player.sendMessage(Component.text(amt + "E を追加しました。(現在: " + d.getEmeralds() + "E)", NamedTextColor.AQUA));
            }
            case "point" -> {
                if (!player.isOp()) return true;
                PlayerData d = playerManager.getPlayerData(player.getUniqueId());
                if (d == null) { playerManager.addPlayer(player); d = playerManager.getPlayerData(player.getUniqueId()); }
                int amt = args.length > 0 ? parseIntSafe(args[0], 100) : 100;
                d.addPoints(amt);
                player.sendMessage(Component.text("貢献度 " + amt + "pt を追加しました。", NamedTextColor.AQUA));
            }
            case "book" -> {
                if (!player.isOp()) return true;
                player.getInventory().addItem(DemonActionManager.createMagicBook());
                player.sendMessage(Component.text("暗殺の魔導書を入手しました。", NamedTextColor.DARK_PURPLE));
            }
            case "artifact" -> {
                if (!player.isOp()) return true;
                player.getInventory().addItem(ArtifactManager.getRandomArtifact());
                player.sendMessage(Component.text("特殊アイテムを入手しました。", NamedTextColor.LIGHT_PURPLE));
            }
            case "dropitem" -> {
                if (!player.isOp()) return true;
                player.getInventory().addItem(ShopManager.createMagicStone(10));
                player.sendMessage(Component.text("魔石 ×10 を入手しました。", NamedTextColor.LIGHT_PURPLE));
            }
            case "spawnshop"      -> { if (player.isOp()) spawnNpcAt(player, "ギルド装備屋"); }
            case "spawnreception" -> { if (player.isOp()) spawnNpcAt(player, "ギルド係員"); }
            case "spawnappraiser" -> { if (player.isOp()) spawnNpcAt(player, "ギルド鑑定士"); }
            case "setstage" -> {
                if (!player.isOp()) return true;
                if (args.length < 2) { player.sendMessage(Component.text("使い方: /setstage <player|target|clear> <クエストID>", NamedTextColor.RED)); return true; }
                int id = parseIntSafe(args[1], -1);
                if (id < 0) { player.sendMessage(Component.text("IDが不正です。", NamedTextColor.RED)); return true; }
                Location loc = player.getLocation().clone();
                switch (args[0].toLowerCase()) {
                    case "player" -> { questManager.setPlayerSpawn(id, loc); player.sendMessage(Component.text("[" + id + "] プレイヤー湧き点を追加しました。", NamedTextColor.GREEN)); }
                    case "target" -> { questManager.setTargetSpawn(id, loc); player.sendMessage(Component.text("[" + id + "] ターゲット湧き点を追加しました。", NamedTextColor.RED)); }
                    case "clear"  -> { questManager.clearStage(id); player.sendMessage(Component.text("[" + id + "] のステージ設定をリセットしました。", NamedTextColor.YELLOW)); }
                    default -> player.sendMessage(Component.text("player / target / clear のいずれかを指定してください。", NamedTextColor.RED));
                }
            }
            case "debugquest" -> {
                if (!player.isOp()) return true;
                if (args.length < 1) { player.sendMessage(Component.text("使い方: /debugquest <クエストID>", NamedTextColor.RED)); return true; }
                questManager.forceStartQuest(player, parseIntSafe(args[0], 1));
            }
            case "qwand" -> {
                if (!player.isOp()) return true;
                if (args.length < 1) { player.sendMessage(Component.text("使い方: /qwand <クエストID>", NamedTextColor.RED)); return true; }
                int id = parseIntSafe(args[0], -1);
                QuestRegistry.QuestData qd = QuestRegistry.getQuestById(id);
                if (qd == null) { player.sendMessage(Component.text("クエストID " + id + " は存在しません。", NamedTextColor.RED)); return true; }
                player.getInventory().addItem(questManager.createStageWand(id));
                player.sendMessage(Component.text("【" + id + "】" + qd.title + " の登録ワンドを渡しました！", NamedTextColor.GOLD));
            }
            default -> { return false; }
        }
        return true;
    }

    private int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }
}
