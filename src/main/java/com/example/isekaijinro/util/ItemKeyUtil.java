package com.example.isekaijinro.util;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;

/**
 * PersistentDataContainer を使ってカスタムアイテムを安全に識別・保護するユーティリティ。
 */
public final class ItemKeyUtil {
    private static NamespacedKey keyItemId;

    public static final String SIGNAL_COMPASS = "signal_compass";
    public static final String SPECTATOR_COMPASS = "spectator_compass";
    public static final String LOBBY_MENU_COMPASS = "lobby_menu_compass";
    public static final String PARKOUR_RETRY = "parkour_retry";
    public static final String PARKOUR_EXIT = "parkour_exit";
    public static final String OP_MENU_ITEM = "op_menu_item";
    public static final String DEMON_BOOK = "demon_book";
    public static final String MADMAN_SMOKE = "madman_smoke";
    public static final String MADMAN_BARREL = "madman_barrel";
    public static final String MADMAN_SNARE = "madman_snare";
    public static final String MAGIC_STONE = "magic_stone";

    public static final String UNIDENTIFIED_BRONZE = "unidentified_bronze";
    public static final String UNIDENTIFIED_SILVER = "unidentified_silver";
    public static final String UNIDENTIFIED_GOLD = "unidentified_gold";
    public static final String QUEST_GATHER_ONLY = "quest_gather_only";
    public static final String TEMP_QUEST_TOOL = "temp_quest_tool";

    public static final String ARTIFACT_FEATHER = "artifact_feather";
    public static final String ARTIFACT_CRYSTAL = "artifact_crystal";
    public static final String ARTIFACT_ESCAPE = "artifact_escape";
    public static final String ARTIFACT_DIVINATION = "artifact_divination";

    public static final String FLARE_ITEM = "flare_item";
    public static final String BLOOD_COMPASS = "blood_compass";
    public static final String GUARD_CHARM = "guard_charm";
    public static final String MEDIUM_INCENSE = "medium_incense";

    public static final String DARK_AURA_CLOAK = "dark_aura_cloak";
    public static final String DARK_BLACKOUT = "dark_blackout";
    public static final String DARK_BLINK = "dark_blink";
    public static final String DARK_FAKE_DIVINATION = "dark_fake_divination";
    public static final String DARK_ALIBI_FORGE = "dark_alibi_forge";
    public static final String DARK_DESTROY_CORPSE = "dark_destroy_corpse";

    public static final String LEGENDARY_MACE = "legendary_mace";
    public static final String LEGENDARY_CROSSBOW = "legendary_crossbow";
    public static final String LEGENDARY_SWORD = "legendary_sword";
    public static final String LEGENDARY_BOW = "legendary_bow";
    public static final String LEGENDARY_STAFF = "legendary_staff";
    public static final String LEGENDARY_SHIELD = "legendary_shield";
    public static final String LEGENDARY_DAGGER = "legendary_dagger";

    public static final String MAGIC_SPELL = "magic_spell";

    private static final Set<String> PROTECTED_IDS = Set.of(
            SIGNAL_COMPASS, SPECTATOR_COMPASS, LOBBY_MENU_COMPASS, PARKOUR_RETRY, PARKOUR_EXIT, OP_MENU_ITEM, DEMON_BOOK,
            MADMAN_SMOKE, MADMAN_BARREL, MADMAN_SNARE, MAGIC_STONE,
            QUEST_GATHER_ONLY, TEMP_QUEST_TOOL,
            ARTIFACT_FEATHER, ARTIFACT_CRYSTAL, ARTIFACT_ESCAPE, ARTIFACT_DIVINATION,
            FLARE_ITEM, BLOOD_COMPASS, GUARD_CHARM, MEDIUM_INCENSE,
            DARK_AURA_CLOAK, DARK_BLACKOUT, DARK_BLINK, DARK_FAKE_DIVINATION,
            DARK_ALIBI_FORGE, DARK_DESTROY_CORPSE,
            LEGENDARY_MACE, LEGENDARY_CROSSBOW, LEGENDARY_SWORD, LEGENDARY_BOW,
            LEGENDARY_STAFF, LEGENDARY_SHIELD, LEGENDARY_DAGGER, MAGIC_SPELL
    );

    private ItemKeyUtil() {}

    public static void init(JavaPlugin plugin) {
        keyItemId = new NamespacedKey(plugin, "isekai_item_id");
    }

    public static ItemStack tag(ItemStack item, String id) {
        if (item == null || keyItemId == null) return item;
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(keyItemId, PersistentDataType.STRING, id);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static String getId(ItemStack item) {
        if (item == null || keyItemId == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyItemId, PersistentDataType.STRING);
    }

    public static boolean hasId(ItemStack item, String id) {
        String actual = getId(item);
        return actual != null && actual.equals(id);
    }

    public static boolean isProtectedItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        String id = getId(item);
        if (id != null && PROTECTED_IDS.contains(id)) return true;
        // 依頼書・ワンド等の他プラグインPDCキーを持つ紙/ブレイズロッドも保護
        return !item.getItemMeta().getPersistentDataContainer().getKeys().isEmpty()
                && !isUnidentifiedLoot(item);
    }

    public static boolean isUnidentifiedLoot(ItemStack item) {
        String id = getId(item);
        return UNIDENTIFIED_BRONZE.equals(id)
                || UNIDENTIFIED_SILVER.equals(id)
                || UNIDENTIFIED_GOLD.equals(id);
    }
}
