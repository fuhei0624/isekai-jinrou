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
import org.bukkit.event.player.PlayerInteractEvent;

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
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();

        if (block == null || !(block.getState() instanceof Sign sign)) return;

        Component firstLine = sign.getSide(Side.FRONT).line(0);
        String line1 = PlainTextComponentSerializer.plainText().serialize(firstLine);

        if (line1.contains("[個室]")) {
            if (gameManager.getCurrentState() != GameState.WAITING) {
                player.sendMessage(Component.text("ゲーム進行中は個室を変更できません！", NamedTextColor.RED));
                return;
            }

            PlayerData data = playerManager.getPlayerData(player.getUniqueId());
            if (data == null) {
                playerManager.addPlayer(player);
                data = playerManager.getPlayerData(player.getUniqueId());
            }

            Location roomLoc = block.getLocation().clone();
            roomLoc.add(0.5, 0, 2.5);
            data.setRoomLocation(roomLoc);

            String displayName = data.getNickname() != null ? data.getNickname() : player.getName();
            sign.getSide(Side.FRONT).line(1, Component.text(displayName + " の部屋", NamedTextColor.BLUE));
            sign.update();

            player.sendMessage(Component.text("あなたの個室をこの場所に登録しました！", NamedTextColor.GREEN));
        }
    }

    public void teleportToRoom(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());

        if (data == null || data.getRoomLocation() == null) {
            player.sendMessage(Component.text("個室が登録されていません！[個室]と書いた看板をクリックして登録してください。", NamedTextColor.RED));
            return;
        }

        plugin.getQuestManager().removeActiveQuest(player);

        if (gameManager.getTimeManager() != null && gameManager.getTimeManager().isPenaltyTime()) {
            int currentEmeralds = data.getEmeralds();
            int penalty = (int) (currentEmeralds * 0.2);

            if (penalty > 0) {
                data.removeEmeralds(penalty);
                player.sendMessage(Component.text("【警告】罰金タイム中に帰還したため、" + penalty + "E をシステムに没収されました！", NamedTextColor.RED));
            }
        }

        player.teleport(data.getRoomLocation());
        player.sendMessage(Component.text("個室に帰還しました。", NamedTextColor.AQUA));
    }
}
