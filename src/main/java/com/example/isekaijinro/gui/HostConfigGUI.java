package com.example.isekaijinro.gui;

import com.example.isekaijinro.core.GameManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public class HostConfigGUI {
    public static final Component GUI_TITLE = Component.text("⚙ ゲーム設定（大人数対応）");

    public static void open(Player player, GameManager gameManager) {
        Inventory inv = Bukkit.createInventory(null, 27, GUI_TITLE);

        int eligible = Math.max(1, gameManager.countEligiblePlayers());
        boolean auto = gameManager.isAutoRoleBalance();
        int effDemons = gameManager.computeEffectiveDemonCount(eligible);
        int effMadmen = gameManager.computeEffectiveMadmanCount(eligible);
        int effHomunculus = auto
                ? gameManager.computeEffectiveHomunculusCount(eligible)
                : (gameManager.getHomunculusChance() > 0 ? 1 : 0);

        inv.setItem(4, createItem(
                auto ? Material.NETHER_STAR : Material.REPEATER,
                "🤖 役職人数バランス",
                auto ? NamedTextColor.AQUA : NamedTextColor.YELLOW,
                List.of(
                        Component.text(auto ? "現在: 自動バランス (推奨)" : "現在: 手動設定", NamedTextColor.GREEN),
                        Component.text("現在の参加予定 (" + eligible + "人) の配分プレビュー:", NamedTextColor.GRAY),
                        Component.text("  😈 魔族: " + effDemons + "人 / 🃏 狂人: " + effMadmen + "人 / 🧪 ホム: " + effHomunculus + "人", NamedTextColor.GOLD),
                        Component.text("クリックで 自動 ⇔ 手動 を切り替え", NamedTextColor.WHITE)
                )));

        inv.setItem(10, createItem(
                Material.ZOMBIE_HEAD,
                "😈 魔族の人数",
                NamedTextColor.RED,
                auto
                        ? List.of(Component.text("自動モード中: " + effDemons + "人 (約5人に1人)", NamedTextColor.AQUA),
                                Component.text("手動変更するには上の「自動バランス」をOFF", NamedTextColor.GRAY))
                        : List.of(Component.text("現在: " + gameManager.getDemonCount() + "人 (最大12人)", NamedTextColor.YELLOW),
                                Component.text("左クリックで +1 / 右クリックで -1", NamedTextColor.GRAY))));

        inv.setItem(11, createItem(
                Material.SKELETON_SKULL,
                "🃏 狂人の人数",
                NamedTextColor.GOLD,
                auto
                        ? List.of(Component.text("自動モード中: " + effMadmen + "人 (6人以上から追加)", NamedTextColor.AQUA),
                                Component.text("手動変更するには上の「自動バランス」をOFF", NamedTextColor.GRAY))
                        : List.of(Component.text("現在: " + gameManager.getMadmanCount() + "人 (最大6人)", NamedTextColor.YELLOW),
                                Component.text("左クリックで +1 / 右クリックで -1", NamedTextColor.GRAY))));

        String homunculusStr = gameManager.getHomunculusChance() == 100 ? "ON"
                : (gameManager.getHomunculusChance() == 50 ? "50%" : "OFF");
        inv.setItem(12, createItem(
                Material.TOTEM_OF_UNDYING,
                "🧪 ホムンクルス",
                NamedTextColor.LIGHT_PURPLE,
                auto
                        ? List.of(Component.text("自動モード中: " + effHomunculus + "人 (8人以上で1人 / 24人以上で2人)", NamedTextColor.AQUA),
                                Component.text("手動変更するには上の「自動バランス」をOFF", NamedTextColor.GRAY))
                        : List.of(Component.text("現在: " + homunculusStr, NamedTextColor.YELLOW),
                                Component.text("クリックで OFF / 50% / ON 切り替え", NamedTextColor.GRAY))));

        inv.setItem(14, createItem(
                Material.SUNFLOWER,
                "☀ 昼の基本時間",
                NamedTextColor.YELLOW,
                List.of(
                        Component.text("現在: " + gameManager.getDayDurationMinutes() + "分", NamedTextColor.AQUA),
                        Component.text("クリックで変更 (1〜10分)", NamedTextColor.GRAY)
                )));

        inv.setItem(15, createItem(
                Material.SOUL_CAMPFIRE,
                "🌙 夜の基本時間",
                NamedTextColor.DARK_PURPLE,
                List.of(
                        Component.text("現在: " + gameManager.getNightDurationMinutes() + "分", NamedTextColor.AQUA),
                        Component.text("クリックで変更 (1〜5分)", NamedTextColor.GRAY)
                )));

        inv.setItem(22, createItem(
                Material.EMERALD_BLOCK,
                "🚀 ゲーム開始",
                NamedTextColor.GREEN,
                List.of(
                        Component.text("クリックでスタート！（参加予定: " + gameManager.countEligiblePlayers() + "人）", NamedTextColor.WHITE),
                        Component.text("観戦専プレイヤーは自動で観戦モードになります", NamedTextColor.GRAY)
                )));

        player.openInventory(inv);
    }

    private static ItemStack createItem(Material material, String name, NamedTextColor color, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
