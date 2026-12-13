package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 視聴者参加型で必須となる「リログ復帰」および「途中参加者の自動観戦化」「切断猶予60秒タイマー」を管理。
 */
public class PlayerSessionListener implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final Map<UUID, BukkitTask> disconnectGraceTasks = new HashMap<>();

    public PlayerSessionListener(IsekaiJinroPlugin plugin, GameManager gameManager, PlayerManager playerManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        playerManager.addPlayer(player);
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());

        BukkitTask grace = disconnectGraceTasks.remove(player.getUniqueId());
        if (grace != null) grace.cancel();

        GameState state = gameManager.getCurrentState();
        Location lobby = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getLobbySpawn() : null;

        if (state == GameState.WAITING) {
            player.setGameMode(GameMode.SURVIVAL);
            if (lobby != null) player.teleport(lobby);
            player.sendMessage(Component.text("⚔ 異世界冒険者×人狼 サーバーへようこそ！", NamedTextColor.AQUA));
            return;
        }

        // 試合進行中に復帰 / 参加
        gameManager.syncBossBarForPlayer(player);
        if (pd != null && pd.isParticipating() && pd.isAlive()) {
            player.setGameMode(GameMode.SURVIVAL);
            ensureHasItem(player, ItemKeyUtil.SIGNAL_COMPASS, CommunicationManager.createSignalItem(), 8);
            player.sendMessage(Component.text("🔄 試合に復帰しました！（現在の役職: " + pd.getRole().getDisplayName() + "）", NamedTextColor.GREEN));
        } else {
            player.setGameMode(GameMode.SPECTATOR);
            ensureHasItem(player, ItemKeyUtil.SPECTATOR_COMPASS, SpectatorCompassManager.createSpectatorCompass(), 0);
            if (lobby != null) player.teleport(lobby);
            player.sendMessage(Component.text("👁 試合進行中のため観戦モードです。", NamedTextColor.GRAY)
                    .append(Component.text(" [👁 生存者へワープ (/spectate)]", NamedTextColor.AQUA)
                            .clickEvent(ClickEvent.runCommand("/spectate"))));
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.isOp()) return;
        if (plugin.getQuestManager() != null
                && plugin.getQuestManager().getGimmickEngine().isMineableQuestBlock(player, event.getBlock())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!event.getPlayer().isOp()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().removeActiveQuest(player);
        }

        if (gameManager.getCurrentState() == GameState.WAITING) return;
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        if (pd == null || !pd.isParticipating() || !pd.isAlive()) return;

        // 60秒間の切断復帰猶予
        UUID uuid = player.getUniqueId();
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                disconnectGraceTasks.remove(uuid);
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline()) {
                    if (gameManager.getCurrentState() != GameState.WAITING && pd.isAlive()) {
                        pd.setAlive(false);
                        String name = pd.getNickname() != null ? pd.getNickname() : player.getName();
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.sendMessage(Component.text("⚠ " + name + " は切断のまま戻らなかったため脱落扱いとなりました。", NamedTextColor.GRAY));
                        }
                        gameManager.checkWinCondition();
                    }
                }
            }
        }.runTaskLater(plugin, 20L * 60L);
        disconnectGraceTasks.put(uuid, task);
    }

    private void ensureHasItem(Player player, String keyId, ItemStack fallback, int preferredSlot) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (ItemKeyUtil.hasId(item, keyId)) return;
        }
        ItemStack existing = player.getInventory().getItem(preferredSlot);
        if (existing == null || existing.getType().isAir()) {
            player.getInventory().setItem(preferredSlot, fallback);
        } else {
            player.getInventory().addItem(fallback);
        }
    }

    public void cleanup() {
        for (BukkitTask t : disconnectGraceTasks.values()) t.cancel();
        disconnectGraceTasks.clear();
    }
}
