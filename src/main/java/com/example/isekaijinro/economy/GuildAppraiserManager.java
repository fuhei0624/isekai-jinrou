package com.example.isekaijinro.economy;

import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestRegistry;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * ギルド鑑定士：
 * 1) クエストやMOBから手に入る「未鑑定の秘宝（銅/銀/金）」をガチャ鑑定！
 * 2) バニラ素材の換金買取
 * 3) 大切な専用アイテム・装備・依頼書等の誤売却を完全防止
 */
public class GuildAppraiserManager implements Listener {
    private final PlayerManager playerManager;
    private final GameManager gameManager;

    public GuildAppraiserManager(PlayerManager playerManager, GameManager gameManager) {
        this.playerManager = playerManager;
        this.gameManager = gameManager;
    }

    public static ItemStack createUnidentifiedLoot(String tier) {
        Material mat;
        String name;
        NamedTextColor color;
        String keyId;
        switch (tier.toUpperCase()) {
            case "GOLD" -> {
                mat = Material.NETHER_STAR;
                name = "✨ 未鑑定の古代秘宝（金）";
                color = NamedTextColor.GOLD;
                keyId = ItemKeyUtil.UNIDENTIFIED_GOLD;
            }
            case "SILVER" -> {
                mat = Material.ECHO_SHARD;
                name = "💎 未鑑定の魔物秘宝（銀）";
                color = NamedTextColor.AQUA;
                keyId = ItemKeyUtil.UNIDENTIFIED_SILVER;
            }
            default -> {
                mat = Material.RAW_GOLD;
                name = "📦 未鑑定の魔物素材（銅）";
                color = NamedTextColor.YELLOW;
                keyId = ItemKeyUtil.UNIDENTIFIED_BRONZE;
            }
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(List.of(
                    Component.text("ギルド鑑定士に渡すと中身を鑑定できる！", NamedTextColor.GRAY),
                    Component.text("スニーク+右クリックで所持中の秘宝を一括鑑定！", NamedTextColor.YELLOW),
                    Component.text("エメラルド・魔石・特殊品・伝説武器のチャンス！", NamedTextColor.LIGHT_PURPLE)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, keyId);
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Villager villager) || villager.customName() == null) return;

        String name = PlainTextComponentSerializer.plainText().serialize(villager.customName());
        if (!name.equals("ギルド鑑定士")) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (gameManager != null && gameManager.getCurrentState() == GameState.WAITING && !player.isOp()) {
            player.sendMessage(Component.text("⏳ 試合開始までお待ちください。", NamedTextColor.YELLOW));
            return;
        }
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) {
            playerManager.addPlayer(player);
            data = playerManager.getPlayerData(player.getUniqueId());
        }

