package com.example.isekaijinro.role;

public enum Role {
    ADVENTURER("冒険者"),
    DEMON("魔族"),
    MADMAN("狂人"), // 占いでは冒険者と偽装される
    HOMUNCULUS("ホムンクルス");

    private final String displayName;

    Role(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
