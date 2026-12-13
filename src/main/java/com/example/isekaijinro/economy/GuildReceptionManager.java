package com.example.isekaijinro.economy;

import com.example.isekaijinro.IsekaiJinroPlugin;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * ギルド係員NPC：右クリックで「54枠クエスト掲示板GUI（クエスト受注・ランク昇格・出撃台帳）」を開く。
 */
public class GuildReceptionManager implements Listener {
    private final IsekaiJinroPlugin plugin;

    public GuildReceptionManager(IsekaiJinroPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Villager villager) || villager.customName() == null) return;

        String npcName = PlainTextComponentSerializer.plainText().serialize(villager.customName());
        if (!npcName.equals("ギルド係員")) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        if (plugin.getQuestBoardGUI() != null) {
            plugin.getQuestBoardGUI().open(player);
        }
    }
}
