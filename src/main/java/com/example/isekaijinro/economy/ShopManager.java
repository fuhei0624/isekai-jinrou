package com.example.isekaijinro.economy;

import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class ShopManager implements Listener {
    private final PlayerManager playerManager;
    public static final Component SHOP_TITLE = Component.text("ギルド装備屋");

    public ShopManager(PlayerManager playerManager) {
        this.playerManager = playerManager;
    }

    public static ItemStack createMaterialItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
            item.setItemMeta(meta);
        }
        return item;
    }

    // ── 魔石（統一素材） ──────────────────────────────
    public static ItemStack createMagicStone(int amount) {
        ItemStack item = new ItemStack(Material.AMETHYST_CLUSTER, amount);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("魔石", NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                Component.text("ボス討伐で得られる魔力の結晶。", NamedTextColor.GRAY),
                Component.text("装備や魔法の購入素材に使う。", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isMagicStone(ItemStack item) {
        if (item == null || item.getType() != Material.AMETHYST_CLUSTER || !item.hasItemMeta()) return false;
        if (!item.getItemMeta().hasDisplayName()) return false;
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals("魔石");
    }

    private int countMagicStones(Player player) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (isMagicStone(item)) count += item.getAmount();
        }
        return count;
    }

    private void removeMagicStones(Player player, int amount) {
        int remaining = amount;
        for (ItemStack item : player.getInventory().getContents()) {
            if (remaining <= 0) break;
            if (isMagicStone(item)) {
                int take = Math.min(item.getAmount(), remaining);
                item.setAmount(item.getAmount() - take);
                remaining -= take;
            }
        }
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getRightClicked() instanceof Villager villager && villager.customName() != null) {
            if (PlainTextComponentSerializer.plainText().serialize(villager.customName()).equals("ギルド装備屋")) {
                event.setCancelled(true);
                openShop(event.getPlayer());
            }
        }
    }

    public void openShop(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, SHOP_TITLE);

        // 剣
        inv.setItem(0, createWeapon(Material.WOODEN_SWORD, "木の剣", 1500, "E"));
        inv.setItem(1, createWeapon(Material.STONE_SWORD, "銅の剣", 3000, "D"));
        inv.setItem(2, createWeapon(Material.IRON_SWORD, "鉄の剣", 10000, "C"));
        inv.setItem(3, createWeapon(Material.DIAMOND_SWORD, "ダイヤの剣", 50000, "B"));
        inv.setItem(4, createWeapon(Material.NETHERITE_SWORD, "ネザライトの剣", 100000, "A"));

        // 槍 (TRIDENT)
        inv.setItem(9, createWeapon(Material.TRIDENT, "木の槍", 1500, "E"));
        inv.setItem(10, createWeapon(Material.TRIDENT, "銅の槍", 3000, "D"));
        inv.setItem(11, createWeapon(Material.TRIDENT, "鉄の槍", 10000, "C"));
        inv.setItem(12, createWeapon(Material.TRIDENT, "ダイヤの槍", 50000, "B"));
        inv.setItem(13, createWeapon(Material.TRIDENT, "ネザライトの槍", 100000, "A"));

        // 斧
        inv.setItem(18, createWeapon(Material.WOODEN_AXE, "木の斧", 2000, "E"));
        inv.setItem(19, createWeapon(Material.STONE_AXE, "銅の斧", 4000, "D"));
        inv.setItem(20, createWeapon(Material.IRON_AXE, "鉄の斧", 12000, "C"));
        inv.setItem(21, createWeapon(Material.DIAMOND_AXE, "ダイヤの斧", 60000, "B"));
        inv.setItem(22, createWeapon(Material.NETHERITE_AXE, "ネザライトの斧", 120000, "A"));

        // 弓
        inv.setItem(27, createBowItem("木の弓", 1500, "E", 0));
        inv.setItem(28, createBowItem("銅の弓", 3000, "D", 1));
        inv.setItem(29, createBowItem("鉄の弓", 10000, "C", 2));
        inv.setItem(30, createBowItem("ダイヤの弓", 50000, "B", 3));
        inv.setItem(31, createBowItem("ネザライトの弓", 100000, "A", 4));

        // 防具一式
        inv.setItem(36, createWeapon(Material.LEATHER_CHESTPLATE, "木の防具一式", 2500, "E"));
        inv.setItem(37, createWeapon(Material.CHAINMAIL_CHESTPLATE, "銅の防具一式", 5000, "D"));
        inv.setItem(38, createWeapon(Material.IRON_CHESTPLATE, "鉄の防具一式", 15000, "C"));
        inv.setItem(39, createWeapon(Material.DIAMOND_CHESTPLATE, "ダイヤの防具一式", 80000, "B"));
        inv.setItem(40, createWeapon(Material.NETHERITE_CHESTPLATE, "ネザライトの防具一式", 150000, "A"));

        // 魔法
        inv.setItem(45, createMagic(Material.WILD_ARMOR_TRIM_SMITHING_TEMPLATE, "旋風の魔法", 15000, "風ダメージ＋打ち上げ"));
        inv.setItem(46, createMagic(Material.COAST_ARMOR_TRIM_SMITHING_TEMPLATE, "津波の魔法", 15000, "水ダメージ＋ドットダメージ"));
        inv.setItem(47, createMagic(Material.RIB_ARMOR_TRIM_SMITHING_TEMPLATE, "爆発の魔法", 15000, "火ダメージ＋炎上＋爆発"));
        inv.setItem(48, createMagic(Material.DUNE_ARMOR_TRIM_SMITHING_TEMPLATE, "砂漠化の魔法", 20000, "水分強奪(スロウ＆ドット)"));
        inv.setItem(49, createMagic(Material.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE, "静寂の魔法", 25000, "一定時間行動封印"));
        inv.setItem(50, createMagic(Material.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, "回復の魔法", 25000, "体力を大幅に回復"));

        // アイテム
        inv.setItem(52, createShopItem(Material.ARROW, "矢 (16本)", 500));
        inv.setItem(53, createShopItem(Material.BREAD, "パン (5個)", 100));

        player.openInventory(inv);
    }

    private ItemStack createBowItem(String name, int price, String reqRank, int powerLevel) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            meta.lore(List.of(Component.text("価格: " + price + "E", NamedTextColor.AQUA), Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD)));
            if (powerLevel > 0) meta.addEnchant(Enchantment.POWER, powerLevel, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createWeapon(Material material, String name, int price, String reqRank) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            lore.add(Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD));
            if (name.contains("一式")) lore.add(Component.text("頭・胸・脚・足の4部位セット", NamedTextColor.GRAY));
            if (name.contains("ダイヤ")) lore.add(Component.text("必要素材: 魔石 ×3", NamedTextColor.LIGHT_PURPLE));
            if (name.contains("ネザライト")) lore.add(Component.text("必要素材: 魔石 ×8", NamedTextColor.LIGHT_PURPLE));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createMagic(Material material, String name, int price, String desc) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(Component.text("価格: " + price + "E", NamedTextColor.AQUA), Component.text("必要ランク: E", NamedTextColor.GOLD), Component.text("必要素材: 魔石 ×2", NamedTextColor.LIGHT_PURPLE), Component.text(desc, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createShopItem(Material material, String name, int price) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            meta.lore(List.of(Component.text("価格: " + price + "E", NamedTextColor.AQUA)));
            item.setItemMeta(meta);
        }
        if (material == Material.BREAD) item.setAmount(5);
        if (material == Material.ARROW) item.setAmount(16);
        return item;
    }

    private int getRankValue(String rank) {
        switch(rank) { case "E": return 1; case "D": return 2; case "C": return 3; case "B": return 4; case "A": return 5; default: return 0; }
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        String viewTitle = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!viewTitle.equals("ギルド装備屋")) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem == null || clickedItem.getItemMeta() == null || clickedItem.getItemMeta().displayName() == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(clickedItem.getItemMeta().displayName());
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        int price = 0; String reqRank = "E"; ItemStack giveItem = null;

        if (itemName.equals("パン (5個)")) { price = 100; giveItem = new ItemStack(Material.BREAD, 5); }
        else if (itemName.equals("矢 (16本)")) { price = 500; giveItem = new ItemStack(Material.ARROW, 16); }
        else if (itemName.contains("魔法")) { price = itemName.contains("回復") || itemName.contains("静寂") ? 25000 : (itemName.contains("砂漠") ? 20000 : 15000); reqRank = "E"; giveItem = new ItemStack(clickedItem.getType()); }
        else if (itemName.contains("木")) { price = itemName.contains("斧") ? 2000 : (itemName.contains("防具") ? 2500 : 1500); reqRank = "E"; giveItem = clickedItem.clone(); }
        else if (itemName.contains("銅")) { price = itemName.contains("斧") ? 4000 : (itemName.contains("防具") ? 5000 : 3000); reqRank = "D"; giveItem = clickedItem.clone(); }
        else if (itemName.contains("鉄")) { price = itemName.contains("斧") ? 12000 : (itemName.contains("防具") ? 15000 : 10000); reqRank = "C"; giveItem = clickedItem.clone(); }
        else if (itemName.contains("ダイヤ")) { price = itemName.contains("斧") ? 60000 : (itemName.contains("防具") ? 80000 : 50000); reqRank = "B"; giveItem = clickedItem.clone(); }
        else if (itemName.contains("ネザライト")) { price = itemName.contains("斧") ? 120000 : (itemName.contains("防具") ? 150000 : 100000); reqRank = "A"; giveItem = clickedItem.clone(); }

        if (price > 0 && giveItem != null) {
            // 必要な魔石の数を決定
            int requiredStones = 0;
            if (itemName.contains("ダイヤ")) requiredStones = 3;
            else if (itemName.contains("ネザライト")) requiredStones = 8;
            else if (itemName.contains("魔法")) requiredStones = 2;

            if (requiredStones > 0 && countMagicStones(player) < requiredStones) {
                player.sendMessage(Component.text("魔石が足りません！(必要: 魔石 ×" + requiredStones + ")", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); return;
            }
            if (getRankValue(data.getRank()) < getRankValue(reqRank)) {
                player.sendMessage(Component.text("冒険者ランクが足りません！(必要: " + reqRank + ")", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f); return;
            }

            if (data.getEmeralds() >= price) {
                data.removeEmeralds(price);
                if (requiredStones > 0) removeMagicStones(player, requiredStones);

                if (itemName.contains("防具")) {
                    String pfx = clickedItem.getType().name().split("_")[0];
                    player.getInventory().addItem(new ItemStack(Material.valueOf(pfx + "_HELMET")), new ItemStack(Material.valueOf(pfx + "_CHESTPLATE")), new ItemStack(Material.valueOf(pfx + "_LEGGINGS")), new ItemStack(Material.valueOf(pfx + "_BOOTS")));
                } else {
                    ItemMeta meta = giveItem.getItemMeta();
                    meta.displayName(Component.text(itemName, itemName.contains("魔法") ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.WHITE));
                    if (itemName.contains("魔法")) meta.lore(List.of(Component.text("右クリックで発動 (CT: 15秒)", NamedTextColor.GRAY)));
                    else meta.lore(null);
                    giveItem.setItemMeta(meta);
                    player.getInventory().addItem(giveItem);
                }
                player.sendMessage(Component.text(itemName + " を購入しました！", NamedTextColor.GREEN));
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
            } else {
                player.sendMessage(Component.text("エメラルドが足りません！", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            }
        }
    }
}
