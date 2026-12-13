package com.example.isekaijinro.comm;

import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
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

import java.util.*;

/**
 * 脱落者・途中観戦者向けの「観戦ワープコンパス」（大人数向けページング＆待機中観戦予約切替対応）。
 */
public class SpectatorCompassManager implements Listener {
    private final PlayerManager playerManager;
    private final Map<UUID, Integer> currentPages = new HashMap<>();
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

    public void handleSpectateCommand(Player player, GameManager gameManager) {
        if (gameManager.getCurrentState() == GameState.WAITING) {
            playerManager.addPlayer(player);
            PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
            boolean next = !pd.isSpectatorPreferred();
            pd.setSpectatorPreferred(next);
            if (next) {
                player.setGameMode(GameMode.SPECTATOR);
                player.getInventory().setItem(0, createSpectatorCompass());
                player.sendMessage(Component.text("👁 観戦専モードに切り替えました。（次の試合は観戦になります / 再度 /spectate で解除）", NamedTextColor.AQUA));
            } else {
                player.setGameMode(GameMode.SURVIVAL);
                for (int i = 0; i < player.getInventory().getSize(); i++) {
                    if (ItemKeyUtil.hasId(player.getInventory().getItem(i), ItemKeyUtil.SPECTATOR_COMPASS)) {
                        player.getInventory().setItem(i, null);
                    }
                }
                player.sendMessage(Component.text("⚔ 参加モードに切り替えました！（次の試合から参加します）", NamedTextColor.GREEN));
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.2f);
            return;
        }
        openMenu(player, 0);
    }

    public void openMenu(Player spectator) {
        openMenu(spectator, 0);
    }

    public void openMenu(Player spectator, int requestedPage) {
        List<Player> aliveTargets = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(spectator) || target.getGameMode() == GameMode.SPECTATOR) continue;
            PlayerData td = playerManager.getPlayerData(target.getUniqueId());
            if (td != null && td.isParticipating() && !td.isAlive()) continue;
            aliveTargets.add(target);
        }

        int perPage = 45;
        int totalPages = Math.max(1, (int) Math.ceil(aliveTargets.size() / (double) perPage));
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        currentPages.put(spectator.getUniqueId(), page);

        Inventory inv = Bukkit.createInventory(null, 54, Component.text(GUI_TITLE));
        int start = page * perPage;
        int end = Math.min(start + perPage, aliveTargets.size());

        int idx = 0;
        for (int i = start; i < end; i++) {
            Player target = aliveTargets.get(i);
            PlayerData td = playerManager.getPlayerData(target.getUniqueId());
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

        if (page > 0) {
            inv.setItem(45, makeNavItem(Material.ARROW, "◀ 前のページ", NamedTextColor.AQUA));
        }
        inv.setItem(49, makeNavItem(Material.PAPER, "ページ " + (page + 1) + " / " + totalPages + " (" + aliveTargets.size() + "人)", NamedTextColor.WHITE));
        if (page + 1 < totalPages) {
            inv.setItem(53, makeNavItem(Material.ARROW, "次のページ ▶", NamedTextColor.AQUA));
        }

        spectator.openInventory(inv);
    }

    private ItemStack makeNavItem(Material mat, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            item.setItemMeta(meta);
        }
        return item;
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
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK
                && event.getAction() != Action.LEFT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (ItemKeyUtil.hasId(player.getInventory().getItemInMainHand(), ItemKeyUtil.SPECTATOR_COMPASS)) {
            event.setCancelled(true);
            openMenu(player, 0);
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
        if (clicked == null || !clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;
        String itemName = PlainTextComponentSerializer.plainText().serialize(clicked.getItemMeta().displayName());

        int page = currentPages.getOrDefault(spectator.getUniqueId(), 0);
        if (itemName.equals("◀ 前のページ")) {
            openMenu(spectator, page - 1);
            return;
        }
        if (itemName.equals("次のページ ▶")) {
            openMenu(spectator, page + 1);
            return;
        }

        if (clicked.getType() != Material.PLAYER_HEAD || !(clicked.getItemMeta() instanceof SkullMeta sm)) return;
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
