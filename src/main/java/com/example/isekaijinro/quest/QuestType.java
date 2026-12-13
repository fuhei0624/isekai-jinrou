package com.example.isekaijinro.quest;

public enum QuestType {
    SUBJUGATION("討伐"),
    BOSS("ボス討伐"),
    DEFENSE("拠点防衛"),
    STEALTH("音感知ステルス"),
    COLLAPSE_RUN("崩壊サバイバル"),
    MIMIC_HUNT("ミミック宝探し"),
    COOP_SWITCH("協力スイッチ"),
    DARK_MAZE("暗闇の迷宮"),
    MEMORY_PUZZLE("記憶パズル"),
    GATHER_DELIVERY("採取・納品"),
    MINING_RUSH("⛏ 鉱脈発掘"),
    ESCORT("🛒 商人護送"),
    SNIPER_TRIAL("🏹 狙撃試練"),
    PARKOUR_RELIC("🏃 空中遺跡アスレ"),
    CRYSTAL_SHATTER("💎 魔晶石破壊"),
    WAVE_SURVIVAL("🌊 魔物ウェーブ"),
    SOUL_RITUAL("🕯 魂回収儀式"),
    SPEED_RINGS("⚡ 疾風チェック"),
    BOSS_RUSH("👑 魔物連戦"),
    NIGHT_ALTAR("🌙 禁断の祭壇"),
    NIGHT_BOUNTY("🌙 夜の賞金首");

    private final String displayName;

    QuestType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
