package com.example.isekaijinro.gui;

import com.example.isekaijinro.core.GameManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public class HostConfigGUI {
    public static final Component GUI_TITLE = Component.text("ゲーム設定");

    public static void open(Player player, GameManager gameManager) {
        Inventory inv = Bukkit.createInventory(null, 9, GUI_TITLE);

        inv.setItem(0, createItem(Material.ZOMBIE_HEAD, "魔族の人数", "現在: " + gameManager.getDemonCount() + "人"));
        inv.setItem(2, createItem(Material.SKELETON_SKULL, "狂人の人数", "現在: " + gameManager.getMadmanCount() + "人"));

        String homunculusStr = gameManager.getHomunculusChance() == 100 ? "ON" : (gameManager.getHomunculusChance() == 50 ? "50%" : "OFF");
        inv.setItem(4, createItem(Material.TOTEM_OF_UNDYING, "ホムンクルス", "現在: " + homunculusStr));

        inv.setItem(6, createItem(Material.SUNFLOWER, "昼の基本時間", "現在: " + gameManager.getDayDurationMinutes() + "分"));
        inv.setItem(7, createItem(Material.SOUL_CAMPFIRE, "夜の基本時間", "現在: " + gameManager.getNightDurationMinutes() + "分"));

        inv.setItem(8, createItem(Material.EMERALD_BLOCK, "ゲーム開始", "クリックでスタート"));
        player.openInventory(inv);
    }

    private static ItemStack createItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name));
            meta.lore(List.of(Component.text(lore)));
            item.setItemMeta(meta);
        }
        return item;
    }
}
