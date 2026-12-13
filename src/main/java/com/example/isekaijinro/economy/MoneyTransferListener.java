package com.example.isekaijinro.economy;

import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class MoneyTransferListener implements Listener {
    private final PlayerManager playerManager;
    private final GameManager gameManager;
    private static final int TRANSFER_AMOUNT = 1000;

    public MoneyTransferListener(PlayerManager playerManager, GameManager gameManager) {
        this.playerManager = playerManager;
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;
        if (gameManager != null && gameManager.getCurrentState() == GameState.WAITING) return;

        Player sender = event.getPlayer();
        if (!sender.isSneaking()) return;
        if (sender.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.SPECTATOR) return;

        // 占い巻物・合図コンパス・魔導書等との競合を防ぐため、素手時のみ送金を発動
        ItemStack held = sender.getInventory().getItemInMainHand();
        if (held.getType() != Material.AIR) return;

        PlayerData senderData = playerManager.getPlayerData(sender.getUniqueId());
        PlayerData targetData = playerManager.getPlayerData(target.getUniqueId());
        if (senderData == null || targetData == null || !senderData.isAlive() || !targetData.isAlive()) return;

        if (senderData.getEmeralds() < TRANSFER_AMOUNT) {
            sender.sendMessage(Component.text("エメラルドが足りません！ (所持: " + senderData.getEmeralds() + "E)", NamedTextColor.RED));
            return;
        }

        senderData.removeEmeralds(TRANSFER_AMOUNT);
        targetData.receiveTransferEmeralds(TRANSFER_AMOUNT);

        sender.playSound(sender.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);

        String targetName = targetData.getNickname() != null ? targetData.getNickname() : target.getName();
        String senderName = senderData.getNickname() != null ? senderData.getNickname() : sender.getName();

        sender.sendMessage(Component.text(targetName + " に " + TRANSFER_AMOUNT + "E をこっそり渡しました。(残り: " + senderData.getEmeralds() + "E)", NamedTextColor.GREEN));
        target.sendMessage(Component.text(senderName + " から " + TRANSFER_AMOUNT + "E をこっそり受け取りました！(所持: " + targetData.getEmeralds() + "E)", NamedTextColor.GOLD));
    }
}
