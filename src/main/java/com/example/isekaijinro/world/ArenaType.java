package com.example.isekaijinro.world;

/**
 * 自動建築・手動登録で使用する共通アリーナ種別。
 */
public enum ArenaType {
    WAITING_LOBBY("天空の待機ロビー"),
    GUILD_LOBBY("ギルド広場"),
    MEADOW_RUINS("草原の遺跡"),
    DARK_DUNGEON("暗闇の迷宮"),
    VOLCANO_FORTRESS("溶岩の回廊"),
    FORBIDDEN_ALTAR("禁断の祭壇"),
    DEMON_LORD_THRONE("魔王の玉座");

    private final String displayName;

    ArenaType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static ArenaType fromInput(String input) {
        if (input == null) return null;
        String norm = input.trim().toUpperCase();
        for (ArenaType t : values()) {
            if (t.name().equals(norm) || t.displayName.equals(input.trim())) return t;
        }
        return null;
    }
}
