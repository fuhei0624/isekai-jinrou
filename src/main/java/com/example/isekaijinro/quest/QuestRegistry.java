package com.example.isekaijinro.quest;

import com.example.isekaijinro.world.ArenaType;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 全50種（21種のギミック・討伐・採取・アスレ・連戦・夜限定）クエスト定義。
 * クエストごとに最大参加人数(maxPlayers)を設定。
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
        public final int maxPlayers;

        public QuestData(int id, String title, QuestType type, String rank,
                         int requiredAmount, EntityType targetEntity,
                         Material targetMaterial, String targetItemName,
                         int rewardEmeralds, int rewardPoints,
                         ArenaType arenaType, int gaugeReward, boolean nightOnly, int maxPlayers) {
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
            this.maxPlayers = Math.max(1, maxPlayers);
        }
    }

    public static List<QuestData> getAllQuests() {
        List<QuestData> list = new ArrayList<>();

        // ── E級 (1〜10) ──
        list.add(new QuestData(1,  "遺跡のゴブリン掃討",         QuestType.SUBJUGATION,     "E", 5,  EntityType.ZOMBIE,       null,                        null,        1200,  50,  ArenaType.MEADOW_RUINS,     12, false, 4));
        list.add(new QuestData(2,  "聖石クリスタル防衛戦",       QuestType.DEFENSE,         "E", 45, EntityType.ZOMBIE,       null,                        null,        1800,  70,  ArenaType.MEADOW_RUINS,     18, false, 4));
        list.add(new QuestData(3,  "古びた宝物庫の鑑定",         QuestType.MIMIC_HUNT,      "E", 3,  EntityType.ZOMBIE,       Material.CHEST,              null,        1600,  65,  ArenaType.MEADOW_RUINS,     15, false, 3));
        list.add(new QuestData(4,  "四色祭壇の記憶パズル",       QuestType.MEMORY_PUZZLE,   "E", 2,  null,                    Material.GLOWSTONE,          null,        1500,  65,  ArenaType.FORBIDDEN_ALTAR,  15, false, 3));
        list.add(new QuestData(5,  "光る薬草の採取納品",         QuestType.GATHER_DELIVERY, "E", 6,  null,                    Material.FLOWERING_AZALEA,   "光る薬草",  1400,  60,  ArenaType.MEADOW_RUINS,     14, false, 4));
        list.add(new QuestData(6,  "⛏ 古代鉱脈の結晶発掘",      QuestType.MINING_RUSH,     "E", 5,  null,                    Material.DIAMOND_ORE,        null,        1700,  70,  ArenaType.MEADOW_RUINS,     16, false, 3));
        list.add(new QuestData(7,  "🏃 草原遺跡の天空アスレ",    QuestType.PARKOUR_RELIC,   "E", 3,  null,                    Material.AMETHYST_BLOCK,     null,        1700,  70,  ArenaType.MEADOW_RUINS,     16, false, 3));
        list.add(new QuestData(8,  "⚡ 疾風チェックポイント初級", QuestType.SPEED_RINGS,     "E", 8,  null,                    Material.GOLD_BLOCK,         null,        1600,  65,  ArenaType.MEADOW_RUINS,     15, false, 3));
        list.add(new QuestData(9,  "🕯 迷い魂の鎮魂儀式",        QuestType.SOUL_RITUAL,     "E", 6,  EntityType.SKELETON,     Material.SOUL_LANTERN,       null,        1800,  75,  ArenaType.DARK_DUNGEON,     16, false, 3));
        list.add(new QuestData(10, "💎 草原の魔晶石破壊",        QuestType.CRYSTAL_SHATTER, "E", 4,  EntityType.ZOMBIE,       Material.AMETHYST_BLOCK,     null,        1700,  70,  ArenaType.MEADOW_RUINS,     16, false, 4));

        // ── D級 (11〜20) ──
        list.add(new QuestData(11, "魔導スケルトン隊",           QuestType.SUBJUGATION,     "D", 5,  EntityType.SKELETON,     null,                        null,        2800,  100, ArenaType.DARK_DUNGEON,     16, false, 4));
        list.add(new QuestData(12, "沈黙の地下聖堂潜入",         QuestType.STEALTH,         "D", 3,  EntityType.WARDEN,       Material.GOLD_BLOCK,         null,        4000,  140, ArenaType.DARK_DUNGEON,     20, false, 3));
        list.add(new QuestData(13, "崩壊の溶岩回廊",             QuestType.COLLAPSE_RUN,    "D", 1,  null,                    Material.EMERALD_BLOCK,      null,        3500,  130, ArenaType.VOLCANO_FORTRESS, 18, false, 3));
        list.add(new QuestData(14, "🛒 キャラバン商人護送",      QuestType.ESCORT,          "D", 100,EntityType.ZOMBIE,       null,                        null,        3800,  140, ArenaType.MEADOW_RUINS,     20, false, 4));
        list.add(new QuestData(15, "🏹 高所クリスタル狙撃試練",  QuestType.SNIPER_TRIAL,    "D", 6,  null,                    Material.TARGET,             null,        3400,  130, ArenaType.FORBIDDEN_ALTAR,  18, false, 3));
        list.add(new QuestData(16, "🌊 遺跡の魔物ウェーブ撃退",  QuestType.WAVE_SURVIVAL,   "D", 9,  EntityType.ZOMBIE,       null,                        null,        4200,  145, ArenaType.MEADOW_RUINS,     22, false, 4));
        list.add(new QuestData(17, "💎 地下聖堂の呪い結晶破壊",  QuestType.CRYSTAL_SHATTER, "D", 5,  EntityType.SKELETON,     Material.AMETHYST_BLOCK,     null,        3600,  130, ArenaType.DARK_DUNGEON,     19, false, 4));
        list.add(new QuestData(18, "🏃 溶岩回廊の空中遺跡アスレ",QuestType.PARKOUR_RELIC,   "D", 3,  null,                    Material.AMETHYST_BLOCK,     null,        3700,  135, ArenaType.VOLCANO_FORTRESS, 19, false, 3));
        list.add(new QuestData(19, "🕯 地下霊廟の魂回収儀式",    QuestType.SOUL_RITUAL,     "D", 7,  EntityType.SKELETON,     Material.SOUL_LANTERN,       null,        3900,  140, ArenaType.DARK_DUNGEON,     20, false, 3));
        list.add(new QuestData(20, "🌿 妖精の露の採取納品",      QuestType.GATHER_DELIVERY, "D", 6,  null,                    Material.AZALEA,             "妖精の露",  3300,  125, ArenaType.MEADOW_RUINS,     18, false, 4));

        // ── C級 (21〜30) ──
        list.add(new QuestData(21, "略奪ピグリン部隊",           QuestType.SUBJUGATION,     "C", 5,  EntityType.PIGLIN_BRUTE, null,                        null,        6500,  180, ArenaType.VOLCANO_FORTRESS, 22, false, 4));
        list.add(new QuestData(22, "魔界ゲート防衛戦",           QuestType.DEFENSE,         "C", 45, EntityType.WITHER_SKELETON,null,                       null,        8000,  220, ArenaType.VOLCANO_FORTRESS, 28, false, 4));
        list.add(new QuestData(23, "呪われたミミック遺跡",       QuestType.MIMIC_HUNT,      "C", 3,  EntityType.SILVERFISH,   Material.CHEST,              null,        7500,  210, ArenaType.DARK_DUNGEON,     25, false, 3));
        list.add(new QuestData(24, "三柱の同時封印解除",         QuestType.COOP_SWITCH,     "C", 3,  null,                    Material.LODESTONE,          null,        7000,  200, ArenaType.FORBIDDEN_ALTAR,  24, false, 4));
        list.add(new QuestData(25, "暗闇迷宮の封印破壊",         QuestType.DARK_MAZE,       "C", 3,  null,                    Material.CRYING_OBSIDIAN,    null,        8500,  220, ArenaType.DARK_DUNGEON,     26, false, 3));
        list.add(new QuestData(26, "輝きの魔鉱石採取",           QuestType.GATHER_DELIVERY, "C", 6,  null,                    Material.RAW_GOLD_BLOCK,     "輝きの魔鉱",7200,  200, ArenaType.VOLCANO_FORTRESS, 24, false, 4));
        list.add(new QuestData(27, "⚡ 禁断祭壇の疾風走破",      QuestType.SPEED_RINGS,     "C", 10, null,                    Material.GOLD_BLOCK,         null,        7400,  205, ArenaType.FORBIDDEN_ALTAR,  24, false, 3));
        list.add(new QuestData(28, "🏹 業火要塞の精密狙撃戦",    QuestType.SNIPER_TRIAL,    "C", 7,  null,                    Material.TARGET,             null,        7600,  210, ArenaType.VOLCANO_FORTRESS, 24, false, 3));
        list.add(new QuestData(29, "🌊 火山要塞の防衛ウェーブ",  QuestType.WAVE_SURVIVAL,   "C", 12, EntityType.PIGLIN_BRUTE, null,                        null,        8400,  225, ArenaType.VOLCANO_FORTRESS, 28, false, 5));
        list.add(new QuestData(30, "👑 試練の双魔連戦",          QuestType.BOSS_RUSH,       "C", 2,  EntityType.RAVAGER,      null,                        null,        9500,  240, ArenaType.MEADOW_RUINS,     30, false, 4));

        // ── B級 (31〜40) ──
        list.add(new QuestData(31, "黒騎士軍団の討伐",           QuestType.SUBJUGATION,     "B", 6,  EntityType.WITHER_SKELETON,null,                      null,        12000, 280, ArenaType.VOLCANO_FORTRESS, 28, false, 4));
        list.add(new QuestData(32, "巨大ラヴェジャー",           QuestType.BOSS,            "B", 1,  EntityType.RAVAGER,      null,                        null,        14000, 320, ArenaType.MEADOW_RUINS,     35, false, 5));
        list.add(new QuestData(33, "業火のブレイズ王",           QuestType.BOSS,            "B", 1,  EntityType.BLAZE,        null,                        null,        15000, 320, ArenaType.VOLCANO_FORTRESS, 35, false, 5));
        list.add(new QuestData(34, "暴走アイアンゴーレム",       QuestType.BOSS,            "B", 1,  EntityType.IRON_GOLEM,   null,                        null,        14000, 320, ArenaType.MEADOW_RUINS,     35, false, 5));
        list.add(new QuestData(35, "深淵スカルク宝物庫",         QuestType.STEALTH,         "B", 4,  EntityType.WARDEN,       Material.GOLD_BLOCK,         null,        16000, 340, ArenaType.DARK_DUNGEON,     34, false, 3));
        list.add(new QuestData(36, "極限マグマ渡り",             QuestType.COLLAPSE_RUN,    "B", 1,  null,                    Material.DIAMOND_BLOCK,      null,        13000, 300, ArenaType.VOLCANO_FORTRESS, 30, false, 3));
        list.add(new QuestData(37, "古代魔導炉の連動起動",       QuestType.COOP_SWITCH,     "B", 3,  null,                    Material.LODESTONE,          null,        13500, 310, ArenaType.FORBIDDEN_ALTAR,  32, false, 4));
        list.add(new QuestData(38, "⛏ 深層魔晶鉱脈の発掘",      QuestType.MINING_RUSH,     "B", 6,  EntityType.SILVERFISH,   Material.EMERALD_ORE,        null,        14000, 310, ArenaType.DARK_DUNGEON,     32, false, 4));
        list.add(new QuestData(39, "🛒 魔王領の密使護送",        QuestType.ESCORT,          "B", 100,EntityType.WITHER_SKELETON,null,                      null,        14500, 320, ArenaType.VOLCANO_FORTRESS, 32, false, 4));
        list.add(new QuestData(40, "💎 禁断祭壇の魔導結晶粉砕",  QuestType.CRYSTAL_SHATTER, "B", 6,  EntityType.WITHER_SKELETON,Material.AMETHYST_BLOCK,    null,        14500, 320, ArenaType.FORBIDDEN_ALTAR,  32, false, 4));

        // ── A級 (41〜45) ──
        list.add(new QuestData(41, "深淵のエルダーガーディアン", QuestType.BOSS,            "A", 1,  EntityType.ELDER_GUARDIAN,null,                      null,        24000, 500, ArenaType.DARK_DUNGEON,     45, false, 6));
        list.add(new QuestData(42, "👑 魔王軍幹部3連戦",         QuestType.BOSS_RUSH,       "A", 3,  EntityType.RAVAGER,      null,                        null,        26000, 520, ArenaType.VOLCANO_FORTRESS, 48, false, 6));
        list.add(new QuestData(43, "🌊 絶望の黒騎士大侵攻",      QuestType.WAVE_SURVIVAL,   "A", 15, EntityType.WITHER_SKELETON,null,                      null,        23000, 480, ArenaType.FORBIDDEN_ALTAR,  44, false, 6));
        list.add(new QuestData(44, "🏃 星界オベリスク極限アスレ",QuestType.PARKOUR_RELIC,   "A", 4,  null,                    Material.AMETHYST_BLOCK,     null,        21000, 440, ArenaType.FORBIDDEN_ALTAR,  40, false, 3));
        list.add(new QuestData(45, "⚡ 音速の星界チェックポイント",QuestType.SPEED_RINGS,   "A", 12, null,                    Material.GOLD_BLOCK,         null,        20000, 420, ArenaType.FORBIDDEN_ALTAR,  38, false, 3));

        // ── 夜限定 (46〜50) ──
        list.add(new QuestData(46, "🌙 禁断の占い祭壇",          QuestType.NIGHT_ALTAR,     "B", 25, EntityType.SKELETON,     Material.BEACON,             null,        10000, 260, ArenaType.FORBIDDEN_ALTAR,  30, true,  5));
        list.add(new QuestData(47, "🌙 夜の賞金首：邪術師",      QuestType.NIGHT_BOUNTY,    "A", 1,  EntityType.EVOKER,       null,                        null,        25000, 480, ArenaType.VOLCANO_FORTRESS, 45, true,  6));
        list.add(new QuestData(48, "🌙 呪霊の魂回収儀式",        QuestType.SOUL_RITUAL,     "B", 8,  EntityType.SKELETON,     Material.SOUL_LANTERN,       null,        13500, 310, ArenaType.DARK_DUNGEON,     32, true,  4));
        list.add(new QuestData(49, "🌙 深夜の暗闇封印迷宮",      QuestType.DARK_MAZE,       "B", 3,  null,                    Material.CRYING_OBSIDIAN,    null,        13000, 300, ArenaType.DARK_DUNGEON,     30, true,  3));
        list.add(new QuestData(50, "🌙 血月の魔物ウェーブ",      QuestType.WAVE_SURVIVAL,   "A", 15, EntityType.WITHER_SKELETON,null,                      null,        24000, 490, ArenaType.VOLCANO_FORTRESS, 45, true,  6));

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
