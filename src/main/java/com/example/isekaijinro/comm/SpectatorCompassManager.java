package com.example.isekaijinro.comm;

import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/**
 * 脱落者・途中観戦者向けの「観戦ワープコンパス」。
 * 右クリック（または /spectate）で生存プレイヤー一覧を開き、クリックした相手の視点へワープできる。
 */
public class SpectatorCompassManager implements Listener {
    private final PlayerManager playerManager;
    public static final String GUI_TITLE = "👁 観戦ワープ先を選択";

    public SpectatorCompassManager(PlayerManager playerManager) {
        this.playerManager = playerManager;
    }

    public static ItemStack createSpectatorCompass() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("👁 観戦ワープコンパス", NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリックで生存プレイヤー一覧を開く", NamedTextColor.YELLOW),
                    Component.text("クリックしたプレイヤーのもとへ即座に移動", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.SPECTATOR_COMPASS);
    }

    public void openMenu(Player spectator) {
        Inventory inv = Bukkit.createInventory(null, 54, Component.text(GUI_TITLE));
        int idx = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(spectator) || target.getGameMode() == GameMode.SPECTATOR) continue;
            PlayerData td = playerManager.getPlayerData(target.getUniqueId());
            if (td != null && td.isParticipating() && !td.isAlive()) continue;
            if (idx >= 54) break;

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                meta.setOwningPlayer(target);
                String name = (td != null && td.getNickname() != null) ? td.getNickname() : target.getName();
                String rank = td != null ? td.getRank() : "E";
                meta.displayName(Component.text(name, NamedTextColor.YELLOW));
                meta.lore(List.of(
                        Component.text("体力: " + String.format("%.1f", target.getHealth()) + "  |  ランク: " + rank, NamedTextColor.GREEN),
                        Component.text("クリックしてワープ", NamedTextColor.AQUA)
                ));
                head.setItemMeta(meta);
            }
            inv.setItem(idx++, head);
        }
        spectator.openInventory(inv);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (ItemKeyUtil.hasId(event.getItemDrop().getItemStack(), ItemKeyUtil.SPECTATOR_COMPASS)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (ItemKeyUtil.hasId(player.getInventory().getItemInMainHand(), ItemKeyUtil.SPECTATOR_COMPASS)) {
            event.setCancelled(true);
            openMenu(player);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!title.equals(GUI_TITLE)) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!(event.getWhoClicked() instanceof Player spectator)) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() != Material.PLAYER_HEAD || !(clicked.getItemMeta() instanceof SkullMeta sm)) return;
        if (sm.getOwningPlayer() == null) return;

        Player target = Bukkit.getPlayer(sm.getOwningPlayer().getUniqueId());
        if (target == null || !target.isOnline()) {
            spectator.sendMessage(Component.text("対象はオフラインです。", NamedTextColor.GRAY));
            return;
        }
        spectator.closeInventory();
        spectator.teleport(target.getLocation());
        spectator.playSound(spectator.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
    }
}
