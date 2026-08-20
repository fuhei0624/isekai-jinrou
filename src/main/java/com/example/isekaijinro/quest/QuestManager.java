package com.example.isekaijinro.quest;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.item.LegendaryWeaponManager;
import com.example.isekaijinro.economy.ShopManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.*;

public class QuestManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;

    // signLoc(toString) -> ActiveQuest
    private final Map<Location, ActiveQuest> activeQuests = new HashMap<>();
    // questId -> 登録された湧き点
    private final Map<Integer, List<Location>> questPlayerSpawns = new HashMap<>();
    private final Map<Integer, List<Location>> questTargetSpawns = new HashMap<>();
    // 湧かせたクエストMOBのUUID -> 紐づくsignLoc
    private final Map<UUID, Location> spawnedQuestMobs = new HashMap<>();
    // 受注後の5秒カウントダウン
    private final Map<Location, BukkitTask> pendingCountdowns = new HashMap<>();
    // ボスMOBのUUID -> BossBar
    private final Map<UUID, BossBar> activeBossBars = new HashMap<>();

    // 依頼書/ワンド用 NamespacedKey
    private final NamespacedKey keyQuestId;
    private final NamespacedKey keySignX;
    private final NamespacedKey keySignY;
    private final NamespacedKey keySignZ;
    private final NamespacedKey keySignWorld;
    private final NamespacedKey keyFinalReward;

    private final File dataFile;

    public QuestManager(IsekaiJinroPlugin plugin, GameManager gameManager, PlayerManager playerManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;

        keyQuestId     = new NamespacedKey(plugin, "quest_id");
        keySignX       = new NamespacedKey(plugin, "sign_x");
        keySignY       = new NamespacedKey(plugin, "sign_y");
        keySignZ       = new NamespacedKey(plugin, "sign_z");
        keySignWorld   = new NamespacedKey(plugin, "sign_world");
        keyFinalReward = new NamespacedKey(plugin, "final_reward");

        this.dataFile = new File(plugin.getDataFolder(), "stages.yml");
        loadData();
        startMobMonitor();
    }

    // ════════════════════════════════════════════════════════════
    //  依頼書（クエストペーパー）
    // ════════════════════════════════════════════════════════════
    public ItemStack createQuestPaper(QuestRegistry.QuestData qData, Location signLoc, int finalReward) {
        ItemStack paper = new ItemStack(Material.PAPER);
        ItemMeta meta = paper.getItemMeta();
        meta.displayName(Component.text("【依頼書】" + qData.title, NamedTextColor.YELLOW));
        meta.lore(List.of(
            Component.text("ランク: 【" + qData.rank + "級】", NamedTextColor.GOLD),
            Component.text("種別: " + qData.type.getDisplayName(), NamedTextColor.AQUA),
            Component.text("目標数: " + qData.requiredAmount, NamedTextColor.WHITE),
            Component.text("報酬: " + finalReward + "E / " + qData.rewardPoints + "pt", NamedTextColor.GREEN),
            Component.text("──────────────────", NamedTextColor.DARK_GRAY),
            Component.text("ギルド係員に持参して受注してください", NamedTextColor.GRAY)
        ));
        var pdc = meta.getPersistentDataContainer();
        pdc.set(keyQuestId,     PersistentDataType.INTEGER, qData.id);
        pdc.set(keySignX,       PersistentDataType.INTEGER, signLoc.getBlockX());
        pdc.set(keySignY,       PersistentDataType.INTEGER, signLoc.getBlockY());
        pdc.set(keySignZ,       PersistentDataType.INTEGER, signLoc.getBlockZ());
        pdc.set(keyFinalReward, PersistentDataType.INTEGER, finalReward);
        pdc.set(keySignWorld,   PersistentDataType.STRING,  signLoc.getWorld().getName());
        paper.setItemMeta(meta);
        return paper;
    }

    public boolean isQuestPaper(ItemStack item) {
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(keyQuestId, PersistentDataType.INTEGER);
    }

    private int getQuestId(ItemStack paper) {
        return paper.getItemMeta().getPersistentDataContainer()
            .getOrDefault(keyQuestId, PersistentDataType.INTEGER, -1);
    }

    private int getFinalReward(ItemStack paper) {
        return paper.getItemMeta().getPersistentDataContainer()
            .getOrDefault(keyFinalReward, PersistentDataType.INTEGER, 0);
    }

    private Location getSignLoc(ItemStack paper) {
        var pdc = paper.getItemMeta().getPersistentDataContainer();
        String worldName = pdc.get(keySignWorld, PersistentDataType.STRING);
        if (worldName == null) return null;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        int x = pdc.getOrDefault(keySignX, PersistentDataType.INTEGER, 0);
        int y = pdc.getOrDefault(keySignY, PersistentDataType.INTEGER, 0);
        int z = pdc.getOrDefault(keySignZ, PersistentDataType.INTEGER, 0);
        return new Location(w, x, y, z);
    }

    private boolean hasAnyQuestPaper(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isQuestPaper(item)) return true;
        }
        return false;
    }

    private boolean isPaperForSign(ItemStack paper, Location signLoc) {
        if (!isQuestPaper(paper)) return false;
        Location loc = getSignLoc(paper);
        if (loc == null) return false;
        return loc.getBlockX() == signLoc.getBlockX()
            && loc.getBlockY() == signLoc.getBlockY()
            && loc.getBlockZ() == signLoc.getBlockZ();
    }

    private NamedTextColor getQuestColor(QuestType type) {
        return switch (type) {
            case SPECIAL  -> NamedTextColor.LIGHT_PURPLE;
            case BOSS     -> NamedTextColor.DARK_RED;
            case CHORE    -> NamedTextColor.GRAY;
            case DELIVERY -> NamedTextColor.GREEN;
            default       -> NamedTextColor.BLUE;
        };
    }

    // ════════════════════════════════════════════════════════════
    //  看板クリック（依頼書のゲット/返却 + 納品の引き渡し）
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onQuestSignClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || !(block.getState() instanceof Sign sign)) return;

        SignSide side = sign.getSide(Side.FRONT);
        String line0 = PlainTextComponentSerializer.plainText().serialize(side.line(0));
        String titleLine = PlainTextComponentSerializer.plainText().serialize(side.line(2));
        if (!line0.startsWith("[") || !line0.contains("]")) return;

        Player player = event.getPlayer();
        event.setCancelled(true);

        // OP用: スニーク+右クリックで看板をクリア済みに
        if (player.isSneaking() && player.isOp()) {
            side.line(0, Component.text("[クリア済み]", NamedTextColor.RED));
            sign.update();
            return;
        }

        // 納品クエスト進行中で、その看板に紐づくなら引き渡し処理
        ActiveQuest existing = activeQuests.get(block.getLocation());
        if (existing != null && existing.isInProgress()
                && existing.getQuestType() == QuestType.DELIVERY
                && existing.getParticipants().contains(player.getUniqueId())) {
            handleDeliveryTurnIn(player, existing, sign, side);
            return;
        }

        if (gameManager.getCurrentState() == GameState.NIGHT) {
            player.sendMessage(Component.text("夜のクエスト受注は禁止されています！", NamedTextColor.RED));
            return;
        }
        if (line0.contains("[クリア済み]")) {
            player.sendMessage(Component.text("このクエストはすでにクリアされています！", NamedTextColor.GRAY));
            return;
        }

        ItemStack held = player.getInventory().getItemInMainHand();

        // 依頼書を持ってこの看板をクリック → 返却（キャンセル）
        if (isPaperForSign(held, block.getLocation())) {
            adjustSignCount(side, sign, line0, -1, getQuestColorOfPaper(held));
            player.getInventory().setItemInMainHand(null);
            player.sendMessage(Component.text("依頼書を返却しました。", NamedTextColor.GRAY));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1f);
            return;
        }

        // 別の依頼書を持っている → 弾く
        if (hasAnyQuestPaper(player)) {
            player.sendMessage(Component.text("すでに依頼書を持っています！先にギルド係員で受注してください。", NamedTextColor.RED));
            return;
        }
        // クエスト進行中 → 弾く
        if (getQuestOfPlayer(player) != null) {
            player.sendMessage(Component.text("すでにクエストを進行中です！", NamedTextColor.YELLOW));
            return;
        }

        // 看板の人数パース
        String[] parts = line0.split(" ");
        String[] split = parts[parts.length - 1].split("/");
        if (split.length != 2) return;

        try {
            int current = Integer.parseInt(split[0].trim());
            int max     = Integer.parseInt(split[1].trim());
            if (current >= max) {
                player.sendMessage(Component.text("満員です！(" + max + "/" + max + ")", NamedTextColor.RED));
                return;
            }

            QuestRegistry.QuestData qData = QuestRegistry.getQuestByTitle(titleLine);
            if (qData == null && titleLine.equals("？？？"))
                qData = QuestRegistry.getRandomQuest(QuestType.SPECIAL, "A");
            if (qData == null) {
                player.sendMessage(Component.text("クエストデータが見つかりません。", NamedTextColor.RED));
                return;
            }

            int finalReward = (qData.type == QuestType.SPECIAL)
                ? 100 + new Random().nextInt(99901)
                : qData.rewardEmeralds;

            String typeName = line0.substring(line0.indexOf("["), line0.indexOf("]") + 1);
            side.line(0, Component.text(typeName + " " + (current + 1) + "/" + max, getQuestColor(qData.type)));
            sign.update();

            player.getInventory().addItem(createQuestPaper(qData, block.getLocation(), finalReward));
            player.sendMessage(Component.text("依頼書を受け取りました！ギルド係員に持参して受注してください。", NamedTextColor.GREEN));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
        } catch (Exception ignored) {}
    }

    private NamedTextColor getQuestColorOfPaper(ItemStack paper) {
        QuestRegistry.QuestData qd = QuestRegistry.getQuestById(getQuestId(paper));
        return qd != null ? getQuestColor(qd.type) : NamedTextColor.WHITE;
    }

    private void adjustSignCount(SignSide side, Sign sign, String line0, int delta, NamedTextColor color) {
        String[] parts0 = line0.split(" ");
        String[] splitCnt = parts0[parts0.length - 1].split("/");
        if (splitCnt.length != 2) return;
        try {
            int cur = Math.max(0, Integer.parseInt(splitCnt[0].trim()) + delta);
            int max = Integer.parseInt(splitCnt[1].trim());
            String typeName = line0.substring(line0.indexOf("["), line0.indexOf("]") + 1);
            side.line(0, Component.text(typeName + " " + cur + "/" + max, color));
            sign.update();
        } catch (Exception ignored) {}
    }

    // ════════════════════════════════════════════════════════════
    //  ギルド係員での受注（5秒カウントダウン + 乱入）
    // ════════════════════════════════════════════════════════════
    public void acceptQuestAtReception(Player player, ItemStack paper) {
        int questId     = getQuestId(paper);
        Location signLoc= getSignLoc(paper);
        int finalReward = getFinalReward(paper);

        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(questId);
        if (qData == null || signLoc == null) {
            player.sendMessage(Component.text("依頼書のデータが無効です。", NamedTextColor.RED));
            return;
        }
        if (getQuestOfPlayer(player) != null) {
            player.sendMessage(Component.text("すでにクエストを進行中です！", NamedTextColor.RED));
            return;
        }

        paper.setAmount(paper.getAmount() - 1);

        final Location fSignLoc = signLoc;
        ActiveQuest aq = activeQuests.computeIfAbsent(fSignLoc, k ->
            new ActiveQuest(fSignLoc, qData.title, qData.type, qData.rank,
                qData.requiredAmount, finalReward, qData.rewardPoints,
                qData.targetEntity, qData.targetMaterial));
        aq.addPlayer(player.getUniqueId());
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);

        // 既に進行中なら「乱入」として即TP（カウントダウンを始めない）
        if (aq.isInProgress()) {
            player.sendMessage(Component.text("進行中のクエスト「" + qData.title + "」に乱入しました！", NamedTextColor.LIGHT_PURPLE));
            List<Location> pSpawns = questPlayerSpawns.get(qData.id);
            Location teleportLoc = (pSpawns != null && !pSpawns.isEmpty())
                ? pSpawns.get(new Random().nextInt(pSpawns.size()))
                : fSignLoc.clone().add(50, 0, 0);
            player.teleport(teleportLoc);
            return;
        }

        player.sendMessage(Component.text("「" + qData.title + "」を受注しました！", NamedTextColor.GREEN));

        if (pendingCountdowns.containsKey(fSignLoc)) {
            player.sendMessage(Component.text("既存のパーティに合流しました！まもなく出発します。", NamedTextColor.YELLOW));
            return;
        }

        final ActiveQuest finalAq = aq;
        final QuestRegistry.QuestData finalQData = qData;
        BukkitTask task = new BukkitRunnable() {
            int countdown = 5;
            @Override
            public void run() {
                if (countdown > 0) {
                    for (UUID id : finalAq.getParticipants()) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.sendActionBar(Component.text("出発まで... " + countdown + "秒", NamedTextColor.YELLOW));
                    }
                    countdown--;
                } else {
                    pendingCountdowns.remove(fSignLoc);
                    executeQuestStart(finalAq, finalQData, fSignLoc, null);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
        pendingCountdowns.put(fSignLoc, task);
    }

    // ════════════════════════════════════════════════════════════
    //  クエスト開始（TP・MOB湧き・ボス演出・守護者）
    // ════════════════════════════════════════════════════════════
    public void executeQuestStart(ActiveQuest aq, QuestRegistry.QuestData qData, Location signLoc, Player singlePlayer) {
        aq.setInProgress(true);

        List<Location> pSpawns = questPlayerSpawns.getOrDefault(qData.id, new ArrayList<>());
        List<Location> tSpawns = questTargetSpawns.getOrDefault(qData.id, new ArrayList<>());

        // プレイヤーをステージへTP
        List<UUID> targets = (singlePlayer != null)
            ? List.of(singlePlayer.getUniqueId())
            : new ArrayList<>(aq.getParticipants());

        if (pSpawns.isEmpty()) {
            for (UUID id : targets) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.sendMessage(Component.text("このクエストのステージ(プレイヤー湧き点)が未登録です。OPに連絡してください。", NamedTextColor.RED));
            }
            aq.setInProgress(false);
            return;
        }
        for (UUID id : targets) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.teleport(pSpawns.get(new Random().nextInt(pSpawns.size())));
        }

        // ターゲット湧き点を決定（無ければプレイヤー湧き点付近）
        List<Location> selectedSpawns = !tSpawns.isEmpty() ? tSpawns : pSpawns;

        // ── 討伐/ボス/CHORE(エンティティ)のMOB湧き ──
        if (qData.targetEntity != null) {
            List<UUID> spawnedBossIds = new ArrayList<>();

            for (Location loc : selectedSpawns) {
                LivingEntity mob = (LivingEntity) loc.getWorld().spawnEntity(loc, qData.targetEntity);
                mob.customName(Component.text("【" + qData.rank + "級】" + qData.title, NamedTextColor.DARK_RED));
                mob.setCustomNameVisible(true);

                if (mob instanceof org.bukkit.entity.Piglin piglin) piglin.setImmuneToZombification(true);
                if (mob instanceof org.bukkit.entity.PiglinBrute brute) brute.setImmuneToZombification(true);
                if (mob instanceof org.bukkit.entity.Hoglin hoglin) hoglin.setImmuneToZombification(true);

                // CHORE クエストのMOBはAIを止めて動かなくする（迷子ペット等）
                if (qData.type == QuestType.CHORE) {
                    mob.setAI(false);
                    if (mob instanceof org.bukkit.entity.Wolf wolf) wolf.setSitting(true);
                    if (mob instanceof org.bukkit.entity.Cat cat)   cat.setSitting(true);
                    // 護衛/荷物運び：ロバ・リャマに商人(村人)を騎乗
                    if (mob instanceof org.bukkit.entity.Donkey || mob instanceof org.bukkit.entity.Llama) {
                        org.bukkit.entity.Villager merchant = (org.bukkit.entity.Villager)
                            loc.getWorld().spawnEntity(loc, org.bukkit.entity.EntityType.VILLAGER);
                        merchant.customName(Component.text("商人", NamedTextColor.GREEN));
                        merchant.setCustomNameVisible(true);
                        merchant.setAI(false);
                        mob.addPassenger(merchant);
                    }
                }

                if (qData.type == QuestType.BOSS) {
                    try {
                        if (mob.getAttribute(Attribute.GENERIC_SCALE) != null)
                            mob.getAttribute(Attribute.GENERIC_SCALE).setBaseValue(2.0);

                    } catch (Exception ignored) {}
                }

                double hp = 20, dmg = 2;
                switch (qData.rank) {
                    case "D": hp = 40;  dmg = 4;  break;
                    case "C": hp = 100; dmg = 8;  break;
                    case "B": hp = 300; dmg = 15; break;
                    case "A": hp = 1000; dmg = 25; break;
                }
                if (qData.type == QuestType.BOSS) { hp *= 2; dmg *= 1.5; }
                try {
                    if (mob.getAttribute(Attribute.GENERIC_MAX_HEALTH) != null) {
                        mob.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(hp);
                        mob.setHealth(hp);
                    }
                    if (mob.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE) != null)
                        mob.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE).setBaseValue(dmg);
                } catch (Exception ignored) {}


                spawnedQuestMobs.put(mob.getUniqueId(), signLoc);

                // ── ボス限定：BossBar + 召喚エフェクト ──
                if (qData.type == QuestType.BOSS) {
                    spawnedBossIds.add(mob.getUniqueId());
                    loc.getWorld().strikeLightningEffect(loc);
                    loc.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 1, 0), 3, 0.5, 0.5, 0.5, 0.1);
                    loc.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 1, 0), 50, 1, 1, 1, 0.05);

                    BossBar bar = Bukkit.createBossBar(
                        "【" + qData.rank + "級】" + qData.title,
                        BarColor.RED,
                        (qData.rank.equals("A") || qData.rank.equals("B")) ? BarStyle.SEGMENTED_10 : BarStyle.SOLID
                    );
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
                            if (progress < 0.3) bar.setColor(BarColor.RED);
                            else if (progress < 0.6) bar.setColor(BarColor.YELLOW);
                            Set<UUID> participants = new HashSet<>(aq.getParticipants());
                            Set<Player> barPlayers = new HashSet<>(bar.getPlayers());
                            for (UUID uid : participants) {
                                Player bp = Bukkit.getPlayer(uid);
                                if (bp != null && !barPlayers.contains(bp)) bar.addPlayer(bp);
                            }
                            for (Player bp : barPlayers) {
                                if (!participants.contains(bp.getUniqueId())) bar.removePlayer(bp);
                            }
                        }
                    }.runTaskTimer(plugin, 0L, 10L);
                }
            }

            // ── ボスバトル開幕演出（全員へ） ──
            if (qData.type == QuestType.BOSS && !spawnedBossIds.isEmpty()) {
                for (UUID uid : targets) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p == null) continue;
                    p.showTitle(Title.title(
                        Component.text("⚔ BOSS BATTLE ⚔", NamedTextColor.DARK_RED),
                        Component.text(qData.title, NamedTextColor.RED),
                        Title.Times.times(java.time.Duration.ofMillis(300), java.time.Duration.ofSeconds(3), java.time.Duration.ofMillis(500))
                    ));
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.6f);
                    new BukkitRunnable() {
                        @Override public void run() {
                            if (p.isOnline()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.7f, 1f);
                        }
                    }.runTaskLater(plugin, 60L);
                }
            }
        }

        // ── 特殊クエスト：祭壇ブロック設置 + 守護者MOB ──
        if (qData.type == QuestType.SPECIAL) {
            if (qData.targetMaterial != null) {
                for (Location loc : selectedSpawns) loc.getBlock().setType(qData.targetMaterial);
            }
            org.bukkit.entity.EntityType guardian = getSpecialGuardianType(qData.id);
            for (Location loc : selectedSpawns) {
                LivingEntity g = (LivingEntity) loc.getWorld().spawnEntity(loc.clone().add(2, 0, 0), guardian);
                g.customName(Component.text("祭壇の守護者", NamedTextColor.DARK_PURPLE));
                g.setCustomNameVisible(true);
                try {
                    if (g.getAttribute(Attribute.GENERIC_MAX_HEALTH) != null) { g.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(100); g.setHealth(100); }
                    if (g.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE) != null) g.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE).setBaseValue(10);
                } catch (Exception ignored) {}

                // 守護者は進行に無関係（spawnedQuestMobsには登録しない）
            }
        }
        // ── CHORE(マテリアル型) ブロック設置 ──
        else if (qData.targetMaterial != null && qData.type == QuestType.CHORE) {
            for (Location loc : selectedSpawns) loc.getBlock().setType(qData.targetMaterial);
        }

        broadcastProgress(aq);
    }

    private org.bukkit.entity.EntityType getSpecialGuardianType(int questId) {
        return switch (questId) {
            case 44 -> org.bukkit.entity.EntityType.WITHER_SKELETON;
            case 45 -> org.bukkit.entity.EntityType.VINDICATOR;
            case 46 -> org.bukkit.entity.EntityType.PILLAGER;
            case 47 -> org.bukkit.entity.EntityType.WITHER_SKELETON;
            default -> org.bukkit.entity.EntityType.ZOMBIE;
        };
    }

    // ════════════════════════════════════════════════════════════
    //  MOB撃破（討伐進行・ボスレアドロップ）
    // ════════════════════════════════════════════════════════════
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

        // ボスレアドロップ
        if (quest.getQuestType() == QuestType.BOSS && killer != null) {
            rollBossRareDrop(quest, killer);
        }

        if (quest.isCompleted()) {
            completeQuest(quest, signLoc);
        }
    }

    private void rollBossRareDrop(ActiveQuest quest, Player killer) {
        String name = quest.getQuestName();
        Random r = new Random();
        ItemStack drop = null;
        int chance = 0;

        if (name.contains("ラヴェジャー"))            { drop = LegendaryWeaponManager.createHeavyMace();       chance = 30; }
        else if (name.contains("ブレイズ"))           { drop = LegendaryWeaponManager.createFlameSword();      chance = 30; }
        else if (name.contains("エヴォーカー")) {
            // 邪術師の護符（確定）
            ItemStack totem = new ItemStack(Material.TOTEM_OF_UNDYING);
            ItemMeta tm = totem.getItemMeta();
            if (tm != null) { tm.displayName(Component.text("邪術師の護符", NamedTextColor.DARK_RED)); totem.setItemMeta(tm); }
            killer.getInventory().addItem(totem);
            killer.sendMessage(Component.text("邪術師の護符をドロップした！", NamedTextColor.DARK_RED));
            return;
        }
        else if (name.contains("アイアンゴーレム"))   { drop = ArtifactManager.createCrystal();          chance = 25; }
        else if (name.contains("エルダーガーディアン")){ drop = ArtifactManager.createDivinationScroll(); chance = 25; }
        else if (name.contains("エンダードラゴン"))   { drop = ArtifactManager.createPhoenixFeather();   chance = 30; }
        else if (name.contains("ウィザー"))           { drop = LegendaryWeaponManager.createExplosiveCrossbow(); chance = 30; }
        else if (name.contains("エンダーマン"))       { drop = ArtifactManager.createEscapeScroll();     chance = 25; }
        else if (name.contains("ガスト"))             { drop = LegendaryWeaponManager.createSilenceBow();  chance = 30; }
        else if (name.contains("ウォーデン"))         { drop = LegendaryWeaponManager.createSilenceBow();  chance = 30; }

        if (drop != null && r.nextInt(100) < chance) {
            killer.getInventory().addItem(drop);
            String dn = PlainTextComponentSerializer.plainText().serialize(
                drop.getItemMeta() != null && drop.getItemMeta().displayName() != null
                    ? drop.getItemMeta().displayName() : Component.text("レアアイテム"));
            killer.sendMessage(Component.text("✦ レアドロップ！『" + dn + "』を入手した！", NamedTextColor.GOLD));
            killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }

    // ════════════════════════════════════════════════════════════
    //  CHORE: ペット救出（右クリック）
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof LivingEntity target)) return;

        Player player = event.getPlayer();
        ActiveQuest quest = getQuestOfPlayer(player);
        if (quest == null || quest.getQuestType() != QuestType.CHORE) return;
        if (quest.getTargetEntity() == null) return;
        if (target.getType() != quest.getTargetEntity()) return;

        // 救出対象のクエストMOBか確認
        Location signLoc = spawnedQuestMobs.get(target.getUniqueId());
        if (signLoc == null) return;

        event.setCancelled(true);
        spawnedQuestMobs.remove(target.getUniqueId());

        // 騎乗していた商人などを除去
        for (org.bukkit.entity.Entity pass : target.getPassengers()) pass.remove();
        target.remove();

        quest.addProgress(1);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.5f);
        broadcastProgress(quest);
        if (quest.isCompleted()) completeQuest(quest, signLoc);
    }

    // ════════════════════════════════════════════════════════════
    //  ワンド処理 + 特殊祭壇起動 + CHOREマテリアル収集
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();

        // ステージ登録ワンド（OPのみ）
        ItemStack held = player.getInventory().getItemInMainHand();
        if (player.isOp() && isStageWand(held)) {
            event.setCancelled(true);
            handleWandInteract(event, player, held);
            return;
        }

        ActiveQuest quest = getQuestOfPlayer(player);
        if (quest == null) return;

        // 特殊クエスト：祭壇ブロックを右クリックで起動
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block b = event.getClickedBlock();
            if (quest.getQuestType() == QuestType.SPECIAL
                    && quest.getTargetMaterial() != null
                    && b.getType() == quest.getTargetMaterial()) {
                event.setCancelled(true);
                b.setType(Material.AIR);
                b.getWorld().spawnParticle(Particle.END_ROD, b.getLocation().add(0.5, 0.5, 0.5), 30, 0.3, 0.3, 0.3, 0.05);
                b.getWorld().playSound(b.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1f);
                quest.addProgress(1);
                broadcastProgress(quest);
                Location signLoc = quest.getSignLocation();
                if (quest.isCompleted()) completeQuest(quest, signLoc);
                return;
            }
            // CHORE(マテリアル型)：ブロックを右クリックで回収
            if (quest.getQuestType() == QuestType.CHORE
                    && quest.getTargetMaterial() != null
                    && b.getType() == quest.getTargetMaterial()) {
                event.setCancelled(true);
                b.setType(Material.AIR);
                quest.addProgress(1);
                broadcastProgress(quest);
                if (quest.isCompleted()) completeQuest(quest, quest.getSignLocation());
            }
        }
    }

    // ── 納品の引き渡し（看板から呼ばれる） ──
    private void handleDeliveryTurnIn(Player player, ActiveQuest quest, Sign sign, SignSide side) {
        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(
            findQuestIdByTitle(quest.getQuestName()));
        if (qData == null) return;

        int need = quest.getRequiredAmount() - quest.getCurrentAmount();
        int found = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (found >= need) break;
            if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) continue;
            String dn = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
            if (dn.equals(qData.targetItemName)) {
                int take = Math.min(item.getAmount(), need - found);
                item.setAmount(item.getAmount() - take);
                found += take;
            }
        }
        if (found <= 0) {
            player.sendMessage(Component.text("納品できる「" + qData.targetItemName + "」を持っていません。", NamedTextColor.RED));
            return;
        }
        quest.addProgress(found);
        player.sendMessage(Component.text(qData.targetItemName + " を " + found + " 個納品しました。", NamedTextColor.GREEN));
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1f);
        broadcastProgress(quest);
        if (quest.isCompleted()) completeQuest(quest, quest.getSignLocation());
    }

    private int findQuestIdByTitle(String title) {
        QuestRegistry.QuestData q = QuestRegistry.getQuestByTitle(title);
        return q != null ? q.id : -1;
    }

    // ════════════════════════════════════════════════════════════
    //  ステージ登録ワンド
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
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName())
            .contains("ステージ登録の杖");
    }

    private int getWandQuestId(ItemStack item) {
        if (!item.hasItemMeta() || item.getItemMeta().lore() == null) return -1;
        for (Component lore : item.getItemMeta().lore()) {
            String text = PlainTextComponentSerializer.plainText().serialize(lore);
            if (text.startsWith("クエストID: ")) {
                try { return Integer.parseInt(text.replace("クエストID: ", "").trim()); }
                catch (Exception ignored) {}
            }
        }
        return -1;
    }

    private void handleWandInteract(PlayerInteractEvent event, Player player, ItemStack wand) {
        int questId = getWandQuestId(wand);
        if (questId < 0) { player.sendMessage(Component.text("不正な杖です。", NamedTextColor.RED)); return; }

        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(questId);
        String questName = (qData != null) ? qData.title : "不明";
        Action action = event.getAction();

        if (action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR) {
            if (player.isSneaking()) {
                clearSpawns(questId);
                player.sendMessage(Component.text("[" + questId + ":" + questName + "] 湧き点をすべて消去しました！", NamedTextColor.DARK_RED));
                player.playSound(player.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.5f, 1.5f);
            } else {
                List<Location> pSpawns = questPlayerSpawns.getOrDefault(questId, new ArrayList<>());
                List<Location> tSpawns = questTargetSpawns.getOrDefault(questId, new ArrayList<>());
                player.sendMessage(Component.text("━━ [" + questId + "] " + questName + " ━━", NamedTextColor.GOLD));
                player.sendMessage(Component.text("  プレイヤー湧き点: " + pSpawns.size() + " 点", NamedTextColor.GREEN));
                player.sendMessage(Component.text("  ターゲット湧き点: " + tSpawns.size() + " 点", NamedTextColor.RED));
                if (qData != null) player.sendMessage(Component.text("  必要数: " + qData.requiredAmount, NamedTextColor.YELLOW));
                for (Location loc : pSpawns) player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc, 40, 0.3, 0.5, 0.3, 0);
                for (Location loc : tSpawns) player.getWorld().spawnParticle(Particle.FLAME, loc, 40, 0.3, 0.5, 0.3, 0.05);
                if (!pSpawns.isEmpty() || !tSpawns.isEmpty())
                    player.sendMessage(Component.text("  ✦ 緑=プレイヤー湧き / 赤=ターゲット湧き", NamedTextColor.GRAY));
            }
            return;
        }

        if (event.getClickedBlock() == null) return;
        Location loc = event.getClickedBlock().getLocation().add(0.5, 1, 0.5);
        loc.setYaw(player.getLocation().getYaw());
        loc.setPitch(player.getLocation().getPitch());

        if (player.isSneaking()) {
            addTargetSpawn(questId, loc);
            int count = questTargetSpawns.getOrDefault(questId, new ArrayList<>()).size();
            player.sendMessage(Component.text("[" + questId + "] ターゲット湧き点を追加！(合計: " + count + " 点)", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
            player.getWorld().spawnParticle(Particle.FLAME, loc, 15, 0.3, 0.3, 0.3, 0.05);
        } else {
            questPlayerSpawns.put(questId, new ArrayList<>(List.of(loc)));
            saveData();
            player.sendMessage(Component.text("[" + questId + "] プレイヤー湧き点を設定！(向き込み)", NamedTextColor.GREEN));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
            player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc, 20, 0.3, 0.3, 0.3, 0.05);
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

    // /setstage コマンド用
    public void setPlayerSpawn(int questId, Location loc) { addPlayerSpawn(questId, loc); }
    public void setTargetSpawn(int questId, Location loc) { addTargetSpawn(questId, loc); }
    public void clearStage(int questId) { clearSpawns(questId); }

    // ════════════════════════════════════════════════════════════
    //  クエスト完了（魔石報酬・看板クリア・帰還）
    // ════════════════════════════════════════════════════════════
    private void completeQuest(ActiveQuest quest, Location signLoc) {
        for (UUID id : quest.getParticipants()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            PlayerData data = playerManager.getPlayerData(p.getUniqueId());

            if (data != null) {
                data.addEmeralds(quest.getRewardEmeralds());
                data.addPoints(quest.getRewardPoints());
            }

            p.showTitle(Title.title(
                Component.text("クエスト達成！", NamedTextColor.GOLD),
                Component.text(quest.getQuestName(), NamedTextColor.YELLOW)));
            p.sendMessage(Component.text("報酬: " + quest.getRewardEmeralds() + "E / "
                + quest.getRewardPoints() + "pt を獲得しました！", NamedTextColor.GREEN));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);

            // ボス：魔石（A級3 / B級1）
            if (quest.getQuestType() == QuestType.BOSS) {
                int stones = quest.getRank().equals("A") ? 3 : 1;
                p.getInventory().addItem(ShopManager.createMagicStone(stones));
                p.sendMessage(Component.text("魔石 ×" + stones + " を獲得した！", NamedTextColor.LIGHT_PURPLE));
            }
            // 特殊：魔石2 + アーティファクト
            if (quest.getQuestType() == QuestType.SPECIAL) {
                p.getInventory().addItem(ShopManager.createMagicStone(2));
                p.getInventory().addItem(ArtifactManager.getRandomArtifact());
                p.sendMessage(Component.text("特殊クエスト報酬: 魔石 ×2 とアーティファクトを獲得した！", NamedTextColor.LIGHT_PURPLE));
            }

            // 3秒後に個室へ帰還
            new BukkitRunnable() {
                @Override public void run() {
                    if (p.isOnline()) plugin.getRoomManager().teleportToRoom(p);
                }
            }.runTaskLater(plugin, 60L);
        }

        // 看板を [クリア済み] に
        if (signLoc.getBlock().getState() instanceof Sign sign) {
            sign.getSide(Side.FRONT).line(0, Component.text("[クリア済み]", NamedTextColor.RED));
            sign.update();
        }

        activeQuests.remove(signLoc);
    }

    private void broadcastProgress(ActiveQuest quest) {
        for (UUID id : quest.getParticipants()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.sendActionBar(Component.text("進捗: " + quest.getCurrentAmount() + " / "
                    + quest.getRequiredAmount(), NamedTextColor.AQUA));
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  ユーティリティ
    // ════════════════════════════════════════════════════════════
    public ActiveQuest getQuestOfPlayer(Player player) {
        for (ActiveQuest aq : activeQuests.values()) {
            if (aq.isInProgress() && aq.getParticipants().contains(player.getUniqueId())) return aq;
        }
        return null;
    }

    public void removeActiveQuest(Player player) {
        for (ActiveQuest aq : activeQuests.values()) {
            aq.removePlayer(player.getUniqueId());
        }
    }

    // /debugquest 用：強制受注（その場で開始）
    public void forceStartQuest(Player player, int questId) {
        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(questId);
        if (qData == null) {
            player.sendMessage(Component.text("クエストID " + questId + " は存在しません。", NamedTextColor.RED));
            return;
        }
        Location dummySignLoc = player.getLocation().clone().add(0, 200, 0);
        int fReward = (qData.type == QuestType.SPECIAL) ? 100 + new Random().nextInt(99901) : qData.rewardEmeralds;
        ActiveQuest aq = new ActiveQuest(dummySignLoc, qData.title, qData.type, qData.rank,
            qData.requiredAmount, fReward, qData.rewardPoints, qData.targetEntity, qData.targetMaterial);
        aq.addPlayer(player.getUniqueId());
        activeQuests.put(dummySignLoc, aq);
        player.sendMessage(Component.text("【デバッグ】「" + qData.title + "」を強制開始します。", NamedTextColor.LIGHT_PURPLE));
        executeQuestStart(aq, qData, dummySignLoc, player);
    }

    // 看板を日替わりで割り当て直す（最小実装：既存看板の人数を 0/4 にリセット）
    public void refreshAllQuests(int day, String dailyRank) {
        for (World w : Bukkit.getWorlds()) {
            // 進行中でないActiveQuestは破棄
        }
        // 進行していないクエストをクリア
        activeQuests.entrySet().removeIf(e -> !e.getValue().isInProgress());
    }

    private void startMobMonitor() {
        new BukkitRunnable() {
            @Override
            public void run() {
                // 死亡/消滅したクエストMOBの掃除
                spawnedQuestMobs.keySet().removeIf(id -> {
                    org.bukkit.entity.Entity e = Bukkit.getEntity(id);
                    return e == null || e.isDead();
                });
            }
        }.runTaskTimer(plugin, 100L, 100L);
    }

    public void resetAllQuests() {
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
        activeQuests.clear();
    }

    // ════════════════════════════════════════════════════════════
    //  ステージデータの保存/読み込み
    // ════════════════════════════════════════════════════════════
    private void saveData() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            org.bukkit.configuration.file.YamlConfiguration cfg = new org.bukkit.configuration.file.YamlConfiguration();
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
            org.bukkit.configuration.file.YamlConfiguration cfg =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(dataFile);
            if (cfg.contains("player")) {
                for (String key : cfg.getConfigurationSection("player").getKeys(false)) {
                    questPlayerSpawns.put(Integer.parseInt(key),
                        deserializeLocs(cfg.getStringList("player." + key)));
                }
            }
            if (cfg.contains("target")) {
                for (String key : cfg.getConfigurationSection("target").getKeys(false)) {
                    questTargetSpawns.put(Integer.parseInt(key),
                        deserializeLocs(cfg.getStringList("target." + key)));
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
