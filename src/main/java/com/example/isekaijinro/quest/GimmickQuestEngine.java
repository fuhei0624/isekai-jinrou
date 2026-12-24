package com.example.isekaijinro.quest;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * 13種の動的ギミッククエストをアリーナ内に動的生成し、終了時にブロック・一時ツール・エンティティを完全復元するエンジン。
 */
public class GimmickQuestEngine implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final QuestManager questManager;

    private static class Session {
        final ActiveQuest quest;
        final QuestRegistry.QuestData qData;
        final Location signLoc;
        final Location center;
        final Location playerSpawn;
        final Map<Location, BlockData> savedBlocks = new LinkedHashMap<>();
        final List<BukkitTask> tasks = new ArrayList<>();
        final Set<UUID> entities = new HashSet<>();
        BossBar bossBar;

        // ギミック別状態
        int defenseHp = 100;
        int defenseElapsed = 0;

        int stealthNoise = 0;
        final List<Location> sensorLocs = new ArrayList<>();
        final Map<UUID, Location> lastPos = new HashMap<>();
        final Map<UUID, Long> lastNoiseWarn = new HashMap<>();
        boolean wardenAwakened = false;

        final List<Location> bridgeBlocks = new ArrayList<>();
        Location collapseGoalLoc;
        Location collapseStartLoc;

        final Map<Location, Boolean> mimicChests = new HashMap<>();

        final List<Location> switchLocs = new ArrayList<>();
        final Map<Location, Long> switchActiveUntil = new HashMap<>();

        final List<Location> puzzlePillars = new ArrayList<>();
        final List<Integer> puzzleSequence = new ArrayList<>();
        int puzzleInputIndex = 0;
        boolean puzzleAcceptingInput = false;
        int puzzleRound = 1;

        Location gatherBoxLoc;

        // 新ギミック：採掘・護送・狙撃
        boolean miningAmbushTriggered = false;
        UUID escortVillagerId;
        Location escortGoalLoc;
        double escortHp = 40.0;
        Location sniperTargetLoc;

        // 追加6ギミック用状態
        final Set<Location> relicLocs = new HashSet<>();
        final Set<Location> crystalBlockLocs = new HashSet<>();
        final Set<Location> soulNodeLocs = new HashSet<>();
        Location speedRingLoc;
        int speedTimeLeft = 60;
        int currentWave = 1;
        int totalWaveSpawned = 0;
        final List<UUID> waveMobIds = new ArrayList<>();
        UUID rushBossId;
        double rushBossMaxHp = 100.0;
        int rushSpawned = 0;

        Session(ActiveQuest quest, QuestRegistry.QuestData qData, Location signLoc, Location center, Location playerSpawn) {
            this.quest = quest;
            this.qData = qData;
            this.signLoc = signLoc;
            this.center = center;
            this.playerSpawn = playerSpawn;
        }
    }

    private final Map<Location, Session> sessions = new HashMap<>();
    private final Map<UUID, Location> crystalToSession = new HashMap<>();

    public GimmickQuestEngine(IsekaiJinroPlugin plugin, QuestManager questManager) {
        this.plugin = plugin;
        this.questManager = questManager;
    }

    public boolean handlesType(QuestType type) {
        return type != QuestType.SUBJUGATION && type != QuestType.BOSS;
    }

    public void startGimmick(ActiveQuest aq, QuestRegistry.QuestData qData, Location center, Location playerSpawn, List<Location> targetSpawns) {
        cleanupSession(aq.getSignLocation());
        Session s = new Session(aq, qData, aq.getSignLocation(), center.clone(), playerSpawn.clone());
        sessions.put(aq.getSignLocation(), s);

        switch (qData.type) {
            case DEFENSE -> setupDefense(s);
            case STEALTH -> setupStealth(s);
            case COLLAPSE_RUN -> setupCollapseRun(s);
            case MIMIC_HUNT -> setupMimicHunt(s);
            case COOP_SWITCH -> setupCoopSwitch(s);
            case DARK_MAZE -> setupDarkMaze(s);
            case MEMORY_PUZZLE -> setupMemoryPuzzle(s);
            case GATHER_DELIVERY -> setupGatherDelivery(s);
            case MINING_RUSH -> setupMiningRush(s);
            case ESCORT -> setupEscort(s);
            case SNIPER_TRIAL -> setupSniperTrial(s);
            case PARKOUR_RELIC -> setupParkourRelic(s);
            case CRYSTAL_SHATTER -> setupCrystalShatter(s);
            case WAVE_SURVIVAL -> setupWaveSurvival(s);
            case SOUL_RITUAL -> setupSoulRitual(s);
            case SPEED_RINGS -> setupSpeedRings(s);
            case BOSS_RUSH -> setupBossRush(s, targetSpawns);
            case NIGHT_ALTAR -> setupNightAltar(s);
            case NIGHT_BOUNTY -> setupNightBounty(s, targetSpawns);
            default -> {}
        }
    }

    private void setTempBlock(Session s, Location loc, Material mat) {
        Block b = loc.getBlock();
        Location key = b.getLocation();
        s.savedBlocks.putIfAbsent(key, b.getBlockData().clone());
        b.setType(mat, false);
    }

    private void notifyParticipants(Session s, String msg, NamedTextColor color) {
        for (UUID uid : s.quest.getParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.sendMessage(Component.text(msg, color));
        }
    }

    // ════════════════════════════════════════════════════════════
    //  1. 拠点防衛 (DEFENSE)
    // ════════════════════════════════════════════════════════════
    private void setupDefense(Session s) {
        World w = s.center.getWorld();
        setTempBlock(s, s.center.clone().add(0, -1, 0), Material.SEA_LANTERN);
        EnderCrystal crystal = (EnderCrystal) w.spawnEntity(s.center.clone().add(0, 1, 0), EntityType.END_CRYSTAL);
        crystal.setShowingBottom(false);
        crystal.customName(Component.text("💎 防衛対象クリスタル", NamedTextColor.AQUA));
        crystal.setCustomNameVisible(true);
        s.entities.add(crystal.getUniqueId());
        crystalToSession.put(crystal.getUniqueId(), s.signLoc);

        s.bossBar = Bukkit.createBossBar("🛡 拠点防衛: 耐久 100% | 残り 45秒", BarColor.GREEN, BarStyle.SEGMENTED_10);
        notifyParticipants(s, "🛡 中央のクリスタルを45秒間モンスターから守り抜け！", NamedTextColor.AQUA);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                s.defenseElapsed++;

                if (s.defenseElapsed == 1 || s.defenseElapsed % 8 == 0) {
                    int waveCount = s.qData.rank.equals("C") ? 4 : 3;
                    for (int i = 0; i < waveCount; i++) {
                        double angle = (Math.PI * 2 / waveCount) * i;
                        Location spawn = s.center.clone().add(Math.cos(angle) * 11, 0, Math.sin(angle) * 11);
                        LivingEntity mob = (LivingEntity) w.spawnEntity(spawn, s.qData.targetEntity);
                        double hp = s.qData.rank.equals("C") ? 45 : 22;
                        AttributeUtil.setMaxHealth(mob, hp);
                        if (plugin.getMobAppearanceManager() != null) {
                            plugin.getMobAppearanceManager().customizeQuestMob(mob, s.qData, hp);
                        } else {
                            mob.customName(Component.text("襲撃者", NamedTextColor.RED));
                            mob.setCustomNameVisible(true);
                        }
                        s.entities.add(mob.getUniqueId());
                    }
                }

                int nearbyHostiles = 0;
                for (UUID eid : new ArrayList<>(s.entities)) {
                    Entity e = Bukkit.getEntity(eid);
                    if (e == null || e.isDead()) {
                        s.entities.remove(eid);
                        continue;
                    }
                    if (e instanceof Monster && e.getLocation().distanceSquared(s.center) <= 16.0) {
                        nearbyHostiles++;
                    }
                }
                if (nearbyHostiles > 0) {
                    s.defenseHp = Math.max(0, s.defenseHp - nearbyHostiles * 4);
                    w.spawnParticle(Particle.DAMAGE_INDICATOR, s.center.clone().add(0, 1.5, 0), 8, 0.4, 0.4, 0.4, 0);
                    w.playSound(s.center, Sound.BLOCK_ANVIL_LAND, 0.5f, 1.5f);
                }

                int rem = Math.max(0, 45 - s.defenseElapsed);
                s.quest.setProgress(s.defenseElapsed);
                syncBossBar(s, "🛡 拠点防衛: 耐久 " + s.defenseHp + "% | 残り " + rem + "秒",
                        s.defenseHp / 100.0, s.defenseHp < 40 ? BarColor.RED : BarColor.GREEN);

                if (s.defenseHp <= 0) {
                    cancel();
                    questManager.failQuest(s.quest, s.signLoc, "クリスタルが破壊されてしまった！");
                    return;
                }
                if (s.defenseElapsed >= 45) {
                    cancel();
                    questManager.completeQuest(s.quest, s.signLoc);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  2. 音感知ステルス潜入 (STEALTH)
    // ════════════════════════════════════════════════════════════
    private void setupStealth(Session s) {
        int[][] sensorOffsets = {{-6, -6}, {6, -6}, {-6, 6}, {6, 6}};
        for (int[] off : sensorOffsets) {
            Location sl = s.center.clone().add(off[0], 0, off[1]);
            setTempBlock(s, sl, Material.SCULK_SENSOR);
            s.sensorLocs.add(sl.getBlock().getLocation());
        }

        int treasureCount = s.qData.requiredAmount;
        int[][] treasureOffsets = {{0, -10}, {-10, 0}, {10, 0}, {0, 0}};
        for (int i = 0; i < Math.min(treasureCount, treasureOffsets.length); i++) {
            Location tl = s.center.clone().add(treasureOffsets[i][0], 0, treasureOffsets[i][1]);
            setTempBlock(s, tl, Material.GOLD_BLOCK);
        }

        s.bossBar = Bukkit.createBossBar("🔇 音感知ステルス: 警戒度 0/3 (スニーク移動せよ！)", BarColor.BLUE, BarStyle.SEGMENTED_10);
        notifyParticipants(s, "🔇 スニーク(Shift)で音を立てずに金ブロック(財宝)を " + treasureCount + "個 回収せよ！", NamedTextColor.AQUA);
        notifyParticipants(s, "⚠ スカルクセンサー付近で走るとウォーデンが覚醒する！", NamedTextColor.RED);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                syncBossBar(s, s.wardenAwakened
                                ? "💀 ウォーデン覚醒中！急いで財宝を回収せよ！"
                                : "🔇 音感知ステルス: 警戒度 " + s.stealthNoise + "/3",
                        s.wardenAwakened ? 1.0 : Math.min(1.0, s.stealthNoise / 3.0),
                        s.wardenAwakened ? BarColor.RED : BarColor.BLUE);

                long now = System.currentTimeMillis();
                for (UUID uid : s.quest.getParticipants()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p == null || !p.isOnline() || p.getGameMode() == GameMode.SPECTATOR) continue;
                    Location cur = p.getLocation();
                    Location prev = s.lastPos.put(uid, cur.clone());
                    if (prev == null || !prev.getWorld().equals(cur.getWorld())) continue;

                    double dist = cur.distance(prev);
                    if (dist > 0.22 && (!p.isSneaking() || p.isSprinting())) {
                        boolean nearSensor = false;
                        for (Location sl : s.sensorLocs) {
                            if (sl.distanceSquared(cur) <= 49.0) { nearSensor = true; break; }
                        }
                        if (nearSensor && now - s.lastNoiseWarn.getOrDefault(uid, 0L) > 2500L) {
                            s.lastNoiseWarn.put(uid, now);
                            s.stealthNoise++;
                            cur.getWorld().playSound(cur, Sound.BLOCK_SCULK_SENSOR_CLICKING, 1.2f, 1.0f);
                            cur.getWorld().spawnParticle(Particle.SONIC_BOOM, cur.clone().add(0, 1, 0), 1);
                            notifyParticipants(s, "🔊 音を立ててしまった！ (警戒度 " + s.stealthNoise + "/3)", NamedTextColor.RED);

                            if (s.stealthNoise >= 3 && !s.wardenAwakened) {
                                s.wardenAwakened = true;
                                Warden warden = (Warden) s.center.getWorld().spawnEntity(s.center, EntityType.WARDEN);
                                AttributeUtil.setMaxHealth(warden, 200.0);
                                if (plugin.getMobAppearanceManager() != null) {
                                    plugin.getMobAppearanceManager().registerTrackedMob(warden, "💀 覚醒した番人", 200.0);
                                }
                                s.entities.add(warden.getUniqueId());
                                s.center.getWorld().playSound(s.center, Sound.ENTITY_WARDEN_ROAR, 1.4f, 0.8f);
                                notifyParticipants(s, "💀 音が限界を超え、ウォーデンが覚醒した！！", NamedTextColor.DARK_RED);
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 10L, 10L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  3. 崩れる床サバイバル (COLLAPSE_RUN)
    // ════════════════════════════════════════════════════════════
    private void setupCollapseRun(Session s) {
        int baseY = s.center.getBlockY() + 3;
        int cx = s.center.getBlockX();
        int cz = s.center.getBlockZ();
        World w = s.center.getWorld();

        for (int x = cx - 2; x <= cx + 2; x++) {
            for (int z = cz + 9; z <= cz + 11; z++) {
                setTempBlock(s, new Location(w, x, baseY, z), Material.OBSIDIAN);
            }
        }
        s.collapseStartLoc = new Location(w, cx + 0.5, baseY + 1, cz + 10.5, 180f, 0f);

        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 8; z <= cz + 8; z++) {
                Location bl = new Location(w, x, baseY, z);
                setTempBlock(s, bl, Material.CRACKED_STONE_BRICKS);
                s.bridgeBlocks.add(bl.getBlock().getLocation());
            }
        }

        for (int x = cx - 2; x <= cx + 2; x++) {
            for (int z = cz - 11; z <= cz - 9; z++) {
                setTempBlock(s, new Location(w, x, baseY, z), Material.GOLD_BLOCK);
            }
        }
        s.collapseGoalLoc = new Location(w, cx + 0.5, baseY + 1, cz - 10.5);
        setTempBlock(s, s.collapseGoalLoc, s.qData.targetMaterial);

        for (UUID uid : s.quest.getParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) p.teleport(s.collapseStartLoc);
        }

        notifyParticipants(s, "🔥 足元が次々崩れる！対岸の『ゴールブロック』を右クリックせよ！", NamedTextColor.GOLD);

        Random rng = new Random();
        BukkitTask collapseTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                int count = s.qData.rank.equals("B") ? 3 : 2;
                for (int i = 0; i < count; i++) {
                    Location pick = s.bridgeBlocks.get(rng.nextInt(s.bridgeBlocks.size()));
                    Block b = pick.getBlock();
                    if (b.getType() == Material.CRACKED_STONE_BRICKS) {
                        b.setType(Material.RED_CONCRETE, false);
                        new BukkitRunnable() {
                            @Override
                            public void run() {
                                if (!sessions.containsKey(s.signLoc)) return;
                                b.setType(Material.AIR, false);
                                b.getWorld().playSound(b.getLocation(), Sound.BLOCK_STONE_BREAK, 0.7f, 0.8f);
                                new BukkitRunnable() {
                                    @Override
                                    public void run() {
                                        if (sessions.containsKey(s.signLoc)) {
                                            b.setType(Material.CRACKED_STONE_BRICKS, false);
                                        }
                                    }
                                }.runTaskLater(plugin, 90L);
                            }
                        }.runTaskLater(plugin, 15L);
                    }
                }
            }
        }.runTaskTimer(plugin, 30L, 18L);
        s.tasks.add(collapseTask);

        BukkitTask fallCheckTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                for (UUID uid : s.quest.getParticipants()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p == null || p.getGameMode() == GameMode.SPECTATOR) continue;
                    if (p.getLocation().getY() <= s.center.getY() + 1.2) {
                        p.damage(2.0);
                        p.teleport(s.collapseStartLoc);
                        p.sendActionBar(Component.text("🔥 落下！スタート地点へ戻された！", NamedTextColor.RED));
                    }
                }
            }
        }.runTaskTimer(plugin, 10L, 5L);
        s.tasks.add(fallCheckTask);
    }

    // ════════════════════════════════════════════════════════════
    //  4. ミミック宝探し (MIMIC_HUNT)
    // ════════════════════════════════════════════════════════════
    private void setupMimicHunt(Session s) {
        // 床に万が一穴が空いていれば即修復して落下事故を防止
        World w = s.center.getWorld();
        int cx = s.center.getBlockX();
        int floorY = s.center.getBlockY() - 1;
        int cz = s.center.getBlockZ();
        Material patch = (s.qData.arenaType == com.example.isekaijinro.world.ArenaType.DARK_DUNGEON)
                ? Material.DEEPSLATE_TILES : Material.STONE_BRICKS;
        for (int dx = -12; dx <= 12; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                Block fb = w.getBlockAt(cx + dx, floorY, cz + dz);
                if (fb.getType().isAir()) {
                    fb.setType(patch, false);
                    Block under = w.getBlockAt(cx + dx, floorY - 1, cz + dz);
                    if (under.getType().isAir()) under.setType(Material.DEEPSLATE, false);
                }
            }
        }

        List<Location> spots = new ArrayList<>();
        for (int dx = -8; dx <= 8; dx += 8) {
            for (int dz = -8; dz <= 8; dz += 8) {
                spots.add(s.center.clone().add(dx, 0, dz));
            }
        }
        Collections.shuffle(spots);
        for (int i = 0; i < spots.size(); i++) {
            Location loc = spots.get(i).getBlock().getLocation();
            setTempBlock(s, loc, Material.CHEST);
            s.mimicChests.put(loc, i >= 3);
        }
        notifyParticipants(s, "📦 9個の宝箱から『本物の聖遺物』を3つ見つけろ！（ハズレはミミック襲撃）", NamedTextColor.GOLD);
    }

    // ════════════════════════════════════════════════════════════
    //  5. 協力スイッチ解放 (COOP_SWITCH)
    // ════════════════════════════════════════════════════════════
    private void setupCoopSwitch(Session s) {
        int[][] offsets = {{-10, -8}, {10, -8}, {0, 9}};
        for (int[] off : offsets) {
            Location sw = s.center.clone().add(off[0], 0, off[1]).getBlock().getLocation();
            setTempBlock(s, sw, Material.LODESTONE);
            s.switchLocs.add(sw);
        }
        s.bossBar = Bukkit.createBossBar("⚡ 同時起動スイッチ: 0 / 3 (有効時間12秒)", BarColor.YELLOW, BarStyle.SOLID);
        notifyParticipants(s, "⚡ 3か所の『ロードストーン』を12秒以内にすべて同時に起動せよ！", NamedTextColor.YELLOW);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                long now = System.currentTimeMillis();
                int active = 0;
                for (Location sw : s.switchLocs) {
                    long until = s.switchActiveUntil.getOrDefault(sw, 0L);
                    if (until > now) {
                        active++;
                        sw.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, sw.clone().add(0.5, 1.2, 0.5), 3, 0.2, 0.2, 0.2, 0);
                    } else if (sw.getBlock().getType() == Material.EMERALD_BLOCK) {
                        sw.getBlock().setType(Material.LODESTONE, false);
                    }
                }
                s.quest.setProgress(active);
                syncBossBar(s, "⚡ 同時起動スイッチ: " + active + " / 3", active / 3.0, BarColor.YELLOW);
                if (active >= 3) {
                    cancel();
                    questManager.completeQuest(s.quest, s.signLoc);
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  6. 暗闇の迷宮 (DARK_MAZE)
    // ════════════════════════════════════════════════════════════
    private void setupDarkMaze(Session s) {
        int cx = s.center.getBlockX();
        int baseY = s.center.getBlockY();
        int cz = s.center.getBlockZ();
        World w = s.center.getWorld();

        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                // 南側中央(dz == 6, dx = -1..+1)を幅3マスの広い入口として必ず開ける
                boolean isEntrance = (dz == 6 && Math.abs(dx) <= 1);
                boolean outerWall = (Math.abs(dx) == 6 || Math.abs(dz) == 6) && !isEntrance;
                boolean innerWall = (Math.abs(dx) < 6 && Math.abs(dz) < 6)
                        && (Math.abs(dx) % 2 == 0 && Math.abs(dz) % 2 == 0)
                        && (dx != 0 || dz != 0);
                boolean bridgeWall = (dx == -3 && dz >= -4 && dz <= 2) || (dx == 3 && dz >= -2 && dz <= 4)
                        || (dz == 0 && Math.abs(dx) <= 4 && dx != 0 && dx != -4 && dx != 4);
                if (outerWall || innerWall || bridgeWall) {
                    for (int y = baseY; y <= baseY + 2; y++) {
                        setTempBlock(s, new Location(w, cx + dx, y, cz + dz), Material.DEEPSLATE_BRICKS);
                    }
                }
            }
        }

        // 入口の両脇と迷宮内に光源を配置して視界を確保（暗闇エフェクトは廃止）
        setTempBlock(s, new Location(w, cx - 2, baseY + 1, cz + 6), Material.SEA_LANTERN);
        setTempBlock(s, new Location(w, cx + 2, baseY + 1, cz + 6), Material.SEA_LANTERN);
        setTempBlock(s, new Location(w, cx - 2, baseY + 3, cz + 6), Material.LANTERN);
        setTempBlock(s, new Location(w, cx + 2, baseY + 3, cz + 6), Material.LANTERN);
        int[][] lights = {{-4, -4}, {4, -4}, {-4, 4}, {4, 4}, {0, 4}, {0, -4}};
        for (int[] lt : lights) {
            setTempBlock(s, new Location(w, cx + lt[0], baseY + 2, cz + lt[1]), Material.SEA_LANTERN);
        }

        int[][] seals = {{-5, -5}, {5, -5}, {0, 0}};
        for (int[] seal : seals) {
            setTempBlock(s, new Location(w, cx + seal[0], baseY - 1, cz + seal[1]), Material.GLOWSTONE);
            setTempBlock(s, new Location(w, cx + seal[0], baseY, cz + seal[1]), Material.CRYING_OBSIDIAN);
        }

        notifyParticipants(s, "🌑 目の前の光る入口から迷宮へ入り、3つの『泣く黒曜石(封印)』を右クリックで破壊せよ！", NamedTextColor.LIGHT_PURPLE);
    }

    // ════════════════════════════════════════════════════════════
    //  7. 順番パズル (MEMORY_PUZZLE)
    // ════════════════════════════════════════════════════════════
    private void setupMemoryPuzzle(Session s) {
        Material[] colors = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE};
        int[] dxOffsets = {-3, -1, 1, 3};
        for (int i = 0; i < 4; i++) {
            Location loc = s.center.clone().add(dxOffsets[i], 0, -5).getBlock().getLocation();
            setTempBlock(s, loc, colors[i]);
            s.puzzlePillars.add(loc);
        }
        notifyParticipants(s, "🎵 光った順番通りに4色ブロックを右クリックせよ！（全2ラウンド）", NamedTextColor.AQUA);
        playPuzzleSequence(s);
    }

    private void playPuzzleSequence(Session s) {
        s.puzzleAcceptingInput = false;
        s.puzzleInputIndex = 0;
        s.puzzleSequence.clear();
        int len = s.puzzleRound == 1 ? 4 : 5;
        Random rng = new Random();
        for (int i = 0; i < len; i++) s.puzzleSequence.add(rng.nextInt(4));

        Material[] colors = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE};
        float[] pitches = {0.7f, 0.9f, 1.15f, 1.4f};

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                if (step >= s.puzzleSequence.size()) {
                    s.puzzleAcceptingInput = true;
                    notifyParticipants(s, "✅ ラウンド" + s.puzzleRound + "：順番通りに叩け！ (0/" + s.puzzleSequence.size() + ")", NamedTextColor.GREEN);
                    cancel();
                    return;
                }
                int idx = s.puzzleSequence.get(step);
                Location loc = s.puzzlePillars.get(idx);
                loc.getBlock().setType(Material.GLOWSTONE, false);
                loc.getWorld().playSound(loc, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f, pitches[idx]);

                new BukkitRunnable() {
                    @Override
                    public void run() {
                        if (sessions.containsKey(s.signLoc)) loc.getBlock().setType(colors[idx], false);
                    }
                }.runTaskLater(plugin, 12L);
                step++;
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // ════════════════════════════════════════════════════════════
    //  8. 採取＆納品 (GATHER_DELIVERY)
    // ════════════════════════════════════════════════════════════
    private void setupGatherDelivery(Session s) {
        s.gatherBoxLoc = s.center.getBlock().getLocation();
        setTempBlock(s, s.gatherBoxLoc, Material.ENDER_CHEST);

        int[][] nodes = {{-7, -7}, {7, -7}, {-9, 0}, {9, 0}, {-7, 7}, {7, 7}};
        for (int[] n : nodes) {
            setTempBlock(s, s.center.clone().add(n[0], 0, n[1]), s.qData.targetMaterial);
        }
        notifyParticipants(s, "🌿 周囲の採取ブロックを右クリックで『" + s.qData.targetItemName + "』を集め、中央のエンダーチェストへ納品せよ！", NamedTextColor.GREEN);
    }

    // ════════════════════════════════════════════════════════════
    //  9. 鉱脈発掘タイムアタック (MINING_RUSH)
    // ════════════════════════════════════════════════════════════
    private void setupMiningRush(Session s) {
        int cx = s.center.getBlockX();
        int baseY = s.center.getBlockY();
        int cz = s.center.getBlockZ();
        World w = s.center.getWorld();

        // 7x4x7 の岩盤塊を生成
        List<Location> interior = new ArrayList<>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    Location loc = new Location(w, cx + dx, baseY + dy, cz + dz);
                    setTempBlock(s, loc, (dy >= 2) ? Material.STONE : Material.DEEPSLATE);
                    if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && dy >= 1 && dy <= 2) {
                        interior.add(loc);
                    }
                }
            }
        }
        Collections.shuffle(interior);
        for (int i = 0; i < Math.min(s.qData.requiredAmount, interior.size()); i++) {
            setTempBlock(s, interior.get(i), s.qData.targetMaterial);
        }

        // 参加者に一時鉄ツルハシを貸与（インベントリ満杯時は足元にドロップ）
        ItemStack pick = createTempMiningPickaxe();
        for (UUID uid : s.quest.getParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                for (ItemStack left : p.getInventory().addItem(pick.clone()).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
        }

        s.bossBar = Bukkit.createBossBar("⛏ 鉱脈発掘: 0 / " + s.qData.requiredAmount + " 個", BarColor.BLUE, BarStyle.SOLID);
        notifyParticipants(s, "⛏ 支給されたピッケルで岩塊を掘り、光る鉱石結晶を " + s.qData.requiredAmount + "個 採掘せよ！", NamedTextColor.AQUA);
    }

    private ItemStack createTempMiningPickaxe() {
        ItemStack pick = new ItemStack(Material.IRON_PICKAXE);
        ItemMeta pm = pick.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text("⛏ 発掘用ピッケル（一時貸与）", NamedTextColor.AQUA));
            try { pm.addEnchant(Enchantment.EFFICIENCY, 3, true); } catch (Exception ignored) {}
            try {
                pm.setDestroyableKeys(List.of(
                        Material.STONE.getKey(),
                        Material.DEEPSLATE.getKey(),
                        Material.DIAMOND_ORE.getKey(),
                        Material.EMERALD_ORE.getKey()
                ));
            } catch (Exception ignored) {}
            pick.setItemMeta(pm);
        }
        return ItemKeyUtil.tag(pick, ItemKeyUtil.TEMP_QUEST_TOOL);
    }

    // ════════════════════════════════════════════════════════════
    //  10. 商人護送 (ESCORT)
    // ════════════════════════════════════════════════════════════
    private void setupEscort(Session s) {
        Location startLoc = s.center.clone().add(0, 0, 10);
        s.escortGoalLoc = s.center.clone().add(0, 0, -11);
        setTempBlock(s, s.escortGoalLoc.clone().add(0, -1, 0), Material.IRON_BLOCK);
        setTempBlock(s, s.escortGoalLoc, Material.BEACON);

        Villager merchant = (Villager) s.center.getWorld().spawnEntity(startLoc, EntityType.VILLAGER);
        merchant.customName(Component.text("🛒 行商人 [HP 40/40]", NamedTextColor.GREEN));
        merchant.setCustomNameVisible(true);
        merchant.setAI(false);
        merchant.setProfession(Villager.Profession.CARTOGRAPHER);
        AttributeUtil.setMaxHealth(merchant, 40.0);
        s.escortVillagerId = merchant.getUniqueId();
        s.entities.add(merchant.getUniqueId());

        s.bossBar = Bukkit.createBossBar("🛒 商人護送: 進行 0% | 商人HP 40/40", BarColor.GREEN, BarStyle.SOLID);
        notifyParticipants(s, "🛒 行商人の周囲5mに寄り添ってゴール(ビーコン)まで護衛せよ！", NamedTextColor.GREEN);

        BukkitTask task = new BukkitRunnable() {
            int sec = 0;

            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                Entity ve = Bukkit.getEntity(s.escortVillagerId);
                if (!(ve instanceof Villager v) || v.isDead() || s.escortHp <= 0) {
                    cancel();
                    questManager.failQuest(s.quest, s.signLoc, "行商人が襲撃に耐えられなかった！");
                    return;
                }
                sec++;

                // プレイヤーが5m以内にいれば前進
                boolean playerNear = false;
                for (UUID uid : s.quest.getParticipants()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null && p.getGameMode() != GameMode.SPECTATOR
                            && p.getWorld().equals(v.getWorld())
                            && p.getLocation().distanceSquared(v.getLocation()) <= 25.0) {
                        playerNear = true;
                        break;
                    }
                }
                if (playerNear) {
                    Location cur = v.getLocation();
                    org.bukkit.util.Vector step = s.escortGoalLoc.toVector().subtract(cur.toVector());
                    step.setY(0);
                    if (step.length() > 0.1) {
                        step.normalize().multiply(0.75);
                        Location next = cur.clone().add(step);
                        next.setYaw(180f);
                        v.teleport(next);
                    }
                }

                // 8秒ごとに襲撃MOB出現
                if (sec == 2 || sec % 8 == 0) {
                    Location mobLoc = v.getLocation().clone().add((new Random().nextBoolean() ? 6 : -6), 0, -4);
                    LivingEntity mob = (LivingEntity) v.getWorld().spawnEntity(mobLoc, s.qData.targetEntity);
                    double hp = s.qData.rank.equals("B") ? 55.0 : 25.0;
                    AttributeUtil.setMaxHealth(mob, hp);
                    if (plugin.getMobAppearanceManager() != null) {
                        plugin.getMobAppearanceManager().customizeQuestMob(mob, s.qData, hp);
                    }
                    s.entities.add(mob.getUniqueId());
                }

                // 周囲2.5mのモンスターから商人がダメージを受ける
                for (UUID eid : new ArrayList<>(s.entities)) {
                    if (eid.equals(s.escortVillagerId)) continue;
                    Entity e = Bukkit.getEntity(eid);
                    if (e == null || e.isDead()) { s.entities.remove(eid); continue; }
                    if (e instanceof Monster && e.getLocation().distanceSquared(v.getLocation()) <= 6.25) {
                        s.escortHp = Math.max(0, s.escortHp - 3.0);
                        v.getWorld().playSound(v.getLocation(), Sound.ENTITY_VILLAGER_HURT, 1f, 1f);
                        v.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, v.getLocation().add(0, 1.5, 0), 5);
                    }
                }
                v.customName(Component.text("🛒 行商人 [HP " + (int) Math.ceil(s.escortHp) + "/40]", NamedTextColor.GREEN));

                double totalDist = 21.0;
                double remDist = v.getLocation().distance(s.escortGoalLoc);
                int pct = (int) Math.max(0, Math.min(100, Math.round((1.0 - remDist / totalDist) * 100)));
                s.quest.setProgress(pct);
                syncBossBar(s, "🛒 商人護送: 進行 " + pct + "% | 商人HP " + (int) Math.ceil(s.escortHp) + "/40",
                        pct / 100.0, s.escortHp <= 15 ? BarColor.RED : BarColor.GREEN);

                if (remDist <= 2.2) {
                    cancel();
                    questManager.completeQuest(s.quest, s.signLoc);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  11. 狙撃試練 (SNIPER_TRIAL)
    // ════════════════════════════════════════════════════════════
    private void setupSniperTrial(Session s) {
        ItemStack bow = createTempSniperBow();
        ItemStack arrow = ItemKeyUtil.tag(new ItemStack(Material.ARROW, 1), ItemKeyUtil.TEMP_QUEST_TOOL);

        for (UUID uid : s.quest.getParticipants()) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                for (ItemStack left : p.getInventory().addItem(bow.clone(), arrow.clone()).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
        }
        spawnNextSniperTarget(s);
        s.bossBar = Bukkit.createBossBar("🏹 狙撃試練: 0 / " + s.qData.requiredAmount + " 命中", BarColor.YELLOW, BarStyle.SOLID);
        notifyParticipants(s, "🏹 高所に現れる『的ブロック』を弓で " + s.qData.requiredAmount + "回 射抜け！", NamedTextColor.GOLD);
    }

    private ItemStack createTempSniperBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta bm = bow.getItemMeta();
        if (bm != null) {
            bm.displayName(Component.text("🏹 試練の弓（一時貸与）", NamedTextColor.GOLD));
            try { bm.addEnchant(Enchantment.INFINITY, 1, true); } catch (Exception ignored) {}
            bow.setItemMeta(bm);
        }
        return ItemKeyUtil.tag(bow, ItemKeyUtil.TEMP_QUEST_TOOL);
    }

    private void spawnNextSniperTarget(Session s) {
        Location prev = s.sniperTargetLoc;
        if (prev != null) {
            prev.getBlock().setType(Material.AIR, false);
        }
        int[][] spots = {{-10, -8, 4}, {10, -8, 5}, {0, -12, 6}, {-8, 2, 5}, {8, 2, 4}, {0, -5, 7}};
        Random rng = new Random();
        Location loc;
        int guard = 0;
        do {
            int[] pick = spots[rng.nextInt(spots.length)];
            loc = s.center.clone().add(pick[0], pick[2], pick[1]).getBlock().getLocation();
            guard++;
        } while (prev != null && loc.equals(prev) && guard < 10);
        setTempBlock(s, loc, Material.TARGET);
        s.sniperTargetLoc = loc;
        loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0.5, 0.5, 0.5), 20, 0.4, 0.4, 0.4, 0.02);
    }

    public void onLateJoin(Player player, ActiveQuest aq) {
        Session s = sessions.get(aq.getSignLocation());
        if (s == null) return;
        if (aq.getQuestType() == QuestType.COLLAPSE_RUN && s.collapseStartLoc != null) {
            player.teleport(s.collapseStartLoc);
        } else if (aq.getQuestType() == QuestType.MINING_RUSH) {
            player.getInventory().addItem(createTempMiningPickaxe());
        } else if (aq.getQuestType() == QuestType.SNIPER_TRIAL) {
            player.getInventory().addItem(createTempSniperBow(),
                    ItemKeyUtil.tag(new ItemStack(Material.ARROW, 1), ItemKeyUtil.TEMP_QUEST_TOOL));
        }
    }

    public boolean isMineableQuestBlock(Player player, Block block) {
        ActiveQuest quest = questManager.getQuestOfPlayer(player);
        if (quest == null || quest.getQuestType() != QuestType.MINING_RUSH) return false;
        Session s = sessions.get(quest.getSignLocation());
        return s != null && s.savedBlocks.containsKey(block.getLocation());
    }

    // ════════════════════════════════════════════════════════════
    //  12. 夜限定：禁断の祭壇 (NIGHT_ALTAR)
    // ════════════════════════════════════════════════════════════
    private void setupNightAltar(Session s) {
        setTempBlock(s, s.center, Material.IRON_BLOCK);
        setTempBlock(s, s.center.clone().add(0, 1, 0), Material.BEACON);

        String coords = String.format("(%d, %d, %d)", s.center.getBlockX(), s.center.getBlockY(), s.center.getBlockZ());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(Component.text("🌙 【夜限定イベント】 禁断の占い祭壇が起動！奪い合い発生！ " + coords, NamedTextColor.LIGHT_PURPLE));
        }

        s.bossBar = Bukkit.createBossBar("🔮 禁断の祭壇チャージ: 0% (周囲5mに留まれ！)", BarColor.PURPLE, BarStyle.SOLID);

        BukkitTask task = new BukkitRunnable() {
            int sec = 0;

            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                sec++;
                boolean someoneNear = false;
                for (UUID uid : s.quest.getParticipants()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null && p.getGameMode() != GameMode.SPECTATOR
                            && p.getWorld().equals(s.center.getWorld())
                            && p.getLocation().distanceSquared(s.center) <= 25.0) {
                        someoneNear = true;
                        break;
                    }
                }
                if (someoneNear) {
                    s.quest.addProgress(1);
                    s.center.getWorld().spawnParticle(Particle.ENCHANT, s.center.clone().add(0.5, 1.5, 0.5), 15, 0.5, 0.8, 0.5, 0.1);
                }
                if (sec % 8 == 0) {
                    LivingEntity guard = (LivingEntity) s.center.getWorld().spawnEntity(s.center.clone().add(7, 0, 0), EntityType.SKELETON);
                    AttributeUtil.setMaxHealth(guard, 40);
                    if (plugin.getMobAppearanceManager() != null) {
                        plugin.getMobAppearanceManager().customizeGhost(guard, "👻 祭壇の亡霊", 40);
                    } else {
                        guard.customName(Component.text("祭壇の亡霊", NamedTextColor.DARK_PURPLE));
                        guard.setCustomNameVisible(true);
                    }
                    s.entities.add(guard.getUniqueId());
                }

                double pct = Math.min(1.0, (double) s.quest.getCurrentAmount() / s.quest.getRequiredAmount());
                syncBossBar(s, "🔮 禁断の祭壇チャージ: " + (int) (pct * 100) + "%", pct, BarColor.PURPLE);

                if (s.quest.isCompleted()) {
                    cancel();
                    for (UUID uid : s.quest.getParticipants()) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p != null) {
                            ItemStack reward = new Random().nextBoolean()
                                    ? ArtifactManager.createDivinationScroll()
                                    : ArtifactManager.createPhoenixFeather();
                            p.getInventory().addItem(reward);
                            p.sendMessage(Component.text("🔮 祭壇の力で特殊アイテムを獲得した！", NamedTextColor.GOLD));
                        }
                    }
                    questManager.completeQuest(s.quest, s.signLoc);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  13. 夜限定：賞金首ボス (NIGHT_BOUNTY)
    // ════════════════════════════════════════════════════════════
    private void setupNightBounty(Session s, List<Location> targetSpawns) {
        Location spawnLoc = (targetSpawns != null && !targetSpawns.isEmpty()) ? targetSpawns.get(0) : s.center;
        LivingEntity boss = (LivingEntity) spawnLoc.getWorld().spawnEntity(spawnLoc, s.qData.targetEntity);
        AttributeUtil.setScale(boss, 1.8);
        AttributeUtil.setMaxHealth(boss, 240.0);
        AttributeUtil.setAttackDamage(boss, 12.0);
        if (plugin.getMobAppearanceManager() != null) {
            plugin.getMobAppearanceManager().customizeQuestMob(boss, s.qData, 240.0);
        } else {
            boss.customName(Component.text("🌙 【夜賞金首】" + s.qData.title, NamedTextColor.DARK_RED));
            boss.setCustomNameVisible(true);
        }
        s.entities.add(boss.getUniqueId());
        questManager.registerExternalQuestMob(boss.getUniqueId(), s.signLoc);

        s.bossBar = Bukkit.createBossBar("🌙 " + s.qData.title, BarColor.RED, BarStyle.SEGMENTED_10);
        spawnLoc.getWorld().strikeLightningEffect(spawnLoc);
        notifyParticipants(s, "🌙 強敵『" + s.qData.title + "』が出現！撃破で伝説武器のチャンス！", NamedTextColor.RED);

        BukkitTask task = new BukkitRunnable() {
            int sec = 0;

            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) {
                    cancel();
                    return;
                }
                if (boss.isDead() || !boss.isValid()) {
                    cancel();
                    s.quest.setProgress(s.quest.getRequiredAmount());
                    questManager.completeQuest(s.quest, s.signLoc);
                    return;
                }
                sec++;
                syncBossBar(s, "🌙 " + s.qData.title, boss.getHealth() / 240.0, BarColor.RED);
                if (sec % 7 == 0) {
                    boss.getWorld().spawnParticle(Particle.WITCH, boss.getLocation().add(0, 1, 0), 30, 1.5, 0.5, 1.5, 0.1);
                    for (LivingEntity le : boss.getLocation().getNearbyLivingEntities(5.0, 3.0, 5.0)) {
                        if (le instanceof Player p && p.getGameMode() != GameMode.SPECTATOR) {
                            p.damage(5.0, boss);
                            p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    // ════════════════════════════════════════════════════════════
    //  14. 空中遺跡アスレチック聖遺物回収 (PARKOUR_RELIC)
    // ════════════════════════════════════════════════════════════
    private void setupParkourRelic(Session s) {
        int[][] path = {
                {-7, 0, 7}, {-4, 1, 7}, {-1, 2, 6}, {2, 2, 5},
                {5, 3, 3}, {7, 3, 0}, {6, 4, -3}, {4, 4, -6},
                {1, 5, -7}, {-2, 5, -6}, {-5, 5, -4}, {-7, 5, -1}
        };
        for (int i = 0; i < path.length; i++) {
            int dx = path[i][0], dy = path[i][1], dz = path[i][2];
            Material padMat = (i % 2 == 0) ? Material.STONE_BRICKS : Material.MOSSY_STONE_BRICKS;
            for (int px = 0; px <= 1; px++) {
                for (int pz = 0; pz <= 1; pz++) {
                    setTempBlock(s, s.center.clone().add(dx + px, dy, dz + pz), padMat);
                }
            }
        }
        int[] relicStepIndices = {3, 7, 11, 5};
        int count = Math.min(s.qData.requiredAmount, relicStepIndices.length);
        for (int i = 0; i < count; i++) {
            int[] st = path[relicStepIndices[i]];
            Location rLoc = s.center.clone().add(st[0], st[1] + 1, st[2]).getBlock().getLocation();
            setTempBlock(s, rLoc, Material.AMETHYST_BLOCK);
            s.relicLocs.add(rLoc);
        }
        s.bossBar = Bukkit.createBossBar("🏃 空中遺跡アスレ: 0 / " + count + " 回収", BarColor.BLUE, BarStyle.SOLID);
        notifyParticipants(s, "🏃 空中足場を駆け上がり、輝く『アメジスト聖遺物』を " + count + "個 右クリックで回収せよ！", NamedTextColor.AQUA);

        BukkitTask particleTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                for (Location rLoc : s.relicLocs) {
                    rLoc.getWorld().spawnParticle(Particle.END_ROD, rLoc.clone().add(0.5, 1.2, 0.5), 4, 0.2, 0.4, 0.2, 0.01);
                }
            }
        }.runTaskTimer(plugin, 10L, 15L);
        s.tasks.add(particleTask);
    }

    // ════════════════════════════════════════════════════════════
    //  15. 呪いの魔晶石破壊 (CRYSTAL_SHATTER)
    // ════════════════════════════════════════════════════════════
    private void setupCrystalShatter(Session s) {
        int count = s.qData.requiredAmount;
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 / count) * i;
            int dx = (int) Math.round(Math.cos(ang) * 8);
            int dz = (int) Math.round(Math.sin(ang) * 8);
            Location base = s.center.clone().add(dx, 0, dz).getBlock().getLocation();
            setTempBlock(s, base, Material.OBSIDIAN);
            setTempBlock(s, base.clone().add(0, 1, 0), Material.END_ROD);
            Location crystal = base.clone().add(0, 2, 0);
            setTempBlock(s, crystal, Material.AMETHYST_BLOCK);
            s.crystalBlockLocs.add(crystal);
        }
        s.bossBar = Bukkit.createBossBar("💎 魔晶石破壊: 0 / " + count, BarColor.PURPLE, BarStyle.SOLID);
        notifyParticipants(s, "💎 周囲の浮遊する『紫水晶（魔晶石）』を右クリックまたは弓で " + count + "個 破壊せよ！", NamedTextColor.LIGHT_PURPLE);

        BukkitTask guardTask = new BukkitRunnable() {
            int sec = 0;
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                sec++;
                for (Location c : s.crystalBlockLocs) {
                    c.getWorld().spawnParticle(Particle.WITCH, c.clone().add(0.5, 0.5, 0.5), 4, 0.3, 0.3, 0.3, 0.01);
                }
                if (sec == 2 || sec % 12 == 0) {
                    int spawnNum = s.qData.rank.equals("B") ? 3 : 2;
                    for (int i = 0; i < spawnNum; i++) {
                        Location mLoc = s.center.clone().add(i == 0 ? -6 : (i == 1 ? 6 : 0), 0, -6);
                        LivingEntity guard = (LivingEntity) mLoc.getWorld().spawnEntity(mLoc,
                                s.qData.targetEntity != null ? s.qData.targetEntity : EntityType.ZOMBIE);
                        double hp = s.qData.rank.equals("B") ? 55.0 : (s.qData.rank.equals("D") ? 30.0 : 20.0);
                        AttributeUtil.setMaxHealth(guard, hp);
                        if (plugin.getMobAppearanceManager() != null) {
                            plugin.getMobAppearanceManager().customizeQuestMob(guard, s.qData, hp);
                        }
                        s.entities.add(guard.getUniqueId());
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(guardTask);
    }

    // ════════════════════════════════════════════════════════════
    //  16. 魔物ウェーブ防衛戦 (WAVE_SURVIVAL)
    // ════════════════════════════════════════════════════════════
    private void setupWaveSurvival(Session s) {
        s.currentWave = 1;
        s.totalWaveSpawned = 0;
        s.waveMobIds.clear();
        s.bossBar = Bukkit.createBossBar("🌊 ウェーブ 1/3 | 撃破: 0 / " + s.qData.requiredAmount, BarColor.BLUE, BarStyle.SEGMENTED_10);
        spawnWaveMobs(s, 1);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                s.waveMobIds.removeIf(uid -> {
                    Entity e = Bukkit.getEntity(uid);
                    return e == null || e.isDead() || !e.isValid();
                });
                int killed = s.quest.getCurrentAmount();
                int req = s.quest.getRequiredAmount();
                syncBossBar(s, "🌊 ウェーブ " + s.currentWave + "/3 | 撃破: " + killed + " / " + req,
                        Math.min(1.0, (double) killed / Math.max(1, req)),
                        s.currentWave == 3 ? BarColor.RED : BarColor.BLUE);

                if (s.waveMobIds.isEmpty()) {
                    if (killed < req && s.currentWave < 3) {
                        s.currentWave++;
                        for (UUID uid : s.quest.getParticipants()) {
                            Player p = Bukkit.getPlayer(uid);
                            if (p != null) {
                                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 1));
                                p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 1.0f, 1.1f);
                            }
                        }
                        spawnWaveMobs(s, s.currentWave);
                    } else if (s.currentWave >= 3) {
                        cancel();
                        s.quest.setProgress(req);
                        questManager.completeQuest(s.quest, s.signLoc);
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    private void spawnWaveMobs(Session s, int wave) {
        int totalReq = s.qData.requiredAmount;
        int remaining = Math.max(1, totalReq - s.totalWaveSpawned);
        int waveCount = (wave == 3) ? remaining : Math.min(remaining, Math.max(2, totalReq / 3 + (wave - 1)));
        s.totalWaveSpawned += waveCount;

        World w = s.center.getWorld();
        EntityType mType = s.qData.targetEntity != null ? s.qData.targetEntity : EntityType.ZOMBIE;
        double baseHp = switch (s.qData.rank) {
            case "D" -> 32;
            case "C" -> 60;
            case "B" -> 110;
            case "A" -> 180;
            default -> 20;
        };
        double partyMult = 1.0 + Math.max(0, s.quest.getParticipants().size() - 1) * 0.25;

        for (int i = 0; i < waveCount; i++) {
            double ang = (Math.PI * 2.0 / waveCount) * i;
            Location loc = s.center.clone().add(Math.cos(ang) * 9, 0, Math.sin(ang) * 9);
            LivingEntity mob = (LivingEntity) w.spawnEntity(loc, mType);
            if (mob instanceof Piglin pig) pig.setImmuneToZombification(true);
            if (mob instanceof PiglinBrute br) br.setImmuneToZombification(true);
            double hp = baseHp * (0.9 + wave * 0.15) * partyMult;
            AttributeUtil.setMaxHealth(mob, hp);
            if (plugin.getMobAppearanceManager() != null) {
                plugin.getMobAppearanceManager().customizeQuestMob(mob, s.qData, hp);
            }
            s.entities.add(mob.getUniqueId());
            s.waveMobIds.add(mob.getUniqueId());
            questManager.registerExternalQuestMob(mob.getUniqueId(), s.signLoc);
        }
        notifyParticipants(s, "🌊 第" + wave + "ウェーブ襲来！（敵 " + waveCount + "体）", wave == 3 ? NamedTextColor.RED : NamedTextColor.AQUA);
    }

    // ════════════════════════════════════════════════════════════
    //  17. 魂回収儀式 (SOUL_RITUAL)
    // ════════════════════════════════════════════════════════════
    private void setupSoulRitual(Session s) {
        spawnSoulNode(s);
        spawnSoulNode(s);
        s.bossBar = Bukkit.createBossBar("🕯 魂回収儀式: 0 / " + s.qData.requiredAmount, BarColor.BLUE, BarStyle.SOLID);
        notifyParticipants(s, "🕯 青く灯る『ソウルランタン』を右クリックで " + s.qData.requiredAmount + "個 回収し、魂を鎮めよ！", NamedTextColor.AQUA);

        BukkitTask task = new BukkitRunnable() {
            int sec = 0;
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                sec++;
                for (Location loc : s.soulNodeLocs) {
                    loc.getWorld().spawnParticle(Particle.SOUL, loc.clone().add(0.5, 1.0, 0.5), 5, 0.2, 0.4, 0.2, 0.02);
                }
                if (sec == 1 || sec % 14 == 0) {
                    int aliveGhosts = 0;
                    for (UUID eid : new ArrayList<>(s.entities)) {
                        Entity e = Bukkit.getEntity(eid);
                        if (e != null && !e.isDead()) aliveGhosts++;
                        else s.entities.remove(eid);
                    }
                    if (aliveGhosts < 2) {
                        Location gLoc = s.center.clone().add((new Random().nextBoolean() ? 7 : -7), 0, -5);
                        LivingEntity ghost = (LivingEntity) gLoc.getWorld().spawnEntity(gLoc, EntityType.SKELETON);
                        double hp = s.qData.rank.equals("B") ? 55 : 28;
                        AttributeUtil.setMaxHealth(ghost, hp);
                        if (plugin.getMobAppearanceManager() != null) {
                            plugin.getMobAppearanceManager().customizeGhost(ghost, "👻 儀式を妨げる亡霊", hp);
                        }
                        s.entities.add(ghost.getUniqueId());
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        s.tasks.add(task);
    }

    private void spawnSoulNode(Session s) {
        Random rng = new Random();
        for (int attempt = 0; attempt < 20; attempt++) {
            int dx = rng.nextInt(15) - 7;
            int dz = rng.nextInt(15) - 7;
            Location pedestal = s.center.clone().add(dx, 0, dz).getBlock().getLocation();
            Location lantern = pedestal.clone().add(0, 1, 0);
            if (!s.soulNodeLocs.contains(lantern) && pedestal.getBlock().getType() == Material.AIR) {
                setTempBlock(s, pedestal, Material.SOUL_SOIL);
                setTempBlock(s, lantern, Material.SOUL_LANTERN);
                s.soulNodeLocs.add(lantern);
                lantern.getWorld().spawnParticle(Particle.SOUL, lantern.clone().add(0.5, 0.5, 0.5), 15, 0.3, 0.3, 0.3, 0.03);
                return;
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  18. 疾風チェックポイント走破 (SPEED_RINGS)
    // ════════════════════════════════════════════════════════════
    private void setupSpeedRings(Session s) {
        s.speedTimeLeft = 65;
        relocateSpeedRing(s);
        s.bossBar = Bukkit.createBossBar("⚡ 疾風走破: 0 / " + s.qData.requiredAmount + " | 残り 65秒", BarColor.YELLOW, BarStyle.SOLID);
        notifyParticipants(s, "⚡ 移動速度UP中！光る『金台座のチェックポイント』を時間内に " + s.qData.requiredAmount + "回 踏み抜け！", NamedTextColor.YELLOW);

        BukkitTask moveTask = new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                ticks++;
                if (s.speedRingLoc != null) {
                    s.speedRingLoc.getWorld().spawnParticle(Particle.END_ROD, s.speedRingLoc.clone().add(0.5, 1.3, 0.5), 6, 0.4, 0.5, 0.4, 0.01);
                    for (UUID uid : s.quest.getParticipants()) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p == null || p.getGameMode() == GameMode.SPECTATOR) continue;
                        if (ticks % 4 == 0) {
                            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 50, 1, false, false));
                        }
                        if (p.getWorld().equals(s.speedRingLoc.getWorld())
                                && p.getLocation().distanceSquared(s.speedRingLoc.clone().add(0.5, 0.5, 0.5)) <= 5.3) {
                            s.quest.addProgress(1);
                            p.playSound(s.speedRingLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.5f);
                            s.speedRingLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, s.speedRingLoc.clone().add(0.5, 1.0, 0.5), 20, 0.4, 0.4, 0.4, 0);
                            if (s.quest.isCompleted()) {
                                cancel();
                                questManager.completeQuest(s.quest, s.signLoc);
                                return;
                            }
                            relocateSpeedRing(s);
                            break;
                        }
                    }
                }
                if (ticks % 4 == 0) {
                    s.speedTimeLeft--;
                    syncBossBar(s, "⚡ 疾風走破: " + s.quest.getCurrentAmount() + " / " + s.quest.getRequiredAmount() + " | 残り " + Math.max(0, s.speedTimeLeft) + "秒",
                            (double) s.quest.getCurrentAmount() / s.quest.getRequiredAmount(),
                            s.speedTimeLeft <= 15 ? BarColor.RED : BarColor.YELLOW);
                    if (s.speedTimeLeft <= 0) {
                        cancel();
                        questManager.failQuest(s.quest, s.signLoc, "制限時間内に走破できなかった！");
                    }
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
        s.tasks.add(moveTask);
    }

    private void relocateSpeedRing(Session s) {
        Location prev = s.speedRingLoc;
        if (prev != null) prev.getBlock().setType(Material.AIR, false);
        Random rng = new Random();
        Location pick = s.center.getBlock().getLocation();
        for (int attempt = 0; attempt < 25; attempt++) {
            int dx = rng.nextInt(19) - 9;
            int dz = rng.nextInt(19) - 9;
            Location cand = s.center.clone().add(dx, 0, dz).getBlock().getLocation();
            if (prev == null || cand.distanceSquared(prev) >= 64.0) {
                pick = cand;
                break;
            }
        }
        setTempBlock(s, pick, Material.GOLD_BLOCK);
        s.speedRingLoc = pick;
    }

    // ════════════════════════════════════════════════════════════
    //  19. 魔物ボス連戦 (BOSS_RUSH)
    // ════════════════════════════════════════════════════════════
    private void setupBossRush(Session s, List<Location> targetSpawns) {
        s.rushSpawned = 0;
        s.bossBar = Bukkit.createBossBar("👑 ボス連戦 1/" + s.qData.requiredAmount, BarColor.RED, BarStyle.SEGMENTED_10);
        spawnNextRushBoss(s, targetSpawns);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                if (!sessions.containsKey(s.signLoc)) { cancel(); return; }
                Entity be = s.rushBossId != null ? Bukkit.getEntity(s.rushBossId) : null;
                if (be instanceof LivingEntity boss && !boss.isDead() && boss.isValid()) {
                    syncBossBar(s, "👑 連戦 (" + s.rushSpawned + "/" + s.qData.requiredAmount + ") " + s.qData.title,
                            Math.max(0.0, Math.min(1.0, boss.getHealth() / Math.max(1.0, s.rushBossMaxHp))), BarColor.RED);
                } else if (s.rushSpawned < s.qData.requiredAmount) {
                    spawnNextRushBoss(s, targetSpawns);
                } else {
                    cancel();
                    s.quest.setProgress(s.qData.requiredAmount);
                    questManager.completeQuest(s.quest, s.signLoc);
                }
            }
        }.runTaskTimer(plugin, 15L, 15L);
        s.tasks.add(task);
    }

    private void spawnNextRushBoss(Session s, List<Location> targetSpawns) {
        s.rushSpawned++;
        EntityType[] rushOrder = {EntityType.RAVAGER, EntityType.BLAZE, EntityType.IRON_GOLEM};
        EntityType bType = rushOrder[(s.rushSpawned - 1) % rushOrder.length];
        Location loc = (targetSpawns != null && !targetSpawns.isEmpty()) ? targetSpawns.get(0) : s.center;
        LivingEntity boss = (LivingEntity) loc.getWorld().spawnEntity(loc, bType);
        double hp = (s.qData.rank.equals("A") ? 200.0 : 110.0) * (1.0 + (s.rushSpawned - 1) * 0.2)
                * (1.0 + Math.max(0, s.quest.getParticipants().size() - 1) * 0.25);
        s.rushBossMaxHp = hp;
        AttributeUtil.setScale(boss, 1.65);
        AttributeUtil.setMaxHealth(boss, hp);
        AttributeUtil.setAttackDamage(boss, s.qData.rank.equals("A") ? 13.0 : 8.5);
        if (plugin.getMobAppearanceManager() != null) {
            plugin.getMobAppearanceManager().customizeQuestMob(boss, s.qData, hp);
        }
        s.rushBossId = boss.getUniqueId();
        s.entities.add(boss.getUniqueId());
        questManager.registerExternalQuestMob(boss.getUniqueId(), s.signLoc);
        loc.getWorld().strikeLightningEffect(loc);
        notifyParticipants(s, "👑 【第" + s.rushSpawned + "戦目 / 全" + s.qData.requiredAmount + "戦】強敵が出現した！", NamedTextColor.DARK_RED);
    }

    // ════════════════════════════════════════════════════════════
    //  イベント処理（ブロッククリック / 採掘 / 狙撃命中 / 防衛保護）
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ActiveQuest quest = questManager.getQuestOfPlayer(player);
        if (quest == null) return;
        Session s = sessions.get(quest.getSignLocation());
        if (s == null) return;

        if (quest.getQuestType() == QuestType.MINING_RUSH) {
            Location bLoc = event.getBlock().getLocation();
            if (!s.savedBlocks.containsKey(bLoc)) {
                event.setCancelled(true);
                return;
            }
            event.setDropItems(false);
            if (event.getBlock().getType() == s.qData.targetMaterial) {
                quest.addProgress(1);
                bLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0);
                player.playSound(bLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
                syncBossBar(s, "⛏ 鉱脈発掘: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount() + " 個",
                        (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.BLUE);

                if (s.qData.rank.equals("B") && !s.miningAmbushTriggered && s.qData.targetEntity != null) {
                    s.miningAmbushTriggered = true;
                    for (int i = 0; i < 2; i++) {
                        LivingEntity mob = (LivingEntity) bLoc.getWorld().spawnEntity(bLoc.clone().add(0, 1, 0), s.qData.targetEntity);
                        mob.customName(Component.text("鉱脈の番虫", NamedTextColor.RED));
                        mob.setCustomNameVisible(true);
                        s.entities.add(mob.getUniqueId());
                    }
                }
                if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
            }
        } else {
            // 聖遺物・魔晶石・魂ランタン・封印等を誤って左クリック破壊しても進行できるように救済
            event.setCancelled(true);
            handleBlockInteract(player, quest, event.getBlock());
        }
    }

    @EventHandler
    public void onSniperArrowHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;
        if (!(arrow.getShooter() instanceof Player player)) return;
        if (event.getHitBlock() == null) return;

        ActiveQuest quest = questManager.getQuestOfPlayer(player);
        if (quest == null) return;
        Session s = sessions.get(quest.getSignLocation());
        if (s == null) return;

        Location hitLoc = event.getHitBlock().getLocation();
        if (quest.getQuestType() == QuestType.SNIPER_TRIAL && s.sniperTargetLoc != null) {
            if (hitLoc.equals(s.sniperTargetLoc)) {
                arrow.remove();
                quest.addProgress(1);
                s.sniperTargetLoc.getWorld().playSound(s.sniperTargetLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f, 1.6f);
                s.sniperTargetLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, s.sniperTargetLoc.clone().add(0.5, 0.5, 0.5), 25);
                syncBossBar(s, "🏹 狙撃試練: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount() + " 命中",
                        (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.YELLOW);
                if (quest.isCompleted()) {
                    questManager.completeQuest(quest, s.signLoc);
                } else {
                    spawnNextSniperTarget(s);
                }
            }
        } else if (quest.getQuestType() == QuestType.CRYSTAL_SHATTER && s.crystalBlockLocs.remove(hitLoc)) {
            arrow.remove();
            hitLoc.getBlock().setType(Material.AIR, false);
            hitLoc.getWorld().playSound(hitLoc, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 1.1f);
            hitLoc.getWorld().spawnParticle(Particle.WITCH, hitLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0.05);
            quest.addProgress(1);
            syncBossBar(s, "💎 魔晶石破壊: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount(),
                    (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.PURPLE);
            questManager.broadcastProgress(quest);
            if (quest.isCompleted()) {
                questManager.completeQuest(quest, s.signLoc);
            }
        }
    }

    public boolean handleBlockInteract(Player player, ActiveQuest quest, Block block) {
        Session s = sessions.get(quest.getSignLocation());
        if (s == null) return false;

        Location bLoc = block.getLocation();

        switch (quest.getQuestType()) {
            case STEALTH -> {
                if (block.getType() == Material.GOLD_BLOCK && s.savedBlocks.containsKey(bLoc)) {
                    block.setType(Material.AIR, false);
                    bLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0);
                    player.playSound(bLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
                    quest.addProgress(1);
                    questManager.broadcastProgress(quest);
                    if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    return true;
                }
            }
            case COLLAPSE_RUN -> {
                if (s.collapseGoalLoc != null && bLoc.equals(s.collapseGoalLoc.getBlock().getLocation())) {
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
                    quest.setProgress(quest.getRequiredAmount());
                    questManager.completeQuest(quest, s.signLoc);
                    return true;
                }
            }
            case MIMIC_HUNT -> {
                Boolean isMimic = s.mimicChests.remove(bLoc);
                if (isMimic != null) {
                    block.setType(Material.AIR, false);
                    if (!isMimic) {
                        quest.addProgress(1);
                        bLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0);
                        player.playSound(bLoc, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                        player.sendMessage(Component.text("✨ 本物の聖遺物を発見！ (" + quest.getCurrentAmount() + "/" + quest.getRequiredAmount() + ")", NamedTextColor.GOLD));
                        questManager.broadcastProgress(quest);
                        if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    } else {
                        bLoc.getWorld().spawnParticle(Particle.EXPLOSION, bLoc.clone().add(0.5, 0.5, 0.5), 2);
                        bLoc.getWorld().playSound(bLoc, Sound.ENTITY_CREEPER_PRIMED, 1f, 0.8f);
                        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                        LivingEntity mimic = (LivingEntity) bLoc.getWorld().spawnEntity(bLoc.clone().add(0.5, 0.5, 0.5), s.qData.targetEntity);
                        mimic.customName(Component.text("😈 ミミック！", NamedTextColor.RED));
                        mimic.setCustomNameVisible(true);
                        s.entities.add(mimic.getUniqueId());
                        player.sendMessage(Component.text("💥 ミミックだ！！モンスターが飛び出した！", NamedTextColor.RED));
                    }
                    return true;
                }
            }
            case COOP_SWITCH -> {
                if (s.switchLocs.contains(bLoc)) {
                    s.switchActiveUntil.put(bLoc, System.currentTimeMillis() + 12_000L);
                    block.setType(Material.EMERALD_BLOCK, false);
                    bLoc.getWorld().playSound(bLoc, Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.4f);
                    player.sendMessage(Component.text("⚡ スイッチを起動した！（12秒間維持）", NamedTextColor.GREEN));
                    return true;
                }
            }
            case DARK_MAZE -> {
                if (block.getType() == Material.CRYING_OBSIDIAN) {
                    block.setType(Material.AIR, false);
                    bLoc.getWorld().spawnParticle(Particle.END_ROD, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.3, 0.3, 0.3, 0.05);
                    bLoc.getWorld().playSound(bLoc, Sound.BLOCK_GLASS_BREAK, 1f, 0.9f);
                    quest.addProgress(1);
                    questManager.broadcastProgress(quest);
                    if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    return true;
                }
            }
            case MEMORY_PUZZLE -> {
                int idx = s.puzzlePillars.indexOf(bLoc);
                if (idx >= 0) {
                    if (!s.puzzleAcceptingInput) {
                        player.sendActionBar(Component.text("光り終わるまで待ってください...", NamedTextColor.GRAY));
                        return true;
                    }
                    if (s.puzzleSequence.get(s.puzzleInputIndex) == idx) {
                        s.puzzleInputIndex++;
                        player.playSound(bLoc, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f);
                        player.sendActionBar(Component.text("正解！ (" + s.puzzleInputIndex + "/" + s.puzzleSequence.size() + ")", NamedTextColor.GREEN));
                        if (s.puzzleInputIndex >= s.puzzleSequence.size()) {
                            quest.setProgress(s.puzzleRound);
                            if (s.puzzleRound >= 2) {
                                questManager.completeQuest(quest, s.signLoc);
                            } else {
                                s.puzzleRound = 2;
                                notifyParticipants(s, "🎉 ラウンド1クリア！次は5個記憶せよ！", NamedTextColor.GOLD);
                                playPuzzleSequence(s);
                            }
                        }
                    } else {
                        player.playSound(bLoc, Sound.ENTITY_VILLAGER_NO, 1f, 0.7f);
                        notifyParticipants(s, "❌ 順番が違う！もう1度光らせます...", NamedTextColor.RED);
                        playPuzzleSequence(s);
                    }
                    return true;
                }
            }
            case GATHER_DELIVERY -> {
                if (block.getType() == s.qData.targetMaterial) {
                    block.setType(Material.AIR, false);
                    ItemStack gatherItem = new ItemStack(s.qData.targetMaterial);
                    ItemMeta gm = gatherItem.getItemMeta();
                    if (gm != null) {
                        gm.displayName(Component.text(s.qData.targetItemName, NamedTextColor.GREEN));
                        gatherItem.setItemMeta(gm);
                    }
                    ItemKeyUtil.tag(gatherItem, ItemKeyUtil.QUEST_GATHER_ONLY);
                    player.getInventory().addItem(gatherItem);
                    player.playSound(bLoc, Sound.ENTITY_ITEM_PICKUP, 1f, 1.3f);
                    player.sendActionBar(Component.text("🌿 " + s.qData.targetItemName + " を採取した！", NamedTextColor.GREEN));

                    new BukkitRunnable() {
                        @Override
                        public void run() {
                            if (sessions.containsKey(s.signLoc)) {
                                block.setType(s.qData.targetMaterial, false);
                            }
                        }
                    }.runTaskLater(plugin, 80L);
                    return true;
                }
                if (s.gatherBoxLoc != null && bLoc.equals(s.gatherBoxLoc)) {
                    int need = quest.getRequiredAmount() - quest.getCurrentAmount();
                    int found = 0;
                    for (ItemStack item : player.getInventory().getContents()) {
                        if (found >= need) break;
                        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) continue;
                        String dn = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
                        if (dn.equals(s.qData.targetItemName)) {
                            int take = Math.min(item.getAmount(), need - found);
                            item.setAmount(item.getAmount() - take);
                            found += take;
                        }
                    }
                    if (found <= 0) {
                        player.sendMessage(Component.text("納品できる『" + s.qData.targetItemName + "』を持っていません。", NamedTextColor.RED));
                    } else {
                        quest.addProgress(found);
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                        questManager.broadcastProgress(quest);
                        if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    }
                    return true;
                }
            }
            case PARKOUR_RELIC -> {
                if (s.relicLocs.remove(bLoc)) {
                    block.setType(Material.AIR, false);
                    bLoc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0);
                    player.playSound(bLoc, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
                    quest.addProgress(1);
                    syncBossBar(s, "🏃 空中遺跡アスレ: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount() + " 回収",
                            (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.BLUE);
                    questManager.broadcastProgress(quest);
                    if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    return true;
                }
            }
            case CRYSTAL_SHATTER -> {
                if (s.crystalBlockLocs.remove(bLoc)) {
                    block.setType(Material.AIR, false);
                    bLoc.getWorld().spawnParticle(Particle.WITCH, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.4, 0.4, 0.4, 0.05);
                    bLoc.getWorld().playSound(bLoc, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 1.1f);
                    quest.addProgress(1);
                    syncBossBar(s, "💎 魔晶石破壊: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount(),
                            (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.PURPLE);
                    questManager.broadcastProgress(quest);
                    if (quest.isCompleted()) questManager.completeQuest(quest, s.signLoc);
                    return true;
                }
            }
            case SOUL_RITUAL -> {
                if (s.soulNodeLocs.remove(bLoc)) {
                    block.setType(Material.AIR, false);
                    Block ped = bLoc.clone().add(0, -1, 0).getBlock();
                    if (ped.getType() == Material.SOUL_SOIL) ped.setType(Material.AIR, false);
                    bLoc.getWorld().spawnParticle(Particle.SOUL, bLoc.clone().add(0.5, 0.5, 0.5), 25, 0.3, 0.4, 0.3, 0.05);
                    player.playSound(bLoc, Sound.BLOCK_SOUL_SAND_BREAK, 1.1f, 1.3f);
                    quest.addProgress(1);
                    syncBossBar(s, "🕯 魂回収儀式: " + quest.getCurrentAmount() + " / " + quest.getRequiredAmount(),
                            (double) quest.getCurrentAmount() / quest.getRequiredAmount(), BarColor.BLUE);
                    questManager.broadcastProgress(quest);
                    if (quest.isCompleted()) {
                        questManager.completeQuest(quest, s.signLoc);
                    } else {
                        spawnSoulNode(s);
                    }
                    return true;
                }
            }
            default -> {}
        }
        return false;
    }

    @EventHandler
    public void onDefenseCrystalAnyDamage(org.bukkit.event.entity.EntityDamageEvent event) {
        UUID entityId = event.getEntity().getUniqueId();
        if (crystalToSession.containsKey(entityId)) {
            event.setCancelled(true);
            return;
        }
        // 護送中の行商人は独自HP計算(escortHp)で管理するため通常ダメージを全キャンセル
        for (Session s : sessions.values()) {
            if (entityId.equals(s.escortVillagerId)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onDefenseCrystalDamage(EntityDamageByEntityEvent event) {
        UUID entityId = event.getEntity().getUniqueId();
        if (crystalToSession.containsKey(entityId)) {
            event.setCancelled(true);
            return;
        }
        for (Session s : sessions.values()) {
            if (entityId.equals(s.escortVillagerId)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void syncBossBar(Session s, String title, double progress, BarColor color) {
        if (s.bossBar == null) return;
        s.bossBar.setTitle(title);
        s.bossBar.setProgress(Math.max(0.0, Math.min(1.0, progress)));
        s.bossBar.setColor(color);
        Set<UUID> part = new HashSet<>(s.quest.getParticipants());
        for (UUID uid : part) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && !s.bossBar.getPlayers().contains(p)) s.bossBar.addPlayer(p);
        }
        for (Player p : new ArrayList<>(s.bossBar.getPlayers())) {
            if (!part.contains(p.getUniqueId())) s.bossBar.removePlayer(p);
        }
    }

    public void cleanupSession(Location signLoc) {
        Session s = sessions.remove(signLoc);
        if (s == null) return;

        for (BukkitTask t : s.tasks) t.cancel();
        if (s.bossBar != null) {
            s.bossBar.removeAll();
            s.bossBar.setVisible(false);
        }
        for (UUID eid : s.entities) {
            crystalToSession.remove(eid);
            Entity e = Bukkit.getEntity(eid);
            if (e != null) e.remove();
        }
        for (Map.Entry<Location, BlockData> entry : s.savedBlocks.entrySet()) {
            entry.getKey().getBlock().setBlockData(entry.getValue(), false);
        }
    }

    public void cleanupAll() {
        for (Location key : new ArrayList<>(sessions.keySet())) {
            cleanupSession(key);
        }
    }

    public static ItemStack createLegendaryNightDrop() {
        return LegendaryWeaponManager.createRandomLegendary();
    }
}
