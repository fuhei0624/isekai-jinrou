package com.example.isekaijinro.quest;

public enum QuestType {
    SUBJUGATION("討伐"),
    DELIVERY("採取・納品"),
    CHORE("雑用"),
    SPECIAL("特殊"),
    BOSS("ボス討伐");

    private final String displayName;

    QuestType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
