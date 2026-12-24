package com.example.isekaijinro.gui;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestRegistry;
import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.MadmanActionManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * OP（主催者）向けの専用管理アイテム＆管理GUI。
 * OP権限を持つプレイヤーに常時専用アイテムを配布し、右クリックで設定・開始・管理をすべて操作できる。
 */
public class OpMenuManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;

    public static final String TITLE_MAIN = "OP管理メニュー";
    public static final String TITLE_ECO = "OP管理 - エメラルド追加";
    public static final String TITLE_POINT = "OP管理 - 貢献度追加";
    public static final String TITLE_STAGE_1 = "OP管理 - ステージ/強制受注";
    public static final String TITLE_STAGE_TARGET = "OP管理 - 対象選択";

    private final java.util.Map<java.util.UUID, Integer> stagePage = new java.util.HashMap<>();

    public OpMenuManager(IsekaiJinroPlugin plugin, GameManager gameManager, PlayerManager playerManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
    }

    public static ItemStack createOpMenuItem() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("👑 主催者メニュー（OP専用）", NamedTextColor.GOLD));
            meta.lore(List.of(
                    Component.text("右クリックで管理・ゲーム開始・設定GUIを開く", NamedTextColor.YELLOW),
                    Component.text("・役職設定＆ゲーム開始 / 強制終了", NamedTextColor.GRAY),
                    Component.text("・ワールド自動建築 / デバッグテスト", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.OP_MENU_ITEM);
    }

    public void giveOpItemIfOp(Player player) {
        if (!player.isOp()) return;
        for (ItemStack it : player.getInventory().getContents()) {
            if (ItemKeyUtil.hasId(it, ItemKeyUtil.OP_MENU_ITEM)) return;
        }
        int preferredSlot = (gameManager.getCurrentState() == GameState.WAITING
                || player.getGameMode() == GameMode.SPECTATOR) ? 8 : 7;
        ItemStack existing = player.getInventory().getItem(preferredSlot);
        if (existing == null || existing.getType().isAir()) {
            player.getInventory().setItem(preferredSlot, createOpMenuItem());
        } else {
            player.getInventory().addItem(createOpMenuItem());
        }
    }

    public void openMainMenu(Player player) {
        if (!player.isOp()) return;
        Inventory inv = Bukkit.createInventory(null, 45, Component.text(TITLE_MAIN));
        inv.setItem(10, createItem(Material.COMMAND_BLOCK, "ゲーム設定・開始", "役職人数バランス・時間・ゲーム開始"));
        inv.setItem(11, createItem(Material.BARRIER, "ゲーム強制終了", "進行中の試合を終了しロビーへ戻す"));
        inv.setItem(12, createItem(Material.BEACON, "ワールド一発自動構築", "待機ロビー・広場・8面アリーナ・魔王の玉座を自動建築"));
        inv.setItem(13, createItem(Material.ENDER_PEARL, "ギルド広場にワープ", "ギルド広場（試合舞台）へ即時移動"));
        inv.setItem(14, createItem(Material.NAME_TAG, "表示名（ニックネーム）変更", "チャット入力で表示名を変更"));
        inv.setItem(15, createItem(Material.FEATHER, "待機ロビーにワープ", "天空の待機ロビー（アスレチック会場）へ移動"));
        inv.setItem(16, createItem(Material.RECOVERY_COMPASS, "🔄 プラグイン無停止アップデート", "再起動・切断なしでGitHub最新版を即時反映"));

        inv.setItem(19, createItem(Material.EMERALD, "エメラルドを追加", "クリックで金額選択へ"));
        inv.setItem(20, createItem(Material.EXPERIENCE_BOTTLE, "貢献度を追加", "クリックでポイント選択へ"));
        inv.setItem(21, createItem(Material.ENCHANTED_BOOK, "暗殺の魔導書を入手", "テスト用に魔導書を付与"));
        inv.setItem(22, createItem(Material.AMETHYST_SHARD, "特殊アイテムを入手", "ランダム遺物をテスト付与"));
        inv.setItem(23, createItem(Material.AMETHYST_CLUSTER, "魔石を入手", "魔石×10をテスト付与"));
        inv.setItem(24, createItem(Material.COBWEB, "狂人アイテム入手", "煙幕・偽樽・足止め罠"));

        inv.setItem(28, createItem(Material.VILLAGER_SPAWN_EGG, "装備屋を召喚", "現在地にギルド装備屋を配置"));
        inv.setItem(29, createItem(Material.VILLAGER_SPAWN_EGG, "ギルド係員を召喚", "現在地にギルド係員を配置"));
        inv.setItem(30, createItem(Material.VILLAGER_SPAWN_EGG, "鑑定士を召喚", "現在地にギルド鑑定士を配置"));

        inv.setItem(31, createItem(Material.IRON_AXE, "突発盗賊襲撃イベント発動", "盗賊団襲撃を強制発生"));
        inv.setItem(32, createItem(Material.WITHER_SKELETON_SKULL, "魔王レイド即時発動", "最終決戦の動作確認用"));
        inv.setItem(33, createItem(Material.GRASS_BLOCK, "クエスト一覧 ＆ 強制受注", "全50クエストのステージ設定やデバッグ受注"));
        inv.setItem(34, createItem(Material.ENDER_EYE, "魔族の闇市テスト", "魔族専用闇市GUIを開く"));
        inv.setItem(35, createItem(Material.OAK_SIGN, "クエスト掲示板GUI", "テスト用に掲示板GUIを開く"));
        player.openInventory(inv);
    }

    public void openEcoMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 9, Component.text(TITLE_ECO));
        inv.setItem(2, createItem(Material.EMERALD, "+100 E", ""));
        inv.setItem(4, createItem(Material.EMERALD, "+1,000 E", ""));
        inv.setItem(6, createItem(Material.EMERALD_BLOCK, "+10,000 E", ""));
        inv.setItem(8, createItem(Material.ARROW, "戻る", ""));
        player.openInventory(inv);
    }

    public void openPointMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 9, Component.text(TITLE_POINT));
        inv.setItem(2, createItem(Material.EXPERIENCE_BOTTLE, "+10 pt", ""));
        inv.setItem(4, createItem(Material.EXPERIENCE_BOTTLE, "+100 pt", ""));
        inv.setItem(6, createItem(Material.EXPERIENCE_BOTTLE, "+1,000 pt", ""));
        inv.setItem(8, createItem(Material.ARROW, "戻る", ""));
        player.openInventory(inv);
    }

    public void openStageMenu1(Player player) {
        openStageMenu(player, 0);
    }

    public void openStageMenu(Player player, int page) {
        List<QuestRegistry.QuestData> all = QuestRegistry.getAllQuests();
        int maxPage = Math.max(0, (all.size() - 1) / 45);
        int safePage = Math.max(0, Math.min(page, maxPage));
        stagePage.put(player.getUniqueId(), safePage);

        Inventory inv = Bukkit.createInventory(null, 54, Component.text(TITLE_STAGE_1));
        int start = safePage * 45;
        int end = Math.min(start + 45, all.size());
        for (int i = start; i < end; i++) {
            QuestRegistry.QuestData q = all.get(i);
            inv.setItem(i - start, createItem(Material.MAP, "ID:" + q.id + " " + q.title, "[" + q.rank + "級 / " + q.type.getDisplayName() + "] 定員" + q.maxPlayers + "人"));
        }
        inv.setItem(45, createItem(Material.BARRIER, "戻る", ""));
        if (safePage > 0) inv.setItem(48, createItem(Material.ARROW, "◀ 前のページ", ""));
        inv.setItem(49, createItem(Material.PAPER, "ページ " + (safePage + 1) + " / " + (maxPage + 1), "全" + all.size() + "クエスト"));
        if (safePage < maxPage) inv.setItem(50, createItem(Material.ARROW, "次のページ ▶", ""));
        player.openInventory(inv);
    }

    public void openStageTargetMenu(Player player, int questId) {
        Inventory inv = Bukkit.createInventory(null, 9, Component.text(TITLE_STAGE_TARGET));
        inv.setItem(1, createItem(Material.PLAYER_HEAD, "プレイヤー開始位置 (player)", "ID:" + questId));
        inv.setItem(3, createItem(Material.ZOMBIE_HEAD, "ターゲット出現位置 (target)", "ID:" + questId));
        inv.setItem(5, createItem(Material.BARRIER, "ステージ設定リセット (clear)", "ID:" + questId));
        inv.setItem(7, createItem(Material.GOLDEN_SWORD, "クエスト強制受注 (debug)", "ID:" + questId));
        inv.setItem(8, createItem(Material.ARROW, "戻る", ""));
        player.openInventory(inv);
    }

    private ItemStack createItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            if (!lore.isEmpty()) meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (ItemKeyUtil.hasId(event.getItemDrop().getItemStack(), ItemKeyUtil.OP_MENU_ITEM)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onContainerProtect(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        if (ItemKeyUtil.hasId(event.getCurrentItem(), ItemKeyUtil.OP_MENU_ITEM)
                || ItemKeyUtil.hasId(event.getCursor(), ItemKeyUtil.OP_MENU_ITEM)) {
            event.setCancelled(true);
            return;
        }
        if (event.getHotbarButton() >= 0 && event.getWhoClicked() instanceof Player p) {
            if (ItemKeyUtil.hasId(p.getInventory().getItem(event.getHotbarButton()), ItemKeyUtil.OP_MENU_ITEM)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onItemInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK
                && action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (!ItemKeyUtil.hasId(player.getInventory().getItemInMainHand(), ItemKeyUtil.OP_MENU_ITEM)) return;
        event.setCancelled(true);
        openMainMenu(player);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String viewTitle = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!viewTitle.startsWith("OP管理")) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player) || !player.isOp()) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        ItemStack item = event.getCurrentItem();
        if (item == null || item.getItemMeta() == null || item.getItemMeta().displayName() == null) return;
        String itemName = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);

        if (viewTitle.equals(TITLE_MAIN)) {
            if (itemName.contains("ゲーム設定")) {
                HostConfigGUI.open(player, gameManager);
            } else if (itemName.contains("ゲーム強制終了")) {
                gameManager.stopGame();
                player.sendMessage(Component.text("ゲームを強制終了しました。", NamedTextColor.RED));
                player.closeInventory();
            } else if (itemName.contains("ワールド一発自動構築")) {
                player.closeInventory();
                plugin.runSetupWorld(player);
            } else if (itemName.contains("ギルド広場にワープ")) {
                player.closeInventory();
                org.bukkit.Location guildLoc = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getLobbySpawn() : null;
                if (guildLoc != null) {
                    player.teleport(guildLoc);
                    player.sendMessage(Component.text("🏰 ギルド広場へワープしました。", NamedTextColor.AQUA));
                }
            } else if (itemName.contains("待機ロビーにワープ")) {
                player.closeInventory();
                org.bukkit.Location waitLoc = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;
                if (waitLoc != null) {
                    player.teleport(waitLoc);
                    player.sendMessage(Component.text("⛅ 天空の待機ロビーへワープしました。", NamedTextColor.AQUA));
                }
            } else if (itemName.contains("プラグイン無停止アップデート")) {
                player.closeInventory();
                plugin.downloadAndHotReloadFromGitHub(player);
            } else if (itemName.contains("表示名")) {
                plugin.getLobbyMenuManager().promptNicknameChange(player);
            } else if (itemName.contains("エメラルドを追加")) {
                openEcoMenu(player);
            } else if (itemName.contains("貢献度を追加")) {
                openPointMenu(player);
            } else if (itemName.contains("暗殺の魔導書")) {
                player.getInventory().addItem(DemonActionManager.createMagicBook());
                player.sendMessage(Component.text("暗殺の魔導書を入手しました。", NamedTextColor.DARK_PURPLE));
            } else if (itemName.contains("特殊アイテム")) {
                player.getInventory().addItem(ArtifactManager.getRandomArtifact());
                player.sendMessage(Component.text("特殊アイテムを入手しました。", NamedTextColor.LIGHT_PURPLE));
            } else if (itemName.contains("魔石を入手")) {
                player.getInventory().addItem(ShopManager.createMagicStone(10));
                player.sendMessage(Component.text("魔石 ×10 を入手しました。", NamedTextColor.LIGHT_PURPLE));
            } else if (itemName.contains("狂人アイテム")) {
                player.getInventory().addItem(
                        MadmanActionManager.createSmokeBomb(),
                        MadmanActionManager.createFakeBarrel(),
                        MadmanActionManager.createSnareTrap());
                player.sendMessage(Component.text("🃏 狂人用の妨害アイテム3種を入手しました。", NamedTextColor.GOLD));
            } else if (itemName.contains("装備屋を召喚")) {
                plugin.spawnNpcAt(player, "ギルド装備屋");
                player.closeInventory();
            } else if (itemName.contains("ギルド係員を召喚")) {
                plugin.spawnNpcAt(player, "ギルド係員");
                player.closeInventory();
            } else if (itemName.contains("鑑定士を召喚")) {
                plugin.spawnNpcAt(player, "ギルド鑑定士");
                player.closeInventory();
            } else if (itemName.contains("魔王レイド")) {
                plugin.getDemonLordRaidManager().startRaid();
                player.closeInventory();
            } else if (itemName.contains("突発盗賊襲撃")) {
                plugin.getWorldInvasionManager().triggerInvasion();
                player.closeInventory();
            } else if (itemName.contains("闇市テスト")) {
                plugin.getDarkMarketManager().openDarkMarket(player);
            } else if (itemName.contains("クエスト掲示板GUI")) {
                plugin.getQuestBoardGUI().open(player);
            } else if (itemName.contains("クエスト一覧")) {
                openStageMenu1(player);
            }
        } else if (viewTitle.equals(TITLE_ECO)) {
            if (itemName.contains("戻る")) { openMainMenu(player); return; }
            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data == null) { playerManager.addPlayer(player); data = playerManager.getPlayerData(player.getUniqueId()); }
            int amount = Integer.parseInt(itemName.replaceAll("[^0-9]", ""));
            data.addEmeralds(amount);
            player.sendMessage(Component.text(amount + "E を追加しました！(現在: " + data.getEmeralds() + "E)", NamedTextColor.AQUA));
        } else if (viewTitle.equals(TITLE_POINT)) {
            if (itemName.contains("戻る")) { openMainMenu(player); return; }
            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data == null) { playerManager.addPlayer(player); data = playerManager.getPlayerData(player.getUniqueId()); }
            int amount = Integer.parseInt(itemName.replaceAll("[^0-9]", ""));
            data.addPoints(amount);
            player.sendMessage(Component.text("貢献度 " + amount + "pt を追加しました！(現在: " + data.getContributionPoints() + "pt)", NamedTextColor.AQUA));
        } else if (viewTitle.equals(TITLE_STAGE_1)) {
            if (itemName.contains("戻る")) openMainMenu(player);
            else if (itemName.contains("前のページ")) openStageMenu(player, stagePage.getOrDefault(player.getUniqueId(), 0) - 1);
            else if (itemName.contains("次のページ")) openStageMenu(player, stagePage.getOrDefault(player.getUniqueId(), 0) + 1);
            else if (itemName.startsWith("ID:")) {
                int id = Integer.parseInt(itemName.split(" ")[0].replace("ID:", ""));
                openStageTargetMenu(player, id);
            }
        } else if (viewTitle.equals(TITLE_STAGE_TARGET)) {
            if (itemName.contains("戻る")) { openStageMenu1(player); return; }

            String lore = "";
            if (item.getItemMeta().lore() != null && !item.getItemMeta().lore().isEmpty()) {
                lore = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().lore().get(0));
            }
            int id = Integer.parseInt(lore.replace("ID:", ""));

            if (itemName.contains("プレイヤー開始位置")) {
                plugin.getQuestManager().setPlayerSpawn(id, player.getLocation().clone());
                player.sendMessage(Component.text("[" + id + "] プレイヤー湧き点を追加しました。", NamedTextColor.GREEN));
            } else if (itemName.contains("ターゲット出現位置")) {
                plugin.getQuestManager().setTargetSpawn(id, player.getLocation().clone());
                player.sendMessage(Component.text("[" + id + "] ターゲット湧き点を追加しました。", NamedTextColor.RED));
            } else if (itemName.contains("ステージ設定リセット")) {
                plugin.getQuestManager().clearStage(id);
                player.sendMessage(Component.text("[" + id + "] のステージ設定をリセットしました。", NamedTextColor.YELLOW));
            } else if (itemName.contains("クエスト強制受注")) {
                plugin.getQuestManager().forceStartQuest(player, id);
                player.closeInventory();
            }
        }
    }
}
