package com.example.isekaijinro.gui;

import com.example.isekaijinro.core.GameManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

public class GuiListener implements Listener {
    private final GameManager gameManager;

    public GuiListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!event.getView().title().equals(HostConfigGUI.GUI_TITLE)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player) || !player.isOp()) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (event.getCurrentItem() == null || event.getCurrentItem().getItemMeta() == null) return;

        Component displayName = event.getCurrentItem().getItemMeta().displayName();
        if (displayName == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(displayName);
        int delta = event.isRightClick() ? -1 : 1;

        if (itemName.contains("役職人数バランス")) {
            gameManager.toggleAutoRoleBalance();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("魔族の人数")) {
            if (!gameManager.isAutoRoleBalance()) gameManager.adjustDemonCount(delta);
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("狂人の人数")) {
            if (!gameManager.isAutoRoleBalance()) gameManager.adjustMadmanCount(delta);
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("ホムンクルス")) {
            if (!gameManager.isAutoRoleBalance()) gameManager.cycleHomunculusChance();
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("昼の基本時間")) {
            gameManager.cycleDayDuration();
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("夜の基本時間")) {
            gameManager.cycleNightDuration();
            HostConfigGUI.open(player, gameManager);
        } else if (itemName.contains("ゲーム開始")) {
            player.closeInventory();
            gameManager.startGame();
        }
    }
}
