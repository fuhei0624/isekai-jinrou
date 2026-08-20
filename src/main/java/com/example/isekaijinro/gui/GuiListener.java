package com.example.isekaijinro.gui;

import com.example.isekaijinro.core.GameManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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
        if (event.getView().title().equals(HostConfigGUI.GUI_TITLE)) {
            event.setCancelled(true);

            if (!(event.getWhoClicked() instanceof Player player)) return;
            if (event.getCurrentItem() == null || event.getCurrentItem().getItemMeta() == null) return;

            Component displayName = event.getCurrentItem().getItemMeta().displayName();
            if (displayName == null) return;

            String itemName = PlainTextComponentSerializer.plainText().serialize(displayName);

            switch (itemName) {
                case "魔族の人数":
                    gameManager.cycleDemonCount();
                    HostConfigGUI.open(player, gameManager);
                    break;
                case "狂人の人数":
                    gameManager.cycleMadmanCount();
                    HostConfigGUI.open(player, gameManager);
                    break;
                case "ホムンクルス":
                    gameManager.cycleHomunculusChance();
                    HostConfigGUI.open(player, gameManager);
                    break;
                case "昼の基本時間":
                    gameManager.cycleDayDuration();
                    HostConfigGUI.open(player, gameManager);
                    break;
                case "夜の基本時間":
                    gameManager.cycleNightDuration();
                    HostConfigGUI.open(player, gameManager);
                    break;
                case "ゲーム開始":
                    player.closeInventory();
                    gameManager.startGame();
                    break;
            }
        }
    }
}
