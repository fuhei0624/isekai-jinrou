package com.example.isekaijinro.economy;

import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.List;

public class ShopManager implements Listener {
    private final PlayerManager playerManager;
    private final GameManager gameManager;
    public static final Component SHOP_TITLE = Component.text("ギルド装備屋");
    public static final Component SHOP_SUB_TITLE = Component.text("ギルド装備屋 - 消耗品・偵察");

    public ShopManager(PlayerManager playerManager, GameManager gameManager) {
        this.playerManager = playerManager;
        this.gameManager = gameManager;
    }

    public static ItemStack createMagicStone(int amount) {
        ItemStack item = new ItemStack(Material.AMETHYST_CLUSTER, amount);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("魔石", NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                    Component.text("ボス・ギミック・鑑定士から得られる魔力の結晶。", NamedTextColor.GRAY),
                    Component.text("高級装備・魔法・特殊アイテムの購入に使う。", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.MAGIC_STONE);
    }

    private boolean isMagicStone(ItemStack item) {
        if (ItemKeyUtil.hasId(item, ItemKeyUtil.MAGIC_STONE)) return true;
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
                Player player = event.getPlayer();
                if (gameManager != null && gameManager.getCurrentState() == GameState.WAITING && !player.isOp()) {
                    event.setCancelled(true);
                    player.sendMessage(Component.text("⏳ 試合開始までお待ちください。", NamedTextColor.YELLOW));
                    return;
                }
                PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
                if (player.isSneaking() && pd != null && (pd.getRole() == Role.DEMON || pd.getRole() == Role.MADMAN)) {
                    return; // DarkMarketManager が担当
                }
                event.setCancelled(true);
                openShop(player);
            }
        }
    }

    public void openShop(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, SHOP_TITLE);

        // 剣（安定DPS）
        inv.setItem(0, createWeapon(Material.WOODEN_SWORD, "木の剣", 1000, "E", 0, 0));
        inv.setItem(1, createWeapon(Material.STONE_SWORD, "銅の剣", 2500, "D", 0, 0));
        inv.setItem(2, createWeapon(Material.IRON_SWORD, "鉄の剣", 6000, "C", 0, 0));
        inv.setItem(3, createWeapon(Material.DIAMOND_SWORD, "ダイヤの剣", 16000, "B", 2, 1));
        inv.setItem(4, createWeapon(Material.NETHERITE_SWORD, "ネザライトの剣", 32000, "A", 4, 2));

        // 槍（投擲＋バランス調整）
        inv.setItem(9, createTrident("木の槍", 1000, "E", 0));
        inv.setItem(10, createTrident("銅の槍", 2500, "D", 0));
        inv.setItem(11, createTrident("鉄の槍", 6000, "C", 0));
        inv.setItem(12, createTrident("ダイヤの槍", 16000, "B", 2));
        inv.setItem(13, createTrident("ネザライトの槍", 32000, "A", 4));

        // 斧（高単発・盾対策）
        inv.setItem(18, createWeapon(Material.WOODEN_AXE, "木の斧", 1300, "E", 0, 0));
        inv.setItem(19, createWeapon(Material.STONE_AXE, "銅の斧", 3200, "D", 0, 0));
        inv.setItem(20, createWeapon(Material.IRON_AXE, "鉄の斧", 7500, "C", 0, 0));
        inv.setItem(21, createWeapon(Material.DIAMOND_AXE, "ダイヤの斧", 20000, "B", 2, 1));
        inv.setItem(22, createWeapon(Material.NETHERITE_AXE, "ネザライトの斧", 38000, "A", 4, 2));

        // 弓
        inv.setItem(27, createBowItem("木の弓", 1000, "E", 0));
        inv.setItem(28, createBowItem("銅の弓", 2500, "D", 1));
        inv.setItem(29, createBowItem("鉄の弓", 6000, "C", 2));
        inv.setItem(30, createBowItem("ダイヤの弓", 16000, "B", 3));
        inv.setItem(31, createBowItem("ネザライトの弓", 32000, "A", 4));

        // 防具一式（異世界装飾付き）
        inv.setItem(36, decorateArmor(createWeapon(Material.LEATHER_CHESTPLATE, "木の防具一式", 1600, "E", 0, 0), "E"));
        inv.setItem(37, decorateArmor(createWeapon(Material.CHAINMAIL_CHESTPLATE, "銅の防具一式", 4000, "D", 0, 0), "D"));
        inv.setItem(38, decorateArmor(createWeapon(Material.IRON_CHESTPLATE, "鉄の防具一式", 9000, "C", 0, 0), "C"));
        inv.setItem(39, decorateArmor(createWeapon(Material.DIAMOND_CHESTPLATE, "ダイヤの防具一式", 24000, "B", 2, 0), "B"));
        inv.setItem(40, decorateArmor(createWeapon(Material.NETHERITE_CHESTPLATE, "ネザライトの防具一式", 45000, "A", 4, 0), "A"));

        // 特殊アイテム（直接購入枠）
        inv.setItem(42, createSpecialShopItem(Material.FLOWER_BANNER_PATTERN, "【占い】真実の巻物", 15000, 2, "C"));
        inv.setItem(43, createSpecialShopItem(Material.FEATHER, "【復活】不死鳥の羽", 22000, 3, "B"));

        // 魔法（ランクC〜A解放・ランク倍率対応）
        inv.setItem(45, createMagic(Material.WILD_ARMOR_TRIM_SMITHING_TEMPLATE, "旋風の魔法", 12000, "C", 2, "風ダメージ＋打ち上げ"));
        inv.setItem(46, createMagic(Material.COAST_ARMOR_TRIM_SMITHING_TEMPLATE, "津波の魔法", 12000, "C", 2, "水ダメージ＋ドットダメージ"));
        inv.setItem(47, createMagic(Material.RIB_ARMOR_TRIM_SMITHING_TEMPLATE, "爆発の魔法", 12000, "C", 2, "火ダメージ＋炎上＋爆発"));
        inv.setItem(48, createMagic(Material.DUNE_ARMOR_TRIM_SMITHING_TEMPLATE, "砂漠化の魔法", 18000, "B", 3, "水分強奪(スロウ＆ドット)"));
        inv.setItem(49, createMagic(Material.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE, "静寂の魔法", 24000, "A", 4, "一定時間 鈍足・弱体化・暗闇"));
        inv.setItem(50, createMagic(Material.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, "回復の魔法", 18000, "B", 3, "体力を大幅に回復"));

        // サブショップ切替＆基本消耗品
        inv.setItem(51, createNavButton(Material.CHEST, "📦 消耗品・偵察ショップへ", "ポーション・パール・盾・偵察アイテムはこちら"));
        inv.setItem(52, createShopItem(Material.ARROW, "矢 (16本)", 400));
        inv.setItem(53, createShopItem(Material.BREAD, "パン (5個)", 100));

        player.openInventory(inv);
    }

    public void openSubShop(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, SHOP_SUB_TITLE);

        inv.setItem(9, createPotionShopItem("回復ポーション", 1200, PotionType.STRONG_HEALING, "即座に体力を回復する"));
        inv.setItem(10, createPotionShopItem("俊足ポーション", 1200, PotionType.STRONG_SWIFTNESS, "移動速度を大幅に上げる"));
        inv.setItem(11, createShopItemWithLore(Material.ENDER_PEARL, "エンダーパール (2個)", 2000, 2, "緊急離脱・奇襲用の転移珠"));
        inv.setItem(12, createShopItemWithLore(Material.SHIELD, "冒険者の盾", 1800, 1, "攻撃・矢をガードできる"));
        inv.setItem(13, createShopItemWithLore(Material.GOLDEN_APPLE, "金のリンゴ", 2500, 1, "戦闘前の再生＋衝撃吸収"));
        inv.setItem(14, createConsumablePreview(ArtifactManager.createFlare(), 3000));
        inv.setItem(15, createConsumablePreview(ArtifactManager.createBloodCompass(), 4000));
        inv.setItem(16, createConsumablePreview(ArtifactManager.createGuardCharm(), 6000));
        inv.setItem(17, createConsumablePreview(ArtifactManager.createMediumIncense(), 5000));

        inv.setItem(22, createNavButton(Material.ARROW, "⬅ 武器・防具ショップへ戻る", "メイン装備ショップに戻る"));
        player.openInventory(inv);
    }

    private ItemStack createNavButton(Material mat, String name, String lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.AQUA));
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPotionShopItem(String name, int price, PotionType type, String desc) {
        ItemStack item = new ItemStack(Material.POTION);
        if (item.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(type);
            pm.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
            pm.lore(List.of(Component.text("価格: " + price + "E", NamedTextColor.AQUA), Component.text(desc, NamedTextColor.GRAY)));
            item.setItemMeta(pm);
        }
        return item;
    }

    private ItemStack createShopItemWithLore(Material mat, String name, int price, int amt, String desc) {
        ItemStack item = new ItemStack(mat, amt);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            meta.lore(List.of(Component.text("価格: " + price + "E", NamedTextColor.AQUA), Component.text(desc, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createConsumablePreview(ItemStack base, int price) {
        ItemStack copy = base.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(0, Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            meta.lore(lore);
            copy.setItemMeta(meta);
        }
        return copy;
    }

    private ItemStack decorateArmor(ItemStack piece, String rank) {
        ItemMeta meta = piece.getItemMeta();
        if (meta instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(60, 120, 60));
            piece.setItemMeta(lm);
            return piece;
        }
        if (meta instanceof ArmorMeta am) {
            try {
                ArmorTrim trim = switch (rank) {
                    case "D" -> new ArmorTrim(TrimMaterial.COPPER, TrimPattern.SENTRY);
                    case "C" -> new ArmorTrim(TrimMaterial.LAPIS, TrimPattern.RAISER);
                    case "B" -> new ArmorTrim(TrimMaterial.GOLD, TrimPattern.SILENCE);
                    case "A" -> new ArmorTrim(TrimMaterial.AMETHYST, TrimPattern.SPIRE);
                    default -> null;
                };
                if (trim != null) {
                    am.setTrim(trim);
                    piece.setItemMeta(am);
                }
            } catch (Throwable ignored) {}
        }
        return piece;
    }

    private ItemStack createTrident(String name, int price, String reqRank, int stones) {
        ItemStack item = new ItemStack(Material.TRIDENT);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            lore.add(Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD));
            if (stones > 0) lore.add(Component.text("必要素材: 魔石 ×" + stones, NamedTextColor.LIGHT_PURPLE));
            try {
                switch (reqRank) {
                    case "D" -> { meta.addEnchant(Enchantment.LOYALTY, 2, true); meta.addEnchant(Enchantment.IMPALING, 1, true); }
                    case "C" -> { meta.addEnchant(Enchantment.LOYALTY, 2, true); meta.addEnchant(Enchantment.IMPALING, 2, true); meta.addEnchant(Enchantment.SHARPNESS, 1, true); }
                    case "B" -> { meta.addEnchant(Enchantment.LOYALTY, 2, true); meta.addEnchant(Enchantment.IMPALING, 3, true); meta.addEnchant(Enchantment.SHARPNESS, 1, true); }
                    case "A" -> { meta.addEnchant(Enchantment.LOYALTY, 3, true); meta.addEnchant(Enchantment.IMPALING, 4, true); meta.addEnchant(Enchantment.SHARPNESS, 2, true); }
                }
            } catch (Exception ignored) {}
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createBowItem(String name, int price, String reqRank, int powerLevel) {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            lore.add(Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD));
            if (reqRank.equals("B")) lore.add(Component.text("必要素材: 魔石 ×2", NamedTextColor.LIGHT_PURPLE));
            if (reqRank.equals("A")) lore.add(Component.text("必要素材: 魔石 ×4", NamedTextColor.LIGHT_PURPLE));
            meta.lore(lore);
            if (powerLevel > 0) meta.addEnchant(Enchantment.POWER, powerLevel, true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createWeapon(Material material, String name, int price, String reqRank, int stones, int sharpness) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.YELLOW));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            lore.add(Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD));
            if (name.contains("一式")) lore.add(Component.text("頭・胸・脚・足の4部位セット", NamedTextColor.GRAY));
            if (stones > 0) lore.add(Component.text("必要素材: 魔石 ×" + stones, NamedTextColor.LIGHT_PURPLE));
            meta.lore(lore);
            if (sharpness > 0) {
                try { meta.addEnchant(Enchantment.SHARPNESS, sharpness, true); } catch (Exception ignored) {}
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createSpecialShopItem(Material mat, String name, int price, int stones, String reqRank) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.GOLD));
            meta.lore(List.of(
                    Component.text("価格: " + price + "E", NamedTextColor.AQUA),
                    Component.text("必要ランク: " + reqRank, NamedTextColor.GOLD),
                    Component.text("必要素材: 魔石 ×" + stones, NamedTextColor.LIGHT_PURPLE)
            ));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createMagic(Material material, String name, int price, String reqRank, int stones, String desc) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                    Component.text("価格: " + price + "E", NamedTextColor.AQUA),
                    Component.text("必要ランク: " + reqRank + " (ランクに応じて威力上昇)", NamedTextColor.GOLD),
                    Component.text("必要素材: 魔石 ×" + stones, NamedTextColor.LIGHT_PURPLE),
                    Component.text(desc, NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.MAGIC_SPELL);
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
        return switch (rank) {
            case "E" -> 1;
            case "D" -> 2;
            case "C" -> 3;
            case "B" -> 4;
            case "A" -> 5;
            default -> 0;
        };
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        String viewTitle = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        boolean isMain = viewTitle.equals("ギルド装備屋");
        boolean isSub = viewTitle.equals("ギルド装備屋 - 消耗品・偵察");
        if (!isMain && !isSub) return;

        event.setCancelled(true);
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem == null || clickedItem.getItemMeta() == null || clickedItem.getItemMeta().displayName() == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(clickedItem.getItemMeta().displayName());
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) {
            playerManager.addPlayer(player);
            data = playerManager.getPlayerData(player.getUniqueId());
        }

        if (itemName.contains("消耗品・偵察ショップへ")) {
            openSubShop(player);
            return;
        }
        if (itemName.contains("武器・防具ショップへ戻る")) {
            openShop(player);
            return;
        }

        if (isSub) {
            handleSubShopClick(player, data, clickedItem, itemName);
            return;
        }

        int price = 0;
        int requiredStones = 0;
        String reqRank = "E";
        ItemStack giveItem = null;

        if (itemName.equals("パン (5個)")) {
            price = 100; giveItem = new ItemStack(Material.BREAD, 5);
        } else if (itemName.equals("矢 (16本)")) {
            price = 400; giveItem = new ItemStack(Material.ARROW, 16);
        } else if (itemName.equals("【占い】真実の巻物")) {
            price = 15000; requiredStones = 2; reqRank = "C"; giveItem = ArtifactManager.createDivinationScroll();
        } else if (itemName.equals("【復活】不死鳥の羽")) {
            price = 22000; requiredStones = 3; reqRank = "B"; giveItem = ArtifactManager.createPhoenixFeather();
        } else if (itemName.contains("魔法")) {
            if (itemName.contains("静寂")) {
                price = 24000; requiredStones = 4; reqRank = "A";
            } else if (itemName.contains("回復") || itemName.contains("砂漠")) {
                price = 18000; requiredStones = 3; reqRank = "B";
            } else {
                price = 12000; requiredStones = 2; reqRank = "C";
            }
            giveItem = ItemKeyUtil.tag(new ItemStack(clickedItem.getType()), ItemKeyUtil.MAGIC_SPELL);
        } else if (itemName.contains("木")) {
            price = itemName.contains("斧") ? 1300 : (itemName.contains("防具") ? 1600 : 1000);
            reqRank = "E"; giveItem = clickedItem.clone();
        } else if (itemName.contains("銅")) {
            price = itemName.contains("斧") ? 3200 : (itemName.contains("防具") ? 4000 : 2500);
            reqRank = "D"; giveItem = clickedItem.clone();
        } else if (itemName.contains("鉄")) {
            price = itemName.contains("斧") ? 7500 : (itemName.contains("防具") ? 9000 : 6000);
            reqRank = "C"; giveItem = clickedItem.clone();
        } else if (itemName.contains("ダイヤ")) {
            price = itemName.contains("斧") ? 20000 : (itemName.contains("防具") ? 24000 : 16000);
            requiredStones = 2; reqRank = "B"; giveItem = clickedItem.clone();
        } else if (itemName.contains("ネザライト")) {
            price = itemName.contains("斧") ? 38000 : (itemName.contains("防具") ? 45000 : 32000);
            requiredStones = 4; reqRank = "A"; giveItem = clickedItem.clone();
        }

        if (price > 0 && giveItem != null) {
            if (requiredStones > 0 && countMagicStones(player) < requiredStones) {
                player.sendMessage(Component.text("魔石が足りません！(必要: 魔石 ×" + requiredStones + ")", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            if (getRankValue(data.getRank()) < getRankValue(reqRank)) {
                player.sendMessage(Component.text("冒険者ランクが足りません！(必要: " + reqRank + ")", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            if (data.getEmeralds() < price) {
                player.sendMessage(Component.text("エメラルドが足りません！", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }

            data.removeEmeralds(price);
            if (requiredStones > 0) removeMagicStones(player, requiredStones);

            if (itemName.contains("防具")) {
                String pfx = clickedItem.getType().name().split("_")[0];
                int equippedCount = equipOrGiveArmor(
                        player,
                        decorateArmor(new ItemStack(Material.valueOf(pfx + "_HELMET")), reqRank),
                        decorateArmor(new ItemStack(Material.valueOf(pfx + "_CHESTPLATE")), reqRank),
                        decorateArmor(new ItemStack(Material.valueOf(pfx + "_LEGGINGS")), reqRank),
                        decorateArmor(new ItemStack(Material.valueOf(pfx + "_BOOTS")), reqRank));
                if (equippedCount > 0) {
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.0f);
                    player.sendMessage(Component.text(itemName + " を購入しました！（空き防具スロットへ自動装着）", NamedTextColor.GREEN));
                } else {
                    player.sendMessage(Component.text(itemName + " を購入しました！", NamedTextColor.GREEN));
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
                }
                return;
            } else if (itemName.equals("パン (5個)") || itemName.equals("矢 (16本)")
                    || itemName.equals("【占い】真実の巻物") || itemName.equals("【復活】不死鳥の羽")) {
                giveOrDrop(player, giveItem);
            } else {
                ItemMeta meta = giveItem.getItemMeta();
                meta.displayName(Component.text(itemName, itemName.contains("魔法") ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.WHITE));
                if (itemName.contains("魔法")) meta.lore(List.of(Component.text("右クリックで発動 (CT: 18秒)", NamedTextColor.GRAY)));
                else meta.lore(null);
                giveItem.setItemMeta(meta);
                giveOrDrop(player, giveItem);
            }
            player.sendMessage(Component.text(itemName + " を購入しました！", NamedTextColor.GREEN));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        }
    }

    private int equipOrGiveArmor(Player player, ItemStack helmet, ItemStack chest, ItemStack legs, ItemStack boots) {
        var inv = player.getInventory();
        int equipped = 0;
        List<ItemStack> overflow = new ArrayList<>();

        if (isAir(inv.getHelmet())) { inv.setHelmet(helmet); equipped++; } else overflow.add(helmet);
        if (isAir(inv.getChestplate())) { inv.setChestplate(chest); equipped++; } else overflow.add(chest);
        if (isAir(inv.getLeggings())) { inv.setLeggings(legs); equipped++; } else overflow.add(legs);
        if (isAir(inv.getBoots())) { inv.setBoots(boots); equipped++; } else overflow.add(boots);

        if (!overflow.isEmpty()) {
            giveOrDrop(player, overflow.toArray(new ItemStack[0]));
        }
        return equipped;
    }

    private boolean isAir(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    private ItemStack createPurchasedPotion(String name, PotionType type, String desc) {
        ItemStack item = new ItemStack(Material.POTION);
        if (item.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(type);
            pm.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
            pm.lore(List.of(Component.text(desc, NamedTextColor.GRAY)));
            item.setItemMeta(pm);
        }
        return item;
    }

    private void giveOrDrop(Player player, ItemStack... items) {
        for (ItemStack left : player.getInventory().addItem(items).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    private void handleSubShopClick(Player player, PlayerData data, ItemStack clicked, String itemName) {
        int price;
        ItemStack give;
        if (itemName.equals("回復ポーション")) {
            price = 1200;
            give = createPurchasedPotion("回復ポーション", PotionType.STRONG_HEALING, "飲むと即座に体力を回復する");
        } else if (itemName.equals("俊足ポーション")) {
            price = 1200;
            give = createPurchasedPotion("俊足ポーション", PotionType.STRONG_SWIFTNESS, "飲むと移動速度が大幅に上がる");
        } else if (itemName.equals("エンダーパール (2個)")) {
            price = 2000;
            give = new ItemStack(Material.ENDER_PEARL, 2);
        } else if (itemName.equals("冒険者の盾")) {
            price = 1800;
            give = new ItemStack(Material.SHIELD);
        } else if (itemName.equals("金のリンゴ")) {
            price = 2500;
            give = new ItemStack(Material.GOLDEN_APPLE);
        } else if (ItemKeyUtil.hasId(clicked, ItemKeyUtil.FLARE_ITEM)) {
            price = 3000;
            give = ArtifactManager.createFlare();
        } else if (ItemKeyUtil.hasId(clicked, ItemKeyUtil.BLOOD_COMPASS)) {
            price = 4000;
            give = ArtifactManager.createBloodCompass();
        } else if (ItemKeyUtil.hasId(clicked, ItemKeyUtil.GUARD_CHARM)) {
            price = 6000;
            give = ArtifactManager.createGuardCharm();
        } else if (ItemKeyUtil.hasId(clicked, ItemKeyUtil.MEDIUM_INCENSE)) {
            price = 5000;
            give = ArtifactManager.createMediumIncense();
        } else {
            return;
        }

        if (data.getEmeralds() < price) {
            player.sendMessage(Component.text("エメラルドが足りません！(必要: " + price + "E)", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        data.removeEmeralds(price);
        giveOrDrop(player, give);
        player.sendMessage(Component.text(itemName + " を購入しました！", NamedTextColor.GREEN));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
    }
}
