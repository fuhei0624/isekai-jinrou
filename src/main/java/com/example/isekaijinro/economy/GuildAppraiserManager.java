package com.example.isekaijinro.economy;

import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestRegistry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class GuildAppraiserManager implements Listener {
    private final PlayerManager playerManager;

    public GuildAppraiserManager(PlayerManager playerManager) {
        this.playerManager = playerManager;
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;

        if (event.getRightClicked() instanceof Villager villager && villager.customName() != null) {
            String name = PlainTextComponentSerializer.plainText().serialize(villager.customName());

            if (name.equals("ギルド鑑定士")) {
                event.setCancelled(true);
                Player player = event.getPlayer();
                PlayerData data = playerManager.getPlayerData(player.getUniqueId());
                if (data == null) return;

                ItemStack item = player.getInventory().getItemInMainHand();

                if (item == null || item.getType() == Material.AIR) {
                    player.sendMessage(Component.text("ギルド鑑定士: 「売りたいアイテムを右手に持って話しかけてください！」", NamedTextColor.GRAY));
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                    return;
                }

                // ── 納品アイテムの余剰売却（1個あたり納品報酬の半額） ──
                if (item.hasItemMeta() && item.getItemMeta().hasDisplayName()) {
                    String displayName = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
                    QuestRegistry.QuestData dq = QuestRegistry.getDeliveryQuestByItemName(displayName);
                    if (dq != null) {
                        int perUnit = Math.max(10, (dq.rewardEmeralds / dq.requiredAmount) / 2);
                        int total = perUnit * item.getAmount();
                        data.addEmeralds(total);
                        player.getInventory().setItemInMainHand(null);
                        player.sendMessage(Component.text("ギルド鑑定士: 「" + displayName + " " + item.getAmount() + "個を計 " + total + "E で買い取りました！」", NamedTextColor.AQUA));
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1.0f, 1.0f);
                        return;
                    }
                }

                int amount = item.getAmount();
                int price = 10;

                switch (item.getType()) {
                    case NETHER_STAR: price = 50000; break;
                    case DRAGON_BREATH: price = 40000; break;
                    case ENCHANTED_GOLDEN_APPLE: price = 60000; break;
                    case DIAMOND: price = 5000; break;
                    case NETHERITE_INGOT: price = 10000; break;
                    case TOTEM_OF_UNDYING: price = 15000; break;
                    case BOOK: price = 3000; break;
                    case GHAST_TEAR: price = 2000; break;
                    case ECHO_SHARD: price = 1500; break;
                    case MAGMA_CREAM: price = 800; break;
                    case PHANTOM_MEMBRANE: price = 500; break;
                    case BLAZE_ROD: price = 800; break;
                    case GOLD_INGOT: price = 500; break;
                    case IRON_INGOT: price = 300; break;
                    case SLIME_BALL: price = 150; break;
                    case SPIDER_EYE: price = 100; break;
                    case ROTTEN_FLESH: price = 50; break;
                    case BONE: price = 50; break;
                    case STRING: price = 50; break;
                    case GUNPOWDER: price = 100; break;
                    case LEATHER: price = 80; break;
                    case WHEAT: case SWEET_BERRIES: case KELP: case SUGAR_CANE: price = 30; break;
                    default:
                        price = 10;
                        break;
                }

                int totalEarned = price * amount;
                data.addEmeralds(totalEarned);

                player.getInventory().setItemInMainHand(null);

                player.sendMessage(Component.text("ギルド鑑定士: 「そのアイテム(" + amount + "個)、たしかに買い取りました！ 計 " + totalEarned + "E です。」", NamedTextColor.AQUA));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1.0f, 1.0f);
            }
        }
    }
}
