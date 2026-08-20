package com.example.isekaijinro.economy;

import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

public class MoneyTransferListener implements Listener {
    private final PlayerManager playerManager;
    private final int TRANSFER_AMOUNT = 1000;

    public MoneyTransferListener(PlayerManager playerManager) {
        this.playerManager = playerManager;
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;

        Player sender = event.getPlayer();
        if (!sender.isSneaking()) return;

        PlayerData senderData = playerManager.getPlayerData(sender.getUniqueId());
        PlayerData targetData = playerManager.getPlayerData(target.getUniqueId());

        if (senderData == null) {
            playerManager.addPlayer(sender);
            senderData = playerManager.getPlayerData(sender.getUniqueId());
        }
        if (targetData == null) {
            playerManager.addPlayer(target);
            targetData = playerManager.getPlayerData(target.getUniqueId());
        }

        if (senderData.getEmeralds() < TRANSFER_AMOUNT) {
            sender.sendMessage(Component.text("エメラルドが足りません！ (所持: " + senderData.getEmeralds() + "E)", NamedTextColor.RED));
            return;
        }

        senderData.removeEmeralds(TRANSFER_AMOUNT);
        targetData.addEmeralds(TRANSFER_AMOUNT);

        sender.playSound(sender.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);

        sender.sendMessage(Component.text(target.getName() + " に " + TRANSFER_AMOUNT + "E をこっそり渡しました。(残り: " + senderData.getEmeralds() + "E)", NamedTextColor.GREEN));
        target.sendMessage(Component.text(sender.getName() + " から " + TRANSFER_AMOUNT + "E をこっそり受け取りました！(所持: " + targetData.getEmeralds() + "E)", NamedTextColor.GOLD));
    }
}
