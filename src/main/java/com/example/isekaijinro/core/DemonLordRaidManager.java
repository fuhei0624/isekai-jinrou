package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import com.example.isekaijinro.world.ArenaType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;

/**
 * ギルド討伐ゲージ100%到達で発動する最終決戦「魔王レイド」管理クラス。
 * 魔族は魔王と配下に狙われず、裏から冒険者を妨害・暗殺できる。
 */
public class DemonLordRaidManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final ArenaBuilder arenaBuilder;

    private UUID demonLordId;
    private final Set<UUID> crystalIds = new HashSet<>();
    private final Set<UUID> minionIds = new HashSet<>();
    private BossBar bossBar;
    private BossBar preRaidBar;
    private BukkitTask preRaidTeleportTask;
    private BukkitTask raidLoopTask;
    private double maxBossHp = 400.0;
    private boolean raidActive = false;
    private Location activePlayerSpawn;

    public DemonLordRaidManager(IsekaiJinroPlugin plugin, GameManager gameManager,
                                PlayerManager playerManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
        this.arenaBuilder = arenaBuilder;
    }

    public boolean isRaidActive() {
        return raidActive;
    }

    /**
     * 魔王ゲージ100%到達後、指定秒数（既定30秒）の猶予カウントダウンを経てから魔王の玉座へテレポートする。
     */
    public void scheduleRaidStart(int delaySeconds) {
        if (raidActive || preRaidTeleportTask != null) return;
        int totalSec = Math.max(1, delaySeconds);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(
                    Component.text("⚔ 魔王ゲージ 100% 到達！", NamedTextColor.DARK_RED),
                    Component.text(totalSec + "秒後に魔王の玉座へテレポート！装備を整えよ！", NamedTextColor.GOLD),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(500))
            ));
            p.sendMessage(Component.text("🚨 ギルド討伐ゲージが100%に到達しました！" + totalSec + "秒後に魔王レイド決戦場へ全員テレポートします！装備の購入・鑑定・回復を急げ！", NamedTextColor.RED));
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.8f);
        }

        preRaidBar = Bukkit.createBossBar("⏳ 魔王決戦テレポートまであと " + totalSec + "秒！（装備・鑑定・回復を急げ！）", BarColor.RED, BarStyle.SOLID);
        preRaidBar.setProgress(1.0);
        for (Player p : Bukkit.getOnlinePlayers()) preRaidBar.addPlayer(p);

        preRaidTeleportTask = new BukkitRunnable() {
            int left = totalSec;

            @Override
            public void run() {
                if (raidActive || gameManager.getCurrentState() == GameState.WAITING) {
                    clearPreRaidCountdown();
                    cancel();
                    return;
                }
                if (left <= 0) {
                    clearPreRaidCountdown();
                    cancel();
                    startRaid();
                    return;
                }
                if (preRaidBar != null) {
                    preRaidBar.setTitle("⏳ 魔王決戦テレポートまであと " + left + "秒！（装備・鑑定・回復を急げ！）");
                    preRaidBar.setProgress(Math.max(0.0, Math.min(1.0, (double) left / totalSec)));
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (!preRaidBar.getPlayers().contains(p)) preRaidBar.addPlayer(p);
                    }
                }
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendActionBar(Component.text("⏳ 魔王の玉座へテレポートまであと " + left + "秒...", NamedTextColor.GOLD));
                    if (left == 10) {
                        p.sendMessage(Component.text("⏳ 魔王レイド決戦場へのテレポートまであと 10秒！", NamedTextColor.YELLOW));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
                    } else if (left <= 5) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.2f + (5 - left) * 0.12f);
                    }
                }
                left--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void clearPreRaidCountdown() {
        if (preRaidTeleportTask != null) {
            preRaidTeleportTask.cancel();
            preRaidTeleportTask = null;
        }
        if (preRaidBar != null) {
            preRaidBar.removeAll();
            preRaidBar.setVisible(false);
            preRaidBar = null;
        }
    }

    public void startRaid() {
        clearPreRaidCountdown();
        if (raidActive) return;
        raidActive = true;
        gameManager.setCurrentState(GameState.RAID);
        gameManager.getTimeManager().stopTimerSilent();
        gameManager.removeGuildGaugeBar();

        try {
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().resetAllQuests();
            }

            Location playerSpawn = arenaBuilder.getArenaPlayerSpawn(ArenaType.DEMON_LORD_THRONE);
            List<Location> targets = arenaBuilder.getArenaTargetSpawns(ArenaType.DEMON_LORD_THRONE);

            // アリーナ未設定時はオンライン先頭プレイヤー周囲を使用
            if (playerSpawn == null || targets.isEmpty()) {
                Player fallback = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
                if (fallback == null) {
                    cleanup();
                    gameManager.setCurrentState(GameState.DAY);
                    return;
                }
                playerSpawn = fallback.getLocation().clone();
                targets = List.of(
                        playerSpawn.clone().add(0, 0, -12),
                        playerSpawn.clone().add(-8, 1, -8),
                        playerSpawn.clone().add(8, 1, -8),
                        playerSpawn.clone().add(-8, 1, 8),
                        playerSpawn.clone().add(8, 1, 8)
                );
            }

            this.activePlayerSpawn = playerSpawn.clone();
            playerSpawn.getChunk().load();
            targets.get(0).getChunk().load();

            // 夜空演出 (Overworldのみ時刻設定: Nether/Endは時計なしのため除外)
            for (World w : Bukkit.getWorlds()) {
                if (w.getEnvironment() == World.Environment.NORMAL) {
                    try {
                        w.setTime(18000);
                    } catch (IllegalArgumentException ignored) {}
                }
            }

            for (Player p : Bukkit.getOnlinePlayers()) {
                p.teleport(playerSpawn);
                p.showTitle(Title.title(
                        Component.text("⚔ 最終決戦：魔王降臨 ⚔", NamedTextColor.DARK_RED),
                        Component.text("魔王を討伐すれば冒険者勝利！魔族の背後襲撃に警戒せよ！", NamedTextColor.GOLD),
                        Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(4), Duration.ofMillis(600))
                ));
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.7f);
                p.sendMessage(Component.text("💡 決戦場へ再移動したい場合は「合図コンパス」または「ギルド係員」からいつでもワープできます！", NamedTextColor.YELLOW));
                PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
                if (pd != null && pd.getRole() == Role.DEMON) {
                    p.sendMessage(Component.text("😈 【魔族ヒント】 魔王と配下はあなたを狙いません。冒険者がボスに夢中な隙に暗殺せよ！", NamedTextColor.DARK_PURPLE));
                }
            }

            final Location bossLoc = targets.get(0);
            final List<Location> crystalLocs = targets.size() > 1 ? new ArrayList<>(targets.subList(1, targets.size())) : List.of();
            startRaidCountdown(bossLoc, crystalLocs);
        } catch (Exception e) {
            plugin.getLogger().severe("魔王レイドの開始処理でエラーが発生しました: " + e.getMessage());
            e.printStackTrace();
            cleanup();
            if (gameManager.getCurrentState() == GameState.RAID) {
                gameManager.setCurrentState(GameState.DAY);
            }
        }
    }

    public boolean teleportToRaid(Player player) {
        if (!raidActive && gameManager.getCurrentState() != GameState.RAID) {
            player.sendMessage(Component.text("現在は魔王レイド決戦中ではありません。", NamedTextColor.GRAY));
            return false;
        }
        Location dest = activePlayerSpawn != null ? activePlayerSpawn : arenaBuilder.getArenaPlayerSpawn(ArenaType.DEMON_LORD_THRONE);
        if (dest == null || dest.getWorld() == null) {
            player.sendMessage(Component.text("魔王の玉座の座標が未設定です。OPメニューからワールド構築を実行してください。", NamedTextColor.RED));
            return false;
        }
        dest.getChunk().load();
        player.teleport(dest);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.9f);
        player.sendMessage(Component.text("⚔ 魔王レイド決戦場（魔王の玉座）へワープしました！", NamedTextColor.DARK_RED));
        if (bossBar != null && !bossBar.getPlayers().contains(player)) {
            bossBar.addPlayer(player);
        }
        return true;
    }

    private BukkitTask countdownTask;
    private final List<BukkitTask> lightningTasks = new ArrayList<>();

    private void startRaidCountdown(Location bossLoc, List<Location> crystalLocs) {
        countdownTask = new BukkitRunnable() {
            int count = 3;

            @Override
            public void run() {
                if (!raidActive) {
                    cancel();
                    return;
                }
                if (count > 0) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendActionBar(Component.text("魔王降臨まで... " + count + "秒", NamedTextColor.RED));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.8f);
                    }
                    count--;
                    return;
                }
                countdownTask = null;
                spawnDemonLordAndCrystals(bossLoc, crystalLocs);
                cancel();
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void spawnDemonLordAndCrystals(Location bossLoc, List<Location> crystalLocs) {
        World world = bossLoc.getWorld();
        if (world == null) return;

        int aliveAdv = 0;
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            if (d.isAlive() && d.getRole() != Role.DEMON) aliveAdv++;
        }
        maxBossHp = 250.0 + (80.0 * Math.max(1, aliveAdv));

        // 守護クリスタル召喚
        crystalIds.clear();
        for (Location cl : crystalLocs) {
            EnderCrystal crystal = (EnderCrystal) world.spawnEntity(cl, EntityType.END_CRYSTAL);
            crystal.setShowingBottom(false);
            crystal.customName(Component.text("✦ 魔王の守護クリスタル ✦", NamedTextColor.LIGHT_PURPLE));
            crystal.setCustomNameVisible(true);
            crystalIds.add(crystal.getUniqueId());
            world.spawnParticle(Particle.END_ROD, cl, 30, 0.5, 0.5, 0.5, 0.05);
        }

        // 魔王召喚
        WitherSkeleton boss = (WitherSkeleton) world.spawnEntity(bossLoc, EntityType.WITHER_SKELETON);
        boss.customName(Component.text("☠ 魔王アバドン ☠", NamedTextColor.DARK_RED));
        boss.setCustomNameVisible(true);
        boss.setRemoveWhenFarAway(false);

        EntityEquipment eq = boss.getEquipment();
        if (eq != null) {
            eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
            eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
            eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
            eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            eq.setHelmetDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
            eq.setItemInMainHandDropChance(0f);
        }

        AttributeUtil.setScale(boss, 2.4);
        AttributeUtil.setMaxHealth(boss, maxBossHp);
        AttributeUtil.setAttackDamage(boss, 12.0);
        AttributeUtil.setMovementSpeed(boss, 0.30);

        this.demonLordId = boss.getUniqueId();
        if (plugin.getMobAppearanceManager() != null) {
            plugin.getMobAppearanceManager().registerTrackedMob(boss, "☠ 魔王アバドン ☠", maxBossHp);
        }
        world.strikeLightningEffect(bossLoc);
        world.spawnParticle(Particle.EXPLOSION_EMITTER, bossLoc, 2);

        bossBar = Bukkit.createBossBar("☠ 魔王アバドン (守護結界あり: ダメ60%軽減)", BarColor.PURPLE, BarStyle.SEGMENTED_10);
        for (Player p : Bukkit.getOnlinePlayers()) bossBar.addPlayer(p);

        startRaidLoop(boss);
    }

    private void startRaidLoop(WitherSkeleton boss) {
        raidLoopTask = new BukkitRunnable() {
            int tickCount = 0;

            @Override
            public void run() {
                if (!raidActive) {
                    cancel();
                    return;
                }
                if (boss.isDead() || !boss.isValid()) {
                    cancel();
                    cleanup();
                    gameManager.onDemonLordDefeated();
                    return;
                }
                tickCount++;

                // クリスタル・配下整理
                crystalIds.removeIf(id -> {
                    Entity e = Bukkit.getEntity(id);
                    return e == null || e.isDead() || !e.isValid();
                });
                minionIds.removeIf(id -> {
                    Entity e = Bukkit.getEntity(id);
                    return e == null || e.isDead() || !e.isValid();
                });

                double progress = Math.max(0.0, Math.min(1.0, boss.getHealth() / maxBossHp));
                if (bossBar != null) {
                    bossBar.setProgress(progress);
                    if (crystalIds.isEmpty()) {
                        bossBar.setTitle("☠ 魔王アバドン (結界破壊済み！総攻撃せよ！)");
                        bossBar.setColor(BarColor.RED);
                    } else {
                        bossBar.setTitle("☠ 魔王アバドン (守護クリスタル残り " + crystalIds.size() + "基)");
                        bossBar.setColor(BarColor.PURPLE);
                    }
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (!bossBar.getPlayers().contains(p)) bossBar.addPlayer(p);
                    }
                }

                // 6秒おきに落雷予兆攻撃（魔族以外を狙う）
                if (tickCount % 6 == 0) {
                    castLightningTelegraph(boss.getWorld());
                }

                // 10秒おきに衝撃波＋稀に配下召喚
                if (tickCount % 10 == 0) {
                    castShockwave(boss);
                }
                if (tickCount % 18 == 0 && minionIds.size() < 4) {
                    spawnMinion(boss.getLocation());
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void castLightningTelegraph(World world) {
        List<Player> targets = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd != null && pd.isParticipating() && pd.isAlive() && pd.getRole() != Role.DEMON) {
                targets.add(p);
            }
        }
        if (targets.isEmpty()) return;

        Player target = targets.get(new Random().nextInt(targets.size()));
        Location strikeLoc = target.getLocation().clone();

        // 2秒間の赤い予兆パーティクル
        BukkitTask lt = new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!raidActive) {
                    cancel();
                    return;
                }
                if (step < 8) {
                    world.spawnParticle(Particle.DUST, strikeLoc.clone().add(0, 0.3, 0), 25, 1.5, 0.2, 1.5,
                            new Particle.DustOptions(Color.RED, 1.5f));
                    if (step == 0) {
                        world.playSound(strikeLoc, Sound.BLOCK_NOTE_BLOCK_BELL, 1.2f, 0.5f);
                    }
                    step++;
                } else {
                    world.strikeLightningEffect(strikeLoc);
                    for (LivingEntity le : strikeLoc.getNearbyLivingEntities(3.0, 3.0, 3.0)) {
                        if (le instanceof Player p) {
                            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
                            if (pd != null && pd.getRole() == Role.DEMON) continue;
                            p.damage(7.0);
                        }
                    }
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 5L);
        lightningTasks.add(lt);
    }

    private void castShockwave(WitherSkeleton boss) {
        Location loc = boss.getLocation();
        loc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 1, 0), 50, 2.5, 0.5, 2.5, 0.08);
        loc.getWorld().playSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.9f, 0.7f);
        for (LivingEntity le : loc.getNearbyLivingEntities(6.0, 3.0, 6.0)) {
            if (le.getUniqueId().equals(demonLordId) || minionIds.contains(le.getUniqueId())) continue;
            if (le instanceof Player p) {
                PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
                if (pd != null && pd.getRole() == Role.DEMON) continue;
                p.damage(5.0, boss);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
            }
        }
    }

    private void spawnMinion(Location loc) {
        WitherSkeleton minion = (WitherSkeleton) loc.getWorld().spawnEntity(loc.clone().add(2, 0, 2), EntityType.WITHER_SKELETON);
        minion.customName(Component.text("魔王軍の親衛隊", NamedTextColor.RED));
        minion.setCustomNameVisible(true);
        minion.setRemoveWhenFarAway(false);
        AttributeUtil.setMaxHealth(minion, 40.0);
        if (plugin.getMobAppearanceManager() != null) {
            plugin.getMobAppearanceManager().registerTrackedMob(minion, "魔王軍の親衛隊", 40.0);
        }
        minionIds.add(minion.getUniqueId());
    }

    @EventHandler
    public void onBossTarget(EntityTargetLivingEntityEvent event) {
        UUID id = event.getEntity().getUniqueId();
        if (!id.equals(demonLordId) && !minionIds.contains(id)) return;
        if (event.getTarget() instanceof Player p) {
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd != null && pd.getRole() == Role.DEMON) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onBossOrCrystalDamage(EntityDamageByEntityEvent event) {
        UUID entityId = event.getEntity().getUniqueId();

        // 魔王へのダメージ（クリスタル残存中は60%軽減）
        if (entityId.equals(demonLordId)) {
            if (!crystalIds.isEmpty()) {
                event.setDamage(event.getDamage() * 0.4);
                Player attacker = null;
                if (event.getDamager() instanceof Player p) attacker = p;
                else if (event.getDamager() instanceof org.bukkit.entity.Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
                if (attacker != null) {
                    attacker.sendActionBar(Component.text("⚠ 守護クリスタルが残っているためダメージ軽減中！", NamedTextColor.LIGHT_PURPLE));
                }
            }
            return;
        }

        // クリスタル破壊処理（爆発で地形を壊さない）
        if (crystalIds.contains(entityId)) {
            event.setCancelled(true);
            crystalIds.remove(entityId);
            Location cl = event.getEntity().getLocation();
            event.getEntity().remove();
            cl.getWorld().spawnParticle(Particle.EXPLOSION, cl, 3);
            cl.getWorld().playSound(cl, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);

            int rem = crystalIds.size();
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendMessage(Component.text("💎 魔王の守護クリスタルを1基破壊！(残り " + rem + "基)", NamedTextColor.AQUA));
            }
        }
    }

    @EventHandler
    public void onCrystalExplode(EntityExplodeEvent event) {
        if (crystalIds.contains(event.getEntity().getUniqueId())) {
            event.blockList().clear();
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        if (minionIds.remove(id)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
        if (id.equals(demonLordId)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            cleanup();
            gameManager.onDemonLordDefeated();
        }
    }

    public void cleanup() {
        clearPreRaidCountdown();
        raidActive = false;
        activePlayerSpawn = null;
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        for (BukkitTask lt : lightningTasks) lt.cancel();
        lightningTasks.clear();
        if (raidLoopTask != null) {
            raidLoopTask.cancel();
            raidLoopTask = null;
        }
        if (bossBar != null) {
            bossBar.removeAll();
            bossBar.setVisible(false);
            bossBar = null;
        }
        if (demonLordId != null) {
            Entity e = Bukkit.getEntity(demonLordId);
            if (e != null) e.remove();
            demonLordId = null;
        }
        for (UUID cid : new ArrayList<>(crystalIds)) {
            Entity e = Bukkit.getEntity(cid);
            if (e != null) e.remove();
        }
        crystalIds.clear();
        for (UUID mid : new ArrayList<>(minionIds)) {
            Entity e = Bukkit.getEntity(mid);
            if (e != null) e.remove();
        }
        minionIds.clear();
    }
}