        // スニーク+右クリック: 所持中の未鑑定秘宝を一括鑑定
        if (player.isSneaking()) {
            appraiseAllUnidentifiedLoot(player, data);
            return;
        }

        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType() == Material.AIR) {
            player.sendMessage(Component.text("ギルド鑑定士: 「売りたい素材や『未鑑定の秘宝』を右手に持って話しかけてください！（スニーク+右で秘宝を一括鑑定）」", NamedTextColor.GRAY));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // 1. 未鑑定秘宝のガチャ鑑定
        if (ItemKeyUtil.isUnidentifiedLoot(item)) {
            appraiseLootGacha(player, data, item);
            return;
        }

        // 2. 保護対象アイテムおよび装備・戦闘消耗品（武器/防具/盾/ポーション/食料等）は誤売却を完全防止
        if (ItemKeyUtil.isProtectedItem(item) || isCombatOrUtilityGear(item.getType())) {
            player.sendMessage(Component.text("ギルド鑑定士: 「その大切な装備や消耗品は買い取れません！」", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // 3. 通常の余剰素材売却
        if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
            String displayName = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
            QuestRegistry.QuestData dq = QuestRegistry.getDeliveryQuestByItemName(displayName);
            if (dq != null) {
                int perUnit = Math.max(10, (dq.rewardEmeralds / dq.requiredAmount) / 2);
                int total = perUnit * item.getAmount();
                data.addEmeralds(total);
                player.getInventory().setItemInMainHand(null);
                player.sendMessage(Component.text("ギルド鑑定士: 「" + displayName + " を計 " + total + "E で買い取りました！」", NamedTextColor.AQUA));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1.0f, 1.0f);
                return;
            }
        }

        int amount = item.getAmount();
        int price = switch (item.getType()) {
            case NETHER_STAR -> 5000;
            case DRAGON_BREATH -> 4000;
            case ENCHANTED_GOLDEN_APPLE -> 6000;
            case DIAMOND -> 1200;
            case NETHERITE_INGOT -> 3000;
            case TOTEM_OF_UNDYING -> 3500;
            case GHAST_TEAR -> 800;
            case ECHO_SHARD -> 600;
            case MAGMA_CREAM, BLAZE_ROD -> 400;
            case PHANTOM_MEMBRANE, GOLD_INGOT -> 250;
            case IRON_INGOT -> 150;
            case SLIME_BALL, SPIDER_EYE, GUNPOWDER -> 80;
            case ROTTEN_FLESH, BONE, STRING, LEATHER -> 40;
            default -> 15;
        };

        int totalEarned = price * amount;
        data.addEmeralds(totalEarned);
        player.getInventory().setItemInMainHand(null);
        player.sendMessage(Component.text("ギルド鑑定士: 「素材 " + amount + "個 を計 " + totalEarned + "E で買い取りました！」", NamedTextColor.AQUA));
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1.0f, 1.0f);
    }

    private boolean isCombatOrUtilityGear(Material mat) {
        String n = mat.name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_PICKAXE")
                || n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")
                || mat == Material.BOW || mat == Material.CROSSBOW || mat == Material.TRIDENT
                || mat == Material.SHIELD || mat == Material.MACE
                || mat == Material.POTION || mat == Material.SPLASH_POTION || mat == Material.LINGERING_POTION
                || mat == Material.GOLDEN_APPLE || mat == Material.ENDER_PEARL
                || mat == Material.BREAD || mat == Material.ARROW || mat == Material.COMPASS;
    }

    private void giveOrDrop(Player player, ItemStack... items) {
        for (ItemStack left : player.getInventory().addItem(items).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    private static class RollResult {
        int emeralds = 0;
        int magicStones = 0;
        final List<ItemStack> items = new ArrayList<>();
        final List<String> legendaryNames = new ArrayList<>();
    }

    private String resolveDisplayName(ItemStack item) {
        if (item != null && item.hasItemMeta() && item.getItemMeta().displayName() != null) {
            return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
        }
        return item != null ? item.getType().name() : "";
    }

    private void rollSingleUnidentified(String id, Random rng, RollResult res, Player singlePlayerNotify) {
        int roll = rng.nextInt(100);
        if (ItemKeyUtil.UNIDENTIFIED_GOLD.equals(id)) {
            if (roll < 18) {
                ItemStack leg = LegendaryWeaponManager.createRandomLegendary();
                res.items.add(leg);
                res.legendaryNames.add(resolveDisplayName(leg));
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("🌟 【大当たり！】古代秘宝から伝説武器を引き当てた！！", NamedTextColor.GOLD));
                }
            } else if (roll < 50) {
                res.items.add(ArtifactManager.getRandomArtifact());
                res.magicStones += 2;
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("✨ 【鑑定成功】特殊アイテム ＋ 魔石×2 を獲得！", NamedTextColor.LIGHT_PURPLE));
                }
            } else {
                int eme = 4000 + rng.nextInt(4001);
                res.emeralds += eme;
                res.magicStones += 2;
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("💰 【鑑定成功】" + eme + "E ＋ 魔石×2 を獲得！", NamedTextColor.AQUA));
                }
            }
            return;
        }

        if (ItemKeyUtil.UNIDENTIFIED_SILVER.equals(id)) {
            if (roll < 6) {
                ItemStack leg = LegendaryWeaponManager.createRandomLegendary();
                res.items.add(leg);
                res.legendaryNames.add(resolveDisplayName(leg));
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("🌟 【超幸運！】銀の秘宝から伝説武器を引き当てた！！", NamedTextColor.GOLD));
                }
            } else if (roll < 35) {
                res.items.add(ArtifactManager.getRandomArtifact());
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("✨ 【鑑定成功】特殊アイテムを獲得！", NamedTextColor.LIGHT_PURPLE));
                }
            } else if (roll < 70) {
                int eme = 1800 + rng.nextInt(1701);
                res.emeralds += eme;
                res.magicStones += 1;
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("💎 【鑑定成功】" + eme + "E ＋ 魔石×1 を獲得！", NamedTextColor.AQUA));
                }
            } else {
                res.emeralds += 2500;
                res.items.add(new ItemStack(Material.ENDER_PEARL, 2));
                if (singlePlayerNotify != null) {
                    singlePlayerNotify.sendMessage(Component.text("💎 【鑑定成功】2500E ＋ エンダーパール×2 を獲得！", NamedTextColor.GREEN));
                }
            }
            return;
        }

        // BRONZE
        if (roll < 6) {
            res.magicStones += 1;
            res.emeralds += 400;
            if (singlePlayerNotify != null) {
                singlePlayerNotify.sendMessage(Component.text("📦 【鑑定成功・大当たり】400E ＋ 魔石×1 を獲得！", NamedTextColor.LIGHT_PURPLE));
            }
        } else if (roll < 30) {
            ItemStack pot = new ItemStack(Material.POTION);
            if (pot.getItemMeta() instanceof PotionMeta pm) {
                pm.setBasePotionType(PotionType.STRONG_HEALING);
                pm.displayName(Component.text("回復ポーション", NamedTextColor.LIGHT_PURPLE));
                pot.setItemMeta(pm);
            }
            res.items.add(pot);
            res.emeralds += 400;
            if (singlePlayerNotify != null) {
                singlePlayerNotify.sendMessage(Component.text("📦 【鑑定成功】400E ＋ 回復ポーションを獲得！", NamedTextColor.GREEN));
            }
        } else if (roll < 45) {
            ItemStack pot = new ItemStack(Material.POTION);
            if (pot.getItemMeta() instanceof PotionMeta pm) {
                pm.setBasePotionType(PotionType.STRONG_SWIFTNESS);
                pm.displayName(Component.text("俊足ポーション", NamedTextColor.LIGHT_PURPLE));
                pot.setItemMeta(pm);
            }
            res.items.add(pot);
            res.emeralds += 400;
            if (singlePlayerNotify != null) {
                singlePlayerNotify.sendMessage(Component.text("📦 【鑑定成功】400E ＋ 俊足ポーションを獲得！", NamedTextColor.AQUA));
            }
        } else if (roll < 56) {
            res.items.add(ArtifactManager.createFlare());
            if (singlePlayerNotify != null) {
                singlePlayerNotify.sendMessage(Component.text("📦 【鑑定成功】🔦 発光フレアを獲得！", NamedTextColor.YELLOW));
            }
        } else {
            int eme = 500 + rng.nextInt(501);
            res.emeralds += eme;
            if (singlePlayerNotify != null) {
                singlePlayerNotify.sendMessage(Component.text("📦 【鑑定成功】" + eme + "E を獲得！", NamedTextColor.AQUA));
            }
        }
    }

    private void grantRollResult(Player player, PlayerData data, RollResult res) {
        if (res.emeralds > 0) data.addEmeralds(res.emeralds);
        int stonesLeft = res.magicStones;
        while (stonesLeft > 0) {
            int batch = Math.min(64, stonesLeft);
            giveOrDrop(player, ShopManager.createMagicStone(batch));
            stonesLeft -= batch;
        }
        if (!res.items.isEmpty()) {
            giveOrDrop(player, res.items.toArray(new ItemStack[0]));
        }
        if (!res.legendaryNames.isEmpty()) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
        }
    }

    private void appraiseLootGacha(Player player, PlayerData data, ItemStack item) {
        String id = ItemKeyUtil.getId(item);
        item.setAmount(item.getAmount() - 1);

        RollResult res = new RollResult();
        rollSingleUnidentified(id, new Random(), res, player);
        villagerBurst(player);
        grantRollResult(player, data, res);
    }

    private void appraiseAllUnidentifiedLoot(Player player, PlayerData data) {
        var inv = player.getInventory();
        int totalCount = 0;
        List<String> lootIds = new ArrayList<>();

        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (ItemKeyUtil.isUnidentifiedLoot(st)) {
                String id = ItemKeyUtil.getId(st);
                int amt = st.getAmount();
                for (int k = 0; k < amt; k++) lootIds.add(id);
                totalCount += amt;
                inv.setItem(i, null);
            }
        }
        ItemStack off = inv.getItemInOffHand();
        if (ItemKeyUtil.isUnidentifiedLoot(off)) {
            String id = ItemKeyUtil.getId(off);
            int amt = off.getAmount();
            for (int k = 0; k < amt; k++) lootIds.add(id);
            totalCount += amt;
            inv.setItemInOffHand(null);
        }

        if (totalCount == 0) {
            player.sendMessage(Component.text("ギルド鑑定士: 「インベントリに『未鑑定の秘宝』がありません！（通常右クリックで手に持った素材の売却ができます）」", NamedTextColor.GRAY));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        RollResult res = new RollResult();
        Random rng = new Random();
        for (String id : lootIds) {
            rollSingleUnidentified(id, rng, res, null);
        }

        villagerBurst(player);
        grantRollResult(player, data, res);

        player.sendMessage(Component.text("🔮 【一括鑑定完了】秘宝 " + totalCount + "個 を鑑定しました！", NamedTextColor.GOLD));
        if (res.emeralds > 0 || res.magicStones > 0) {
            player.sendMessage(Component.text("  💰 獲得合計: " + res.emeralds + "E"
                    + (res.magicStones > 0 ? " ＋ 魔石×" + res.magicStones : ""), NamedTextColor.AQUA));
        }
        if (!res.items.isEmpty()) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (ItemStack it : res.items) {
                counts.merge(resolveDisplayName(it), it.getAmount(), Integer::sum);
            }
            StringBuilder sb = new StringBuilder("  🎁 獲得アイテム: ");
            boolean first = true;
            for (var e : counts.entrySet()) {
                if (!first) sb.append(", ");
                sb.append(e.getKey());
                if (e.getValue() > 1) sb.append("×").append(e.getValue());
                first = false;
            }
            player.sendMessage(Component.text(sb.toString(), NamedTextColor.LIGHT_PURPLE));
        }
        if (!res.legendaryNames.isEmpty()) {
            player.sendMessage(Component.text("🌟 【伝説排出！】" + String.join(" / ", res.legendaryNames), NamedTextColor.GOLD));
        }
    }

    private void villagerBurst(Player player) {
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1.0f, 1.2f);
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1.2, 0), 20, 0.5, 0.5, 0.5, 0);
    }
}
