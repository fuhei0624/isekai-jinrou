package com.example.isekaijinro.quest;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.economy.GuildAppraiserManager;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import com.example.isekaijinro.world.ArenaType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.time.Duration;
import java.util.*;

/**
 * クエスト進行管理クラス（54枠GUI経由で受注・乱入・出撃台帳記録・報酬付与を統括）。
 */
public class QuestManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final ArenaBuilder arenaBuilder;
    private final GimmickQuestEngine gimmickEngine;

    private final Map<Location, ActiveQuest> activeQuests = new HashMap<>();
    private final Map<Integer, List<Location>> questPlayerSpawns = new HashMap<>();
    private final Map<Integer, List<Location>> questTargetSpawns = new HashMap<>();
    private final Map<UUID, Location> spawnedQuestMobs = new HashMap<>();
    private final Map<Location, BukkitTask> pendingCountdowns = new HashMap<>();
    private final Map<UUID, BukkitTask> pendingLateJoinTasks = new HashMap<>();
    private final List<BukkitTask> pendingReplenishTasks = new ArrayList<>();
    private final Map<UUID, BossBar> activeBossBars = new HashMap<>();
    private final Map<String, Location> occupiedArenaSlots = new HashMap<>();
    private final Map<Location, Integer> questAssignedSlot = new HashMap<>();
    private final Set<Integer> completedTodayQuestIds = new HashSet<>();
    private final Map<UUID, Long> questCooldownUntil = new HashMap<>();
    private int lastBoardDay = -1;
    private static final long QUEST_END_COOLDOWN_MS = 15_000L;

    private final File dataFile;

    public QuestManager(IsekaiJinroPlugin plugin, GameManager gameManager,
                        PlayerManager playerManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
        this.arenaBuilder = arenaBuilder;
        this.gimmickEngine = new GimmickQuestEngine(plugin, this);
        this.dataFile = new File(plugin.getDataFolder(), "stages.yml");
        loadData();
        startMobMonitor();
    }

    public GimmickQuestEngine getGimmickEngine() {
        return gimmickEngine;
    }

    public void registerExternalQuestMob(UUID mobId, Location signLoc) {
        spawnedQuestMobs.put(mobId, signLoc);
    }

    private String slotKey(ArenaType type, int index) {
        return type.name() + "#" + index;
    }

    public int findFreeArenaSlot(ArenaType type) {
        int total = Math.max(1, arenaBuilder.getArenaSlotCount(type));
        for (int i = 0; i < total; i++) {
            if (!occupiedArenaSlots.containsKey(slotKey(type, i))) {
                return i;
            }
        }
        return -1;
    }

    public boolean hasFreeArenaSlot(ArenaType type) {
        return findFreeArenaSlot(type) >= 0;
    }

    public boolean isArenaOccupied(ArenaType type) {
        return occupiedArenaSlots.containsKey(slotKey(type, 0));
    }

    private void releaseArenaSlot(Location signLoc, ArenaType type) {
        Integer idx = questAssignedSlot.remove(signLoc);
        if (idx != null) {
            occupiedArenaSlots.remove(slotKey(type, idx), signLoc);
        }
    }

    public List<ActiveQuest> getRunningQuests() {
        List<ActiveQuest> list = new ArrayList<>();
        for (ActiveQuest aq : activeQuests.values()) {
            if (aq.isInProgress()) list.add(aq);
        }
        return list;
    }

    private Location getBoardVirtualSignLoc(int questId) {
        Location lobby = arenaBuilder.getLobbySpawn();
        World w = (lobby != null && lobby.getWorld() != null) ? lobby.getWorld() : Bukkit.getWorlds().get(0);
        return new Location(w, questId, 255, questId);
    }

    public ActiveQuest getBoardActiveQuest(int questId) {
        return activeQuests.get(getBoardVirtualSignLoc(questId));
    }

    public boolean isQuestCompletedToday(int questId) {
        return completedTodayQuestIds.contains(questId);
    }

    public long getRemainingQuestCooldownSeconds(UUID playerId) {
        long until = questCooldownUntil.getOrDefault(playerId, 0L);
        long diff = until - System.currentTimeMillis();
        if (diff <= 0L) return 0L;
        return (diff + 999L) / 1000L;
    }

    public void joinOrStartFromBoard(Player player, QuestRegistry.QuestData qData) {
        GameState state = gameManager.getCurrentState();
        boolean isPractice = (state == GameState.WAITING);
        if (state == GameState.RAID) {
            player.sendMessage(Component.text("⚔ 魔王レイド決戦中はクエストを受注できません！", NamedTextColor.RED));
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (!isPractice) {
            PlayerData joinPd = playerManager.getPlayerData(player.getUniqueId());
            if (joinPd != null && (!joinPd.isParticipating() || !joinPd.isAlive())) {
                player.sendMessage(Component.text("👁 観戦中はクエストを受注できません。", NamedTextColor.GRAY));
                return;
            }
            if (gameManager.isDayDiscussionActive()) {
                long left = gameManager.getRemainingDayDiscussionSeconds();
                player.sendMessage(Component.text("💬 朝の話し合いタイム中です！（クエスト解禁まであと " + left + "秒）", NamedTextColor.AQUA));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            if (isQuestCompletedToday(qData.id)) {
                player.sendMessage(Component.text("✅ 「" + qData.title + "」は本日クリア済みです！（次の日にクエストが更新されます）", NamedTextColor.GRAY));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            long cdSec = getRemainingQuestCooldownSeconds(player.getUniqueId());
            if (cdSec > 0) {
                player.sendMessage(Component.text("⏳ クエスト終了後のクールダウン中です！（あと " + cdSec + "秒）", NamedTextColor.YELLOW));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            if (qData.nightOnly && state != GameState.NIGHT) {
                player.sendMessage(Component.text("🌙 このクエストは夜フェーズ限定です！", NamedTextColor.DARK_PURPLE));
                return;
            }
        } else if (plugin.getWaitingParkourManager() != null) {
            plugin.getWaitingParkourManager().cancelParkour(player);
        }
        if (pendingLateJoinTasks.containsKey(player.getUniqueId())) {
            player.sendMessage(Component.text("⏳ すでにクエスト出発カウントダウン中です！", NamedTextColor.YELLOW));
            return;
        }
        ActiveQuest alreadyJoined = getAnyQuestOfPlayer(player);
        if (alreadyJoined != null) {
            if (alreadyJoined.getQuestId() == qData.id && !alreadyJoined.isInProgress()) {
                player.sendMessage(Component.text("⏳ すでに「" + alreadyJoined.getQuestName() + "」の出発待機中です！", NamedTextColor.YELLOW));
            } else {
                player.sendMessage(Component.text("⚠ すでに「" + alreadyJoined.getQuestName() + "」を受注・進行中です！同時に複数クエストは受けられません。", NamedTextColor.RED));
            }
            return;
        }

        Location vLoc = getBoardVirtualSignLoc(qData.id);
        ActiveQuest existing = activeQuests.get(vLoc);
        if (existing != null && existing.isFull()) {
            player.sendMessage(Component.text("⚠ 「" + qData.title + "」は定員満員です！（上限: " + existing.getMaxPlayers() + "人）", NamedTextColor.RED));
            return;
        }
        if ((existing == null || !existing.isInProgress()) && !pendingCountdowns.containsKey(vLoc) && !hasFreeArenaSlot(qData.arenaType)) {
            player.sendMessage(Component.text("⚠ このアリーナ（「" + qData.arenaType.getDisplayName() + "」）は全ウィング満員です！", NamedTextColor.RED));
            return;
        }

        ActiveQuest aq = activeQuests.computeIfAbsent(vLoc, k ->
                new ActiveQuest(qData.id, vLoc, qData.title, qData.type, qData.rank,
                        qData.requiredAmount, qData.rewardEmeralds, qData.rewardPoints, qData.gaugeReward,
                        qData.targetEntity, qData.targetMaterial, qData.arenaType, qData.nightOnly, qData.maxPlayers));
        aq.addPlayer(player.getUniqueId());
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);

        if (aq.isInProgress()) {
            player.sendMessage(Component.text(
                    (isPractice ? "🧪 練習クエスト「" : "進行中のクエスト「") + qData.title + "」への合流を受注しました！8秒後に出発します。",
                    NamedTextColor.LIGHT_PURPLE));
            final boolean practiceSnap = isPractice;
            BukkitTask lateTask = new BukkitRunnable() {
                int countdown = 8;

                @Override
                public void run() {
                    if (!player.isOnline() || player.getGameMode() == GameMode.SPECTATOR
                            || !activeQuests.containsKey(vLoc) || !aq.isInProgress()) {
                        pendingLateJoinTasks.remove(player.getUniqueId());
                        aq.removePlayer(player.getUniqueId());
                        cancel();
                        return;
                    }
                    if (countdown > 0) {
                        player.sendActionBar(Component.text("出発まで... " + countdown + "秒", NamedTextColor.YELLOW));
                        countdown--;
                    } else {
                        pendingLateJoinTasks.remove(player.getUniqueId());
                        if (practiceSnap) {
                            givePracticeGear(player);
                        }
                        if (qData.type != QuestType.COLLAPSE_RUN) {
                            int slotIdx = questAssignedSlot.getOrDefault(vLoc, 0);
                            Location teleportLoc = resolvePlayerSpawn(qData, slotIdx);
                            if (teleportLoc != null) player.teleport(teleportLoc);
                        }
                        gimmickEngine.onLateJoin(player, aq);
                        if (!practiceSnap && plugin.getInvestigationLedger() != null) {
                            plugin.getInvestigationLedger().recordQuestLateJoin(qData.title, player.getUniqueId());
                        }
                        cancel();
                    }
                }
            }.runTaskTimer(plugin, 0L, 20L);
            pendingLateJoinTasks.put(player.getUniqueId(), lateTask);
            return;
        }

        player.sendMessage(Component.text(
                (isPractice ? "🧪 練習クエスト「" : "📜 「") + qData.title + "」を受注しました！",
                NamedTextColor.GREEN));
        if (pendingCountdowns.containsKey(vLoc)) {
            player.sendMessage(Component.text("既存のパーティに合流しました！まもなく出発します。", NamedTextColor.YELLOW));
            return;
        }

        BukkitTask task = new BukkitRunnable() {
            int countdown = 8;

            @Override
            public void run() {
                if (countdown > 0) {
                    for (UUID id : aq.getParticipants()) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.sendActionBar(Component.text("出発まで... " + countdown + "秒", NamedTextColor.YELLOW));
                    }
                    countdown--;
                } else {
                    pendingCountdowns.remove(vLoc);
                    executeQuestStart(aq, qData, vLoc, null);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
        pendingCountdowns.put(vLoc, task);
    }

    private Location resolvePlayerSpawn(QuestRegistry.QuestData qData, int slotIndex) {
        List<Location> custom = questPlayerSpawns.get(qData.id);
        if (custom != null && !custom.isEmpty()) {
            return custom.get(new Random().nextInt(custom.size()));
        }
        ArenaBuilder.ArenaSlot slot = arenaBuilder.getArenaSlot(qData.arenaType, slotIndex);
        return slot != null ? slot.playerSpawn().clone() : arenaBuilder.getArenaPlayerSpawn(qData.arenaType);
    }

    private List<Location> resolveTargetSpawns(QuestRegistry.QuestData qData, int slotIndex) {
        List<Location> custom = questTargetSpawns.get(qData.id);
        if (custom != null && !custom.isEmpty()) return custom;
        ArenaBuilder.ArenaSlot slot = arenaBuilder.getArenaSlot(qData.arenaType, slotIndex);
        return slot != null ? slot.targetSpawns() : arenaBuilder.getArenaTargetSpawns(qData.arenaType);
    }

    public void executeQuestStart(ActiveQuest aq, QuestRegistry.QuestData qData, Location signLoc, Player singlePlayer) {
        aq.setInProgress(true);

        List<UUID> targets = (singlePlayer != null)
                ? List.of(singlePlayer.getUniqueId())
                : new ArrayList<>(aq.getParticipants());

        int slotIdx = findFreeArenaSlot(qData.arenaType);
        if (slotIdx < 0) {
            for (UUID id : targets) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.sendMessage(Component.text("⚠ アリーナが満員のため出発できませんでした。", NamedTextColor.RED));
            }
            aq.setInProgress(false);
            activeQuests.remove(signLoc);
            return;
        }

        Location pSpawn = resolvePlayerSpawn(qData, slotIdx);
        List<Location> tSpawns = resolveTargetSpawns(qData, slotIdx);
        ArenaBuilder.ArenaSlot arenaSlot = arenaBuilder.getArenaSlot(qData.arenaType, slotIdx);
        Location center = (arenaSlot != null && arenaSlot.center() != null) ? arenaSlot.center().clone() : null;
        if (center == null && pSpawn != null) center = pSpawn.clone();

        if (pSpawn == null) {
            for (UUID id : targets) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.sendMessage(Component.text("⚠ ステージが未設定です。OPが『主催者メニュー』からワールド構築を実行してください。", NamedTextColor.RED));
            }
            aq.setInProgress(false);
            activeQuests.remove(signLoc);
            return;
        }

        occupiedArenaSlots.put(slotKey(qData.arenaType, slotIdx), signLoc);
        questAssignedSlot.put(signLoc, slotIdx);

        boolean isPractice = (gameManager.getCurrentState() == GameState.WAITING);
        for (UUID id : targets) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                if (isPractice) {
                    givePracticeGear(p);
                }
                p.teleport(pSpawn);
            }
        }

        if (!isPractice && plugin.getInvestigationLedger() != null) {
            plugin.getInvestigationLedger().recordQuestDepart(qData.title, targets);
        }

        if (gimmickEngine.handlesType(qData.type)) {
            gimmickEngine.startGimmick(aq, qData, center, pSpawn, tSpawns);
            return;
        }

        List<Location> selectedSpawns = !tSpawns.isEmpty() ? tSpawns : List.of(pSpawn);
        int toSpawn = (qData.type == QuestType.BOSS) ? 1 : qData.requiredAmount;

        for (int i = 0; i < toSpawn; i++) {
            Location loc = selectedSpawns.get(i % selectedSpawns.size());
            LivingEntity mob = (LivingEntity) loc.getWorld().spawnEntity(loc, qData.targetEntity);
            mob.customName(Component.text("【" + qData.rank + "級】" + qData.title, NamedTextColor.DARK_RED));
            mob.setCustomNameVisible(true);

            if (mob instanceof org.bukkit.entity.Piglin piglin) piglin.setImmuneToZombification(true);
            if (mob instanceof org.bukkit.entity.PiglinBrute brute) brute.setImmuneToZombification(true);
            if (mob instanceof org.bukkit.entity.Hoglin hoglin) hoglin.setImmuneToZombification(true);

            if (qData.type == QuestType.BOSS) {
                AttributeUtil.setScale(mob, 2.0);
            }

            double hp = 20, dmg = 2;
            switch (qData.rank) {
                case "D" -> { hp = 35; dmg = 4; }
                case "C" -> { hp = 70; dmg = 7; }
                case "B" -> { hp = 160; dmg = 11; }
                case "A" -> { hp = 320; dmg = 15; }
            }
            if (qData.type == QuestType.BOSS) {
                hp *= 1.5;
                dmg *= 1.3;
            }
            // 人数増加に応じて敵HPを緩やかにスケール
            double partyMult = 1.0 + Math.max(0, targets.size() - 1) * 0.30;
            hp *= partyMult;
            AttributeUtil.setMaxHealth(mob, hp);
            AttributeUtil.setAttackDamage(mob, dmg);
            if (plugin.getMobAppearanceManager() != null) {
                plugin.getMobAppearanceManager().customizeQuestMob(mob, qData, hp);
            }

            spawnedQuestMobs.put(mob.getUniqueId(), signLoc);

            if (qData.type == QuestType.BOSS) {
                loc.getWorld().strikeLightningEffect(loc);
                loc.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 1, 0), 3, 0.5, 0.5, 0.5, 0.1);
                loc.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 1, 0), 40, 1, 1, 1, 0.05);

                BossBar bar = Bukkit.createBossBar("【" + qData.rank + "級】" + qData.title, BarColor.RED, BarStyle.SEGMENTED_10);
                final double finalHp = hp;
                final LivingEntity finalMob = mob;
                activeBossBars.put(mob.getUniqueId(), bar);

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (finalMob.isDead() || !finalMob.isValid()) {
                            bar.removeAll();
                            bar.setVisible(false);
                            activeBossBars.remove(finalMob.getUniqueId());
                            cancel();
                            return;
                        }
                        double progress = finalMob.getHealth() / finalHp;
                        bar.setProgress(Math.max(0, Math.min(1, progress)));
                        Set<UUID> participants = new HashSet<>(aq.getParticipants());
                        for (UUID uid : participants) {
                            Player bp = Bukkit.getPlayer(uid);
                            if (bp != null && !bar.getPlayers().contains(bp)) bar.addPlayer(bp);
                        }
                        for (Player bp : new ArrayList<>(bar.getPlayers())) {
                            if (!participants.contains(bp.getUniqueId())) bar.removePlayer(bp);
                        }
                    }
                }.runTaskTimer(plugin, 0L, 10L);
            }
        }

        if (qData.type == QuestType.BOSS) {
            for (UUID uid : targets) {
                Player p = Bukkit.getPlayer(uid);
                if (p == null) continue;
                p.showTitle(Title.title(
                        Component.text("⚔ BOSS BATTLE ⚔", NamedTextColor.DARK_RED),
                        Component.text(qData.title, NamedTextColor.RED),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.7f);
            }
        }
        broadcastProgress(aq);
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        UUID mobId = event.getEntity().getUniqueId();
        Location signLoc = spawnedQuestMobs.remove(mobId);
        if (signLoc == null) return;

        event.getDrops().clear();
        event.setDroppedExp(0);

        ActiveQuest quest = activeQuests.get(signLoc);
        if (quest == null) return;

        Player killer = event.getEntity().getKiller();
        quest.addProgress(1);
        broadcastProgress(quest);

        if (killer != null && gameManager.getCurrentState() != GameState.WAITING) {
            if (quest.getQuestType() == QuestType.BOSS
                    || quest.getQuestType() == QuestType.NIGHT_BOUNTY
                    || (quest.getQuestType() == QuestType.BOSS_RUSH && quest.isCompleted())) {
                String tier = quest.getRank().equals("A") ? "GOLD" : "SILVER";
                killer.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot(tier));
                killer.sendMessage(Component.text("💎 ボスが『未鑑定の秘宝』をドロップした！鑑定士に見せよう！", NamedTextColor.AQUA));
                rollBossRareDrop(quest, killer);
            } else {
                boolean highRank = quest.getRank().equals("C") || quest.getRank().equals("B") || quest.getRank().equals("A");
                int dropChance = highRank ? 30 : 25;
                if (new Random().nextInt(100) < dropChance) {
                    String tier = highRank ? "SILVER" : "BRONZE";
                    killer.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot(tier));
                    killer.sendActionBar(Component.text("📦 未鑑定の魔物素材をドロップした！", NamedTextColor.YELLOW));
                }
            }
        }
        if (quest.isCompleted()) {
            completeQuest(quest, signLoc);
        }
    }

    private void rollBossRareDrop(ActiveQuest quest, Player killer) {
        String name = quest.getQuestName();
        Random r = new Random();
        ItemStack drop = null;
        int chance = 45;

        if (quest.getQuestType() == QuestType.NIGHT_BOUNTY) {
            drop = GimmickQuestEngine.createLegendaryNightDrop();
            chance = 75;
        } else if (quest.getQuestType() == QuestType.BOSS_RUSH) {
            drop = GimmickQuestEngine.createLegendaryNightDrop();
            chance = quest.getRank().equals("A") ? 65 : 40;
        } else if (name.contains("ラヴェジャー")) {
            drop = r.nextBoolean() ? LegendaryWeaponManager.createHeavyMace() : LegendaryWeaponManager.createExplosiveCrossbow();
        } else if (name.contains("ブレイズ")) {
            drop = r.nextBoolean() ? LegendaryWeaponManager.createFlameSword() : LegendaryWeaponManager.createShadowDagger();
        } else if (name.contains("アイアンゴーレム")) {
            drop = r.nextBoolean() ? LegendaryWeaponManager.createAegisShield() : ArtifactManager.createCrystal();
        } else if (name.contains("エルダーガーディアン")) {
            int roll = r.nextInt(4);
            drop = switch (roll) {
                case 0 -> LegendaryWeaponManager.createStarStaff();
                case 1 -> LegendaryWeaponManager.createSilenceBow();
                case 2 -> ArtifactManager.createPhoenixFeather();
                default -> ArtifactManager.createDivinationScroll();
            };
        }

        if (drop != null && r.nextInt(100) < chance) {
            killer.getInventory().addItem(drop);
            String dn = PlainTextComponentSerializer.plainText().serialize(
                    drop.getItemMeta() != null && drop.getItemMeta().displayName() != null
                            ? drop.getItemMeta().displayName() : Component.text("レアアイテム"));
            killer.sendMessage(Component.text("✦ レアドロップ！『" + dn + "』を入手した！", NamedTextColor.GOLD));
            killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (player.isOp() && isStageWand(held)) {
            event.setCancelled(true);
            handleWandInteract(event, player, held);
            return;
        }

        ActiveQuest quest = getQuestOfPlayer(player);
        if (quest == null) return;

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            if (gimmickEngine.handleBlockInteract(player, quest, event.getClickedBlock())) {
                event.setCancelled(true);
            }
        }
    }

    public void completeQuest(ActiveQuest quest, Location signLoc) {
        if (!activeQuests.containsKey(signLoc)) return;
        activeQuests.remove(signLoc);
        gimmickEngine.cleanupSession(signLoc);
        releaseArenaSlot(signLoc, quest.getArenaType());
        List<UUID> survivors = new ArrayList<>(quest.getParticipants());

        if (gameManager.getCurrentState() == GameState.WAITING) {
            for (UUID id : survivors) {
                Player p = Bukkit.getPlayer(id);
                if (p == null) continue;
                cleanTempQuestItems(p);
                p.setHealth(AttributeUtil.getMaxHealth(p));
                p.setFoodLevel(20);
                p.showTitle(Title.title(
                        Component.text("🏆 クエスト練習クリア！", NamedTextColor.GOLD),
                        Component.text(quest.getQuestName(), NamedTextColor.YELLOW)));
                p.sendMessage(Component.text("🧪 練習クエスト「" + quest.getQuestName() + "」をクリアしました！（まもなく待機ロビーへ戻ります）", NamedTextColor.GREEN));
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                final UUID targetUuid = id;
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        Player online = Bukkit.getPlayer(targetUuid);
                        if (online != null && online.isOnline() && gameManager.getCurrentState() == GameState.WAITING) {
                            returnToWaitingLobby(online);
                        }
                    }
                }.runTaskLater(plugin, 40L);
            }
            return;
        }

        completedTodayQuestIds.add(quest.getQuestId());
        long cdEnd = System.currentTimeMillis() + QUEST_END_COOLDOWN_MS;
        scheduleQuestReplenish(quest.getQuestId());

        if (plugin.getInvestigationLedger() != null) {
            plugin.getInvestigationLedger().recordQuestComplete(quest.getQuestName(), survivors);
        }

        Random rng = new Random();
        String rank = quest.getRank();
        boolean isGimmick = quest.getQuestType() != QuestType.SUBJUGATION
                && quest.getQuestType() != QuestType.BOSS
                && quest.getQuestType() != QuestType.BOSS_RUSH
                && quest.getQuestType() != QuestType.NIGHT_BOUNTY;

        for (UUID id : survivors) {
            questCooldownUntil.put(id, cdEnd);
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            cleanTempQuestItems(p);
            PlayerData data = playerManager.getPlayerData(p.getUniqueId());
            if (data != null) {
                data.addEmeralds(quest.getRewardEmeralds());
                data.addPoints(quest.getRewardPoints());
                data.addQuestCompleted();
            }

            p.showTitle(Title.title(
                    Component.text("クエスト達成！", NamedTextColor.GOLD),
                    Component.text(quest.getQuestName(), NamedTextColor.YELLOW)));
            p.sendMessage(Component.text("報酬: " + quest.getRewardEmeralds() + "E / " + quest.getRewardPoints() + "pt を獲得！", NamedTextColor.GREEN));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);

            // ランク別ドロップバランス（E級では魔石や遺物を出さない）
            switch (rank) {
                case "E" -> {
                    if (isGimmick && rng.nextInt(100) < 50) {
                        p.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot("BRONZE"));
                    }
                }
                case "D" -> {
                    if (isGimmick || quest.getQuestType() != QuestType.SUBJUGATION) {
                        p.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot("BRONZE"));
                    }
                    if (isGimmick && rng.nextInt(100) < 25) {
                        p.getInventory().addItem(ShopManager.createMagicStone(1));
                        p.sendMessage(Component.text("魔石 ×1 を獲得した！", NamedTextColor.LIGHT_PURPLE));
                    }
                }
                case "C" -> {
                    p.getInventory().addItem(ShopManager.createMagicStone(1));
                    p.sendMessage(Component.text("魔石 ×1 を獲得した！", NamedTextColor.LIGHT_PURPLE));
                    if (rng.nextInt(100) < 60) {
                        p.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot("SILVER"));
                    }
                }
                case "B" -> {
                    int stones = quest.getQuestType() == QuestType.BOSS ? 2 : 1;
                    p.getInventory().addItem(ShopManager.createMagicStone(stones));
                    p.sendMessage(Component.text("魔石 ×" + stones + " を獲得した！", NamedTextColor.LIGHT_PURPLE));
                    p.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot("SILVER"));
                    if (rng.nextInt(100) < 20) {
                        p.getInventory().addItem(ArtifactManager.getRandomArtifact());
                        p.sendMessage(Component.text("✨ 達成報酬で特殊アイテムを獲得した！", NamedTextColor.GOLD));
                    }
                }
                default -> { // A級以上
                    int stones = (quest.getQuestType() == QuestType.BOSS || quest.getQuestType() == QuestType.NIGHT_BOUNTY) ? 3 : 2;
                    p.getInventory().addItem(ShopManager.createMagicStone(stones));
                    p.sendMessage(Component.text("魔石 ×" + stones + " を獲得した！", NamedTextColor.LIGHT_PURPLE));
                    p.getInventory().addItem(GuildAppraiserManager.createUnidentifiedLoot("GOLD"));
                    if (rng.nextInt(100) < 35) {
                        p.getInventory().addItem(ArtifactManager.getRandomArtifact());
                        p.sendMessage(Component.text("✨ 達成報酬で特殊アイテムを獲得した！", NamedTextColor.GOLD));
                    }
                }
            }

            p.sendActionBar(Component.text("✨ まもなくロビーへ帰還します...", NamedTextColor.AQUA));
            final UUID targetUuid = id;
            new BukkitRunnable() {
                @Override
                public void run() {
                    Player online = Bukkit.getPlayer(targetUuid);
                    GameState st = gameManager.getCurrentState();
                    if (online != null && online.isOnline()
                            && st != GameState.RAID && st != GameState.WAITING
                            && online.getGameMode() != GameMode.SPECTATOR) {
                        plugin.getRoomManager().teleportToLobby(online, true);
                    }
                }
            }.runTaskLater(plugin, 40L);
        }

        if (quest.getGaugeReward() > 0) {
            int scaledGauge = gameManager.computeScaledQuestGauge(quest.getRewardPoints(), Math.max(1, survivors.size()));
            gameManager.addGuildGauge(scaledGauge, quest.getQuestName());
        }
    }

    public void failQuest(ActiveQuest quest, Location signLoc, String reason) {
        gimmickEngine.cleanupSession(signLoc);
        releaseArenaSlot(signLoc, quest.getArenaType());
        boolean isPractice = (gameManager.getCurrentState() == GameState.WAITING);
        if (!isPractice && plugin.getInvestigationLedger() != null) {
            plugin.getInvestigationLedger().recordQuestFail(quest.getQuestName(), reason);
        }
        activeQuests.remove(signLoc);

        for (UUID id : new ArrayList<>(quest.getParticipants())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                cleanTempQuestItems(p);
                if (isPractice) {
                    p.setHealth(AttributeUtil.getMaxHealth(p));
                    p.setFoodLevel(20);
                    p.sendMessage(Component.text("❌ クエスト練習失敗: " + reason, NamedTextColor.RED));
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 0.8f);
                    returnToWaitingLobby(p);
                } else {
                    p.sendMessage(Component.text("❌ クエスト失敗: " + reason, NamedTextColor.RED));
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 0.8f);
                    questCooldownUntil.put(id, System.currentTimeMillis() + QUEST_END_COOLDOWN_MS);
                    plugin.getRoomManager().teleportToLobby(p, true);
                }
            }
        }
    }

    private void givePracticeGear(Player player) {
        for (ItemStack it : player.getInventory().getContents()) {
            if (it != null && it.getType() == Material.IRON_SWORD && ItemKeyUtil.hasId(it, ItemKeyUtil.TEMP_QUEST_TOOL)) {
                return;
            }
        }
        ItemStack sword = tagPracticeItem(new ItemStack(Material.IRON_SWORD), "🧪 練習用の鉄の剣");
        ItemStack bow = tagPracticeItem(new ItemStack(Material.BOW), "🧪 練習用の弓");
        ItemStack arrows = tagPracticeItem(new ItemStack(Material.ARROW, 32), "🧪 練習用の矢");
        ItemStack bread = tagPracticeItem(new ItemStack(Material.BREAD, 8), "🧪 練習用のパン");
        player.getInventory().addItem(sword, bow, arrows, bread);

        var inv = player.getInventory();
        if (inv.getHelmet() == null || inv.getHelmet().getType().isAir()) {
            inv.setHelmet(tagPracticeItem(new ItemStack(Material.IRON_HELMET), "🧪 練習用の鉄兜"));
        }
        if (inv.getChestplate() == null || inv.getChestplate().getType().isAir()) {
            inv.setChestplate(tagPracticeItem(new ItemStack(Material.IRON_CHESTPLATE), "🧪 練習用の鉄胸当て"));
        }
        if (inv.getLeggings() == null || inv.getLeggings().getType().isAir()) {
            inv.setLeggings(tagPracticeItem(new ItemStack(Material.IRON_LEGGINGS), "🧪 練習用の鉄脚甲"));
        }
        if (inv.getBoots() == null || inv.getBoots().getType().isAir()) {
            inv.setBoots(tagPracticeItem(new ItemStack(Material.IRON_BOOTS), "🧪 練習用の鉄ブーツ"));
        }
        player.sendMessage(Component.text("🧪 練習用の鉄装備・弓・パンを貸与しました（終了時に自動回収されます）", NamedTextColor.AQUA));
    }

    private ItemStack tagPracticeItem(ItemStack item, String name) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.AQUA));
            meta.lore(List.of(Component.text("待機中クエスト練習用の貸与装備（終了時に自動回収）", NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.TEMP_QUEST_TOOL);
    }

    private void returnToWaitingLobby(Player player) {
        Location waitSpawn = arenaBuilder.getWaitingLobbySpawn();
        if (waitSpawn == null) waitSpawn = arenaBuilder.getLobbySpawn();
        if (waitSpawn != null) {
            player.teleport(waitSpawn);
        }
        player.setGameMode(GameMode.ADVENTURE);
        if (plugin.getLobbyMenuManager() != null) {
            plugin.getLobbyMenuManager().giveLobbyItems(player);
        }
    }

    public void leavePracticeQuest(Player player) {
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        ActiveQuest q = getAnyQuestOfPlayer(player);
        removeActiveQuest(player);
        player.setHealth(AttributeUtil.getMaxHealth(player));
        player.setFoodLevel(20);
        returnToWaitingLobby(player);
        if (q != null) {
            player.sendMessage(Component.text("⛅ クエスト練習「" + q.getQuestName() + "」を終了して待機ロビーへ戻りました。", NamedTextColor.YELLOW));
        } else {
            player.sendMessage(Component.text("⛅ 待機ロビーへ戻りました。", NamedTextColor.YELLOW));
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
    }

    private void scheduleQuestReplenish(int clearedQuestId) {
        int scheduledDay = gameManager.getCurrentDay();
        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                GameState st = gameManager.getCurrentState();
                if (st != GameState.DAY && st != GameState.NIGHT) return;
                if (gameManager.getCurrentDay() != scheduledDay) return;
                if (plugin.getQuestBoardGUI() == null) return;
                QuestRegistry.QuestData added = plugin.getQuestBoardGUI().replenishClearedQuest(
                        clearedQuestId, gameManager.getDailyRank(), st == GameState.NIGHT);
                if (added != null) {
                    completedTodayQuestIds.remove(added.id);
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (p.getGameMode() == GameMode.SPECTATOR) continue;
                        if (arenaBuilder != null && arenaBuilder.isInLobbySafeZone(p.getLocation())) {
                            p.sendMessage(Component.text("📜 ギルド掲示板に新クエスト「" + added.title + "」が張り出されました！", NamedTextColor.AQUA));
                        }
                    }
                }
            }
        }.runTaskLater(plugin, 20L * 30L);
        pendingReplenishTasks.add(task);
    }

    public void cleanTempQuestItems(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (ItemKeyUtil.hasId(item, ItemKeyUtil.QUEST_GATHER_ONLY)
                    || ItemKeyUtil.hasId(item, ItemKeyUtil.TEMP_QUEST_TOOL)) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    public void broadcastProgress(ActiveQuest quest) {
        for (UUID id : quest.getParticipants()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.sendActionBar(Component.text("進捗: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount(), NamedTextColor.AQUA));
            }
        }
    }

    public void refreshAllQuests(int day, String dailyRank, boolean isNight) {
        for (Iterator<Map.Entry<Location, ActiveQuest>> it = activeQuests.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Location, ActiveQuest> e = it.next();
            if (!e.getValue().isInProgress()) {
                BukkitTask pending = pendingCountdowns.remove(e.getKey());
                if (pending != null) pending.cancel();
                it.remove();
            }
        }
        if (plugin.getQuestBoardGUI() != null) {
            if (day != lastBoardDay) {
                lastBoardDay = day;
                completedTodayQuestIds.clear();
                plugin.getQuestBoardGUI().refreshBoardQuests(dailyRank, isNight);
            } else if (isNight) {
                plugin.getQuestBoardGUI().appendNightQuests();
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  ステージ登録ワンド（カスタム上書き用）
    // ════════════════════════════════════════════════════════════
    public ItemStack createStageWand(int questId) {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        meta.displayName(Component.text("ステージ登録の杖", NamedTextColor.GOLD));
        meta.lore(List.of(
                Component.text("クエストID: " + questId, NamedTextColor.YELLOW),
                Component.text("右クリック(地面): プレイヤー湧き点を登録", NamedTextColor.GREEN),
                Component.text("スニーク+右クリック(地面): ターゲット湧き点を追加", NamedTextColor.RED),
                Component.text("左クリック: 現在の登録数を確認", NamedTextColor.AQUA),
                Component.text("スニーク+左クリック: 湧き点を全消去", NamedTextColor.DARK_RED)
        ));
        wand.setItemMeta(meta);
        return wand;
    }

    private boolean isStageWand(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD) return false;
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).contains("ステージ登録の杖");
    }

    private int getWandQuestId(ItemStack item) {
        if (!item.hasItemMeta() || item.getItemMeta().lore() == null) return -1;
        for (Component lore : item.getItemMeta().lore()) {
            String text = PlainTextComponentSerializer.plainText().serialize(lore);
            if (text.startsWith("クエストID: ")) {
                try { return Integer.parseInt(text.replace("クエストID: ", "").trim()); } catch (Exception ignored) {}
            }
        }
        return -1;
    }

    private void handleWandInteract(PlayerInteractEvent event, Player player, ItemStack wand) {
        int questId = getWandQuestId(wand);
        if (questId < 0) return;

        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(questId);
        String questName = (qData != null) ? qData.title : "不明";
        Action action = event.getAction();

        if (action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR) {
            if (player.isSneaking()) {
                clearSpawns(questId);
                player.sendMessage(Component.text("[" + questId + ":" + questName + "] 湧き点をすべて消去しました！", NamedTextColor.DARK_RED));
            } else {
                List<Location> pSpawns = questPlayerSpawns.getOrDefault(questId, new ArrayList<>());
                List<Location> tSpawns = questTargetSpawns.getOrDefault(questId, new ArrayList<>());
                player.sendMessage(Component.text("━━ [" + questId + "] " + questName + " ━━", NamedTextColor.GOLD));
                player.sendMessage(Component.text("  プレイヤー湧き点: " + pSpawns.size() + " 点 / ターゲット: " + tSpawns.size() + " 点", NamedTextColor.GREEN));
            }
            return;
        }

        if (event.getClickedBlock() == null) return;
        Location loc = event.getClickedBlock().getLocation().add(0.5, 1, 0.5);
        loc.setYaw(player.getLocation().getYaw());
        loc.setPitch(player.getLocation().getPitch());

        if (player.isSneaking()) {
            addTargetSpawn(questId, loc);
            player.sendMessage(Component.text("[" + questId + "] ターゲット湧き点を追加！", NamedTextColor.RED));
        } else {
            questPlayerSpawns.put(questId, new ArrayList<>(List.of(loc)));
            saveData();
            player.sendMessage(Component.text("[" + questId + "] プレイヤー湧き点を設定！", NamedTextColor.GREEN));
        }
    }

    private void addPlayerSpawn(int questId, Location loc) {
        questPlayerSpawns.computeIfAbsent(questId, k -> new ArrayList<>()).add(loc);
        saveData();
    }

    private void addTargetSpawn(int questId, Location loc) {
        questTargetSpawns.computeIfAbsent(questId, k -> new ArrayList<>()).add(loc);
        saveData();
    }

    private void clearSpawns(int questId) {
        questPlayerSpawns.remove(questId);
        questTargetSpawns.remove(questId);
        saveData();
    }

    public void setPlayerSpawn(int questId, Location loc) { addPlayerSpawn(questId, loc); }
    public void setTargetSpawn(int questId, Location loc) { addTargetSpawn(questId, loc); }
    public void clearStage(int questId) { clearSpawns(questId); }

    public ActiveQuest getQuestOfPlayer(Player player) {
        for (ActiveQuest aq : activeQuests.values()) {
            if (aq.isInProgress() && aq.getParticipants().contains(player.getUniqueId())) return aq;
        }
        return null;
    }

    public ActiveQuest getAnyQuestOfPlayer(Player player) {
        for (ActiveQuest aq : activeQuests.values()) {
            if (aq.getParticipants().contains(player.getUniqueId())) return aq;
        }
        return null;
    }

    public void removeActiveQuest(Player player) {
        BukkitTask lt = pendingLateJoinTasks.remove(player.getUniqueId());
        if (lt != null) lt.cancel();
        cleanTempQuestItems(player);
        List<ActiveQuest> emptyToAbort = new ArrayList<>();
        for (ActiveQuest aq : activeQuests.values()) {
            if (aq.getParticipants().contains(player.getUniqueId())) {
                if (aq.isInProgress() && gameManager.getCurrentState() != GameState.WAITING && plugin.getInvestigationLedger() != null) {
                    plugin.getInvestigationLedger().recordQuestEarlyReturn(aq.getQuestName(), player.getUniqueId());
                }
                aq.removePlayer(player.getUniqueId());
                if (aq.getParticipants().isEmpty()) {
                    emptyToAbort.add(aq);
                }
            }
        }
        for (ActiveQuest aq : emptyToAbort) {
            abortEmptyQuest(aq);
        }
    }

    private void abortEmptyQuest(ActiveQuest aq) {
        Location signLoc = aq.getSignLocation();
        gimmickEngine.cleanupSession(signLoc);
        releaseArenaSlot(signLoc, aq.getArenaType());
        BukkitTask pending = pendingCountdowns.remove(signLoc);
        if (pending != null) pending.cancel();

        for (Iterator<Map.Entry<UUID, Location>> it = spawnedQuestMobs.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Location> entry = it.next();
            if (signLoc.equals(entry.getValue())) {
                org.bukkit.entity.Entity e = Bukkit.getEntity(entry.getKey());
                if (e != null) e.remove();
                BossBar bar = activeBossBars.remove(entry.getKey());
                if (bar != null) {
                    bar.removeAll();
                    bar.setVisible(false);
                }
                it.remove();
            }
        }
        activeQuests.remove(signLoc);
    }

    public void forceStartQuest(Player player, int questId) {
        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(questId);
        if (qData == null) {
            player.sendMessage(Component.text("クエストID " + questId + " は存在しません。", NamedTextColor.RED));
            return;
        }
        removeActiveQuest(player);
        Location dummySignLoc = player.getLocation().clone().add(0, 200, 0);
        ActiveQuest aq = new ActiveQuest(qData.id, dummySignLoc, qData.title, qData.type, qData.rank,
                qData.requiredAmount, qData.rewardEmeralds, qData.rewardPoints, qData.gaugeReward,
                qData.targetEntity, qData.targetMaterial, qData.arenaType, qData.nightOnly, qData.maxPlayers);
        aq.addPlayer(player.getUniqueId());
        activeQuests.put(dummySignLoc, aq);
        player.sendMessage(Component.text("【デバッグ】「" + qData.title + "」を強制開始します。", NamedTextColor.LIGHT_PURPLE));
        executeQuestStart(aq, qData, dummySignLoc, player);
    }

    private void startMobMonitor() {
        new BukkitRunnable() {
            @Override
            public void run() {
                spawnedQuestMobs.keySet().removeIf(id -> {
                    org.bukkit.entity.Entity e = Bukkit.getEntity(id);
                    return e == null || e.isDead();
                });
                // 討伐/ボス系で全MOBが消滅(デスポーン等)したまま残ったクエストを救済完了
                for (Map.Entry<Location, ActiveQuest> entry : new ArrayList<>(activeQuests.entrySet())) {
                    ActiveQuest aq = entry.getValue();
                    if (!aq.isInProgress()) continue;
                    if (aq.getQuestType() == QuestType.SUBJUGATION || aq.getQuestType() == QuestType.BOSS) {
                        boolean anyLeft = spawnedQuestMobs.values().contains(entry.getKey());
                        if (!anyLeft && !aq.getParticipants().isEmpty()) {
                            aq.setProgress(aq.getRequiredAmount());
                            completeQuest(aq, entry.getKey());
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 100L, 100L);
    }

    public void resetAllQuests() {
        gimmickEngine.cleanupAll();
        for (BossBar bar : activeBossBars.values()) {
            bar.removeAll();
            bar.setVisible(false);
        }
        activeBossBars.clear();
        for (UUID id : new ArrayList<>(spawnedQuestMobs.keySet())) {
            org.bukkit.entity.Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        spawnedQuestMobs.clear();
        for (BukkitTask t : pendingCountdowns.values()) t.cancel();
        pendingCountdowns.clear();
        for (BukkitTask t : pendingLateJoinTasks.values()) t.cancel();
        pendingLateJoinTasks.clear();
        for (BukkitTask t : pendingReplenishTasks) t.cancel();
        pendingReplenishTasks.clear();
        activeQuests.clear();
        occupiedArenaSlots.clear();
        questAssignedSlot.clear();
        completedTodayQuestIds.clear();
        questCooldownUntil.clear();
        lastBoardDay = -1;
        for (Player p : Bukkit.getOnlinePlayers()) {
            cleanTempQuestItems(p);
        }
    }

    private void saveData() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            YamlConfiguration cfg = new YamlConfiguration();
            for (Map.Entry<Integer, List<Location>> e : questPlayerSpawns.entrySet()) {
                cfg.set("player." + e.getKey(), serializeLocs(e.getValue()));
            }
            for (Map.Entry<Integer, List<Location>> e : questTargetSpawns.entrySet()) {
                cfg.set("target." + e.getKey(), serializeLocs(e.getValue()));
            }
            cfg.save(dataFile);
        } catch (Exception e) {
            plugin.getLogger().warning("ステージデータの保存に失敗: " + e.getMessage());
        }
    }

    private void loadData() {
        if (!dataFile.exists()) return;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
            if (cfg.contains("player")) {
                for (String key : cfg.getConfigurationSection("player").getKeys(false)) {
                    questPlayerSpawns.put(Integer.parseInt(key), deserializeLocs(cfg.getStringList("player." + key)));
                }
            }
            if (cfg.contains("target")) {
                for (String key : cfg.getConfigurationSection("target").getKeys(false)) {
                    questTargetSpawns.put(Integer.parseInt(key), deserializeLocs(cfg.getStringList("target." + key)));
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("ステージデータの読み込みに失敗: " + e.getMessage());
        }
    }

    private List<String> serializeLocs(List<Location> locs) {
        List<String> out = new ArrayList<>();
        for (Location l : locs) {
            out.add(l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ()
                    + "," + l.getYaw() + "," + l.getPitch());
        }
        return out;
    }

    private List<Location> deserializeLocs(List<String> raw) {
        List<Location> out = new ArrayList<>();
        for (String s : raw) {
            String[] p = s.split(",");
            World w = Bukkit.getWorld(p[0]);
            if (w == null) continue;
            Location l = new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            if (p.length >= 6) { l.setYaw(Float.parseFloat(p[4])); l.setPitch(Float.parseFloat(p[5])); }
            out.add(l);
        }
        return out;
    }
}
