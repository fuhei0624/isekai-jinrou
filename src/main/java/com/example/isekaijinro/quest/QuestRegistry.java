package com.example.isekaijinro.quest;

import com.example.isekaijinro.world.ArenaType;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 全29種の多彩なギミック・討伐・採取・夜限定クエスト定義。
 */
public class QuestRegistry {

    public static class QuestData {
        public final int id;
        public final String title;
        public final QuestType type;
        public final String rank;
        public final int requiredAmount;
        public final EntityType targetEntity;
        public final Material targetMaterial;
        public final String targetItemName;
        public final int rewardEmeralds;
        public final int rewardPoints;
        public final ArenaType arenaType;
        public final int gaugeReward;
        public final boolean nightOnly;

        public QuestData(int id, String title, QuestType type, String rank,
                         int requiredAmount, EntityType targetEntity,
                         Material targetMaterial, String targetItemName,
                         int rewardEmeralds, int rewardPoints,
                         ArenaType arenaType, int gaugeReward, boolean nightOnly) {
            this.id = id;
            this.title = title;
            this.type = type;
            this.rank = rank;
            this.requiredAmount = requiredAmount;
            this.targetEntity = targetEntity;
            this.targetMaterial = targetMaterial;
            this.targetItemName = targetItemName;
            this.rewardEmeralds = rewardEmeralds;
            this.rewardPoints = rewardPoints;
            this.arenaType = arenaType;
            this.gaugeReward = gaugeReward;
            this.nightOnly = nightOnly;
        }
    }

    public static List<QuestData> getAllQuests() {
        List<QuestData> list = new ArrayList<>();

        // ── 討伐 (1〜4) ──
        list.add(new QuestData(1, "遺跡のゴブリン掃討", QuestType.SUBJUGATION, "E", 5, EntityType.ZOMBIE, null, null, 1200, 50, ArenaType.MEADOW_RUINS, 12, false));
        list.add(new QuestData(2, "魔導スケルトン隊", QuestType.SUBJUGATION, "D", 5, EntityType.SKELETON, null, null, 2800, 100, ArenaType.DARK_DUNGEON, 16, false));
        list.add(new QuestData(3, "略奪ピグリン部隊", QuestType.SUBJUGATION, "C", 5, EntityType.PIGLIN_BRUTE, null, null, 6500, 180, ArenaType.VOLCANO_FORTRESS, 22, false));
        list.add(new QuestData(4, "黒騎士軍団の討伐", QuestType.SUBJUGATION, "B", 6, EntityType.WITHER_SKELETON, null, null, 12000, 280, ArenaType.VOLCANO_FORTRESS, 28, false));

        // ── ボス討伐 (5〜8) ──
        list.add(new QuestData(5, "巨大ラヴェジャー", QuestType.BOSS, "B", 1, EntityType.RAVAGER, null, null, 14000, 320, ArenaType.MEADOW_RUINS, 35, false));
        list.add(new QuestData(6, "業火のブレイズ王", QuestType.BOSS, "B", 1, EntityType.BLAZE, null, null, 15000, 320, ArenaType.VOLCANO_FORTRESS, 35, false));
        list.add(new QuestData(7, "暴走アイアンゴーレム", QuestType.BOSS, "B", 1, EntityType.IRON_GOLEM, null, null, 14000, 320, ArenaType.MEADOW_RUINS, 35, false));
        list.add(new QuestData(8, "深淵のエルダーガーディアン", QuestType.BOSS, "A", 1, EntityType.ELDER_GUARDIAN, null, null, 24000, 500, ArenaType.DARK_DUNGEON, 45, false));

        // ── 拠点防衛 (9〜10) ──
        list.add(new QuestData(9, "聖石クリスタル防衛戦", QuestType.DEFENSE, "E", 45, EntityType.ZOMBIE, null, null, 1800, 70, ArenaType.MEADOW_RUINS, 18, false));
        list.add(new QuestData(10, "魔界ゲート防衛戦", QuestType.DEFENSE, "C", 45, EntityType.WITHER_SKELETON, null, null, 8000, 220, ArenaType.VOLCANO_FORTRESS, 28, false));

        // ── 音感知ステルス潜入 (11〜12) ──
        list.add(new QuestData(11, "沈黙の地下聖堂潜入", QuestType.STEALTH, "D", 3, EntityType.WARDEN, Material.GOLD_BLOCK, null, 4000, 140, ArenaType.DARK_DUNGEON, 20, false));
        list.add(new QuestData(12, "深淵スカルク宝物庫", QuestType.STEALTH, "B", 4, EntityType.WARDEN, Material.GOLD_BLOCK, null, 16000, 340, ArenaType.DARK_DUNGEON, 34, false));

        // ── 崩れる床サバイバル (13〜14) ──
        list.add(new QuestData(13, "崩壊の溶岩回廊", QuestType.COLLAPSE_RUN, "D", 1, null, Material.EMERALD_BLOCK, null, 3500, 130, ArenaType.VOLCANO_FORTRESS, 18, false));
        list.add(new QuestData(14, "極限マグマ渡り", QuestType.COLLAPSE_RUN, "B", 1, null, Material.DIAMOND_BLOCK, null, 13000, 300, ArenaType.VOLCANO_FORTRESS, 30, false));

        // ── ミミック宝探し (15〜16) ──
        list.add(new QuestData(15, "古びた宝物庫の鑑定", QuestType.MIMIC_HUNT, "E", 3, EntityType.ZOMBIE, Material.CHEST, null, 1600, 65, ArenaType.MEADOW_RUINS, 15, false));
        list.add(new QuestData(16, "呪われたミミック遺跡", QuestType.MIMIC_HUNT, "C", 3, EntityType.SILVERFISH, Material.CHEST, null, 7500, 210, ArenaType.DARK_DUNGEON, 25, false));

        // ── 協力スイッチ解放 (17〜18) ──
        list.add(new QuestData(17, "三柱の同時封印解除", QuestType.COOP_SWITCH, "C", 3, null, Material.LODESTONE, null, 7000, 200, ArenaType.FORBIDDEN_ALTAR, 24, false));
        list.add(new QuestData(18, "古代魔導炉の連動起動", QuestType.COOP_SWITCH, "B", 3, null, Material.LODESTONE, null, 13500, 310, ArenaType.FORBIDDEN_ALTAR, 32, false));

        // ── 暗闇の迷宮 (19) ──
        list.add(new QuestData(19, "暗闇迷宮の封印破壊", QuestType.DARK_MAZE, "C", 3, null, Material.CRYING_OBSIDIAN, null, 8500, 220, ArenaType.DARK_DUNGEON, 26, false));

        // ── 記憶パズル (20) ──
        list.add(new QuestData(20, "四色祭壇の記憶パズル", QuestType.MEMORY_PUZZLE, "E", 2, null, Material.GLOWSTONE, null, 1500, 65, ArenaType.FORBIDDEN_ALTAR, 15, false));

        // ── 採取＆納品 (21〜22) ──
        list.add(new QuestData(21, "光る薬草の採取納品", QuestType.GATHER_DELIVERY, "E", 6, null, Material.FLOWERING_AZALEA, "光る薬草", 1400, 60, ArenaType.MEADOW_RUINS, 14, false));
        list.add(new QuestData(22, "輝きの魔鉱石採取", QuestType.GATHER_DELIVERY, "C", 6, null, Material.RAW_GOLD_BLOCK, "輝きの魔鉱", 7200, 200, ArenaType.VOLCANO_FORTRESS, 24, false));

        // ── 夜限定クエスト (23〜24) ──
        list.add(new QuestData(23, "🌙 禁断の占い祭壇", QuestType.NIGHT_ALTAR, "B", 25, EntityType.SKELETON, Material.BEACON, null, 10000, 260, ArenaType.FORBIDDEN_ALTAR, 30, true));
        list.add(new QuestData(24, "🌙 夜の賞金首：邪術師", QuestType.NIGHT_BOUNTY, "A", 1, EntityType.EVOKER, null, null, 25000, 480, ArenaType.VOLCANO_FORTRESS, 45, true));

        // ── 新ギミッククエスト (25〜29) ──
        list.add(new QuestData(25, "⛏ 古代鉱脈の結晶発掘", QuestType.MINING_RUSH, "E", 5, null, Material.DIAMOND_ORE, null, 1700, 70, ArenaType.MEADOW_RUINS, 16, false));
        list.add(new QuestData(26, "⛏ 深層魔晶鉱脈の発掘", QuestType.MINING_RUSH, "B", 6, EntityType.SILVERFISH, Material.EMERALD_ORE, null, 14000, 310, ArenaType.DARK_DUNGEON, 32, false));
        list.add(new QuestData(27, "🛒 キャラバン商人護送", QuestType.ESCORT, "D", 100, EntityType.ZOMBIE, null, null, 3800, 140, ArenaType.MEADOW_RUINS, 20, false));
        list.add(new QuestData(28, "🛒 魔王領の密使護送", QuestType.ESCORT, "B", 100, EntityType.WITHER_SKELETON, null, null, 14500, 320, ArenaType.VOLCANO_FORTRESS, 32, false));
        list.add(new QuestData(29, "🏹 高所クリスタル狙撃試練", QuestType.SNIPER_TRIAL, "D", 6, null, Material.TARGET, null, 3400, 130, ArenaType.FORBIDDEN_ALTAR, 18, false));

        return list;
    }

