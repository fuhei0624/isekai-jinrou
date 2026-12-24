package com.example.isekaijinro.world;

import com.example.isekaijinro.IsekaiJinroPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.configuration.ConfigurationSection;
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
 * 天空の待機ロビー（アスレチック完備）＋王都ギルド広場＋共通アリーナ4種×2ウィング(計8面)＋魔王の玉座を一発構築する。
 */
public class ArenaBuilder {
    public record ArenaSlot(Location center, Location playerSpawn, List<Location> targetSpawns) {
        public ArenaSlot copy() {
            List<Location> targetsCopy = new ArrayList<>();
            for (Location l : targetSpawns) targetsCopy.add(l.clone());
            return new ArenaSlot(center.clone(), playerSpawn.clone(), targetsCopy);
        }
    }

    private final IsekaiJinroPlugin plugin;
    private final File configFile;

    private Location waitingLobbySpawn;
    private final List<Location> waitingParkourCheckpoints = new ArrayList<>();
    private Location lobbySpawn;
    private UUID liveStatusHologramId;
    private final Map<ArenaType, List<ArenaSlot>> arenaSlots = new EnumMap<>(ArenaType.class);

    public ArenaBuilder(IsekaiJinroPlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "world_config.yml");
        loadConfig();
    }

    public boolean isSetupComplete() {
        return lobbySpawn != null && getArenaSlotCount(ArenaType.MEADOW_RUINS) > 0;
    }

    public boolean hasWaitingLobby() {
        return waitingLobbySpawn != null;
    }

    public Location getWaitingLobbySpawn() {
        if (waitingLobbySpawn != null) return waitingLobbySpawn.clone();
        return getLobbySpawn();
    }

    public List<Location> getWaitingParkourCheckpoints() {
        List<Location> copy = new ArrayList<>();
        for (Location l : waitingParkourCheckpoints) copy.add(l.clone());
        return copy;
    }

    public Location getLobbySpawn() {
        return lobbySpawn != null ? lobbySpawn.clone() : null;
    }

    public int getArenaSlotCount(ArenaType type) {
        List<ArenaSlot> slots = arenaSlots.get(type);
        return slots != null ? slots.size() : 0;
    }

    public ArenaSlot getArenaSlot(ArenaType type, int index) {
        List<ArenaSlot> slots = arenaSlots.get(type);
        if (slots == null || slots.isEmpty()) return null;
        int safeIdx = Math.max(0, Math.min(index, slots.size() - 1));
        return slots.get(safeIdx).copy();
    }

    public Location getArenaCenter(ArenaType type) {
        ArenaSlot slot = getArenaSlot(type, 0);
        return slot != null ? slot.center().clone() : null;
    }

    public Location getArenaPlayerSpawn(ArenaType type) {
        ArenaSlot slot = getArenaSlot(type, 0);
        return slot != null ? slot.playerSpawn().clone() : null;
    }

    public List<Location> getArenaTargetSpawns(ArenaType type) {
        ArenaSlot slot = getArenaSlot(type, 0);
        return slot != null ? slot.targetSpawns() : new ArrayList<>();
    }

    public TextDisplay getLiveStatusHologram() {
        if (liveStatusHologramId == null) return null;
        Entity e = Bukkit.getEntity(liveStatusHologramId);
        return (e instanceof TextDisplay td) ? td : null;
    }

    public boolean isInWaitingLobby(Location loc) {
        if (waitingLobbySpawn == null || loc == null || loc.getWorld() == null || waitingLobbySpawn.getWorld() == null) return false;
        if (!loc.getWorld().equals(waitingLobbySpawn.getWorld())) return false;
        double dx = loc.getX() - waitingLobbySpawn.getX();
        double dz = loc.getZ() - waitingLobbySpawn.getZ();
        double dy = Math.abs(loc.getY() - waitingLobbySpawn.getY());
        return (dx * dx + dz * dz) <= 55.0 * 55.0 && dy <= 42.0;
    }

    /**
     * ギルド広場および待機ロビーの安全地帯判定。
     */
    public boolean isInLobbySafeZone(Location loc) {
        if (isInWaitingLobby(loc)) return true;
        if (lobbySpawn == null || loc == null || loc.getWorld() == null || lobbySpawn.getWorld() == null) return false;
        if (!loc.getWorld().equals(lobbySpawn.getWorld())) return false;
        double dx = loc.getX() - lobbySpawn.getX();
        double dz = loc.getZ() - lobbySpawn.getZ();
        double dy = Math.abs(loc.getY() - lobbySpawn.getY());
        return (dx * dx + dz * dz) <= 27.0 * 27.0 && dy <= 20.0;
    }

    public void setCustomLobby(Location loc) {
        this.lobbySpawn = loc.clone();
        saveConfig();
    }

    public void setCustomArena(ArenaType type, Location loc) {
        if (type == ArenaType.WAITING_LOBBY) {
            this.waitingLobbySpawn = loc.clone();
            saveConfig();
            return;
        }
        Location center = loc.clone();
        List<Location> targets = new ArrayList<>();
        targets.add(center.clone().add(8, 0, 0));
        targets.add(center.clone().add(-8, 0, 0));
        targets.add(center.clone().add(0, 0, 8));
        targets.add(center.clone().add(0, 0, -8));
        arenaSlots.put(type, new ArrayList<>(List.of(new ArenaSlot(center, center.clone(), targets))));
        saveConfig();
    }

    /**
     * 実行者の位置を基準に、上空 Y=180 へ待機ロビー＋王都ギルド広場＋8面の共通アリーナ＋魔王の玉座を自動建築する。
     */
    public void setupFullWorld(Player admin) {
        if (plugin.getDeathManager() != null) {
            plugin.getDeathManager().clearAllBarrels();
        }
        clearOldStructures();
        World world = admin.getWorld();
        int baseX = admin.getLocation().getBlockX();
        int baseY = 180;
        int baseZ = admin.getLocation().getBlockZ();

        arenaSlots.clear();
        waitingParkourCheckpoints.clear();

        buildWaitingLobby(world, baseX - 140, baseY, baseZ);
        buildGuildLobby(world, baseX, baseY, baseZ);

        // 大人数同時開催に対応するため各クエストアリーナを2ウィング(計8面)構築
        for (int wing = 0; wing < 2; wing++) {
            int wz = baseZ + wing * 130;
            buildMeadowRuins(world, baseX + 130, baseY, wz);
            buildDarkDungeon(world, baseX + 260, baseY, wz);
            buildVolcanoFortress(world, baseX + 390, baseY, wz);
            buildForbiddenAltar(world, baseX + 520, baseY, wz);
        }

        buildDemonLordThrone(world, baseX + 660, baseY, baseZ);

        saveConfig();

        Location spawnDest = waitingLobbySpawn != null ? waitingLobbySpawn : lobbySpawn;
        world.setSpawnLocation(spawnDest.getBlockX(), spawnDest.getBlockY(), spawnDest.getBlockZ());
        admin.teleport(spawnDest);
    }

    /**
     * ワールド一発建築の再実行時に、以前建築した待機ロビー・ギルド広場・全アリーナ・魔王の玉座とNPC/ホログラムを撤去する。
     */
    private void clearOldStructures() {
        if (waitingLobbySpawn != null && waitingLobbySpawn.getWorld() != null) {
            World w = waitingLobbySpawn.getWorld();
            int cx = waitingLobbySpawn.getBlockX();
            int baseY = waitingLobbySpawn.getBlockY() - 1;
            int cz = waitingLobbySpawn.getBlockZ() - 8;
            clearVolume(w, cx, baseY, cz, 40, -16, 38);
            removeDisplaysAndNpcs(w, cx, baseY + 10, cz, 44, 34);
        }
        if (lobbySpawn != null && lobbySpawn.getWorld() != null) {
            World w = lobbySpawn.getWorld();
            int cx = lobbySpawn.getBlockX();
            int baseY = lobbySpawn.getBlockY() - 1;
            int cz = lobbySpawn.getBlockZ() - 6;
            clearVolume(w, cx, baseY, cz, 26, -4, 30);
            removeDisplaysAndNpcs(w, cx, baseY + 8, cz, 32, 26);
        }
        for (Map.Entry<ArenaType, List<ArenaSlot>> entry : arenaSlots.entrySet()) {
            ArenaType t = entry.getKey();
            if (t == ArenaType.WAITING_LOBBY || t == ArenaType.GUILD_LOBBY) continue;
            int half = (t == ArenaType.DEMON_LORD_THRONE) ? 28 : 24;
            int maxY = (t == ArenaType.DEMON_LORD_THRONE) ? 28 : 20;
            for (ArenaSlot slot : entry.getValue()) {
                Location c = slot.center();
                if (c == null || c.getWorld() == null) continue;
                clearVolume(c.getWorld(), c.getBlockX(), c.getBlockY() - 1, c.getBlockZ(), half, -4, maxY);
                removeDisplaysAndNpcs(c.getWorld(), c.getBlockX(), c.getBlockY() + 6, c.getBlockZ(), half + 4, maxY);
            }
        }
    }

    private void removeDisplaysAndNpcs(World w, int cx, int cy, int cz, double rx, double ry) {
        for (Entity e : w.getNearbyEntities(new Location(w, cx + 0.5, cy, cz + 0.5), rx, ry, rx)) {
            if (e instanceof TextDisplay) {
                e.remove();
            } else if (e instanceof Villager v && v.customName() != null) {
                String n = PlainTextComponentSerializer.plainText().serialize(v.customName());
                if (n.equals("ギルド装備屋") || n.equals("ギルド係員") || n.equals("ギルド鑑定士")) {
                    v.remove();
                }
            }
        }
    }

    private void setBlock(World w, int x, int y, int z, Material mat) {
        w.getBlockAt(x, y, z).setType(mat, false);
    }

    private void setStair(World w, int x, int y, int z, Material mat, BlockFace facing, Stairs.Half half) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(mat, false);
        if (b.getBlockData() instanceof Stairs st) {
            st.setFacing(facing);
            st.setHalf(half);
            b.setBlockData(st, false);
        }
    }

    private void setSlab(World w, int x, int y, int z, Material mat, Slab.Type type) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(mat, false);
        if (b.getBlockData() instanceof Slab sl) {
            sl.setType(type);
            b.setBlockData(sl, false);
        }
    }

    private void setPillar(World w, int x, int yFrom, int yTo, int z, Material mat) {
        for (int y = yFrom; y <= yTo; y++) {
            setBlock(w, x, y, z, mat);
        }
    }

    private void setLadder(World w, int x, int y, int z, BlockFace facing) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(Material.LADDER, false);
        if (b.getBlockData() instanceof org.bukkit.block.data.type.Ladder ladder) {
            ladder.setFacing(facing);
            b.setBlockData(ladder, false);
        }
    }

    private void setHangingLantern(World w, int x, int y, int z, boolean soul) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(soul ? Material.SOUL_LANTERN : Material.LANTERN, false);
        if (b.getBlockData() instanceof Lantern lantern) {
            lantern.setHanging(true);
            b.setBlockData(lantern, false);
        }
    }

    private void clearVolume(World w, int cx, int baseY, int cz, int halfSize, int minOffsetY, int maxOffsetY) {
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                for (int y = baseY + minOffsetY; y <= baseY + maxOffsetY; y++) {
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
        clearVolume(w, cx, baseY, cz, halfSize + 2, -3, wallHeight + 7);
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                boolean isBorder = (x == cx - halfSize || x == cx + halfSize || z == cz - halfSize || z == cz + halfSize);
                boolean isChecker = ((x + z) & 1) == 0;
                setBlock(w, x, baseY - 1, z, Material.DEEPSLATE);
                setBlock(w, x, baseY, z, isBorder ? wallMat : (isChecker ? floorMain : floorAccent));
                if (isBorder) {
                    for (int y = baseY + 1; y <= baseY + wallHeight; y++) {
                        setBlock(w, x, y, z, y == baseY + wallHeight ? capMat : wallMat);
                    }
                }
            }
        }
    }

    private void addPerimeterBarriers(World w, int cx, int cz, int halfSize, int fromY, int toY) {
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                if (x == cx - halfSize || x == cx + halfSize || z == cz - halfSize || z == cz + halfSize) {
                    for (int y = fromY; y <= toY; y++) {
                        setBlock(w, x, y, z, Material.BARRIER);
                    }
                }
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  0. 天空の待機ロビー＋天空アスレチック (WAITING_LOBBY)
    //     ※ ギルド広場と完全分離（試合前のいたずら防止＆暇つぶし完備）
    // ════════════════════════════════════════════════════════════
    private void buildWaitingLobby(World w, int cx, int baseY, int cz) {
        int half = 24; // 49x49 天空島 + 衛星小島
        clearVolume(w, cx, baseY, cz, half + 15, -14, 36);
        addPerimeterBarriers(w, cx, cz, half + 15, baseY - 2, baseY + 34);

        // 浮かぶ天空島の下層岩盤（先細りシルエット）
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int r2 = dx * dx + dz * dz;
                if (r2 <= 24 * 24) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, (r2 > 21 * 21) ? Material.MOSS_BLOCK : Material.STONE);
                }
                if (r2 <= 18 * 18) {
                    setBlock(w, cx + dx, baseY - 2, cz + dz, ((dx + dz) % 5 == 0) ? Material.GLOWSTONE : Material.DEEPSLATE);
                }
                if (r2 <= 11 * 11) {
                    setBlock(w, cx + dx, baseY - 3, cz + dz, Material.COBBLED_DEEPSLATE);
                }
                if (r2 <= 5 * 5) {
                    setBlock(w, cx + dx, baseY - 4, cz + dz, Material.OBSIDIAN);
                }
            }
        }

        // メイン広場床（放射状クォーツ＆プリズマリン＆庭園外縁）
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz);
                int r2 = dx * dx + dz * dz;
                if (r2 > 24 * 24) continue;
                Material mat;
                if (ax <= 2 || az <= 2) {
                    mat = (ax == 2 || az == 2) ? Material.PRISMARINE_BRICKS : Material.SMOOTH_QUARTZ;
                } else if (ax <= 7 && az <= 7) {
                    mat = ((dx + dz) & 1) == 0 ? Material.POLISHED_DIORITE : Material.CALCITE;
                } else if (r2 >= 18 * 18) {
                    mat = ((dx + dz) % 3 == 0) ? Material.MOSS_BLOCK : Material.GRASS_BLOCK;
                } else {
                    mat = ((dx + dz) & 1) == 0 ? Material.QUARTZ_BRICKS : Material.SMOOTH_QUARTZ;
                }
                setBlock(w, cx + dx, baseY, cz + dz, mat);
            }
        }

        // 天空島の外周コロネード（荘厳なクォーツ列柱アーチ＋ランタン＋色とりどりの垂れ幕バナー）
        Material[] bannerWools = {Material.YELLOW_WOOL, Material.CYAN_WOOL, Material.RED_WOOL, Material.LIME_WOOL};
        int colIdx = 0;
        for (int deg = 0; deg < 360; deg += 4) {
            double rad = Math.toRadians(deg);
            int bx = (int) Math.round(Math.cos(rad) * 23);
            int bz = (int) Math.round(Math.sin(rad) * 23);
            if (isNearWaitingFeature(bx, bz)) continue;
            if (deg % 20 == 0) {
                setBlock(w, cx + bx, baseY + 1, cz + bz, Material.CHISELED_QUARTZ_BLOCK);
                setPillar(w, cx + bx, baseY + 2, baseY + 5, cz + bz, Material.QUARTZ_PILLAR);
                setBlock(w, cx + bx, baseY + 6, cz + bz, Material.CHISELED_QUARTZ_BLOCK);
                setBlock(w, cx + bx, baseY + 7, cz + bz, Material.LANTERN);
                if (colIdx % 2 == 0) {
                    Material wool = bannerWools[(colIdx / 2) % bannerWools.length];
                    setBlock(w, cx + bx, baseY + 8, cz + bz, Material.OAK_FENCE);
                    setBlock(w, cx + bx, baseY + 9, cz + bz, wool);
                    setBlock(w, cx + bx, baseY + 10, cz + bz, wool);
                }
                colIdx++;
            } else {
                setBlock(w, cx + bx, baseY + 1, cz + bz, Material.DIORITE_WALL);
                setBlock(w, cx + bx, baseY + 5, cz + bz, Material.SMOOTH_QUARTZ_SLAB);
            }
        }

        // 東西南北の島縁から流れ落ちる4本の天空の滝（プリズマリン水門＋シーランタン）
        int[][] waterfalls = {{0, -24, 0, -1}, {0, 24, 0, 1}, {-24, 0, -1, 0}, {24, 0, 1, 0}};
        for (int[] wf : waterfalls) {
            int wx = cx + wf[0], wz = cz + wf[1];
            setBlock(w, wx - wf[3], baseY + 1, wz - wf[2], Material.PRISMARINE_BRICKS);
            setBlock(w, wx + wf[3], baseY + 1, wz + wf[2], Material.PRISMARINE_BRICKS);
            setBlock(w, wx, baseY - 1, wz, Material.SEA_LANTERN);
            for (int y = baseY; y >= baseY - 12; y--) {
                setBlock(w, wx, y, wz, Material.WATER);
            }
        }

        // 東西に浮かぶ緑豊かな庭園衛星小島×2＋クォーツ＆プリズマリン架け橋
        buildSatelliteGardenIslet(w, cx - 32, baseY, cz, true);
        buildSatelliteGardenIslet(w, cx + 32, baseY, cz, false);

        // 中央の黄金＆クリスタル天空噴水
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int d = Math.max(Math.abs(dx), Math.abs(dz));
                if (d == 3) {
                    BlockFace face = (dz == -3) ? BlockFace.SOUTH : (dz == 3 ? BlockFace.NORTH : (dx < 0 ? BlockFace.EAST : BlockFace.WEST));
                    setStair(w, cx + dx, baseY + 1, cz + dz, Material.PRISMARINE_BRICK_STAIRS, face, Stairs.Half.BOTTOM);
                } else if (d == 1 || d == 2) {
                    setBlock(w, cx + dx, baseY, cz + dz, (d == 1) ? Material.AMETHYST_BLOCK : Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY + 1, cz + dz, Material.WATER);
                }
            }
        }
        setBlock(w, cx, baseY, cz, Material.GOLD_BLOCK);
        setBlock(w, cx, baseY + 1, cz, Material.QUARTZ_PILLAR);
        setBlock(w, cx, baseY + 2, cz, Material.GOLD_BLOCK);
        setBlock(w, cx, baseY + 3, cz, Material.BEACON);
        buildFountainGazebo(w, cx, baseY, cz, Material.QUARTZ_PILLAR, Material.PRISMARINE_BRICKS, Material.GOLD_BLOCK, false);

        // 周囲に浮かぶ天空クリスタル小島×4（アスレと干渉しない外縁上空）
        buildFloatingCrystalIslet(w, cx - 22, baseY + 7,  cz - 18);
        buildFloatingCrystalIslet(w, cx - 22, baseY + 9,  cz + 18);
        buildFloatingCrystalIslet(w, cx + 22, baseY + 9,  cz - 20);
        buildFloatingCrystalIslet(w, cx - 14, baseY + 11, cz - 22);

        // 桜の木×4本（垂れ下がりランタン付き）
        int[][] cherryTrees = {{-17, 11}, {-17, -11}, {-11, 17}, {9, 17}};
        for (int[] ct : cherryTrees) {
            buildCherryTree(w, cx + ct[0], baseY, cz + ct[1]);
        }

        // 西ウィング：居心地の良い談話ラウンジパビリオン（暖炉・ベンチ・本棚）
        int lx = cx - 14, lz = cz;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                setBlock(w, lx + dx, baseY, lz + dz, Material.CHERRY_PLANKS);
            }
        }
        for (int dx : new int[]{-4, 4}) {
            for (int dz : new int[]{-5, 0, 5}) {
                setPillar(w, lx + dx, baseY + 1, baseY + 4, lz + dz, Material.CHERRY_LOG);
            }
        }
        // 切妻桜屋根
        for (int dz = -6; dz <= 6; dz++) {
            for (int dx = -5; dx <= 5; dx++) {
                int step = 5 - Math.abs(dx);
                int ry = baseY + 4 + (step / 2);
                if (dx < 0) setStair(w, lx + dx, ry, lz + dz, Material.SPRUCE_STAIRS, BlockFace.EAST, Stairs.Half.BOTTOM);
                else if (dx > 0) setStair(w, lx + dx, ry, lz + dz, Material.SPRUCE_STAIRS, BlockFace.WEST, Stairs.Half.BOTTOM);
                else setSlab(w, lx, ry + 1, lz + dz, Material.CHERRY_SLAB, Slab.Type.BOTTOM);
            }
        }
        setHangingLantern(w, lx + 3, baseY + 4, lz - 3, false);
        setHangingLantern(w, lx + 3, baseY + 4, lz + 3, false);
        // 暖炉＋ベンチ
        setBlock(w, lx - 3, baseY + 1, lz, Material.CAMPFIRE);
        setPillar(w, lx - 4, baseY + 1, baseY + 5, lz, Material.STONE_BRICKS);
        setBlock(w, lx - 3, baseY + 2, lz, Material.STONE_BRICK_WALL);
        for (int dz = -2; dz <= 2; dz++) {
            setStair(w, lx + 1, baseY + 1, lz + dz, Material.OAK_STAIRS, BlockFace.EAST, Stairs.Half.BOTTOM);
        }
        setBlock(w, lx - 2, baseY + 1, lz - 4, Material.BOOKSHELF);
        setBlock(w, lx - 1, baseY + 1, lz - 4, Material.BOOKSHELF);
        setBlock(w, lx - 2, baseY + 1, lz + 4, Material.LECTERN);
        setBlock(w, lx - 1, baseY + 1, lz + 4, Material.FLOWER_POT);

        // 南側：スライムジャンプ台 ＋ 展望ガラスデッキ (y = baseY + 7)
        int jx = cx, jz = cz + 13;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                setBlock(w, jx + dx, baseY, jz + dz, (dx == 0 && dz == 0) ? Material.SLIME_BLOCK : Material.SEA_LANTERN);
            }
        }
        setBlock(w, jx, baseY - 1, jz, Material.EMERALD_BLOCK);

        // 南側の展望ガラステラス (x: -3..+3, z: +16..+20, y = baseY + 7)
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = 16; dz <= 20; dz++) {
                boolean rim = (Math.abs(dx) == 3 || dz == 16 || dz == 20);
                setBlock(w, cx + dx, baseY + 7, cz + dz, rim ? Material.QUARTZ_BRICKS : Material.CYAN_STAINED_GLASS);
                if (rim && !(dz == 16 && Math.abs(dx) <= 1)) {
                    setBlock(w, cx + dx, baseY + 8, cz + dz, Material.GLASS_PANE);
                }
            }
        }
        setPillar(w, cx - 3, baseY + 1, baseY + 7, cz + 16, Material.QUARTZ_PILLAR);
        setPillar(w, cx + 3, baseY + 1, baseY + 7, cz + 16, Material.QUARTZ_PILLAR);
        setPillar(w, cx - 3, baseY + 1, baseY + 7, cz + 20, Material.QUARTZ_PILLAR);
        setPillar(w, cx + 3, baseY + 1, baseY + 7, cz + 20, Material.QUARTZ_PILLAR);
        setBlock(w, cx - 3, baseY + 9, cz + 20, Material.LANTERN);
        setBlock(w, cx + 3, baseY + 9, cz + 20, Material.LANTERN);

        // ════════════════════════════════════════════════════════
        //  天空アスレチックコース（4段階・3チェックポイントの本格コース）
        //  ※ スタートから一段(+1)で確実に登れ、1マス跳躍・氷・細柱・ハシゴ・ネオ・頭上制限を収録
        // ════════════════════════════════════════════════════════
        // Start Pad (cp0): 3x3 at (cx - 10, baseY, cz - 14) ※東向きに出発しやすいゲート配置
        for (int dx = -11; dx <= -9; dx++) {
            for (int dz = -15; dz <= -13; dz++) {
                setBlock(w, cx + dx, baseY, cz + dz, Material.QUARTZ_BRICKS);
            }
        }
        setBlock(w, cx - 10, baseY, cz - 14, Material.EMERALD_BLOCK);
        setBlock(w, cx - 10, baseY + 1, cz - 14, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        // スタートゲート（西側縁）
        setPillar(w, cx - 11, baseY + 1, baseY + 3, cz - 15, Material.QUARTZ_PILLAR);
        setPillar(w, cx - 11, baseY + 1, baseY + 3, cz - 13, Material.QUARTZ_PILLAR);
        setBlock(w, cx - 11, baseY + 4, cz - 15, Material.SEA_LANTERN);
        setBlock(w, cx - 11, baseY + 4, cz - 14, Material.GOLD_BLOCK);
        setBlock(w, cx - 11, baseY + 4, cz - 13, Material.SEA_LANTERN);
        Location cp0 = new Location(w, cx - 9.5, baseY + 1, cz - 13.5, -90f, 0f);

        // ── Stage 1: 桜の1マス飛び石 (y = +1 .. +5) ──
        setBlock(w, cx - 7,  baseY + 1, cz - 14, Material.CHERRY_PLANKS);   // 最初は必ず +1 で登れる！
        setBlock(w, cx - 4,  baseY + 2, cz - 15, Material.SMOOTH_QUARTZ);
        setBlock(w, cx - 1,  baseY + 2, cz - 17, Material.CHERRY_PLANKS);
        setBlock(w, cx + 3,  baseY + 2, cz - 17, Material.GOLD_BLOCK);      // 4マス走り跳び
        setBlock(w, cx + 5,  baseY + 3, cz - 15, Material.CHERRY_PLANKS);
        setBlock(w, cx + 8,  baseY + 4, cz - 15, Material.SMOOTH_QUARTZ);
        setBlock(w, cx + 10, baseY + 4, cz - 18, Material.CHERRY_PLANKS);
        setBlock(w, cx + 13, baseY + 5, cz - 18, Material.QUARTZ_PILLAR);

        // Checkpoint 1 (cp1): 3x3 at (cx + 15, baseY + 5, cz - 14)
        for (int dx = 14; dx <= 16; dx++) {
            for (int dz = -15; dz <= -13; dz++) {
                setBlock(w, cx + dx, baseY + 5, cz + dz, Material.CHERRY_PLANKS);
            }
        }
        setBlock(w, cx + 15, baseY + 5, cz - 14, Material.GOLD_BLOCK);
        setBlock(w, cx + 15, baseY + 6, cz - 14, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        setBlock(w, cx + 16, baseY + 6, cz - 15, Material.LANTERN);
        Location cp1 = new Location(w, cx + 15.5, baseY + 6, cz - 13.5, 0f, 0f);

        // ── Stage 2: 青氷滑走 ＆ 細柱ジグザグ回廊 (y = +6 .. +9) ──
        setBlock(w, cx + 15, baseY + 6, cz - 10, Material.BLUE_ICE);
        setBlock(w, cx + 15, baseY + 6, cz - 9,  Material.BLUE_ICE);
        setBlock(w, cx + 15, baseY + 6, cz - 5,  Material.BLUE_ICE);        // 4マス氷ジャンプ
        setBlock(w, cx + 15, baseY + 6, cz - 4,  Material.BLUE_ICE);
        setBlock(w, cx + 16, baseY + 7, cz - 1,  Material.PRISMARINE_BRICKS);
        setBlock(w, cx + 18, baseY + 7, cz + 1,  Material.IRON_BARS);       // 細い鉄格子渡り
        setBlock(w, cx + 16, baseY + 7, cz + 3,  Material.CYAN_STAINED_GLASS_PANE);
        setBlock(w, cx + 18, baseY + 7, cz + 5,  Material.IRON_BARS);
        setBlock(w, cx + 17, baseY + 8, cz + 8,  Material.PRISMARINE_BRICKS);
        setBlock(w, cx + 17, baseY + 8, cz + 12, Material.SEA_LANTERN);     // 4マス跳躍
        setBlock(w, cx + 15, baseY + 9, cz + 14, Material.PRISMARINE_BRICKS);

        // Checkpoint 2 (cp2): 3x3 at (cx + 15, baseY + 10, cz + 18)
        for (int dx = 14; dx <= 16; dx++) {
            for (int dz = 17; dz <= 19; dz++) {
                setBlock(w, cx + dx, baseY + 10, cz + dz, Material.PRISMARINE_BRICKS);
            }
        }
        setBlock(w, cx + 15, baseY + 10, cz + 18, Material.DIAMOND_BLOCK);
        setBlock(w, cx + 15, baseY + 11, cz + 18, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        setBlock(w, cx + 16, baseY + 11, cz + 19, Material.SOUL_LANTERN);
        Location cp2 = new Location(w, cx + 15.5, baseY + 11, cz + 18.5, 90f, 0f);

        // ── Stage 3: ハシゴ跳躍 ＆ ネオジャンプ (y = +11 .. +17) ──
        setBlock(w, cx + 11, baseY + 11, cz + 18, Material.DEEPSLATE_BRICKS);
        // ネオ・ラップ #1（壁回り込み）
        setBlock(w, cx + 9,  baseY + 12, cz + 18, Material.CHISELED_DEEPSLATE);
        setBlock(w, cx + 9,  baseY + 13, cz + 18, Material.CHISELED_DEEPSLATE);
        setBlock(w, cx + 8,  baseY + 11, cz + 18, Material.AMETHYST_BLOCK);
        setBlock(w, cx + 5,  baseY + 12, cz + 17, Material.DEEPSLATE_TILES);
        // ハシゴ壁 #1（東向きハシゴを登って上へ）
        for (int y = baseY + 12; y <= baseY + 14; y++) {
            setBlock(w, cx + 2, y, cz + 17, Material.POLISHED_BASALT);
            setLadder(w, cx + 3, y, cz + 17, BlockFace.EAST);
        }
        setBlock(w, cx - 2,  baseY + 14, cz + 17, Material.CRYING_OBSIDIAN); // 4マス跳躍
        setBlock(w, cx - 5,  baseY + 15, cz + 16, Material.DEEPSLATE_TILES);
        // ハシゴ壁 #2（南向きハシゴ）
        for (int y = baseY + 15; y <= baseY + 17; y++) {
            setBlock(w, cx - 7, y, cz + 14, Material.POLISHED_BASALT);
            setLadder(w, cx - 7, y, cz + 15, BlockFace.SOUTH);
        }
        setBlock(w, cx - 11, baseY + 17, cz + 14, Material.SEA_LANTERN);     // 4マス跳躍

        // Checkpoint 3 (cp3): 3x3 at (cx - 14, baseY + 17, cz + 11)
        for (int dx = -15; dx <= -13; dx++) {
            for (int dz = 10; dz <= 12; dz++) {
                setBlock(w, cx + dx, baseY + 17, cz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        setBlock(w, cx - 14, baseY + 17, cz + 11, Material.NETHERITE_BLOCK);
        setBlock(w, cx - 14, baseY + 18, cz + 11, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        setBlock(w, cx - 15, baseY + 18, cz + 10, Material.SOUL_LANTERN);
        Location cp3 = new Location(w, cx - 13.5, baseY + 18, cz + 11.5, 180f, 0f);

        // ── Stage 4: 蒼空クリスタル極限昇竜 (y = +18 .. +22) ──
        setBlock(w, cx - 14, baseY + 18, cz + 7, Material.AMETHYST_BLOCK);
        setBlock(w, cx - 14, baseY + 18, cz + 4, Material.END_ROD);         // エンドロッド超精密渡り
        setBlock(w, cx - 12, baseY + 18, cz + 2, Material.END_ROD);
        setBlock(w, cx - 10, baseY + 19, cz,     Material.SEA_LANTERN);
        setBlock(w, cx - 10, baseY + 19, cz - 4, Material.PURPLE_STAINED_GLASS); // 4マス跳躍
        // 低天井ヘッドヒッター跳躍（y = baseY + 22 の天井下を潜り抜ける）
        setBlock(w, cx - 9,  baseY + 22, cz - 5, Material.OBSIDIAN);
        setBlock(w, cx - 8,  baseY + 22, cz - 6, Material.OBSIDIAN);
        setBlock(w, cx - 7,  baseY + 19, cz - 6, Material.AMETHYST_BLOCK);
        setBlock(w, cx - 4,  baseY + 20, cz - 7, Material.MAGENTA_STAINED_GLASS);
        setBlock(w, cx - 2,  baseY + 20, cz - 5, Material.IRON_BARS);
        setBlock(w, cx + 1,  baseY + 21, cz - 5, Material.AMETHYST_BLOCK);
        // ネオ・ラップ #2（最終試練の壁回り込み）
        setBlock(w, cx + 1,  baseY + 22, cz - 3, Material.PURPUR_PILLAR);
        setBlock(w, cx + 1,  baseY + 23, cz - 3, Material.PURPUR_PILLAR);
        setBlock(w, cx + 1,  baseY + 21, cz - 2, Material.GOLD_BLOCK);

        // Goal Summit Shrine (cp4): 5x5 at (cx, baseY + 22, cz + 2)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = 0; dz <= 4; dz++) {
                boolean rim = (Math.abs(dx) == 2 || dz == 0 || dz == 4);
                setBlock(w, cx + dx, baseY + 22, cz + dz, rim ? Material.GOLD_BLOCK : Material.QUARTZ_BRICKS);
            }
        }
        setBlock(w, cx, baseY + 22, cz + 2, Material.EMERALD_BLOCK);
        setBlock(w, cx, baseY + 23, cz + 2, Material.HEAVY_WEIGHTED_PRESSURE_PLATE);
        setBlock(w, cx, baseY + 22, cz + 4, Material.IRON_BLOCK);
        setBlock(w, cx, baseY + 23, cz + 4, Material.BEACON);
        setBlock(w, cx - 2, baseY + 23, cz, Material.END_ROD);
        setBlock(w, cx + 2, baseY + 23, cz, Material.END_ROD);
        setBlock(w, cx - 2, baseY + 23, cz + 4, Material.END_ROD);
        setBlock(w, cx + 2, baseY + 23, cz + 4, Material.END_ROD);
        Location cp4 = new Location(w, cx + 0.5, baseY + 23, cz + 2.5, 0f, 0f);

        waitingParkourCheckpoints.add(cp0);
        waitingParkourCheckpoints.add(cp1);
        waitingParkourCheckpoints.add(cp2);
        waitingParkourCheckpoints.add(cp3);
        waitingParkourCheckpoints.add(cp4);

        // 旧ホログラム掃除
        for (Entity e : w.getNearbyEntities(new Location(w, cx + 0.5, baseY + 12, cz + 0.5), 44, 34, 44)) {
            if (e instanceof TextDisplay) e.remove();
        }

        // 待機ロビースポーン（中央噴水の南側）
        Location waitSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 8.5, 180f, 0f);
        this.waitingLobbySpawn = waitSpawn;
        arenaSlots.put(ArenaType.WAITING_LOBBY, new ArrayList<>(List.of(
                new ArenaSlot(waitSpawn.clone(), waitSpawn.clone(), List.of())
        )));

        spawnHologram(new Location(w, cx + 0.5, baseY + 4.3, cz + 0.5),
                "§b§l✨ 異世界冒険者×人狼 待機ロビー\n§f手元の『🧭 参加者メニュー』で表示名・観戦切替・ルールを確認！\n§e北のスタートゲートから『天空アスレチック』に挑戦しよう！");
        spawnHologram(new Location(w, lx + 0.5, baseY + 3.4, lz + 0.5),
                "§d§l☕ 天空ラウンジ\n§7開始までゆったり交流・準備をしよう！");
        spawnHologram(new Location(w, jx + 0.5, baseY + 2.8, jz + 0.5),
                "§a§l🚀 天空ジャンプ台\n§f乗ると展望ガラスデッキへ大ジャンプ！");
        spawnHologram(cp0.clone().add(0, 2.3, 0),
                "§a§l🏃 天空アスレチック START！（全4ステージ・上級仕様）\n§f落ちてしまっても自動でチェックポイントへ復帰！");
        spawnHologram(cp1.clone().add(0, 2.2, 0),
                "§e§l🚩 チェックポイント 1（氷・細柱エリア突入）");
        spawnHologram(cp2.clone().add(0, 2.2, 0),
                "§b§l🚩 チェックポイント 2（ハシゴ・ネオエリア突入）");
        spawnHologram(cp3.clone().add(0, 2.2, 0),
                "§5§l🚩 チェックポイント 3（最終クリスタル昇竜エリア）");
        spawnHologram(cp4.clone().add(0, 2.6, 0),
                "§6§l🏆 天空アスレチック GOAL！\n§f踏むとクリアタイム記録＆花火でお祝い！");
    }

    private void buildFountainGazebo(World w, int cx, int baseY, int cz,
                                     Material pillarMat, Material archMat, Material trimMat, boolean soulLantern) {
        int[][] posts = {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}};
        for (int[] p : posts) {
            int px = cx + p[0], pz = cz + p[1];
            setBlock(w, px, baseY + 1, pz, trimMat);
            setPillar(w, px, baseY + 2, baseY + 6, pz, pillarMat);
            setBlock(w, px, baseY + 7, pz, archMat);
        }
        // 四辺のアーチ梁と吊りランタン
        for (int d = -2; d <= 2; d++) {
            int ay = baseY + 7 + (Math.abs(d) <= 1 ? 1 : 0);
            setBlock(w, cx + d, ay, cz - 3, archMat);
            setBlock(w, cx + d, ay, cz + 3, archMat);
            setBlock(w, cx - 3, ay, cz + d, archMat);
            setBlock(w, cx + 3, ay, cz + d, archMat);
        }
        setHangingLantern(w, cx, baseY + 7, cz - 3, soulLantern);
        setHangingLantern(w, cx, baseY + 7, cz + 3, soulLantern);
        setHangingLantern(w, cx - 3, baseY + 7, cz, soulLantern);
        setHangingLantern(w, cx + 3, baseY + 7, cz, soulLantern);
        // 王冠型ドーム交差リブ（中央ビーコン光柱は貫通するよう (cx,cz) は空ける）
        for (int d = -2; d <= 2; d++) {
            if (d == 0) continue;
            setBlock(w, cx + d, baseY + 9, cz, trimMat);
            setBlock(w, cx, baseY + 9, cz + d, trimMat);
        }
        setBlock(w, cx - 1, baseY + 10, cz, archMat);
        setBlock(w, cx + 1, baseY + 10, cz, archMat);
        setBlock(w, cx, baseY + 10, cz - 1, archMat);
        setBlock(w, cx, baseY + 10, cz + 1, archMat);
    }

    private void buildFloatingCrystalIslet(World w, int ix, int iy, int iz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                setBlock(w, ix + dx, iy, iz + dz, Material.MOSS_BLOCK);
            }
        }
        setBlock(w, ix, iy - 1, iz, Material.DEEPSLATE);
        setBlock(w, ix, iy - 2, iz, Material.COBBLED_DEEPSLATE);
        setBlock(w, ix, iy + 1, iz, Material.AMETHYST_BLOCK);
        setBlock(w, ix, iy + 2, iz, Material.SEA_LANTERN);
        setBlock(w, ix, iy + 3, iz, Material.AMETHYST_CLUSTER);
        setHangingLantern(w, ix, iy - 3, iz, false);
    }

    private boolean isNearWaitingFeature(int dx, int dz) {
        // 橋の出入口(z≈0)・南ガラス展望デッキ(z>=15, |x|<=4)・アスレ外縁CP付近はコロネードを空ける
        if (Math.abs(dz) <= 2) return true;
        if (Math.abs(dx) <= 4 && dz >= 15) return true;
        if (dx >= 12 && (dz <= -12 || dz >= 15)) return true;
        if (dx <= -12 && dz >= 9 && dz <= 15) return true;
        return false;
    }

    private void buildSatelliteGardenIslet(World w, int ix, int baseY, int iz, boolean westSide) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int r2 = dx * dx + dz * dz;
                if (r2 <= 18) {
                    setBlock(w, ix + dx, baseY, iz + dz, r2 <= 4 ? Material.MOSS_BLOCK : Material.GRASS_BLOCK);
                    setBlock(w, ix + dx, baseY - 1, iz + dz, Material.STONE);
                }
                if (r2 <= 9) {
                    setBlock(w, ix + dx, baseY - 2, iz + dz, Material.DEEPSLATE);
                }
                if (r2 <= 3) {
                    setBlock(w, ix + dx, baseY - 3, iz + dz, Material.COBBLED_DEEPSLATE);
                }
            }
        }
        buildCherryTree(w, ix, baseY, iz);
        int wfX = westSide ? ix - 4 : ix + 4;
        setBlock(w, wfX, baseY - 1, iz, Material.SEA_LANTERN);
        for (int y = baseY; y >= baseY - 10; y--) {
            setBlock(w, wfX, y, iz, Material.WATER);
        }
        // 本島とつなぐクォーツ＆プリズマリンの架け橋
        int bridgeStart = westSide ? ix + 4 : ix - 8;
        int bridgeEnd = westSide ? ix + 8 : ix - 4;
        for (int bx = bridgeStart; bx <= bridgeEnd; bx++) {
            setBlock(w, bx, baseY, iz - 1, Material.PRISMARINE_BRICKS);
            setBlock(w, bx, baseY, iz, Material.SMOOTH_QUARTZ);
            setBlock(w, bx, baseY, iz + 1, Material.PRISMARINE_BRICKS);
            setBlock(w, bx, baseY + 1, iz - 1, Material.DIORITE_WALL);
            setBlock(w, bx, baseY + 1, iz + 1, Material.DIORITE_WALL);
        }
    }

    private void buildCherryTree(World w, int tx, int baseY, int tz) {
        for (int y = baseY + 1; y <= baseY + 5; y++) {
            setBlock(w, tx, y, tz, Material.CHERRY_LOG);
        }
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = 4; dy <= 6; dy++) {
                    int dist = Math.abs(dx) + Math.abs(dz);
                    if (dy == 6 && dist > 3) continue;
                    if (dist > 4) continue;
                    setBlock(w, tx + dx, baseY + dy, tz + dz, Material.CHERRY_LEAVES);
                }
            }
        }
        setBlock(w, tx, baseY + 7, tz, Material.CHERRY_LEAVES);
        setHangingLantern(w, tx + 2, baseY + 3, tz, false);
        setHangingLantern(w, tx - 2, baseY + 3, tz, false);
    }

    // ════════════════════════════════════════════════════════════
    //  1. ギルド広場（45x45 王都ギルド広場 - 建築ディテール強化版）
    // ════════════════════════════════════════════════════════════
    private void buildGuildLobby(World w, int cx, int baseY, int cz) {
        int half = 22; // 45x45
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 6,
                Material.STONE_BRICKS, Material.POLISHED_ANDESITE, Material.STONE_BRICKS, Material.CHISELED_STONE_BRICKS);
        clearVolume(w, cx, baseY, cz, half + 2, 13, 28);
        addPerimeterBarriers(w, cx, cz, half, baseY + 7, baseY + 11);

        // 城壁の凹凸胸壁＆装飾アーチ＆吊りランタン
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                int dx = x - cx, dz = z - cz;
                boolean border = (Math.abs(dx) == half || Math.abs(dz) == half);
                if (border) {
                    if (((x + z) & 1) == 0) {
                        setBlock(w, x, baseY + 7, z, Material.STONE_BRICK_WALL);
                    }
                    if ((Math.abs(dx) % 6 == 0 || Math.abs(dz) % 6 == 0) && !(Math.abs(dx) == half && Math.abs(dz) == half)) {
                        setPillar(w, x, baseY + 1, baseY + 6, z, Material.SPRUCE_LOG);
                        int inX = dx == -half ? x + 1 : (dx == half ? x - 1 : x);
                        int inZ = dz == -half ? z + 1 : (dz == half ? z - 1 : z);
                        setBlock(w, inX, baseY + 5, inZ, Material.SPRUCE_FENCE);
                        setHangingLantern(w, inX, baseY + 4, inZ, false);
                    }
                }
            }
        }

        // 放射状の大通り＋モザイク広場舗装＋水たまり鏡面アクセント
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz);
                boolean puddle = (Math.abs(dx) == 6 && Math.abs(dz) >= 4 && Math.abs(dz) <= 5)
                        || (Math.abs(dz) == 7 && Math.abs(dx) >= 3 && Math.abs(dx) <= 4);
                Material floorMat;
                if (puddle) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.POLISHED_DEEPSLATE);
                    floorMat = Material.LIGHT_BLUE_STAINED_GLASS;
                } else if (ax <= 2 || az <= 2) {
                    floorMat = (ax == 2 || az == 2) ? Material.POLISHED_DEEPSLATE
                            : ((ax == 0 || az == 0) ? Material.CHISELED_QUARTZ_BLOCK : Material.SMOOTH_QUARTZ);
                } else if (ax <= 6 && az <= 6) {
                    floorMat = ((dx + dz) & 1) == 0 ? Material.POLISHED_DIORITE : Material.CALCITE;
                } else if (ax >= 17 || az >= 17) {
                    floorMat = ((dx + dz) & 1) == 0 ? Material.MOSSY_STONE_BRICKS : Material.SPRUCE_PLANKS;
                } else {
                    floorMat = ((dx + dz) % 3 == 0) ? Material.POLISHED_ANDESITE
                            : (((dx + dz) & 1) == 0 ? Material.STONE_BRICKS : Material.CRACKED_STONE_BRICKS);
                }
                setBlock(w, cx + dx, baseY, cz + dz, floorMat);
            }
        }

        // 中央のプリズマリン＆水色クリスタル王都噴水モニュメント
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dz));
                if (dist == 3) {
                    BlockFace face = (dz == -3) ? BlockFace.SOUTH : (dz == 3 ? BlockFace.NORTH : (dx < 0 ? BlockFace.EAST : BlockFace.WEST));
                    setStair(w, cx + dx, baseY + 1, cz + dz, Material.QUARTZ_STAIRS, face, Stairs.Half.BOTTOM);
                } else if (dist == 2 || dist == 1) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY + 1, cz + dz, Material.WATER);
                }
            }
        }
        setBlock(w, cx, baseY, cz, Material.PRISMARINE_BRICKS);
        setBlock(w, cx, baseY + 1, cz, Material.SEA_LANTERN);
        setBlock(w, cx, baseY + 2, cz, Material.LIGHT_BLUE_STAINED_GLASS);
        setBlock(w, cx, baseY + 3, cz, Material.BEACON);
        buildFountainGazebo(w, cx, baseY, cz, Material.QUARTZ_PILLAR, Material.PRISMARINE_BRICKS, Material.GOLD_BLOCK, false);

        // 城壁内側の王都バナー垂れ幕装飾
        for (int d : new int[]{-12, -6, 6, 12}) {
            for (int y = baseY + 3; y <= baseY + 5; y++) {
                Material wool = (y == baseY + 3) ? Material.YELLOW_WOOL : Material.BLUE_WOOL;
                setBlock(w, cx + d, y, cz + half - 1, wool);
                setBlock(w, cx - half + 1, y, cz + d, wool);
                setBlock(w, cx + half - 1, y, cz + d, wool);
            }
        }

        // 広場四隅の豪華な桜の街路樹
        int[][] plazaTrees = {{-16, -6}, {16, -6}, {-16, 7}, {16, 7}};
        for (int[] pt : plazaTrees) {
            buildCherryTree(w, cx + pt[0], baseY, cz + pt[1]);
        }

        // 4隅の見張り塔（控壁＋アーチ窓＋尖塔屋根＋ランタン）
        int[][] watchTowers = {{-18, -18}, {18, -18}, {-18, 18}, {18, 18}};
        for (int[] t : watchTowers) {
            int tx = cx + t[0], tz = cz + t[1];
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                    boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    if (corner) {
                        setPillar(w, tx + dx, baseY + 1, baseY + 8, tz + dz, Material.SPRUCE_LOG);
                        setBlock(w, tx + dx, baseY + 1, tz + dz, Material.CHISELED_STONE_BRICKS);
                    } else if (edge) {
                        for (int y = baseY + 1; y <= baseY + 8; y++) {
                            Material mat = (y >= baseY + 4 && y <= baseY + 5 && (dx == 0 || dz == 0))
                                    ? Material.CYAN_STAINED_GLASS_PANE : Material.DEEPSLATE_BRICKS;
                            setBlock(w, tx + dx, y, tz + dz, mat);
                        }
                    }
                    setBlock(w, tx + dx, baseY + 9, tz + dz, Material.DEEPSLATE_TILES);
                }
            }
            // 尖塔ピラミッド屋根
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.abs(dx) == 3 && Math.abs(dz) == 3) continue;
                    if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                        setSlab(w, tx + dx, baseY + 9, tz + dz, Material.DEEPSLATE_TILE_SLAB, Slab.Type.TOP);
                    }
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    setBlock(w, tx + dx, baseY + 10, tz + dz, Material.SPRUCE_PLANKS);
                }
            }
            setBlock(w, tx, baseY + 11, tz, Material.SPRUCE_FENCE);
            setBlock(w, tx, baseY + 12, tz, Material.SPRUCE_FENCE);
            setBlock(w, tx, baseY + 13, tz, Material.END_ROD);
            // 塔のフラッグ＆張り出し持ち送り装飾
            int flagDir = (t[0] < 0) ? 1 : -1;
            setBlock(w, tx + flagDir, baseY + 12, tz, Material.RED_WOOL);
            setBlock(w, tx + flagDir * 2, baseY + 12, tz, Material.YELLOW_WOOL);
            setBlock(w, tx + flagDir, baseY + 11, tz, Material.RED_WOOL);
            setHangingLantern(w, tx + flagDir * 3, baseY + 8, tz, false);
        }

        // 北側：2階建て木骨造ギルド本部＋ステンドグラス窓＋天高く聳える黄金時計塔
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -20; dz <= -12; dz++) {
                setBlock(w, cx + dx, baseY, cz + dz, (Math.abs(dx) <= 2 && dz >= -14) ? Material.POLISHED_ANDESITE : Material.DARK_OAK_PLANKS);
            }
        }
        // 太い木骨柱＋2階構造フレーム
        for (int dx : new int[]{-6, -3, 3, 6}) {
            for (int dz : new int[]{-19, -13}) {
                setPillar(w, cx + dx, baseY + 1, baseY + 10, cz + dz, Material.SPRUCE_LOG);
            }
        }
        // 背面・側面の木骨壁＋色とりどりの発光ステンドグラス窓
        for (int dx = -6; dx <= 6; dx++) {
            for (int y = baseY + 1; y <= baseY + 10; y++) {
                Material wallMat;
                if (y >= baseY + 7 && y <= baseY + 9 && (Math.abs(dx) <= 1 || Math.abs(dx) == 4 || Math.abs(dx) == 5)) {
                    wallMat = (y == baseY + 8 && dx == 0) ? Material.YELLOW_STAINED_GLASS
                            : (Math.abs(dx) >= 4 ? Material.PURPLE_STAINED_GLASS : Material.ORANGE_STAINED_GLASS);
                    setBlock(w, cx + dx, y, cz - 20, Material.GLOWSTONE);
                } else if (y >= baseY + 4 && y <= baseY + 5 && Math.abs(dx) <= 1) {
                    wallMat = Material.YELLOW_STAINED_GLASS;
                    setBlock(w, cx + dx, y, cz - 20, Material.GLOWSTONE);
                } else if (y >= baseY + 2 && y <= baseY + 3 && Math.abs(dx) <= 2) {
                    wallMat = Material.BOOKSHELF;
                } else if (y == baseY + 1 || y == baseY + 6) {
                    wallMat = (y == baseY + 1) ? Material.STONE_BRICKS : Material.SPRUCE_LOG;
                } else {
                    wallMat = Material.WHITE_TERRACOTTA;
                }
                setBlock(w, cx + dx, y, cz - 19, wallMat);
            }
        }
        // 側面壁＋正面2階アーチ窓（受付カウンターの邪魔をしない高所 y>=baseY+6）
        for (int dz = -18; dz <= -14; dz++) {
            for (int y = baseY + 1; y <= baseY + 10; y++) {
                Material sideMat = (y == baseY + 1) ? Material.STONE_BRICKS
                        : ((y == baseY + 6) ? Material.SPRUCE_LOG : ((y >= baseY + 7 && y <= baseY + 8 && dz == -16) ? Material.ORANGE_STAINED_GLASS : Material.WHITE_TERRACOTTA));
                setBlock(w, cx - 6, y, cz + dz, sideMat);
                setBlock(w, cx + 6, y, cz + dz, sideMat);
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            for (int y = baseY + 6; y <= baseY + 10; y++) {
                if (Math.abs(dx) == 3) continue;
                Material fMat = (y == baseY + 6) ? Material.SPRUCE_LOG
                        : ((y >= baseY + 7 && y <= baseY + 9 && (Math.abs(dx) <= 1 || Math.abs(dx) == 4 || Math.abs(dx) == 5))
                                ? ((dx == 0 && y == baseY + 8) ? Material.YELLOW_STAINED_GLASS : Material.ORANGE_STAINED_GLASS)
                                : Material.WHITE_TERRACOTTA);
                setBlock(w, cx + dx, y, cz - 13, fMat);
                if (fMat == Material.ORANGE_STAINED_GLASS || fMat == Material.YELLOW_STAINED_GLASS) {
                    setBlock(w, cx + dx, y, cz - 14, Material.GLOWSTONE);
                }
            }
        }
        // 2階上の切妻大屋根（y = baseY + 10 .. baseY + 14）
        for (int dz = -20; dz <= -11; dz++) {
            for (int layer = 0; layer <= 6; layer++) {
                int rxL = cx - 7 + layer;
                int rxR = cx + 7 - layer;
                int ry = baseY + 10 + (layer / 2);
                if (rxL < rxR) {
                    setStair(w, rxL, ry, cz + dz, Material.DEEPSLATE_TILE_STAIRS, BlockFace.EAST, Stairs.Half.BOTTOM);
                    setStair(w, rxR, ry, cz + dz, Material.DEEPSLATE_TILE_STAIRS, BlockFace.WEST, Stairs.Half.BOTTOM);
                } else if (rxL == rxR) {
                    setBlock(w, rxL, ry + 1, cz + dz, Material.SPRUCE_PLANKS);
                }
            }
        }
        // 受付カウンター＆装飾
        for (int dx = -3; dx <= 3; dx++) {
            setSlab(w, cx + dx, baseY + 1, cz - 16, Material.SPRUCE_SLAB, Slab.Type.TOP);
        }
        setBlock(w, cx - 4, baseY + 1, cz - 13, Material.LECTERN);
        setBlock(w, cx + 4, baseY + 1, cz - 13, Material.LECTERN);
        setBlock(w, cx - 5, baseY + 1, cz - 12, Material.STONE_BRICKS);
        setBlock(w, cx - 5, baseY + 2, cz - 12, Material.CAMPFIRE);
        setBlock(w, cx + 5, baseY + 1, cz - 12, Material.STONE_BRICKS);
        setBlock(w, cx + 5, baseY + 2, cz - 12, Material.CAMPFIRE);
        setHangingLantern(w, cx - 3, baseY + 5, cz - 13, false);
        setHangingLantern(w, cx + 3, baseY + 5, cz - 13, false);

        // ギルド本部・荘厳な大時計塔スパイア (y = baseY + 13 .. baseY + 24)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -18; dz <= -14; dz++) {
                boolean edge = (Math.abs(dx) == 2 || dz == -18 || dz == -14);
                boolean corner = (Math.abs(dx) == 2 && (dz == -18 || dz == -14));
                if (edge) {
                    for (int y = baseY + 13; y <= baseY + 18; y++) {
                        Material mat;
                        if (corner) mat = Material.SPRUCE_LOG;
                        else if (dx == 0 && (dz == -14 || dz == -18) && y == baseY + 16) mat = Material.GLOWSTONE;
                        else if (Math.abs(dx) <= 1 && (dz == -14 || dz == -18) && y >= baseY + 15 && y <= baseY + 17) mat = Material.GOLD_BLOCK;
                        else if (Math.abs(dx) == 2 && dz == -16 && y == baseY + 16) mat = Material.GLOWSTONE;
                        else if (Math.abs(dx) == 2 && dz >= -17 && dz <= -15 && y >= baseY + 15 && y <= baseY + 17) mat = Material.GOLD_BLOCK;
                        else mat = Material.DEEPSLATE_BRICKS;
                        setBlock(w, cx + dx, y, cz + dz, mat);
                    }
                }
                setBlock(w, cx + dx, baseY + 19, cz + dz, Material.DEEPSLATE_TILES);
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -17; dz <= -15; dz++) {
                setBlock(w, cx + dx, baseY + 20, cz + dz, Material.DEEPSLATE_TILES);
                setBlock(w, cx + dx, baseY + 21, cz + dz, Material.DEEPSLATE_BRICKS);
            }
        }
        setBlock(w, cx, baseY + 22, cz - 16, Material.GOLD_BLOCK);
        setBlock(w, cx, baseY + 23, cz - 16, Material.SPRUCE_FENCE);
        setBlock(w, cx, baseY + 24, cz - 16, Material.END_ROD);

        // 西側：リアルタイム出撃掲示ボード（アーチ柱＆ソウルランタン）
        for (int dz = -6; dz <= 6; dz++) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                setBlock(w, cx - 19, y, cz + dz, (Math.abs(dz) == 6 || Math.abs(dz) == 5) ? Material.SPRUCE_LOG : Material.DEEPSLATE_TILES);
            }
            setStair(w, cx - 19, baseY + 6, cz + dz, Material.DEEPSLATE_TILE_STAIRS, BlockFace.EAST, Stairs.Half.BOTTOM);
        }
        setBlock(w, cx - 18, baseY + 4, cz - 5, Material.SOUL_LANTERN);
        setBlock(w, cx - 18, baseY + 4, cz + 5, Material.SOUL_LANTERN);

        // 東側：推理・合図ルール碑文壁
        for (int dz = -6; dz <= 6; dz++) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                setBlock(w, cx + 19, y, cz + dz, (Math.abs(dz) == 6 || Math.abs(dz) == 5) ? Material.SPRUCE_LOG : Material.CHISELED_STONE_BRICKS);
            }
            setStair(w, cx + 19, baseY + 6, cz + dz, Material.STONE_BRICK_STAIRS, BlockFace.WEST, Stairs.Half.BOTTOM);
        }
        setBlock(w, cx + 18, baseY + 4, cz - 5, Material.LANTERN);
        setBlock(w, cx + 18, baseY + 4, cz + 5, Material.LANTERN);

        // 南西：ギルド装備屋（赤×白テント＋石造り鍛冶炉・煙突）
        buildMarketStall(w, cx - 12, baseY, cz + 13, Material.RED_WOOL, Material.WHITE_WOOL);
        // 北西・北東：王都マーケット追加屋台（青×白 / 緑×白）
        buildMarketStall(w, cx - 12, baseY, cz - 15, Material.BLUE_WOOL, Material.WHITE_WOOL);
        buildMarketStall(w, cx + 12, baseY, cz - 15, Material.LIME_WOOL, Material.WHITE_WOOL);
        setBlock(w, cx - 12, baseY + 1, cz - 15, Material.BARREL);
        setBlock(w, cx + 12, baseY + 1, cz - 15, Material.BARREL);
        setPillar(w, cx - 15, baseY + 1, baseY + 7, cz + 15, Material.STONE_BRICKS);
        setBlock(w, cx - 15, baseY + 1, cz + 15, Material.BLAST_FURNACE);
        setBlock(w, cx - 15, baseY + 8, cz + 15, Material.CAMPFIRE);
        setBlock(w, cx - 14, baseY + 1, cz + 15, Material.ANVIL);
        setBlock(w, cx - 10, baseY + 1, cz + 15, Material.GRINDSTONE);
        setBlock(w, cx - 9, baseY + 1, cz + 15, Material.CAULDRON);

        // 南東：ギルド鑑定士（紫×赤紫魔導テント＋アメジスト尖塔＋魔法床）
        buildMarketStall(w, cx + 12, baseY, cz + 13, Material.PURPLE_WOOL, Material.MAGENTA_WOOL);
        setBlock(w, cx + 10, baseY + 1, cz + 15, Material.ENCHANTING_TABLE);
        setBlock(w, cx + 14, baseY + 1, cz + 15, Material.AMETHYST_BLOCK);
        setBlock(w, cx + 14, baseY + 2, cz + 15, Material.AMETHYST_CLUSTER);
        setBlock(w, cx + 15, baseY + 1, cz + 15, Material.BOOKSHELF);
        setBlock(w, cx + 15, baseY + 2, cz + 15, Material.CANDLE);
        setBlock(w, cx + 9, baseY + 1, cz + 15, Material.SOUL_LANTERN);
        setBlock(w, cx + 12, baseY - 1, cz + 13, Material.SEA_LANTERN);
        setBlock(w, cx + 12, baseY, cz + 13, Material.PURPLE_STAINED_GLASS);

        // 街灯＋木製ベンチ＋花壇プランター
        int[][] lamps = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}};
        for (int[] lp : lamps) {
            int lx = cx + lp[0], lz = cz + lp[1];
            setBlock(w, lx, baseY + 1, lz, Material.CHISELED_STONE_BRICKS);
            setPillar(w, lx, baseY + 2, baseY + 4, lz, Material.SPRUCE_FENCE);
            setBlock(w, lx, baseY + 5, lz, Material.LANTERN);
        }
        int[][] planters = {{-6, -10}, {6, -10}, {-10, -4}, {10, -4}, {-10, 4}, {10, 4}};
        for (int[] pl : planters) {
            setBlock(w, cx + pl[0], baseY + 1, cz + pl[1], Material.MOSS_BLOCK);
            setBlock(w, cx + pl[0], baseY + 2, cz + pl[1], Material.FLOWERING_AZALEA);
        }
        // ベンチ
        setStair(w, cx - 5, baseY + 1, cz + 4, Material.SPRUCE_STAIRS, BlockFace.NORTH, Stairs.Half.BOTTOM);
        setStair(w, cx - 4, baseY + 1, cz + 4, Material.SPRUCE_STAIRS, BlockFace.NORTH, Stairs.Half.BOTTOM);
        setStair(w, cx + 4, baseY + 1, cz + 4, Material.SPRUCE_STAIRS, BlockFace.NORTH, Stairs.Half.BOTTOM);
        setStair(w, cx + 5, baseY + 1, cz + 4, Material.SPRUCE_STAIRS, BlockFace.NORTH, Stairs.Half.BOTTOM);

        // ギルド広場スポーン
        Location lobbyCenter = new Location(w, cx + 0.5, baseY + 1, cz + 6.5, 180f, 0f);
        this.lobbySpawn = lobbyCenter;
        arenaSlots.put(ArenaType.GUILD_LOBBY, new ArrayList<>(List.of(
                new ArenaSlot(lobbyCenter.clone(), lobbyCenter.clone(), List.of())
        )));

        // 旧NPC・旧ホログラムを完全削除
        for (Entity e : w.getNearbyEntities(new Location(w, cx + 0.5, baseY + 4, cz + 0.5), 34, 24, 34)) {
            if (e instanceof TextDisplay) {
                e.remove();
            } else if (e instanceof Villager v && v.customName() != null) {
                String n = PlainTextComponentSerializer.plainText().serialize(v.customName());
                if (n.equals("ギルド装備屋") || n.equals("ギルド係員") || n.equals("ギルド鑑定士")) {
                    v.remove();
                }
            }
        }

        spawnNpc(new Location(w, cx + 0.5, baseY + 1, cz - 14.5, 0f, 0f), "ギルド係員", Villager.Profession.LIBRARIAN);
        spawnNpc(new Location(w, cx - 12.0, baseY + 1, cz + 12.5, 180f, 0f), "ギルド装備屋", Villager.Profession.WEAPONSMITH);
        spawnNpc(new Location(w, cx + 12.0, baseY + 1, cz + 12.5, 180f, 0f), "ギルド鑑定士", Villager.Profession.CARTOGRAPHER);

        spawnHologram(new Location(w, cx + 0.5, baseY + 3.45, cz - 14.5),
                "§e§l📜 ギルド係員\n§f右クリックでクエスト受注・ランク昇格・出撃台帳");

        TextDisplay liveTd = spawnHologram(new Location(w, cx - 16.5, baseY + 3.6, cz + 0.5),
                "§b§l📡 ギルド出撃状況（リアルタイム）\n§7北の『ギルド係員』に話しかけてクエストへ出発！");
        this.liveStatusHologramId = liveTd.getUniqueId();

        spawnHologram(new Location(w, cx + 16.5, baseY + 3.6, cz + 0.5),
                "§a§l💡 推理＆合図ガイド\n§f📡 手元の『合図コンパス』で連携・帰還・出撃台帳を確認\n§f📖 係員＆合図メニューから出撃アリバイを照合\n§c💀 死体樽はスニーク+右クリックで現場痕跡を鑑識！");

        spawnHologram(new Location(w, cx - 12.0, baseY + 3.45, cz + 12.5),
                "§e§l⚔ ギルド装備屋\n§f武器・防具・魔法・偵察アイテム\n§5(魔族はスニーク+右クリックで闇市)");

        spawnHologram(new Location(w, cx + 12.0, baseY + 3.45, cz + 12.5),
                "§d§l🔮 ギルド鑑定士\n§f秘宝を右クリック鑑定 / スニーク+右クリックで一括鑑定！");
    }

    private void buildMarketStall(World w, int sx, int baseY, int sz, Material woolA, Material woolB) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                setBlock(w, sx + dx, baseY, sz + dz, Material.SPRUCE_PLANKS);
                boolean post = Math.abs(dx) == 3 && Math.abs(dz) == 2;
                if (post) {
                    setPillar(w, sx + dx, baseY + 1, baseY + 4, sz + dz, Material.OAK_LOG);
                }
                int roofY = baseY + 5 + (Math.abs(dz) <= 1 ? 1 : 0);
                setBlock(w, sx + dx, roofY, sz + dz, ((dx + 3) % 2 == 0) ? woolA : woolB);
            }
        }
        setHangingLantern(w, sx - 2, baseY + 4, sz - 2, false);
        setHangingLantern(w, sx + 2, baseY + 4, sz - 2, false);
    }

    private TextDisplay spawnHologram(Location loc, String text) {
        TextDisplay td = (TextDisplay) loc.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        td.text(Component.text(text));
        td.setBillboard(Display.Billboard.CENTER);
        td.setLineWidth(320);
        td.setBackgroundColor(Color.fromARGB(185, 15, 20, 35));
        return td;
    }

    private void spawnNpc(Location loc, String name, Villager.Profession prof) {
        Villager v = (Villager) loc.getWorld().spawnEntity(loc, EntityType.VILLAGER);
        v.customName(Component.text(name, NamedTextColor.GREEN));
        v.setCustomNameVisible(false);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setProfession(prof);
        v.setSilent(true);
    }

    // ════════════════════════════════════════════════════════════
    //  2. 草原の遺跡 (43x43 / 内側|dx|<=12,|dz|<=12は完全フラット)
    // ════════════════════════════════════════════════════════════
    private void buildMeadowRuins(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 9,
                Material.GRASS_BLOCK, Material.MOSS_BLOCK, Material.MOSSY_STONE_BRICKS, Material.CHISELED_STONE_BRICKS);
        addPerimeterBarriers(w, cx, cz, half, baseY + 10, baseY + 14);

        // フラットな石畳の十字路＋外縁水路リング(|d|==13)
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz);
                if ((ax == 13 && az <= 13) || (az == 13 && ax <= 13)) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.CYAN_STAINED_GLASS : Material.LIGHT_BLUE_STAINED_GLASS);
                } else if (ax <= 2 || az <= 2) {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) % 3 == 0) ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS);
                } else if (ax <= 12 && az <= 12) {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.GRASS_BLOCK : Material.MOSS_BLOCK);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx * dz) % 5 == 0) ? Material.MOSSY_COBBLESTONE : Material.GRASS_BLOCK);
                }
            }
        }

        // 外壁の古城アーチ＆垂れ下がる花ツタ装飾
        for (int d = -18; d <= 18; d += 6) {
            setPillar(w, cx - half, baseY + 1, baseY + 9, cz + d, Material.STONE_BRICK_WALL);
            setPillar(w, cx + half, baseY + 1, baseY + 9, cz + d, Material.STONE_BRICK_WALL);
            setPillar(w, cx + d, baseY + 1, baseY + 9, cz - half, Material.STONE_BRICK_WALL);
            setPillar(w, cx + d, baseY + 1, baseY + 9, cz + half, Material.STONE_BRICK_WALL);
            // 内側へ垂れ下がるツツジ花ツタ＆光源
            for (int ly = baseY + 6; ly <= baseY + 9; ly++) {
                setBlock(w, cx - half + 1, ly, cz + d, Material.FLOWERING_AZALEA_LEAVES);
                setBlock(w, cx + half - 1, ly, cz + d, Material.FLOWERING_AZALEA_LEAVES);
                setBlock(w, cx + d, ly, cz - half + 1, Material.FLOWERING_AZALEA_LEAVES);
                setBlock(w, cx + d, ly, cz + half - 1, Material.FLOWERING_AZALEA_LEAVES);
            }
            setHangingLantern(w, cx - half + 1, baseY + 5, cz + d, false);
            setHangingLantern(w, cx + half - 1, baseY + 5, cz + d, false);
            setHangingLantern(w, cx + d, baseY + 5, cz - half + 1, false);
            setHangingLantern(w, cx + d, baseY + 5, cz + half - 1, false);
        }

        // 外周リング (|d| >= 15): 古代神殿の円柱＆空中遺跡アーチ (y >= baseY+9)
        int[][] archBases = {{-15, -15}, {15, -15}, {-15, 15}, {15, 15}, {-15, 0}, {15, 0}, {0, -15}, {0, 15}};
        for (int[] p : archBases) {
            int px = cx + p[0], pz = cz + p[1];
            setBlock(w, px, baseY + 1, pz, Material.CHISELED_STONE_BRICKS);
            setPillar(w, px, baseY + 2, baseY + 8, pz, Material.QUARTZ_PILLAR);
            setBlock(w, px, baseY + 9, pz, Material.LANTERN);
        }
        // 高架の崩壊石橋（y = baseY + 10、外周リング同士を結ぶ）
        for (int d = -15; d <= 15; d++) {
            if (Math.abs(d) % 7 != 3) {
                setBlock(w, cx + d, baseY + 10, cz - 15, Material.MOSSY_STONE_BRICKS);
                setBlock(w, cx + d, baseY + 10, cz + 15, Material.MOSSY_STONE_BRICKS);
                setBlock(w, cx - 15, baseY + 10, cz + d, Material.MOSSY_STONE_BRICKS);
                setBlock(w, cx + 15, baseY + 10, cz + d, Material.MOSSY_STONE_BRICKS);
            }
        }

        // ツツジ花木＆遺跡キャンプ
        int[][] trees = {{-17, -9}, {17, -9}, {-17, 9}, {17, 9}};
        for (int[] tr : trees) {
            buildDecorativeTree(w, cx + tr[0], baseY, cz + tr[1]);
        }
        int[][] campfires = {{-14, -6}, {14, -6}, {-14, 6}, {14, 6}};
        for (int[] cf : campfires) {
            setBlock(w, cx + cf[0], baseY, cz + cf[1], Material.COBBLESTONE);
            setBlock(w, cx + cf[0], baseY + 1, cz + cf[1], Material.CAMPFIRE);
        }

        registerArenaCoords(ArenaType.MEADOW_RUINS, w, cx, baseY, cz);
    }

    private void buildDecorativeTree(World w, int tx, int baseY, int tz) {
        setPillar(w, tx, baseY + 1, baseY + 4, tz, Material.OAK_LOG);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 4; dy <= 5; dy++) {
                    if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                    Material leaf = ((dx + dz + dy) % 3 == 0) ? Material.FLOWERING_AZALEA_LEAVES : Material.AZALEA_LEAVES;
                    setBlock(w, tx + dx, baseY + dy, tz + dz, leaf);
                }
            }
        }
        setBlock(w, tx, baseY + 5, tz, Material.SHROOMLIGHT);
        setBlock(w, tx, baseY + 6, tz, Material.FLOWERING_AZALEA_LEAVES);
        setHangingLantern(w, tx + 1, baseY + 3, tz, false);
    }

    // ════════════════════════════════════════════════════════════
    //  3. 暗闇の迷宮 (43x43 ゴシック大聖堂地下迷宮)
    // ════════════════════════════════════════════════════════════
    private void buildDarkDungeon(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 12,
                Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.CHISELED_DEEPSLATE);

        // ゴシック風の床模様＋外縁溶岩裂け目発光装飾（内側|dx|<=12,|dz|<=12は完全フラット）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz);
                if ((ax == 13 && az <= 14) || (az == 13 && ax <= 14)) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.MAGMA_BLOCK);
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.ORANGE_STAINED_GLASS : Material.RED_STAINED_GLASS);
                } else if (ax == 14 || az == 14) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.POLISHED_BASALT);
                } else if (ax % 4 == 0 && az % 4 == 0) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.CHISELED_DEEPSLATE);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.DEEPSLATE_TILES : Material.CRACKED_DEEPSLATE_BRICKS);
                }
            }
        }

        // 外壁の巨大ステンドグラスバラ窓（紫×赤紫×青の4方向ランセット窓）
        for (int d = -4; d <= 4; d++) {
            for (int y = baseY + 4; y <= baseY + 9; y++) {
                if (Math.abs(d) + Math.abs(y - (baseY + 6)) <= 4) {
                    Material glass = ((d + y) % 3 == 0) ? Material.PURPLE_STAINED_GLASS
                            : (((d + y) & 1) == 0 ? Material.MAGENTA_STAINED_GLASS : Material.BLUE_STAINED_GLASS);
                    setBlock(w, cx + d, y, cz - half, glass);
                    setBlock(w, cx + d, y, cz - half - 1, Material.SEA_LANTERN);
                    setBlock(w, cx + d, y, cz + half, glass);
                    setBlock(w, cx + d, y, cz + half + 1, Material.SEA_LANTERN);
                    setBlock(w, cx - half, y, cz + d, glass);
                    setBlock(w, cx - half - 1, y, cz + d, Material.SEA_LANTERN);
                    setBlock(w, cx + half, y, cz + d, glass);
                    setBlock(w, cx + half + 1, y, cz + d, Material.SEA_LANTERN);
                }
            }
        }

        // 重厚なリブ付き天蓋天井 (baseY + 13)＋アーチ梁 (baseY + 10..12)
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                boolean beam = ((x - cx) % 7 == 0 || (z - cz) % 7 == 0);
                setBlock(w, x, baseY + 13, z, beam ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES);
                if (beam) {
                    setBlock(w, x, baseY + 12, z, Material.CHISELED_DEEPSLATE);
                }
            }
        }

        // 外周リング (14..20): ゴシック柱＋鉄格子スカルク霊廟
        int[][] gothicPillars = {
                {-15, -15}, {15, -15}, {-15, 15}, {15, 15},
                {-15, -7}, {-15, 7}, {15, -7}, {15, 7},
                {-7, -15}, {7, -15}, {-7, 15}, {7, 15}
        };
        for (int[] gp : gothicPillars) {
            int px = cx + gp[0], pz = cz + gp[1];
            for (int y = baseY + 1; y <= baseY + 12; y++) {
                setBlock(w, px, y, pz, (y == baseY + 1 || y == baseY + 12) ? Material.CHISELED_DEEPSLATE : Material.POLISHED_BASALT);
            }
            setBlock(w, px, baseY + 6, pz, Material.SOUL_LANTERN);
            // 柱頭ゴシック持ち送りアーチ（天井付近 y = baseY + 11）
            setStair(w, px + 1, baseY + 11, pz, Material.DEEPSLATE_TILE_STAIRS, BlockFace.WEST, Stairs.Half.TOP);
            setStair(w, px - 1, baseY + 11, pz, Material.DEEPSLATE_TILE_STAIRS, BlockFace.EAST, Stairs.Half.TOP);
            setStair(w, px, baseY + 11, pz + 1, Material.DEEPSLATE_TILE_STAIRS, BlockFace.NORTH, Stairs.Half.TOP);
            setStair(w, px, baseY + 11, pz - 1, Material.DEEPSLATE_TILE_STAIRS, BlockFace.SOUTH, Stairs.Half.TOP);
        }

        int[][] crypts = {{-19, -11}, {-19, 11}, {19, -11}, {19, 11}};
        for (int[] cr : crypts) {
            int px = cx + cr[0], pz = cz + cr[1];
            setBlock(w, px, baseY, pz, Material.SCULK);
            setBlock(w, px, baseY + 1, pz, Material.SCULK_CATALYST);
            setBlock(w, px + (cr[0] < 0 ? 1 : -1), baseY + 1, pz, Material.IRON_BARS);
            setBlock(w, px + (cr[0] < 0 ? 1 : -1), baseY + 2, pz, Material.IRON_BARS);
            setBlock(w, px, baseY + 3, pz, Material.SOUL_LANTERN);
        }

        // 天井吊り下げ多腕ソウル・シャンデリア5基 (y >= baseY+9) ＋巨大アメジスト結晶群×4
        int[][] chandeliers = {{0, 0}, {-9, -9}, {9, -9}, {-9, 9}, {9, 9}};
        for (int[] ch : chandeliers) {
            int hx = cx + ch[0], hz = cz + ch[1];
            setBlock(w, hx, baseY + 12, hz, Material.DEEPSLATE_BRICK_WALL);
            setBlock(w, hx, baseY + 11, hz, Material.IRON_BARS);
            setBlock(w, hx, baseY + 10, hz, Material.DARK_OAK_FENCE);
            setHangingLantern(w, hx + 1, baseY + 9, hz, true);
            setHangingLantern(w, hx - 1, baseY + 9, hz, true);
            setHangingLantern(w, hx, baseY + 9, hz + 1, true);
            setHangingLantern(w, hx, baseY + 9, hz - 1, true);
        }
        int[][] ceilingGeodes = {{-11, 0}, {11, 0}, {0, -11}, {0, 11}};
        for (int[] cg : ceilingGeodes) {
            int gx = cx + cg[0], gz = cz + cg[1];
            setBlock(w, gx, baseY + 12, gz, Material.AMETHYST_BLOCK);
            setBlock(w, gx, baseY + 11, gz, Material.SEA_LANTERN);
            setBlock(w, gx + 1, baseY + 11, gz, Material.AMETHYST_BLOCK);
            setBlock(w, gx - 1, baseY + 11, gz, Material.AMETHYST_BLOCK);
            setBlock(w, gx, baseY + 11, gz + 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, gx, baseY + 11, gz - 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, gx, baseY + 10, gz, Material.AMETHYST_CLUSTER);
        }

        registerArenaCoords(ArenaType.DARK_DUNGEON, w, cx, baseY, cz);
    }

    // ════════════════════════════════════════════════════════════
    //  4. 溶岩の回廊 (43x43 火山黒曜要塞)
    // ════════════════════════════════════════════════════════════
    private void buildVolcanoFortress(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 10,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.BLACKSTONE, Material.RED_NETHER_BRICKS, Material.GILDED_BLACKSTONE);
        addPerimeterBarriers(w, cx, cz, half, baseY + 11, baseY + 14);

        // 床面の溶岩裂け目ネットワーク装飾（フラット＆発光ガラス）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                boolean fissure = (Math.abs(dx) == 5 && Math.abs(dz) <= 17)
                        || (Math.abs(dz) == 5 && Math.abs(dx) <= 17)
                        || (Math.abs(dx) == 13 && Math.abs(dz) >= 8);
                if (fissure) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.MAGMA_BLOCK);
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.ORANGE_STAINED_GLASS : Material.RED_STAINED_GLASS);
                } else if (Math.abs(dx) <= 3 && Math.abs(dz) <= 3) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.GILDED_BLACKSTONE);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE);
                }
            }
        }

        // 四隅＋中壁の溶岩フォール塔
        int[][] lavaTowers = {{-17, -17}, {17, -17}, {-17, 17}, {17, 17}, {-18, 0}, {18, 0}};
        for (int[] c : lavaTowers) {
            int tx = cx + c[0], tz = cz + c[1];
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean center = (dx == 0 && dz == 0);
                    boolean rim = (Math.abs(dx) == 2 || Math.abs(dz) == 2);
                    if (center) {
                        setPillar(w, tx + dx, baseY + 1, baseY + 8, tz + dz, Material.SHROOMLIGHT);
                        setBlock(w, tx, baseY + 9, tz, Material.MAGMA_BLOCK);
                    } else if (rim) {
                        for (int y = baseY + 1; y <= baseY + 8; y++) {
                            Material mat = (y >= baseY + 2 && y <= baseY + 6 && (dx == 0 || dz == 0))
                                    ? Material.IRON_BARS
                                    : Material.POLISHED_BLACKSTONE_BRICKS;
                            setBlock(w, tx + dx, y, tz + dz, mat);
                        }
                    }
                }
            }
        }

        // 上空の黒曜石リブアーチ＆吊り下げ溶岩の檻 (y = baseY + 10..12)
        for (int d = -20; d <= 20; d++) {
            int archY = baseY + 11 + (Math.abs(d) < 10 ? 1 : 0);
            setBlock(w, cx + d, archY, cz - 14, Material.RED_NETHER_BRICKS);
            setBlock(w, cx + d, archY, cz + 14, Material.RED_NETHER_BRICKS);
            setBlock(w, cx - 14, archY, cz + d, Material.RED_NETHER_BRICKS);
            setBlock(w, cx + 14, archY, cz + d, Material.RED_NETHER_BRICKS);
            if (Math.abs(d) % 8 == 0) {
                setHangingLantern(w, cx + d, archY - 1, cz - 14, true);
                setHangingLantern(w, cx + d, archY - 1, cz + 14, true);
            }
        }
        // 外壁上部の黒曜石スパイク（牙）
        for (int d = -18; d <= 18; d += 6) {
            setPillar(w, cx + d, baseY + 11, baseY + 13, cz - half, Material.OBSIDIAN);
            setPillar(w, cx + d, baseY + 11, baseY + 13, cz + half, Material.OBSIDIAN);
            setPillar(w, cx - half, baseY + 11, baseY + 13, cz + d, Material.OBSIDIAN);
            setPillar(w, cx + half, baseY + 11, baseY + 13, cz + d, Material.OBSIDIAN);
            setBlock(w, cx + d, baseY + 14, cz - half, Material.GILDED_BLACKSTONE);
            setBlock(w, cx + d, baseY + 14, cz + half, Material.GILDED_BLACKSTONE);
        }

        // 外周の篝火台
        int[][] braziers = {{-15, -8}, {-15, 8}, {15, -8}, {15, 8}, {-8, -15}, {8, -15}, {-8, 15}, {8, 15}};
        for (int[] br : braziers) {
            int bx = cx + br[0], bz = cz + br[1];
            setBlock(w, bx, baseY + 1, bz, Material.RED_NETHER_BRICKS);
            setBlock(w, bx, baseY + 2, bz, Material.NETHERRACK);
            setBlock(w, bx, baseY + 3, bz, Material.SOUL_CAMPFIRE);
        }

        registerArenaCoords(ArenaType.VOLCANO_FORTRESS, w, cx, baseY, cz);
    }

    // ════════════════════════════════════════════════════════════
    //  5. 禁断の祭壇 (43x43 魔法陣オベリスク神殿)
    // ════════════════════════════════════════════════════════════
    private void buildForbiddenAltar(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 11,
                Material.OBSIDIAN, Material.POLISHED_BLACKSTONE, Material.CRYING_OBSIDIAN, Material.PURPUR_PILLAR);
        addPerimeterBarriers(w, cx, cz, half, baseY + 12, baseY + 15);

        // フラットな巨大多重魔法陣床（シーランタンを下敷きにしてガラスで発光）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int r2 = dx * dx + dz * dz;
                if ((r2 >= 30 && r2 <= 42) || (r2 >= 115 && r2 <= 135) || (r2 >= 245 && r2 <= 270) || Math.abs(dx) == Math.abs(dz)) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY, cz + dz,
                            (r2 >= 245) ? Material.CYAN_STAINED_GLASS
                                    : (((dx + dz) & 1) == 0 ? Material.PURPLE_STAINED_GLASS : Material.MAGENTA_STAINED_GLASS));
                } else if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.AMETHYST_BLOCK);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE : Material.OBSIDIAN);
                }
            }
        }

        // 外周の8本オベリスク＋頭上の水晶アーチ
        int[][] obelisks = {
                {-16, -8}, {-16, 8}, {16, -8}, {16, 8},
                {-8, -16}, {8, -16}, {-8, 16}, {8, 16}
        };
        for (int[] ob : obelisks) {
            int ox = cx + ob[0], oz = cz + ob[1];
            setBlock(w, ox, baseY + 1, oz, Material.CRYING_OBSIDIAN);
            setPillar(w, ox, baseY + 2, baseY + 8, oz, Material.PURPUR_PILLAR);
            setBlock(w, ox, baseY + 9, oz, Material.AMETHYST_BLOCK);
            setBlock(w, ox, baseY + 10, oz, Material.END_ROD);
        }

        // 頭上に浮かぶ二重星界リング（y = baseY + 10 / baseY + 12）＋4隅の浮遊多面体クリスタル
        for (int dx = -14; dx <= 14; dx++) {
            for (int dz = -14; dz <= 14; dz++) {
                int r2 = dx * dx + dz * dz;
                if (r2 >= 40 && r2 <= 54) {
                    setBlock(w, cx + dx, baseY + 10, cz + dz, ((dx + dz) & 1) == 0 ? Material.AMETHYST_BLOCK : Material.SEA_LANTERN);
                } else if (r2 >= 155 && r2 <= 185) {
                    setBlock(w, cx + dx, baseY + 12, cz + dz, ((dx + dz) & 1) == 0 ? Material.PURPUR_PILLAR : Material.END_ROD);
                }
            }
        }
        int[][] shards = {{-14, -14}, {14, -14}, {-14, 14}, {14, 14}};
        for (int[] sh : shards) {
            int sx = cx + sh[0], sz = cz + sh[1];
            setBlock(w, sx, baseY + 10, sz, Material.END_ROD);
            setBlock(w, sx, baseY + 11, sz, Material.AMETHYST_BLOCK);
            setBlock(w, sx, baseY + 12, sz, Material.SEA_LANTERN);
            setBlock(w, sx + 1, baseY + 12, sz, Material.PURPLE_STAINED_GLASS);
            setBlock(w, sx - 1, baseY + 12, sz, Material.PURPLE_STAINED_GLASS);
            setBlock(w, sx, baseY + 12, sz + 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, sx, baseY + 12, sz - 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, sx, baseY + 13, sz, Material.AMETHYST_BLOCK);
            setBlock(w, sx, baseY + 14, sz, Material.END_ROD);
        }

        registerArenaCoords(ArenaType.FORBIDDEN_ALTAR, w, cx, baseY, cz);
    }

    // ════════════════════════════════════════════════════════════
    //  6. 魔王の玉座 (51x51 大聖堂シタデル・天井アーチ＆巨大魔紋ステンドグラス)
    // ════════════════════════════════════════════════════════════
    private void buildDemonLordThrone(World w, int cx, int baseY, int cz) {
        int half = 25; // 51x51 大闘技場
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 20,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.DEEPSLATE_TILES, Material.OBSIDIAN, Material.CRYING_OBSIDIAN);
        clearVolume(w, cx, baseY, cz, half + 2, 21, 26);
        addPerimeterBarriers(w, cx, cz, half, baseY + 21, baseY + 25);

        // 真紅の絨毯＋両脇の溶岩発光溝＋反射ガラス＆金脈黒曜床
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                if (Math.abs(dx) <= 2 && dz >= -14 && dz <= 19) {
                    setBlock(w, cx + dx, baseY, cz + dz, Math.abs(dx) == 2 ? Material.GILDED_BLACKSTONE : Material.RED_CONCRETE);
                } else if (Math.abs(dx) == 4 && dz >= -14 && dz <= 19) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.MAGMA_BLOCK);
                    setBlock(w, cx + dx, baseY, cz + dz, Material.RED_STAINED_GLASS);
                } else if ((Math.abs(dx) == 10 || Math.abs(dx) == 16) && Math.abs(dz) <= 18) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.CRYING_OBSIDIAN);
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.PURPLE_STAINED_GLASS : Material.BLACK_STAINED_GLASS);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE);
                }
            }
        }

        // 北奥の魔王の玉座＆そびえ立つ紫紅の巨大ゴシックステンドグラス窓 (y = baseY+5..18)
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -22; dz <= -15; dz++) {
                setBlock(w, cx + dx, baseY + 1, cz + dz, Math.abs(dx) >= 7 ? Material.GILDED_BLACKSTONE : Material.RED_NETHER_BRICKS);
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -22; dz <= -18; dz++) {
                setBlock(w, cx + dx, baseY + 2, cz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        for (int y = baseY + 3; y <= baseY + 18; y++) {
            for (int dx = -6; dx <= 6; dx++) {
                boolean archBound = Math.abs(dx) + Math.max(0, y - (baseY + 13)) > 6;
                if (archBound) {
                    setBlock(w, cx + dx, y, cz - 22, Material.OBSIDIAN);
                    continue;
                }
                if (y >= baseY + 5 && Math.abs(dx) <= 5) {
                    Material glass = (Math.abs(dx) <= 1 && y >= baseY + 9 && y <= baseY + 13)
                            ? Material.MAGENTA_STAINED_GLASS
                            : (((dx + y) % 3 == 0) ? Material.LIGHT_BLUE_STAINED_GLASS : Material.PURPLE_STAINED_GLASS);
                    setBlock(w, cx + dx, y, cz - 22, glass);
                    setBlock(w, cx + dx, y, cz - 23, Material.SEA_LANTERN);
                } else {
                    setBlock(w, cx + dx, y, cz - 22, Math.abs(dx) == 6 ? Material.GILDED_BLACKSTONE : Material.RED_NETHER_BRICKS);
                }
            }
        }
        for (int h = 0; h < 6; h++) {
            setBlock(w, cx - 5 - h, baseY + 8 + h, cz - 21, Material.CRYING_OBSIDIAN);
            setBlock(w, cx + 5 + h, baseY + 8 + h, cz - 21, Material.CRYING_OBSIDIAN);
            setBlock(w, cx - 6 - h, baseY + 6 + h, cz - 22, Material.RED_NETHER_BRICKS);
            setBlock(w, cx + 6 + h, baseY + 6 + h, cz - 22, Material.RED_NETHER_BRICKS);
        }
        setBlock(w, cx - 6, baseY + 2, cz - 16, Material.SOUL_CAMPFIRE);
        setBlock(w, cx + 6, baseY + 2, cz - 16, Material.SOUL_CAMPFIRE);

        // 東西外壁のゴシック紫ランセット窓
        for (int wz : new int[]{-10, 0, 10}) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = baseY + 5; y <= baseY + 14; y++) {
                    if (Math.abs(dz) == 2 && y > baseY + 11) continue;
                    Material g = ((dz + y) & 1) == 0 ? Material.PURPLE_STAINED_GLASS : Material.MAGENTA_STAINED_GLASS;
                    setBlock(w, cx - half, y, cz + wz + dz, g);
                    setBlock(w, cx - half - 1, y, cz + wz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + half, y, cz + wz + dz, g);
                    setBlock(w, cx + half + 1, y, cz + wz + dz, Material.SEA_LANTERN);
                }
            }
        }

        // 大聖堂の重厚な丸天井 (baseY + 21..22)
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                boolean rib = (dx % 10 == 0 || dz % 10 == 0);
                setBlock(w, cx + dx, baseY + 21, cz + dz, rib ? Material.GILDED_BLACKSTONE : Material.DEEPSLATE_TILES);
            }
        }

        // 東西の金脈黒曜ゴシック柱＆空中大アーチ＋多層ソウル炎シャンデリア (y = baseY + 14..20)
        for (int dz : new int[]{-15, -5, 5, 15}) {
            for (int sx : new int[]{-20, 20}) {
                setPillar(w, cx + sx, baseY + 1, baseY + 20, cz + dz, Material.CRYING_OBSIDIAN);
                setBlock(w, cx + sx, baseY + 1, cz + dz, Material.GILDED_BLACKSTONE);
                setBlock(w, cx + sx, baseY + 10, cz + dz, Material.GILDED_BLACKSTONE);
                setBlock(w, cx + sx + (sx < 0 ? 1 : -1), baseY + 11, cz + dz, Material.SOUL_LANTERN);
            }
            for (int dx = -19; dx <= 19; dx++) {
                int ay = baseY + 19 + (Math.abs(dx) <= 10 ? 1 : 0);
                setBlock(w, cx + dx, ay, cz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        int[][] throneChandeliers = {{0, -5}, {0, 8}, {-10, -10}, {10, -10}, {-10, 10}, {10, 10}};
        for (int[] tc : throneChandeliers) {
            int hx = cx + tc[0], hz = cz + tc[1];
            setPillar(w, hx, baseY + 17, baseY + 20, hz, Material.IRON_BARS);
            setBlock(w, hx, baseY + 16, hz, Material.POLISHED_BLACKSTONE_BRICKS);
            setBlock(w, hx, baseY + 17, hz, Material.SOUL_CAMPFIRE);
            setBlock(w, hx + 1, baseY + 16, hz, Material.SOUL_CAMPFIRE);
            setBlock(w, hx - 1, baseY + 16, hz, Material.SOUL_CAMPFIRE);
            setBlock(w, hx, baseY + 16, hz + 1, Material.SOUL_CAMPFIRE);
            setBlock(w, hx, baseY + 16, hz - 1, Material.SOUL_CAMPFIRE);
            setHangingLantern(w, hx + 1, baseY + 15, hz, true);
            setHangingLantern(w, hx - 1, baseY + 15, hz, true);
            setHangingLantern(w, hx, baseY + 15, hz + 1, true);
            setHangingLantern(w, hx, baseY + 15, hz - 1, true);
        }

        // 光る守護クリスタル台座4基 ＋ 頭上に浮遊する巨大アメジスト魔晶柱
        int[][] crystalBases = {{-12, -12}, {12, -12}, {-12, 12}, {12, 12}};
        for (int[] cb : crystalBases) {
            int px = cx + cb[0], pz = cz + cb[1];
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    setBlock(w, px + dx, baseY + 1, pz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
                }
            }
            setBlock(w, px, baseY + 1, pz, Material.CRYING_OBSIDIAN);
            setBlock(w, px, baseY + 2, pz, Material.SEA_LANTERN);
            // 浮遊する巨大紫結晶 (y = baseY+8..12)
            setBlock(w, px, baseY + 8, pz, Material.AMETHYST_CLUSTER);
            setBlock(w, px, baseY + 9, pz, Material.AMETHYST_BLOCK);
            setBlock(w, px, baseY + 10, pz, Material.SEA_LANTERN);
            setBlock(w, px + 1, baseY + 10, pz, Material.PURPLE_STAINED_GLASS);
            setBlock(w, px - 1, baseY + 10, pz, Material.PURPLE_STAINED_GLASS);
            setBlock(w, px, baseY + 10, pz + 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, px, baseY + 10, pz - 1, Material.PURPLE_STAINED_GLASS);
            setBlock(w, px, baseY + 11, pz, Material.AMETHYST_BLOCK);
            setBlock(w, px, baseY + 12, pz, Material.END_ROD);
        }

        Location center = new Location(w, cx + 0.5, baseY + 1, cz + 0.5);
        Location playerSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 17.5, 180f, 0f);
        List<Location> targets = new ArrayList<>();
        targets.add(new Location(w, cx + 0.5, baseY + 2, cz - 12.5));
        for (int[] cb : crystalBases) {
            targets.add(new Location(w, cx + cb[0] + 0.5, baseY + 3, cz + cb[1] + 0.5));
        }
        arenaSlots.put(ArenaType.DEMON_LORD_THRONE, new ArrayList<>(List.of(
                new ArenaSlot(center, playerSpawn, targets)
        )));
    }

    public void repairArenaFloors() {
        ArenaType[] types = {
                ArenaType.MEADOW_RUINS, ArenaType.DARK_DUNGEON,
                ArenaType.VOLCANO_FORTRESS, ArenaType.FORBIDDEN_ALTAR,
                ArenaType.DEMON_LORD_THRONE
        };
        for (ArenaType t : types) {
            List<ArenaSlot> slots = arenaSlots.get(t);
            if (slots == null) continue;
            Material patchMat = switch (t) {
                case MEADOW_RUINS -> Material.STONE_BRICKS;
                case DARK_DUNGEON -> Material.DEEPSLATE_TILES;
                case VOLCANO_FORTRESS, DEMON_LORD_THRONE -> Material.POLISHED_BLACKSTONE_BRICKS;
                case FORBIDDEN_ALTAR -> Material.OBSIDIAN;
                default -> Material.STONE_BRICKS;
            };
            int half = (t == ArenaType.DEMON_LORD_THRONE) ? 24 : 20;
            for (ArenaSlot slot : slots) {
                Location c = slot.center();
                if (c == null || c.getWorld() == null) continue;
                World w = c.getWorld();
                int cx = c.getBlockX();
                int floorY = c.getBlockY() - 1;
                int cz = c.getBlockZ();
                for (int dx = -half; dx <= half; dx++) {
                    for (int dz = -half; dz <= half; dz++) {
                        Block b = w.getBlockAt(cx + dx, floorY, cz + dz);
                        if (b.getType().isAir()) {
                            b.setType(patchMat, false);
                            Block under = w.getBlockAt(cx + dx, floorY - 1, cz + dz);
                            if (under.getType().isAir()) {
                                under.setType(Material.DEEPSLATE, false);
                            }
                        }
                    }
                }
            }
        }
    }

    private void registerArenaCoords(ArenaType type, World w, int cx, int baseY, int cz) {
        Location center = new Location(w, cx + 0.5, baseY + 1, cz + 0.5);
        Location playerSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 11.5, 180f, 0f);

        List<Location> targets = new ArrayList<>();
        targets.add(new Location(w, cx + 0.5, baseY + 1, cz - 8.5));
        targets.add(new Location(w, cx - 7.5, baseY + 1, cz - 4.5));
        targets.add(new Location(w, cx + 7.5, baseY + 1, cz - 4.5));
        targets.add(new Location(w, cx - 5.5, baseY + 1, cz + 3.5));
        targets.add(new Location(w, cx + 5.5, baseY + 1, cz + 3.5));

        arenaSlots.computeIfAbsent(type, k -> new ArrayList<>())
                .add(new ArenaSlot(center, playerSpawn, targets));
    }

    // ════════════════════════════════════════════════════════════
    //  YAML 保存・読み込み
    // ════════════════════════════════════════════════════════════
    public void saveConfig() {
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            YamlConfiguration cfg = new YamlConfiguration();
            if (waitingLobbySpawn != null) cfg.set("waiting_lobby", serializeLoc(waitingLobbySpawn));
            if (!waitingParkourCheckpoints.isEmpty()) {
                List<String> cps = new ArrayList<>();
                for (Location l : waitingParkourCheckpoints) cps.add(serializeLoc(l));
                cfg.set("waiting_parkour.checkpoints", cps);
            }
            if (lobbySpawn != null) cfg.set("lobby", serializeLoc(lobbySpawn));

            for (ArenaType t : ArenaType.values()) {
                List<ArenaSlot> slots = arenaSlots.get(t);
                if (slots == null || slots.isEmpty()) continue;

                ArenaSlot primary = slots.get(0);
                cfg.set("arenas." + t.name() + ".center", serializeLoc(primary.center()));
                cfg.set("arenas." + t.name() + ".player", serializeLoc(primary.playerSpawn()));
                List<String> primaryTargets = new ArrayList<>();
                for (Location l : primary.targetSpawns()) primaryTargets.add(serializeLoc(l));
                cfg.set("arenas." + t.name() + ".targets", primaryTargets);

                for (int i = 0; i < slots.size(); i++) {
                    ArenaSlot s = slots.get(i);
                    String base = "arenas." + t.name() + ".slots." + i;
                    cfg.set(base + ".center", serializeLoc(s.center()));
                    cfg.set(base + ".player", serializeLoc(s.playerSpawn()));
                    List<String> tList = new ArrayList<>();
                    for (Location l : s.targetSpawns()) tList.add(serializeLoc(l));
                    cfg.set(base + ".targets", tList);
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
            if (cfg.contains("waiting_lobby")) waitingLobbySpawn = deserializeLoc(cfg.getString("waiting_lobby"));
            waitingParkourCheckpoints.clear();
            for (String raw : cfg.getStringList("waiting_parkour.checkpoints")) {
                Location l = deserializeLoc(raw);
                if (l != null) waitingParkourCheckpoints.add(l);
            }
            if (cfg.contains("lobby")) lobbySpawn = deserializeLoc(cfg.getString("lobby"));

            for (ArenaType t : ArenaType.values()) {
                String base = "arenas." + t.name();
                List<ArenaSlot> loadedSlots = new ArrayList<>();
                ConfigurationSection slotSec = cfg.getConfigurationSection(base + ".slots");
                if (slotSec != null) {
                    for (String key : slotSec.getKeys(false)) {
                        String sb = base + ".slots." + key;
                        ArenaSlot slot = readSingleSlot(cfg, sb);
                        if (slot != null) loadedSlots.add(slot);
                    }
                }
                if (loadedSlots.isEmpty()) {
                    ArenaSlot legacy = readSingleSlot(cfg, base);
                    if (legacy != null) loadedSlots.add(legacy);
                }
                if (!loadedSlots.isEmpty()) {
                    arenaSlots.put(t, loadedSlots);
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

    private ArenaSlot readSingleSlot(YamlConfiguration cfg, String base) {
        Location center = cfg.contains(base + ".center") ? deserializeLoc(cfg.getString(base + ".center")) : null;
        Location player = cfg.contains(base + ".player") ? deserializeLoc(cfg.getString(base + ".player")) : null;
        if (center == null && player == null) return null;
        if (center == null) center = player.clone();
        if (player == null) player = center.clone();
        List<Location> targets = new ArrayList<>();
        for (String raw : cfg.getStringList(base + ".targets")) {
            Location l = deserializeLoc(raw);
            if (l != null) targets.add(l);
        }
        return new ArenaSlot(center, player, targets);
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
