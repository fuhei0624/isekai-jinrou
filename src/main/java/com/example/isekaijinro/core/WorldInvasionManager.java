package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.economy.GuildAppraiserManager;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.world.ArenaBuilder;
import com.example.isekaijinro.world.ArenaType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * 昼夜切替時などに突発発生する「盗賊団襲撃・緊急ギルド防衛イベント」。
 * 全員で参加できる追加コンテンツとして配信を盛り上げる。
 */
public class WorldInvasionManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final ArenaBuilder arenaBuilder;

    private boolean active = false;
    private Location battleCenter;
    private final Set<UUID> invasionMobs = new HashSet<>();
    private final Set<UUID> participants = new HashSet<>();
    private BukkitTask timeoutTask;

    public WorldInvasionManager(IsekaiJinroPlugin plugin, GameManager gameManager,
                                PlayerManager playerManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
        this.arenaBuilder = arenaBuilder;
    }

    public boolean isActive() {
        return active;
    }

    public void tryRandomInvasion() {
        if (active) return;
        if (gameManager.getCurrentState() != GameState.DAY && gameManager.getCurrentState() != GameState.NIGHT) return;
        if (gameManager.getCurrentDay() < 2) return;
        if (new Random().nextInt(100) < 35) {
            triggerInvasion();
        }
    }

    public void triggerInvasion() {
        if (active) return;
        ArenaType chosenType = null;
        ArenaType[] candidates = {
                ArenaType.MEADOW_RUINS, ArenaType.FORBIDDEN_ALTAR,
                ArenaType.VOLCANO_FORTRESS, ArenaType.DARK_DUNGEON
        };
        Location center = null;
        for (ArenaType t : candidates) {
            if (plugin.getQuestManager() != null && plugin.getQuestManager().isArenaOccupied(t)) continue;
            Location c = arenaBuilder.getArenaCenter(t);
            if (c != null) {
                center = c;
                chosenType = t;
                break;
            }
        }
        if (center == null || chosenType == null) {
            return; // 全アリーナ使用中なら安全地帯(ロビー)へは湧かせずスキップ
        }
        String areaName = chosenType.getDisplayName();

        active = true;
        battleCenter = center.clone();
        invasionMobs.clear();
        participants.clear();

        // 盗賊4体＋首領1体（序盤〜中盤装備でも楽しく撃退できるバランス）
        for (int i = 0; i < 5; i++) {
            double angle = (Math.PI * 2 / 5) * i;
            Location spawn = battleCenter.clone().add(Math.cos(angle) * 8, 0, Math.sin(angle) * 8 - 3);
            boolean isLeader = (i == 0);
            EntityType type = isLeader ? EntityType.VINDICATOR : EntityType.PILLAGER;
            LivingEntity mob = (LivingEntity) battleCenter.getWorld().spawnEntity(spawn, type);
            mob.setRemoveWhenFarAway(false);
            double hp = isLeader ? 60.0 : 22.0;
            com.example.isekaijinro.util.AttributeUtil.setMaxHealth(mob, hp);
            com.example.isekaijinro.util.AttributeUtil.setAttackDamage(mob, isLeader ? 4.0 : 2.5);
            if (plugin.getMobAppearanceManager() != null) {
                plugin.getMobAppearanceManager().customizeBandit(mob, isLeader, hp);
            }
            invasionMobs.add(mob.getUniqueId());
        }

        Component invite = Component.text("🚨 【突発イベント】 盗賊団が「" + areaName + "」を襲撃中！！ ギルド広場の『ギルド係員』から迎撃に参戦せよ！", NamedTextColor.RED);

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(invite);
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 1.0f, 1.0f);
        }

        timeoutTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (active) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage(Component.text("⏳ 盗賊団が撤収した...", NamedTextColor.GRAY));
                    }
                    returnParticipantsToLobby(new ArrayList<>(participants), 10L);
                    cleanup();
                }
            }
        }.runTaskLater(plugin, 20L * 90L);
    }

    private void returnParticipantsToLobby(List<UUID> uuids, long delayTicks) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (gameManager.getCurrentState() == GameState.RAID || gameManager.getCurrentState() == GameState.WAITING) return;
                for (UUID uid : uuids) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null && p.isOnline() && p.getGameMode() != GameMode.SPECTATOR) {
                        plugin.getRoomManager().teleportToLobby(p, true);
                    }
                }
            }
        }.runTaskLater(plugin, delayTicks);
    }

    public void joinInvasion(Player player) {
        if (!active || battleCenter == null) {
            player.sendMessage(Component.text("現在発生中の突発イベントはありません。", NamedTextColor.GRAY));
            return;
        }
        if (gameManager.getCurrentState() != GameState.DAY && gameManager.getCurrentState() != GameState.NIGHT) {
            player.sendMessage(Component.text("現在は参戦できません。", NamedTextColor.GRAY));
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (plugin.getQuestManager() != null && plugin.getQuestManager().getAnyQuestOfPlayer(player) != null) {
            player.sendMessage(Component.text("⚠ クエスト進行・待機中は参戦できません！", NamedTextColor.RED));
            return;
        }
        participants.add(player.getUniqueId());
        Location safeSpawn = battleCenter.clone().add(0, 0, 11);
        safeSpawn.setYaw(180f);
        player.teleport(safeSpawn);
        player.sendMessage(Component.text("⚔ 盗賊団迎撃戦に参戦しました！全員倒して報酬を獲得せよ！", NamedTextColor.GOLD));
    }

    @EventHandler
    public void onInvasionMobDeath(EntityDeathEvent event) {
        if (!active) return;
        UUID id = event.getEntity().getUniqueId();
        if (!invasionMobs.remove(id)) return;

        event.getDrops().clear();
        event.setDroppedExp(0);
        if (event.getEntity().getKiller() != null) {
            participants.add(event.getEntity().getKiller().getUniqueId());
        }

        if (invasionMobs.isEmpty()) {
            List<UUID> survivors = new ArrayList<>(participants);
            for (UUID uid : survivors) {
                Player p = Bukkit.getPlayer(uid);
                if (p == null || !p.isOnline() || p.getGameMode() == GameMode.SPECTATOR) continue;
                PlayerData pd = playerManager.getPlayerData(uid);
                if (pd != null) {
                    if (!pd.isAlive()) continue;
                    pd.addEmeralds(3000);
                    pd.addPoints(120);
                }
                for (var left : p.getInventory().addItem(ShopManager.createMagicStone(1),
                        GuildAppraiserManager.createUnidentifiedLoot("SILVER")).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
                p.sendMessage(Component.text("🎉 【突発イベント達成】 +3000E / +120pt / 魔石×1 / 銀の秘宝！（まもなく帰還）", NamedTextColor.GOLD));
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
            }
            cleanup();
            returnParticipantsToLobby(survivors, 50L);
            int invasionGauge = gameManager.computeScaledQuestGauge(120, Math.max(1, survivors.size()));
            gameManager.addGuildGauge(invasionGauge, "盗賊団撃退");
        }
    }

    public void cleanup() {
        active = false;
        if (timeoutTask != null) {
            timeoutTask.cancel();
            timeoutTask = null;
        }
        for (UUID id : new ArrayList<>(invasionMobs)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        invasionMobs.clear();
        participants.clear();
        battleCenter = null;
    }
}