    public static QuestData getQuestById(int id) {
        for (QuestData q : getAllQuests()) {
            if (q.id == id) return q;
        }
        return null;
    }

    public static QuestData getQuestByTitle(String title) {
        if (title == null) return null;
        for (QuestData q : getAllQuests()) {
            if (title.contains(q.title) || q.title.contains(title)) return q;
        }
        return null;
    }

    public static List<QuestData> getDayQuestsForRank(String maxRank) {
        int maxVal = rankToValue(maxRank);
        List<QuestData> out = new ArrayList<>();
        for (QuestData q : getAllQuests()) {
            if (!q.nightOnly && rankToValue(q.rank) <= maxVal + 1) {
                out.add(q);
            }
        }
        return out;
    }

    public static List<QuestData> getNightQuests() {
        List<QuestData> out = new ArrayList<>();
        for (QuestData q : getAllQuests()) {
            if (q.nightOnly) out.add(q);
        }
        return out;
    }

    public static QuestData getRandomDayQuest(String maxRank) {
        List<QuestData> list = getDayQuestsForRank(maxRank);
        if (list.isEmpty()) return getQuestById(1);
        return list.get(new Random().nextInt(list.size()));
    }

    public static QuestData getDeliveryQuestByItemName(String itemName) {
        for (QuestData q : getAllQuests()) {
            if (q.type == QuestType.GATHER_DELIVERY && itemName.equals(q.targetItemName)) return q;
        }
        return null;
    }

    private static int rankToValue(String rank) {
        return switch (rank) {
            case "E" -> 1;
            case "D" -> 2;
            case "C" -> 3;
            case "B" -> 4;
            case "A" -> 5;
            default -> 1;
        };
    }
}
