package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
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

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 視聴者参加型で必須となる「リログ復帰」「途中参加者の確実な自動観戦化」「ロビー＆OPアイテム配布」「切断猶予60秒タイマー」を管理。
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
        Location waitingLoc = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;

        if (state == GameState.WAITING) {
            if (pd != null && pd.isSpectatorPreferred()) {
                applySpectatorWithRetry(player, false);
                if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(player);
                ensureHasItem(player, ItemKeyUtil.SPECTATOR_COMPASS, SpectatorCompassManager.createSpectatorCompass(), 1);
                if (waitingLoc != null) player.teleport(waitingLoc);
                player.sendMessage(Component.text("👁 観戦予約モード中です。手元の『参加者メニュー』から参加モードへ変更できます。", NamedTextColor.GRAY));
            } else {
                player.setGameMode(GameMode.ADVENTURE);
                player.setHealth(com.example.isekaijinro.util.AttributeUtil.getMaxHealth(player));
                player.setFoodLevel(20);
                if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(player);
                if (waitingLoc != null) player.teleport(waitingLoc);
                applyWaitingAdventureWithRetry(player);
                player.sendMessage(Component.text("⚔ 異世界冒険者×人狼 サーバーへようこそ！手元の『参加者メニュー』で名前変更やルール確認、アスレチックが楽しめます！", NamedTextColor.AQUA));
            }
            return;
        }

        // 試合進行中に復帰 / 途中参加
        gameManager.syncBossBarForPlayer(player);
        if (pd != null && pd.isParticipating() && pd.isAlive() && !pd.isSpectatorPreferred()) {
            player.setGameMode(GameMode.ADVENTURE);
            ensureHasItem(player, ItemKeyUtil.SIGNAL_COMPASS, CommunicationManager.createSignalItem(), 8);
            if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(player);
            player.sendMessage(Component.text("🔄 試合に復帰しました！（現在の役職: " + pd.getRole().getDisplayName() + "）", NamedTextColor.GREEN));
            return;
        }

        // 途中参加者・脱落者は確実にスペクテイター化（ログイン直後の上書き対策で2tick後にも再適用）
        if (pd != null) {
            pd.setParticipating(false);
            pd.setAlive(false);
        }
        player.getInventory().clear();
        player.setGameMode(GameMode.SPECTATOR);
        ensureHasItem(player, ItemKeyUtil.SPECTATOR_COMPASS, SpectatorCompassManager.createSpectatorCompass(), 0);
        if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(player);

        Location dest = lobby;
        if (state == GameState.RAID && plugin.getArenaBuilder() != null) {
            Location raidSpawn = plugin.getArenaBuilder().getArenaPlayerSpawn(ArenaType.DEMON_LORD_THRONE);
            if (raidSpawn != null) dest = raidSpawn;
        }
        if (dest != null) player.teleport(dest);

        player.showTitle(Title.title(
                Component.text("👁 観戦モード", NamedTextColor.AQUA),
                Component.text("試合進行中のため観戦中です（コンパスで移動）", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500))
        ));
        player.sendMessage(Component.text("👁 試合進行中のため観戦モードになりました。手元の『観戦ワープコンパス』で生存者のもとへ移動できます。", NamedTextColor.GRAY));

        applySpectatorWithRetry(player, true);
    }

    private void applySpectatorWithRetry(Player player, boolean onlyDuringActiveMatch) {
        UUID uuid = player.getUniqueId();
        new BukkitRunnable() {
            @Override
            public void run() {
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline()) return;
                PlayerData data = playerManager.getPlayerData(uuid);
                if (onlyDuringActiveMatch) {
                    if (gameManager.getCurrentState() == GameState.WAITING) return;
                    if (data != null && data.isParticipating() && data.isAlive() && !data.isSpectatorPreferred()) return;
                    online.setGameMode(GameMode.SPECTATOR);
                    ensureHasItem(online, ItemKeyUtil.SPECTATOR_COMPASS, SpectatorCompassManager.createSpectatorCompass(), 0);
                    if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(online);
                } else {
                    if (gameManager.getCurrentState() != GameState.WAITING) return;
                    if (data == null || !data.isSpectatorPreferred()) return;
                    online.setGameMode(GameMode.SPECTATOR);
                    if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(online);
                    ensureHasItem(online, ItemKeyUtil.SPECTATOR_COMPASS, SpectatorCompassManager.createSpectatorCompass(), 1);
                }
            }
        }.runTaskLater(plugin, 2L);
    }

    private void applyWaitingAdventureWithRetry(Player player) {
        UUID uuid = player.getUniqueId();
        new BukkitRunnable() {
            @Override
            public void run() {
                Player online = Bukkit.getPlayer(uuid);
                if (online == null || !online.isOnline()) return;
                if (gameManager.getCurrentState() != GameState.WAITING) return;
                PlayerData data = playerManager.getPlayerData(uuid);
                if (data != null && data.isSpectatorPreferred()) return;
                online.setGameMode(GameMode.ADVENTURE);
                if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(online);
            }
        }.runTaskLater(plugin, 2L);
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
