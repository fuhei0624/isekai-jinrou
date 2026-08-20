package com.example.isekaijinro.economy;

import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class GuildReceptionManager implements Listener {
    private final PlayerManager playerManager;
    private final QuestManager questManager;

    public GuildReceptionManager(PlayerManager playerManager, QuestManager questManager) {
        this.playerManager = playerManager;
        this.questManager = questManager;
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Villager villager) || villager.customName() == null) return;

        String npcName = PlainTextComponentSerializer.plainText().serialize(villager.customName());
        if (!npcName.equals("ギルド係員")) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();

        // 依頼書を持っている → クエスト受注処理
        if (questManager.isQuestPaper(held)) {
            questManager.acceptQuestAtReception(player, held);
            return;
        }

        // 依頼書なし → 従来のランクアップ処理
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        if (data.getRank().equals("A")) {
            player.sendMessage(Component.text("ギルド係員: 「あなたはすでに最高ランクの冒険者です！」", NamedTextColor.YELLOW));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }

        if (data.getContributionPoints() >= data.getTargetPoints()) {
            data.promoteRank();
            player.sendMessage(Component.text("🎉 ギルド係員: 「おめでとうございます！冒険者ランクが【" + data.getRank() + "】に昇格しました！」", NamedTextColor.GOLD));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        } else {
            player.sendMessage(Component.text("ギルド係員: 「貢献度ポイントが足りませんね。クエストをこなしてきてください！（現在: " + data.getContributionPoints() + " / 必要: " + data.getTargetPoints() + " pt）」", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
    }
}
