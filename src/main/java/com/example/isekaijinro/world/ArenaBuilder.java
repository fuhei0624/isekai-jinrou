package com.example.isekaijinro.world;

import com.example.isekaijinro.IsekaiJinroPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 配布用・即プレイ対応のためのワールド自動建築＆アリーナ座標管理クラス。
 * /setupworld でギルド広場＋共通アリーナ5種＋NPC3体＋クエスト掲示板8枚を一発構築する。
 */
public class ArenaBuilder {
    private final IsekaiJinroPlugin plugin;
    private final File configFile;

    private Location lobbySpawn;
    private UUID liveStatusHologramId;
    private final Map<ArenaType, Location> arenaCenters = new EnumMap<>(ArenaType.class);
    private final Map<ArenaType, Location> arenaPlayerSpawns = new EnumMap<>(ArenaType.class);
    private final Map<ArenaType, List<Location>> arenaTargetSpawns = new EnumMap<>(ArenaType.class);

    public ArenaBuilder(IsekaiJinroPlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "world_config.yml");
        loadConfig();
    }

    public boolean isSetupComplete() {
        return lobbySpawn != null && arenaPlayerSpawns.containsKey(ArenaType.MEADOW_RUINS);
    }

    public Location getLobbySpawn() {
        return lobbySpawn != null ? lobbySpawn.clone() : null;
    }

    public Location getArenaCenter(ArenaType type) {
        Location loc = arenaCenters.get(type);
        return loc != null ? loc.clone() : null;
    }

    public Location getArenaPlayerSpawn(ArenaType type) {
        Location loc = arenaPlayerSpawns.get(type);
        return loc != null ? loc.clone() : null;
    }

    public List<Location> getArenaTargetSpawns(ArenaType type) {
        List<Location> list = arenaTargetSpawns.get(type);
        if (list == null) return new ArrayList<>();
        List<Location> copy = new ArrayList<>();
        for (Location l : list) copy.add(l.clone());
        return copy;
    }

    public TextDisplay getLiveStatusHologram() {
        if (liveStatusHologramId == null) return null;
        Entity e = Bukkit.getEntity(liveStatusHologramId);
        return (e instanceof TextDisplay td) ? td : null;
    }

    /**
     * ギルド広場の安全地帯判定（中心から水平20m・高さ差15m以内）。
     */
    public boolean isInLobbySafeZone(Location loc) {
        if (lobbySpawn == null || loc == null || loc.getWorld() == null || lobbySpawn.getWorld() == null) return false;
        if (!loc.getWorld().equals(lobbySpawn.getWorld())) return false;
        double dx = loc.getX() - lobbySpawn.getX();
        double dz = loc.getZ() - lobbySpawn.getZ();
        double dy = Math.abs(loc.getY() - lobbySpawn.getY());
        return (dx * dx + dz * dz) <= 20.0 * 20.0 && dy <= 15.0;
    }

    public void setCustomLobby(Location loc) {
        this.lobbySpawn = loc.clone();
        saveConfig();
    }

    public void setCustomArena(ArenaType type, Location loc) {
        Location center = loc.clone();
        arenaCenters.put(type, center);
        arenaPlayerSpawns.put(type, center.clone());
        List<Location> targets = new ArrayList<>();
        targets.add(center.clone().add(8, 0, 0));
        targets.add(center.clone().add(-8, 0, 0));
        targets.add(center.clone().add(0, 0, 8));
        targets.add(center.clone().add(0, 0, -8));
        arenaTargetSpawns.put(type, targets);
        saveConfig();
    }

    /**
     * 実行者の位置を基準に、上空 Y=180 へ全6エリアを自動建築して保存する。
     */
    public void setupFullWorld(Player admin) {
        World world = admin.getWorld();
        int baseX = admin.getLocation().getBlockX();
        int baseY = 180;
        int baseZ = admin.getLocation().getBlockZ();

        buildGuildLobby(world, baseX, baseY, baseZ);
        buildMeadowRuins(world, baseX + 120, baseY, baseZ);
        buildDarkDungeon(world, baseX + 240, baseY, baseZ);
        buildVolcanoFortress(world, baseX + 360, baseY, baseZ);
        buildForbiddenAltar(world, baseX + 480, baseY, baseZ);
        buildDemonLordThrone(world, baseX + 600, baseY, baseZ);

        saveConfig();

        world.setSpawnLocation(lobbySpawn.getBlockX(), lobbySpawn.getBlockY(), lobbySpawn.getBlockZ());
        admin.teleport(lobbySpawn);
    }

    private void clearVolume(World w, int cx, int baseY, int cz, int halfSize, int height) {
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                for (int y = baseY; y <= baseY + height; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (b.getType() != Material.AIR) {
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }
    }

    private void buildBoxFloorAndWalls(World w, int cx, int baseY, int cz, int halfSize, int wallHeight,
                                       Material floorMain, Material floorAccent, Material wallMat, Material capMat) {
        clearVolume(w, cx, baseY, cz, halfSize + 1, wallHeight + 2);
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                boolean isBorder = (x == cx - halfSize || x == cx + halfSize || z == cz - halfSize || z == cz + halfSize);
                boolean isChecker = ((x + z) & 1) == 0;
                w.getBlockAt(x, baseY, z).setType(isBorder ? wallMat : (isChecker ? floorMain : floorAccent), false);
                if (isBorder) {
                    for (int y = baseY + 1; y <= baseY + wallHeight; y++) {
                        w.getBlockAt(x, y, z).setType(y == baseY + wallHeight ? capMat : wallMat, false);
                    }
                }
            }
        }
    }

    private void buildGuildLobby(World w, int cx, int baseY, int cz) {
        int half = 15; // 31x31
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 5,
                Material.STONE_BRICKS, Material.SPRUCE_PLANKS, Material.STONE_BRICKS, Material.CHISELED_STONE_BRICKS);

        // 周囲を落下防止バリア(高さ+2)
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                if (x == cx - half || x == cx + half || z == cz - half || z == cz + half) {
                    w.getBlockAt(x, baseY + 6, z).setType(Material.BARRIER, false);
                    w.getBlockAt(x, baseY + 7, z).setType(Material.BARRIER, false);
                }
            }
        }

        // 中央のギルド紋章（シーランタン＋クォーツ）
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Material m = (Math.abs(dx) == 2 || Math.abs(dz) == 2) ? Material.POLISHED_ANDESITE : Material.SEA_LANTERN;
                w.getBlockAt(cx + dx, baseY, cz + dz).setType(m, false);
            }
        }
        w.getBlockAt(cx, baseY, cz).setType(Material.BEACON, false);

        // 4隅の柱＋ランタン照明
        int[][] corners = {{-10, -10}, {10, -10}, {-10, 10}, {10, 10}};
        for (int[] c : corners) {
            for (int y = baseY + 1; y <= baseY + 4; y++) {
                w.getBlockAt(cx + c[0], y, cz + c[1]).setType(Material.SPRUCE_LOG, false);
            }
            w.getBlockAt(cx + c[0], baseY + 5, cz + c[1]).setType(Material.LANTERN, false);
        }

        // 北側のギルド紋章壁（看板は廃止し、リアルタイム出撃状況ホログラムを中央に設置）
        for (int dx = -6; dx <= 6; dx++) {
            for (int y = baseY + 1; y <= baseY + 4; y++) {
                w.getBlockAt(cx + dx, y, cz - 12).setType(Material.DARK_OAK_PLANKS, false);
            }
        }
        w.getBlockAt(cx - 5, baseY + 3, cz - 11).setType(Material.LANTERN, false);
        w.getBlockAt(cx + 5, baseY + 3, cz - 11).setType(Material.LANTERN, false);

        // ロビー中心＆スポーン登録
        Location lobbyCenter = new Location(w, cx + 0.5, baseY + 1, cz + 0.5, 180f, 0f);
        this.lobbySpawn = lobbyCenter;
        arenaCenters.put(ArenaType.GUILD_LOBBY, lobbyCenter.clone());
        arenaPlayerSpawns.put(ArenaType.GUILD_LOBBY, lobbyCenter.clone());

        // 既存ギルドNPC・旧案内ホログラムを重複排除してから再召喚
        for (Entity e : w.getNearbyEntities(lobbyCenter, 25, 15, 25)) {
            if (e instanceof TextDisplay) {
                e.remove();
            } else if (e instanceof Villager v && v.customName() != null) {
                String n = PlainTextComponentSerializer.plainText().serialize(v.customName());
                if (n.equals("ギルド装備屋") || n.equals("ギルド係員") || n.equals("ギルド鑑定士")) {
                    v.remove();
                }
            }
        }

        spawnNpc(new Location(w, cx - 5.5, baseY + 1, cz + 8.5, 180f, 0f), "ギルド装備屋", Villager.Profession.WEAPONSMITH);
        spawnNpc(new Location(w, cx + 0.5, baseY + 1, cz - 8.5, 0f, 0f), "ギルド係員", Villager.Profession.LIBRARIAN);
        spawnNpc(new Location(w, cx + 5.5, baseY + 1, cz + 8.5, 180f, 0f), "ギルド鑑定士", Villager.Profession.CARTOGRAPHER);

        TextDisplay liveTd = spawnHologram(new Location(w, cx + 0.5, baseY + 3.0, cz - 10.5),
                "§b📡 ギルド出撃状況（リアルタイム）\n§7係員クリック（または /quests）で出発！");
        this.liveStatusHologramId = liveTd.getUniqueId();

        spawnHologram(new Location(w, cx + 0.5, baseY + 3.2, cz - 8.5),
                "§e📜 ギルド係員\n§f右クリックでクエスト掲示板＆ランク昇格＆出撃台帳！");
        spawnHologram(new Location(w, cx - 5.5, baseY + 3.2, cz + 8.5),
                "§e⚔ ギルド装備屋\n§f武器・防具・魔法・偵察アイテムを購入！\n§5(魔族はスニーク+右クリックで闇市)");
        spawnHologram(new Location(w, cx + 5.5, baseY + 3.2, cz + 8.5),
                "§d🔍 鑑定士＆推理ガイド\n§f未鑑定の秘宝は鑑定士でガチャ！\n§c死体樽はスニーク+右クリックで現場痕跡調査！\n§b合図コンパス(/signal)や /ledger でアリバイ確認！");
    }

    private TextDisplay spawnHologram(Location loc, String text) {
        TextDisplay td = (TextDisplay) loc.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        td.text(Component.text(text));
        td.setBillboard(Display.Billboard.CENTER);
        td.setBackgroundColor(org.bukkit.Color.fromARGB(170, 15, 20, 35));
        return td;
    }

    private void spawnNpc(Location loc, String name, Villager.Profession prof) {
        Villager v = (Villager) loc.getWorld().spawnEntity(loc, EntityType.VILLAGER);
        v.customName(Component.text(name, NamedTextColor.GREEN));
        v.setCustomNameVisible(true);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setProfession(prof);
        v.setSilent(true);
    }

    private void buildMeadowRuins(World w, int cx, int baseY, int cz) {
        int half = 17; // 35x35
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 7,
                Material.GRASS_BLOCK, Material.MOSS_BLOCK, Material.MOSSY_STONE_BRICKS, Material.BARRIER);

        // 装飾石柱（中央護送ルートを避けて左右対称に配置）
        int[][] pillars = {{-7, -7}, {7, -7}, {-7, 7}, {7, 7}, {-4, -9}, {4, -9}, {-4, 9}, {4, 9}};
        for (int[] p : pillars) {
            for (int y = baseY + 1; y <= baseY + 4; y++) {
                w.getBlockAt(cx + p[0], y, cz + p[1]).setType(Material.STONE_BRICKS, false);
            }
            w.getBlockAt(cx + p[0], baseY + 5, cz + p[1]).setType(Material.GLOWSTONE, false);
        }

        registerArenaCoords(ArenaType.MEADOW_RUINS, w, cx, baseY, cz);
    }

    private void buildDarkDungeon(World w, int cx, int baseY, int cz) {
        int half = 17; // 35x35
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 8,
                Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS);

        // 天井を張って暗闇空間にする
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                w.getBlockAt(x, baseY + 9, z).setType(Material.DEEPSLATE_TILES, false);
            }
        }
        // 中央付近のみ薄い明かり
        w.getBlockAt(cx, baseY + 8, cz).setType(Material.SOUL_LANTERN, false);
        w.getBlockAt(cx - 8, baseY + 1, cz - 8).setType(Material.SOUL_TORCH, false);
        w.getBlockAt(cx + 8, baseY + 1, cz + 8).setType(Material.SOUL_TORCH, false);

        registerArenaCoords(ArenaType.DARK_DUNGEON, w, cx, baseY, cz);
    }

    private void buildVolcanoFortress(World w, int cx, int baseY, int cz) {
        int half = 17; // 35x35
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 8,
                Material.BLACKSTONE, Material.NETHER_BRICKS, Material.RED_NETHER_BRICKS, Material.BARRIER);

        // 四隅に安全な溶岩装飾（柵付き）
        int[][] lavaSpots = {{-14, -14}, {14, -14}, {-14, 14}, {14, 14}};
        for (int[] s : lavaSpots) {
            w.getBlockAt(cx + s[0], baseY, cz + s[1]).setType(Material.MAGMA_BLOCK, false);
            w.getBlockAt(cx + s[0], baseY + 1, cz + s[1]).setType(Material.LANTERN, false);
        }
        // 中央段差台座
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                    w.getBlockAt(cx + dx, baseY, cz + dz).setType(Material.POLISHED_BLACKSTONE_BRICKS, false);
                }
            }
        }

        registerArenaCoords(ArenaType.VOLCANO_FORTRESS, w, cx, baseY, cz);
    }

    private void buildForbiddenAltar(World w, int cx, int baseY, int cz) {
        int half = 17; // 35x35
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 9,
                Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.POLISHED_BLACKSTONE, Material.BARRIER);

        // 中央の祭壇台座
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                w.getBlockAt(cx + dx, baseY + 1, cz + dz).setType(Material.AMETHYST_BLOCK, false);
            }
        }
        w.getBlockAt(cx, baseY + 2, cz).setType(Material.ENCHANTING_TABLE, false);

        // 4本柱
        int[][] pillars = {{-9, -9}, {9, -9}, {-9, 9}, {9, 9}};
        for (int[] p : pillars) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                w.getBlockAt(cx + p[0], y, cz + p[1]).setType(Material.PURPUR_PILLAR, false);
            }
            w.getBlockAt(cx + p[0], baseY + 6, cz + p[1]).setType(Material.END_ROD, false);
        }

        registerArenaCoords(ArenaType.FORBIDDEN_ALTAR, w, cx, baseY, cz);
    }

    private void buildDemonLordThrone(World w, int cx, int baseY, int cz) {
        int half = 22; // 45x45 大闘技場
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 12,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.RED_NETHER_BRICKS, Material.OBSIDIAN, Material.BARRIER);

        // 玉座の装飾（北奥）
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -17; dz <= -13; dz++) {
                w.getBlockAt(cx + dx, baseY + 1, cz + dz).setType(Material.RED_NETHER_BRICKS, false);
            }
        }
        // 光る守護台座4箇所
        int[][] crystalBases = {{-12, -12}, {12, -12}, {-12, 12}, {12, 12}};
        for (int[] cb : crystalBases) {
            w.getBlockAt(cx + cb[0], baseY + 1, cz + cb[1]).setType(Material.CRYING_OBSIDIAN, false);
            w.getBlockAt(cx + cb[0], baseY + 2, cz + cb[1]).setType(Material.SEA_LANTERN, false);
        }

        Location center = new Location(w, cx + 0.5, baseY + 1, cz + 0.5);
        Location playerSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 14.5, 180f, 0f);
        arenaCenters.put(ArenaType.DEMON_LORD_THRONE, center);
        arenaPlayerSpawns.put(ArenaType.DEMON_LORD_THRONE, playerSpawn);

        List<Location> targets = new ArrayList<>();
        targets.add(new Location(w, cx + 0.5, baseY + 2, cz - 11.5)); // 魔王スポーン位置
        for (int[] cb : crystalBases) {
            targets.add(new Location(w, cx + cb[0] + 0.5, baseY + 3, cz + cb[1] + 0.5));
        }
        arenaTargetSpawns.put(ArenaType.DEMON_LORD_THRONE, targets);
    }

    private void registerArenaCoords(ArenaType type, World w, int cx, int baseY, int cz) {
        Location center = new Location(w, cx + 0.5, baseY + 1, cz + 0.5);
        Location playerSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 11.5, 180f, 0f);
        arenaCenters.put(type, center);
        arenaPlayerSpawns.put(type, playerSpawn);

        List<Location> targets = new ArrayList<>();
        targets.add(new Location(w, cx + 0.5, baseY + 1, cz - 8.5));
        targets.add(new Location(w, cx - 7.5, baseY + 1, cz - 4.5));
        targets.add(new Location(w, cx + 7.5, baseY + 1, cz - 4.5));
        targets.add(new Location(w, cx - 5.5, baseY + 1, cz + 3.5));
        targets.add(new Location(w, cx + 5.5, baseY + 1, cz + 3.5));
        arenaTargetSpawns.put(type, targets);
    }

    // ════════════════════════════════════════════════════════════
    //  YAML 保存・読み込み
    // ════════════════════════════════════════════════════════════
    public void saveConfig() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            YamlConfiguration cfg = new YamlConfiguration();
            if (lobbySpawn != null) cfg.set("lobby", serializeLoc(lobbySpawn));

            for (ArenaType t : ArenaType.values()) {
                if (arenaCenters.containsKey(t)) cfg.set("arenas." + t.name() + ".center", serializeLoc(arenaCenters.get(t)));
                if (arenaPlayerSpawns.containsKey(t)) cfg.set("arenas." + t.name() + ".player", serializeLoc(arenaPlayerSpawns.get(t)));
                if (arenaTargetSpawns.containsKey(t)) {
                    List<String> list = new ArrayList<>();
                    for (Location l : arenaTargetSpawns.get(t)) list.add(serializeLoc(l));
                    cfg.set("arenas." + t.name() + ".targets", list);
                }
            }

            if (liveStatusHologramId != null) {
                cfg.set("liveStatusHologramId", liveStatusHologramId.toString());
            }

            cfg.save(configFile);
        } catch (Exception e) {
            plugin.getLogger().warning("world_config.yml の保存に失敗: " + e.getMessage());
        }
    }

    public void loadConfig() {
        if (!configFile.exists()) return;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
            if (cfg.contains("lobby")) lobbySpawn = deserializeLoc(cfg.getString("lobby"));

            for (ArenaType t : ArenaType.values()) {
                String base = "arenas." + t.name();
                if (cfg.contains(base + ".center")) {
                    Location l = deserializeLoc(cfg.getString(base + ".center"));
                    if (l != null) arenaCenters.put(t, l);
                }
                if (cfg.contains(base + ".player")) {
                    Location l = deserializeLoc(cfg.getString(base + ".player"));
                    if (l != null) arenaPlayerSpawns.put(t, l);
                }
                if (cfg.contains(base + ".targets")) {
                    List<Location> list = new ArrayList<>();
                    for (String raw : cfg.getStringList(base + ".targets")) {
                        Location l = deserializeLoc(raw);
                        if (l != null) list.add(l);
                    }
                    arenaTargetSpawns.put(t, list);
                }
            }

            if (cfg.contains("liveStatusHologramId")) {
                try {
                    liveStatusHologramId = UUID.fromString(cfg.getString("liveStatusHologramId"));
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            plugin.getLogger().warning("world_config.yml の読み込みに失敗: " + e.getMessage());
        }
    }

    private String serializeLoc(Location l) {
        return l.getWorld().getName() + "," + l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw() + "," + l.getPitch();
    }

    private Location deserializeLoc(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split(",");
        if (p.length < 4) return null;
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        Location l = new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
        if (p.length >= 6) {
            l.setYaw(Float.parseFloat(p[4]));
            l.setPitch(Float.parseFloat(p[5]));
        }
        return l;
    }
}
