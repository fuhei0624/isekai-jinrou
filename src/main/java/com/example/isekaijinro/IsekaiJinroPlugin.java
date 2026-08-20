package com.example.isekaijinro;

import com.example.isekaijinro.combat.DeathManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.RoomManager;
import com.example.isekaijinro.core.ScoreboardManager;
import com.example.isekaijinro.economy.GuildAppraiserManager;
import com.example.isekaijinro.economy.GuildReceptionManager;
import com.example.isekaijinro.economy.MoneyTransferListener;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.gui.GuiListener;
import com.example.isekaijinro.gui.HostConfigGUI;
import com.example.isekaijinro.gui.OpMenuManager;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.magic.MagicManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestManager;
import com.example.isekaijinro.quest.QuestRegistry;
import com.example.isekaijinro.role.DemonActionManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.plugin.java.JavaPlugin;

public class IsekaiJinroPlugin extends JavaPlugin {

    private PlayerManager playerManager;
    private GameManager gameManager;
    private RoomManager roomManager;
    private QuestManager questManager;
    private OpMenuManager opMenuManager;

    @Override
    public void onEnable() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();

        // マネージャ初期化（順序重要）
        playerManager = new PlayerManager();
        gameManager   = new GameManager(this, playerManager);
        questManager  = new QuestManager(this, gameManager, playerManager);
        roomManager   = new RoomManager(this, playerManager, gameManager);
        opMenuManager = new OpMenuManager(this, gameManager, playerManager);

        new ScoreboardManager(this, playerManager);

        // リスナー登録
        getServer().getPluginManager().registerEvents(roomManager, this);
        getServer().getPluginManager().registerEvents(questManager, this);
        getServer().getPluginManager().registerEvents(opMenuManager, this);
        getServer().getPluginManager().registerEvents(new DeathManager(playerManager, gameManager), this);
        getServer().getPluginManager().registerEvents(new MagicManager(), this);
        getServer().getPluginManager().registerEvents(new ArtifactManager(this, playerManager), this);
        getServer().getPluginManager().registerEvents(new LegendaryWeaponManager(this), this);
        getServer().getPluginManager().registerEvents(new DemonActionManager(), this);
        getServer().getPluginManager().registerEvents(new ShopManager(playerManager), this);
        getServer().getPluginManager().registerEvents(new GuildReceptionManager(playerManager, questManager), this);
        getServer().getPluginManager().registerEvents(new GuildAppraiserManager(playerManager), this);
        getServer().getPluginManager().registerEvents(new MoneyTransferListener(playerManager), this);
        getServer().getPluginManager().registerEvents(new GuiListener(gameManager), this);

        // コマンド登録
        String[] commands = {"gameconfig", "returnroom", "eco", "book", "nicename",
            "spawnshop", "point", "spawnreception", "dropitem", "gamestop",
            "setstage", "artifact", "spawnappraiser", "opmenu", "debugquest", "qwand"};
        for (String c : commands) {
            if (getCommand(c) != null) getCommand(c).setExecutor(this::onAnyCommand);
        }

        getLogger().info("異世界冒険者×人狼 プラグインが有効になりました！");
    }

    @Override
    public void onDisable() {
        if (questManager != null) questManager.resetAllQuests();
        getLogger().info("異世界冒険者×人狼 プラグインが無効になりました。");
    }

    public PlayerManager getPlayerManager() { return playerManager; }
    public GameManager getGameManager()     { return gameManager; }
    public RoomManager getRoomManager()      { return roomManager; }
    public QuestManager getQuestManager()    { return questManager; }

    private boolean onAnyCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("このコマンドはプレイヤーのみ実行できます。");
            return true;
        }
        String cmd = command.getName().toLowerCase();

        switch (cmd) {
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
                questManager.resetAllQuests();
                player.sendMessage(Component.text("ゲームを強制終了しました。", NamedTextColor.RED));
            }
            case "returnroom" -> roomManager.teleportToRoom(player);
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
            case "nicename" -> {
                if (args.length < 1) { player.sendMessage(Component.text("使い方: /nicename <新しい名前>", NamedTextColor.RED)); return true; }
                PlayerData d = playerManager.getPlayerData(player.getUniqueId());
                if (d == null) { playerManager.addPlayer(player); d = playerManager.getPlayerData(player.getUniqueId()); }
                d.setNickname(args[0]);
                player.sendMessage(Component.text("名前を「" + args[0] + "」に変更しました。", NamedTextColor.GREEN));
            }
            case "spawnshop"      -> { if (player.isOp()) spawnNpc(player, "ギルド装備屋"); }
            case "spawnreception" -> { if (player.isOp()) spawnNpc(player, "ギルド係員"); }
            case "spawnappraiser" -> { if (player.isOp()) spawnNpc(player, "ギルド鑑定士"); }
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

    private void spawnNpc(Player player, String name) {
        Villager v = (Villager) player.getWorld().spawnEntity(player.getLocation(), org.bukkit.entity.EntityType.VILLAGER);
        v.customName(Component.text(name, NamedTextColor.GREEN));
        v.setCustomNameVisible(true);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setProfession(Villager.Profession.LIBRARIAN);
        player.sendMessage(Component.text(name + " を召喚しました。", NamedTextColor.GREEN));
    }

    private int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }
}
