package com.example.isekaijinro.gui;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestRegistry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public class OpMenuManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;

    public static final String TITLE_MAIN = "OP管理メニュー";
    public static final String TITLE_ECO = "OP管理 - エメラルド追加";
    public static final String TITLE_POINT = "OP管理 - 貢献度追加";
    public static final String TITLE_STAGE_1 = "OP管理 - ステージ/強制受注 (1/2)";
    public static final String TITLE_STAGE_2 = "OP管理 - ステージ/強制受注 (2/2)";
    public static final String TITLE_STAGE_TARGET = "OP管理 - 対象選択";

    public OpMenuManager(IsekaiJinroPlugin plugin, GameManager gameManager, PlayerManager playerManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
    }

    public void openMainMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 45, Component.text(TITLE_MAIN));
        inv.setItem(10, createItem(Material.COMMAND_BLOCK, "ゲーム設定 (/gameconfig)", ""));
        inv.setItem(11, createItem(Material.BARRIER, "ゲーム強制終了 (/gamestop)", ""));
        inv.setItem(13, createItem(Material.ENDER_PEARL, "個室にワープ (/returnroom)", ""));
        inv.setItem(14, createItem(Material.NAME_TAG, "名前変更 (/nicename)", "クリックするとチャットに入力案内が出ます"));

        inv.setItem(19, createItem(Material.EMERALD, "エメラルドを追加 (/eco)", "クリックで金額選択へ"));
        inv.setItem(20, createItem(Material.EXPERIENCE_BOTTLE, "貢献度を追加 (/point)", "クリックでポイント選択へ"));
        inv.setItem(21, createItem(Material.ENCHANTED_BOOK, "暗殺の魔導書を入手 (/book)", ""));
        inv.setItem(22, createItem(Material.AMETHYST_SHARD, "特殊アイテムを入手 (/artifact)", ""));
        inv.setItem(23, createItem(Material.AMETHYST_CLUSTER, "魔石を入手 (/dropitem)", ""));

        inv.setItem(28, createItem(Material.VILLAGER_SPAWN_EGG, "装備屋を召喚 (/spawnshop)", ""));
        inv.setItem(29, createItem(Material.VILLAGER_SPAWN_EGG, "ギルド係員を召喚 (/spawnreception)", ""));
        inv.setItem(30, createItem(Material.VILLAGER_SPAWN_EGG, "鑑定士を召喚 (/spawnappraiser)", ""));

        inv.setItem(33, createItem(Material.GRASS_BLOCK, "ステージ設定 ＆ 強制受注", "全クエストのステージ設定やデバッグ受注ができます"));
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
        Inventory inv = Bukkit.createInventory(null, 54, Component.text(TITLE_STAGE_1));
        for (int i = 1; i <= 45; i++) {
            QuestRegistry.QuestData q = QuestRegistry.getQuestById(i);
            if (q != null) inv.setItem(i - 1, createItem(Material.MAP, "ID:" + i + " " + q.title, "クリックして設定/受注を選択"));
        }
        inv.setItem(45, createItem(Material.BARRIER, "戻る", ""));
        inv.setItem(53, createItem(Material.ARROW, "次へ", ""));
        player.openInventory(inv);
    }

    public void openStageMenu2(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, Component.text(TITLE_STAGE_2));
        for (int i = 46; i <= 47; i++) {
            QuestRegistry.QuestData q = QuestRegistry.getQuestById(i);
            if (q != null) inv.setItem(i - 46, createItem(Material.MAP, "ID:" + i + " " + q.title, "クリックして設定/受注を選択"));
        }
        inv.setItem(45, createItem(Material.ARROW, "戻る", ""));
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
    public void onInventoryClick(InventoryClickEvent event) {
        String viewTitle = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!viewTitle.startsWith("OP管理")) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack item = event.getCurrentItem();
        if (item == null || item.getItemMeta() == null || item.getItemMeta().displayName() == null) return;
        String itemName = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);

        if (viewTitle.equals(TITLE_MAIN)) {
            if (itemName.contains("ゲーム設定")) player.performCommand("gameconfig");
            else if (itemName.contains("ゲーム強制終了")) { player.performCommand("gamestop"); player.closeInventory(); }
            else if (itemName.contains("個室にワープ")) { player.performCommand("returnroom"); player.closeInventory(); }
            else if (itemName.contains("名前変更")) { player.closeInventory(); player.sendMessage(Component.text("チャット欄を開いて「/nicename <新しい名前>」と入力してください！", NamedTextColor.GREEN)); }
            else if (itemName.contains("エメラルドを追加")) openEcoMenu(player);
            else if (itemName.contains("貢献度を追加")) openPointMenu(player);
            else if (itemName.contains("暗殺の魔導書")) player.performCommand("book");
            else if (itemName.contains("特殊アイテム")) player.performCommand("artifact");
            else if (itemName.contains("魔石を入手")) player.performCommand("dropitem");
            else if (itemName.contains("装備屋を召喚")) { player.performCommand("spawnshop"); player.closeInventory(); }
            else if (itemName.contains("ギルド係員を召喚")) { player.performCommand("spawnreception"); player.closeInventory(); }
            else if (itemName.contains("鑑定士を召喚")) { player.performCommand("spawnappraiser"); player.closeInventory(); }
            else if (itemName.contains("ステージ設定")) openStageMenu1(player);
        }
        else if (viewTitle.equals(TITLE_ECO)) {
            if (itemName.contains("戻る")) { openMainMenu(player); return; }
            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data != null) {
                int amount = Integer.parseInt(itemName.replaceAll("[^0-9]", ""));
                data.addEmeralds(amount);
                player.sendMessage(Component.text(amount + "E を追加しました！(現在: " + data.getEmeralds() + "E)", NamedTextColor.AQUA));
            }
        }
        else if (viewTitle.equals(TITLE_POINT)) {
            if (itemName.contains("戻る")) { openMainMenu(player); return; }
            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data != null) {
                int amount = Integer.parseInt(itemName.replaceAll("[^0-9]", ""));
                data.addPoints(amount);
                player.sendMessage(Component.text("貢献度 " + amount + "pt を追加しました！(現在: " + data.getContributionPoints() + "pt)", NamedTextColor.AQUA));
            }
        }
        else if (viewTitle.equals(TITLE_STAGE_1)) {
            if (itemName.contains("次へ")) openStageMenu2(player);
            else if (itemName.contains("戻る")) openMainMenu(player);
            else if (itemName.startsWith("ID:")) {
                int id = Integer.parseInt(itemName.split(" ")[0].replace("ID:", ""));
                openStageTargetMenu(player, id);
            }
        }
        else if (viewTitle.equals(TITLE_STAGE_2)) {
            if (itemName.contains("戻る")) openStageMenu1(player);
            else if (itemName.startsWith("ID:")) {
                int id = Integer.parseInt(itemName.split(" ")[0].replace("ID:", ""));
                openStageTargetMenu(player, id);
            }
        }
        else if (viewTitle.equals(TITLE_STAGE_TARGET)) {
            if (itemName.contains("戻る")) { openStageMenu1(player); return; }

            String lore = "";
            if (item.getItemMeta().lore() != null && !item.getItemMeta().lore().isEmpty()) {
                lore = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().lore().get(0));
            }
            int id = Integer.parseInt(lore.replace("ID:", ""));

            if (itemName.contains("プレイヤー開始位置")) {
                player.performCommand("setstage player " + id);
            } else if (itemName.contains("ターゲット出現位置")) {
                player.performCommand("setstage target " + id);
            } else if (itemName.contains("ステージ設定リセット")) {
                player.performCommand("setstage clear " + id);
            } else if (itemName.contains("クエスト強制受注")) {
                player.performCommand("debugquest " + id);
                player.closeInventory();
            }
        }
    }
}
