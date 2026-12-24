package com.example.isekaijinro.world;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 待機ロビー（WAITING状態）中の天空アスレチック・スライムジャンプ台・落下自動復帰・無敵保護を管理。
 */
public class WaitingParkourManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final ArenaBuilder arenaBuilder;

    private final Map<UUID, Integer> playerCheckpoint = new HashMap<>();
    private final Map<UUID, Long> runStartMillis = new HashMap<>();
    private final Map<UUID, Long> bestPersonalMillis = new HashMap<>();
    private final Map<UUID, Long> lastNoticeUntil = new HashMap<>();
    private long serverBestMillis = Long.MAX_VALUE;
    private String serverBestName = null;
    private final Map<UUID, Long> jumpPadCooldown = new HashMap<>();
    private final Set<UUID> celebrationFireworks = new HashSet<>();
    private BukkitTask hudTask;

    public WaitingParkourManager(IsekaiJinroPlugin plugin, GameManager gameManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.arenaBuilder = arenaBuilder;
        startHudTask();
    }

    private void startHudTask() {
        this.hudTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (gameManager.getCurrentState() != GameState.WAITING || runStartMillis.isEmpty()) return;
                List<Location> cps = arenaBuilder.getWaitingParkourCheckpoints();
                int totalCps = Math.max(0, cps.size() - 2);
                long now = System.currentTimeMillis();

                for (UUID uuid : new ArrayList<>(runStartMillis.keySet())) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline() || p.getGameMode() == GameMode.SPECTATOR) {
                        runStartMillis.remove(uuid);
                        playerCheckpoint.remove(uuid);
                        lastNoticeUntil.remove(uuid);
                        continue;
                    }
                    if (lastNoticeUntil.getOrDefault(uuid, 0L) > now) continue;

                    Long start = runStartMillis.get(uuid);
                    if (start == null) continue;
                    double sec = Math.max(0.0, (now - start) / 1000.0);
                    int cp = playerCheckpoint.getOrDefault(uuid, 0);
                    String stageText = (cp <= 0) ? "START" : "CP " + cp + "/" + totalCps;
                    Long best = bestPersonalMillis.get(uuid);
                    String bestSuffix = best != null ? String.format("  |  自己ベスト: %.1f秒", best / 1000.0) : "";
                    p.sendActionBar(Component.text(
                            String.format("🏃 アスレ計測中  ⏱ %.1f秒  |  🚩 %s%s", sec, stageText, bestSuffix),
                            NamedTextColor.AQUA));
                }
            }
        }.runTaskTimer(plugin, 4L, 4L);
    }

    public void shutdown() {
        if (hudTask != null) {
            hudTask.cancel();
            hudTask = null;
        }
    }

    public static ItemStack createParkourRetryItem() {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🔁 CPへ戻る / やり直し", NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("クリック: 現在のチェックポイントへ戻る", NamedTextColor.AQUA),
                    Component.text("スニーク+クリック: スタートからやり直し", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.PARKOUR_RETRY);
    }

    public static ItemStack createParkourExitItem() {
        ItemStack item = new ItemStack(Material.RED_BED);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🚪 アスレ離脱（ロビー中央へ）", NamedTextColor.RED));
            meta.lore(List.of(
                    Component.text("クリック: アスレを終了して待機ロビー中央へ戻る", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.PARKOUR_EXIT);
    }

    public void giveParkourHotbarItems(Player player) {
        if (gameManager.getCurrentState() != GameState.WAITING || player.getGameMode() == GameMode.SPECTATOR) return;
        ensureHasHotbarItem(player, ItemKeyUtil.PARKOUR_RETRY, createParkourRetryItem(), 3);
        ensureHasHotbarItem(player, ItemKeyUtil.PARKOUR_EXIT, createParkourExitItem(), 5);
    }

    private void ensureHasHotbarItem(Player player, String keyId, ItemStack item, int preferredSlot) {
        for (ItemStack it : player.getInventory().getContents()) {
            if (ItemKeyUtil.hasId(it, keyId)) return;
        }
        ItemStack existing = player.getInventory().getItem(preferredSlot);
        if (existing == null || existing.getType().isAir()) {
            player.getInventory().setItem(preferredSlot, item);
        } else {
            player.getInventory().addItem(item);
        }
    }

    public void removeParkourHotbarItems(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack it = player.getInventory().getItem(i);
            if (ItemKeyUtil.hasId(it, ItemKeyUtil.PARKOUR_RETRY) || ItemKeyUtil.hasId(it, ItemKeyUtil.PARKOUR_EXIT)) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    public void resetAll() {
        playerCheckpoint.clear();
        runStartMillis.clear();
        lastNoticeUntil.clear();
        jumpPadCooldown.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeParkourHotbarItems(p);
        }
    }

    public void teleportToParkourStart(Player player) {
        List<Location> cps = arenaBuilder.getWaitingParkourCheckpoints();
        Location dest = !cps.isEmpty() ? cps.get(0) : arenaBuilder.getWaitingLobbySpawn();
        if (dest != null) {
            player.setFallDistance(0f);
            player.teleport(dest);
            playerCheckpoint.put(player.getUniqueId(), 0);
            runStartMillis.put(player.getUniqueId(), System.currentTimeMillis());
            giveParkourHotbarItems(player);
            player.playSound(dest, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.3f);
            player.sendMessage(Component.text("🏃 天空アスレチック スタート！頂上のゴールを目指そう！", NamedTextColor.GREEN));
        }
    }

    public void teleportToParkourResumeOrStart(Player player) {
        UUID uuid = player.getUniqueId();
        Integer cpIdx = playerCheckpoint.get(uuid);
        if (cpIdx != null && cpIdx >= 1) {
            teleportToParkourOrLobby(player);
            giveParkourHotbarItems(player);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.3f);
            player.sendMessage(Component.text("🏃 チェックポイント " + cpIdx + " から再開します！", NamedTextColor.GREEN));
            return;
        }
        teleportToParkourStart(player);
    }

    public void cancelParkour(Player player) {
        UUID uuid = player.getUniqueId();
        playerCheckpoint.remove(uuid);
        runStartMillis.remove(uuid);
        lastNoticeUntil.remove(uuid);
        removeParkourHotbarItems(player);
        player.sendActionBar(Component.empty());
    }

    public void teleportToParkourOrLobby(Player player) {
        List<Location> cps = arenaBuilder.getWaitingParkourCheckpoints();
        Integer cpIdx = playerCheckpoint.get(player.getUniqueId());
        Location dest = (cpIdx != null && cpIdx >= 0 && cpIdx < cps.size())
                ? cps.get(cpIdx)
                : arenaBuilder.getWaitingLobbySpawn();
        if (dest != null) {
            player.setFallDistance(0f);
            player.teleport(dest);
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Location to = event.getTo();
        Location from = event.getFrom();
        if (to == null) return;
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }

        if (!arenaBuilder.hasWaitingLobby()) return;
        Location waitSpawn = arenaBuilder.getWaitingLobbySpawn();
        if (waitSpawn == null || !to.getWorld().equals(waitSpawn.getWorld())) return;

        // 1. スライムジャンプ台チェック
        Block below = to.clone().subtract(0, 1, 0).getBlock();
        Block below2 = to.clone().subtract(0, 2, 0).getBlock();
        if (below.getType() == Material.SLIME_BLOCK && below2.getType() == Material.EMERALD_BLOCK) {
            long now = System.currentTimeMillis();
            if (now - jumpPadCooldown.getOrDefault(player.getUniqueId(), 0L) > 1200L) {
                jumpPadCooldown.put(player.getUniqueId(), now);
                player.setVelocity(new Vector(0.0, 1.25, 0.36));
                player.playSound(to, Sound.ENTITY_SLIME_JUMP, 1.0f, 1.2f);
                to.getWorld().spawnParticle(Particle.CLOUD, to.clone().add(0, 0.2, 0), 15, 0.3, 0.1, 0.3, 0.05);
            }
            return;
        }

        // 2. 落下時の自動チェックポイント復帰（チェックポイント到達後は広場床に落ちても即時復帰）
        UUID uuid = player.getUniqueId();
        int curCp = playerCheckpoint.getOrDefault(uuid, -1);
        double hDistSq = Math.pow(to.getX() - waitSpawn.getX(), 2) + Math.pow(to.getZ() - waitSpawn.getZ(), 2);
        boolean voidFall = to.getY() < waitSpawn.getY() - 3.5 && hDistSq <= 65.0 * 65.0;
        boolean stageDrop = curCp >= 1 && to.getY() <= waitSpawn.getY() + 0.6;
        if (voidFall || stageDrop) {
            teleportToParkourOrLobby(player);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.4f);
            lastNoticeUntil.put(uuid, System.currentTimeMillis() + 1400L);
            if (curCp >= 0) {
                player.sendActionBar(Component.text("↩ チェックポイントへ復帰しました！", NamedTextColor.YELLOW));
            } else {
                player.sendActionBar(Component.text("↩ 天空の待機ロビーへ復帰しました！", NamedTextColor.AQUA));
            }
            return;
        }

        // 3. アスレチック スタート / チェックポイント(1..N) / ゴール判定
        List<Location> cps = arenaBuilder.getWaitingParkourCheckpoints();
        if (cps.size() < 2) return;

        long now = System.currentTimeMillis();
        int goalIdx = cps.size() - 1;
        for (int i = 0; i < cps.size(); i++) {
            Location cp = cps.get(i);
            if (!cp.getWorld().equals(to.getWorld())) continue;
            double dx = to.getX() - cp.getX();
            double dz = to.getZ() - cp.getZ();
            double dy = Math.abs(to.getY() - cp.getY());
            if ((dx * dx + dz * dz) <= 1.8 && dy <= 1.5) {
                if (i == 0) {
                    long started = runStartMillis.getOrDefault(uuid, 0L);
                    if (!playerCheckpoint.containsKey(uuid) || (now - started) > 3000L) {
                        playerCheckpoint.put(uuid, 0);
                        runStartMillis.put(uuid, now);
                        giveParkourHotbarItems(player);
                        lastNoticeUntil.put(uuid, now + 1400L);
                        player.playSound(cp, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.2f);
                        player.sendActionBar(Component.text("🏃 天空アスレチック START！頂上を目指せ！", NamedTextColor.GREEN));
                    }
                } else if (i < goalIdx) {
                    if (curCp < 0 || !runStartMillis.containsKey(uuid)) {
                        if (lastNoticeUntil.getOrDefault(uuid, 0L) <= now) {
                            lastNoticeUntil.put(uuid, now + 2000L);
                            player.sendActionBar(Component.text("⚠ 先にスタートの感圧板を踏んでから挑戦してください！", NamedTextColor.RED));
                        }
                    } else if (curCp < i) {
                        playerCheckpoint.put(uuid, i);
                        giveParkourHotbarItems(player);
                        lastNoticeUntil.put(uuid, now + 1400L);
                        player.playSound(cp, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
                        cp.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, cp.clone().add(0, 0.8, 0), 20, 0.4, 0.4, 0.4, 0);
                        player.sendActionBar(Component.text("🚩 チェックポイント " + i + " に到達！", NamedTextColor.GOLD));
                    }
                } else {
                    Long startTime = runStartMillis.remove(uuid);
                    playerCheckpoint.remove(uuid);
                    lastNoticeUntil.remove(uuid);
                    removeParkourHotbarItems(player);
                    if (startTime != null) {
                        long elapsed = Math.max(100L, now - startTime);
                        double sec = elapsed / 1000.0;
                        Long prevBest = bestPersonalMillis.get(uuid);
                        boolean personalRecord = (prevBest == null || elapsed < prevBest);
                        if (personalRecord) bestPersonalMillis.put(uuid, elapsed);

                        boolean serverRecord = (elapsed < serverBestMillis);
                        if (serverRecord) {
                            serverBestMillis = elapsed;
                            serverBestName = displayNameOf(player);
                        }

                        String recordTag = serverRecord ? " 【サーバー最速更新！】"
                                : (personalRecord ? " 【自己ベスト更新！】" : "");
                        player.showTitle(Title.title(
                                Component.text("🏆 GOAL！", NamedTextColor.GOLD),
                                Component.text(String.format("%.1f秒 で踏破！%s", sec, recordTag), NamedTextColor.YELLOW),
                                Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(3), Duration.ofMillis(400))));
                        player.playSound(cp, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
                        spawnGoalFirework(cp);

                        String pName = displayNameOf(player);
                        String bestNote = serverBestName != null
                                ? String.format(" (現記録保持: %s %.1f秒)", serverBestName, serverBestMillis / 1000.0)
                                : "";
                        for (Player online : Bukkit.getOnlinePlayers()) {
                            online.sendMessage(Component.text(
                                    String.format("🏆 [天空アスレ制覇] %s が %.1f秒 でゴール！%s%s", pName, sec, recordTag, bestNote),
                                    NamedTextColor.GOLD));
                        }
                    }
                }
                break;
            }
        }
    }

    private void spawnGoalFirework(Location loc) {
        Firework fw = (Firework) loc.getWorld().spawnEntity(loc.clone().add(0, 1.0, 0), EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder()
                .withColor(Color.AQUA, Color.YELLOW, Color.LIME)
                .with(FireworkEffect.Type.BALL_LARGE)
                .trail(true)
                .build());
        meta.setPower(1);
        fw.setFireworkMeta(meta);
        celebrationFireworks.add(fw.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> celebrationFireworks.remove(fw.getUniqueId()), 100L);
    }

    private String displayNameOf(Player player) {
        PlayerData pd = plugin.getPlayerManager().getPlayerData(player.getUniqueId());
        return (pd != null && pd.getNickname() != null) ? pd.getNickname() : player.getName();
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event instanceof EntityDamageByEntityEvent edbe && celebrationFireworks.contains(edbe.getDamager().getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        event.setCancelled(true);
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            teleportToParkourOrLobby(player);
        }
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        if (event.getEntity() instanceof Player player) {
            event.setCancelled(true);
            player.setFoodLevel(20);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        ItemStack stack = event.getItemDrop().getItemStack();
        if (ItemKeyUtil.hasId(stack, ItemKeyUtil.PARKOUR_RETRY)
                || ItemKeyUtil.hasId(stack, ItemKeyUtil.PARKOUR_EXIT)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onContainerProtect(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        if (isParkourControlItem(event.getCurrentItem()) || isParkourControlItem(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
        if (event.getHotbarButton() >= 0 && event.getWhoClicked() instanceof Player p) {
            if (isParkourControlItem(p.getInventory().getItem(event.getHotbarButton()))) {
                event.setCancelled(true);
            }
        }
    }

    private boolean isParkourControlItem(ItemStack item) {
        return ItemKeyUtil.hasId(item, ItemKeyUtil.PARKOUR_RETRY)
                || ItemKeyUtil.hasId(item, ItemKeyUtil.PARKOUR_EXIT);
    }

    @EventHandler
    public void onHotbarItemUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK
                && action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        boolean isRetry = ItemKeyUtil.hasId(held, ItemKeyUtil.PARKOUR_RETRY);
        boolean isExit = ItemKeyUtil.hasId(held, ItemKeyUtil.PARKOUR_EXIT);
        if (!isRetry && !isExit) return;

        event.setCancelled(true);
        if (gameManager.getCurrentState() != GameState.WAITING) {
            removeParkourHotbarItems(player);
            return;
        }

        UUID uuid = player.getUniqueId();
        if (isRetry) {
            if (player.isSneaking() || !playerCheckpoint.containsKey(uuid)) {
                teleportToParkourStart(player);
            } else {
                teleportToParkourOrLobby(player);
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
                lastNoticeUntil.put(uuid, System.currentTimeMillis() + 1400L);
                player.sendActionBar(Component.text("↩ チェックポイントへ戻りました（スニークで最初から）", NamedTextColor.YELLOW));
            }
        } else {
            cancelParkour(player);
            Location waitSpawn = arenaBuilder.getWaitingLobbySpawn();
            if (waitSpawn != null) {
                player.setFallDistance(0f);
                player.teleport(waitSpawn);
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.1f);
            player.sendMessage(Component.text("🚪 天空アスレチックを離脱してロビー中央へ戻りました。", NamedTextColor.AQUA));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        playerCheckpoint.remove(uuid);
        runStartMillis.remove(uuid);
        lastNoticeUntil.remove(uuid);
        jumpPadCooldown.remove(uuid);
        removeParkourHotbarItems(event.getPlayer());
    }
}
