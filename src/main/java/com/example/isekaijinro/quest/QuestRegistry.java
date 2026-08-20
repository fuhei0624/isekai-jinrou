package com.example.isekaijinro.quest;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class QuestRegistry {

    public static class QuestData {
        public int id;
        public String title;
        public QuestType type;
        public String rank;
        public int requiredAmount;
        public EntityType targetEntity;
        public Material targetMaterial;
        public String targetItemName;
        public int rewardEmeralds;
        public int rewardPoints;

        public QuestData(int id, String title, QuestType type, String rank,
                         int requiredAmount, EntityType targetEntity,
                         Material targetMaterial, String targetItemName,
                         int rewardEmeralds, int rewardPoints) {
            this.id = id; this.title = title; this.type = type; this.rank = rank;
            this.requiredAmount = requiredAmount; this.targetEntity = targetEntity;
            this.targetMaterial = targetMaterial; this.targetItemName = targetItemName;
            this.rewardEmeralds = rewardEmeralds; this.rewardPoints = rewardPoints;
        }
    }

    public static List<QuestData> getAllQuests() {
        List<QuestData> list = new ArrayList<>();

        // ── 討伐 (1〜9) 各ランク3種 ──
        list.add(new QuestData(1, "クリーパーの討伐", QuestType.SUBJUGATION, "E", 5, EntityType.CREEPER,  null, null, 1000, 60));
        list.add(new QuestData(2, "ゾンビの討伐",     QuestType.SUBJUGATION, "E", 5, EntityType.ZOMBIE,   null, null,  800, 60));
        list.add(new QuestData(3, "スケルトンの討伐", QuestType.SUBJUGATION, "E", 5, EntityType.SKELETON, null, null,  900, 60));
        list.add(new QuestData(4, "クモの大量討伐",   QuestType.SUBJUGATION, "D", 8, EntityType.SPIDER,  null, null, 3500, 150));
        list.add(new QuestData(5, "ドラウンドの討伐", QuestType.SUBJUGATION, "D", 5, EntityType.DROWNED, null, null, 3200, 150));
        list.add(new QuestData(6, "ウィッチの討伐",   QuestType.SUBJUGATION, "D", 3, EntityType.WITCH,   null, null, 4000, 150));
        list.add(new QuestData(7, "ピリジャーの討伐",        QuestType.SUBJUGATION, "C", 5, EntityType.PILLAGER,        null, null, 6000, 300));
        list.add(new QuestData(8, "ピグリンブルートの討伐",  QuestType.SUBJUGATION, "C", 3, EntityType.PIGLIN_BRUTE,    null, null, 8000, 300));
        list.add(new QuestData(9, "ウィザースケルトンの討伐",QuestType.SUBJUGATION, "C", 5, EntityType.WITHER_SKELETON, null, null, 7500, 300));

        // ── ボス (10〜19) 各ランク5種 ──
        list.add(new QuestData(10, "巨大ラヴェジャー",           QuestType.BOSS, "B", 1, EntityType.RAVAGER,        null, null, 15000, 600));
        list.add(new QuestData(11, "業火のブレイズ",             QuestType.BOSS, "B", 1, EntityType.BLAZE,          null, null, 16000, 600));
        list.add(new QuestData(12, "邪術師エヴォーカー",         QuestType.BOSS, "B", 1, EntityType.EVOKER,         null, null, 20000, 600));
        list.add(new QuestData(13, "暴走アイアンゴーレム",       QuestType.BOSS, "B", 1, EntityType.IRON_GOLEM,     null, null, 15000, 600));
        list.add(new QuestData(14, "深淵のエルダーガーディアン", QuestType.BOSS, "B", 1, EntityType.ELDER_GUARDIAN, null, null, 18000, 600));
        list.add(new QuestData(15, "古龍エンダードラゴン",       QuestType.BOSS, "A", 1, EntityType.ENDER_DRAGON, null, null, 40000, 1100));
        list.add(new QuestData(16, "魔王ウィザー",               QuestType.BOSS, "A", 1, EntityType.WITHER,       null, null, 50000, 1100));
        list.add(new QuestData(17, "闇渡りのエンダーマン",       QuestType.BOSS, "A", 3, EntityType.ENDERMAN,     null, null, 35000, 1100));
        list.add(new QuestData(18, "業炎のガスト",               QuestType.BOSS, "A", 3, EntityType.GHAST,        null, null, 38000, 1100));
        list.add(new QuestData(19, "災厄のウォーデン",           QuestType.BOSS, "A", 2, EntityType.WARDEN,       null, null, 60000, 1100));

        // ── 納品 (20〜34) 各ランク3種 ──
        list.add(new QuestData(20, "回復薬草の納品",   QuestType.DELIVERY, "E", 10, null, Material.POTION,             "回復薬草",  1000, 60));
        list.add(new QuestData(21, "食用木の実の納品", QuestType.DELIVERY, "E", 20, null, Material.SWEET_BERRIES,       "食用木の実",1000, 60));
        list.add(new QuestData(22, "清水石の納品",     QuestType.DELIVERY, "E",  3, null, Material.PRISMARINE_CRYSTALS, "清水石",    1500, 60));
        list.add(new QuestData(23, "解毒草の納品",     QuestType.DELIVERY, "D", 10, null, Material.LILY_OF_THE_VALLEY, "解毒草",   3000, 150));
        list.add(new QuestData(24, "月光花の納品",     QuestType.DELIVERY, "D",  5, null, Material.AZURE_BLUET,        "月光花",   3500, 150));
        list.add(new QuestData(25, "発光キノコの納品", QuestType.DELIVERY, "D",  8, null, Material.WARPED_FUNGUS,      "発光キノコ",3000, 150));
        list.add(new QuestData(26, "紅蓮草の納品",     QuestType.DELIVERY, "C",  7, null, Material.CRIMSON_ROOTS,  "紅蓮草",   6000, 300));
        list.add(new QuestData(27, "紫煙花の納品",     QuestType.DELIVERY, "C",  5, null, Material.WITHER_ROSE,    "紫煙花",   7000, 300));
        list.add(new QuestData(28, "中級魔石の納品",   QuestType.DELIVERY, "C", 10, null, Material.AMETHYST_SHARD, "中級魔石", 6000, 300));
        list.add(new QuestData(29, "竜血草の納品",     QuestType.DELIVERY, "B",  3, null, Material.NETHER_WART, "竜血草",    12000, 600));
        list.add(new QuestData(30, "高純度魔石の納品", QuestType.DELIVERY, "B",  5, null, Material.ECHO_SHARD,  "高純度魔石",13000, 600));
        list.add(new QuestData(31, "氷晶花の納品",     QuestType.DELIVERY, "B",  4, null, Material.BLUE_ICE,    "氷晶花",    12000, 600));
        list.add(new QuestData(32, "竜鱗草の納品",   QuestType.DELIVERY, "A", 2, null, Material.DRAGON_BREATH, "竜鱗草",   25000, 1100));
        list.add(new QuestData(33, "純魔結晶の納品", QuestType.DELIVERY, "A", 2, null, Material.NETHER_STAR,   "純魔結晶", 35000, 1100));
        list.add(new QuestData(34, "聖花の納品",     QuestType.DELIVERY, "A", 1, null, Material.SUNFLOWER,     "聖花",     30000, 1100));

        // ── 雑用 (35〜43) 各ランク3種 ──
        list.add(new QuestData(35, "迷子の猫探し",       QuestType.CHORE, "E", 1, EntityType.CAT,   null, null, 800, 60));
        list.add(new QuestData(36, "市場の荷物運び",     QuestType.CHORE, "E", 1, EntityType.DONKEY,null, null, 800, 60));
        list.add(new QuestData(37, "宿屋に迷い込んだコウモリの駆除", QuestType.CHORE, "E", 3, EntityType.BAT, null, null, 600, 60));
        list.add(new QuestData(38, "迷子の犬探し",       QuestType.CHORE, "D", 1, EntityType.WOLF,       null, null, 1800, 150));
        list.add(new QuestData(39, "農具倉庫のネズミ駆除",QuestType.CHORE, "D", 5, EntityType.SILVERFISH, null, null, 1500, 150));
        list.add(new QuestData(40, "商人の護衛",         QuestType.CHORE, "D", 1, EntityType.LLAMA,      null, null, 2000, 150));
        list.add(new QuestData(41, "森の妖狐の捕獲",     QuestType.CHORE, "C", 1, EntityType.FOX,        null, null, 3500, 300));
        list.add(new QuestData(42, "廃屋のアンデッド清掃",QuestType.CHORE, "C", 5, EntityType.HUSK,       null, null, 3000, 300));
        list.add(new QuestData(43, "貴族屋敷の庭整備",   QuestType.CHORE, "C", 5, EntityType.CAVE_SPIDER, null, null, 3000, 300));

        // ── 特殊 (44〜47) 祭壇複数起動型 ──
        list.add(new QuestData(44, "古代神殿の祭壇調査", QuestType.SPECIAL, "A", 4, null, Material.ANCIENT_DEBRIS,   null, 0, 0));
        list.add(new QuestData(45, "異界の裂け目封鎖",   QuestType.SPECIAL, "A", 4, null, Material.CRYING_OBSIDIAN,  null, 0, 0));
        list.add(new QuestData(46, "神託の石碑解読",     QuestType.SPECIAL, "A", 4, null, Material.ENCHANTING_TABLE, null, 0, 0));
        list.add(new QuestData(47, "世界樹の浄化",       QuestType.SPECIAL, "A", 5, null, Material.BEACON,           null, 0, 0));

        return list;
    }

    public static QuestData getQuestById(int id) {
        for (QuestData q : getAllQuests()) {
            if (q.id == id) return q;
        }
        return null;
    }

    public static QuestData getQuestByTitle(String title) {
        for (QuestData q : getAllQuests()) {
            if (title.contains(q.title)) return q;
        }
        return null;
    }

    public static QuestData getRandomQuest(QuestType type, String rank) {
        List<QuestData> filtered = new ArrayList<>();
        for (QuestData q : getAllQuests()) {
            if (q.type == type && (rank == null || q.rank.equals(rank)
                    || type == QuestType.SPECIAL)) {
                filtered.add(q);
            }
        }
        if (filtered.isEmpty()) return getQuestById(1);
        return filtered.get(new Random().nextInt(filtered.size()));
    }

    // 納品アイテム名から該当クエストを逆引き
    public static QuestData getDeliveryQuestByItemName(String itemName) {
        for (QuestData q : getAllQuests()) {
            if (q.type == QuestType.DELIVERY && itemName.equals(q.targetItemName)) return q;
        }
        return null;
    }
}
