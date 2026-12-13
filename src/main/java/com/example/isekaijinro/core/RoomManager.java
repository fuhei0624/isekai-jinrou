package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public class RoomManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final GameManager gameManager;

    public RoomManager(IsekaiJinroPlugin plugin, PlayerManager playerManager, GameManager gameManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onSignClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null || !(block.getState() instanceof Sign sign)) return;

        Component firstLine = sign.getSide(Side.FRONT).line(0);
        String line1 = PlainTextComponentSerializer.plainText().serialize(firstLine);

        if (line1.contains("[個室]")) {
            if (gameManager.getCurrentState() != GameState.WAITING) {
                player.sendMessage(Component.text("ゲーム進行中は帰還先を変更できません！", NamedTextColor.RED));
                return;
            }

            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data == null) {
                playerManager.addPlayer(player);
                data = playerManager.getPlayerData(player.getUniqueId());
            }

            Location roomLoc = block.getLocation().clone().add(0.5, 0, 2.5);
            data.setRoomLocation(roomLoc);

            String displayName = data.getNickname() != null ? data.getNickname() : player.getName();
            sign.getSide(Side.FRONT).line(1, Component.text(displayName + " の部屋", NamedTextColor.BLUE));
            sign.update();

            player.sendMessage(Component.text("帰還先をこの場所に登録しました！", NamedTextColor.GREEN));
        }
    }

    /**
     * ギルド広場（または個室登録済みならその場所）へ帰還する。
     * クエスト進行中の途中離脱にも対応。
     */
    public void teleportToRoom(Player player) {
        teleportToLobby(player, false);
    }

    public void teleportToLobby(Player player, boolean bypassCooldown) {
        if (gameManager.getCurrentState() == GameState.WAITING) {
            Location waitDest = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;
            if (waitDest == null) waitDest = player.getWorld().getSpawnLocation();
            player.teleport(waitDest);
            player.sendMessage(Component.text("天空の待機ロビーへ帰還しました。", NamedTextColor.AQUA));
            return;
        }
        if (!bypassCooldown && gameManager.getCurrentState() == GameState.RAID) {
            player.sendMessage(Component.text("⚔ 魔王レイド決戦中は帰還できません！", NamedTextColor.RED));
            return;
        }
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) {
            playerManager.addPlayer(player);
            data = playerManager.getPlayerData(player.getUniqueId());
        }

        if (!bypassCooldown) {
            long now = System.currentTimeMillis();
            long elapsed = now - data.getLastLobbyReturnTime();
            if (elapsed < 10_000L) {
                long left = (10_000L - elapsed) / 1000 + 1;
                player.sendMessage(Component.text("帰還クールダウン中です... あと " + left + "秒", NamedTextColor.RED));
                return;
            }
            data.setLastLobbyReturnTime(now);
        }

        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().removeActiveQuest(player);
        }

        Location dest = data.getRoomLocation();
        if (dest == null && plugin.getArenaBuilder() != null) {
            dest = plugin.getArenaBuilder().getLobbySpawn();
        }
        if (dest == null) {
            dest = player.getWorld().getSpawnLocation();
        }

        player.teleport(dest);
        player.sendMessage(Component.text("ギルド広場に帰還しました。", NamedTextColor.AQUA));
    }
}
