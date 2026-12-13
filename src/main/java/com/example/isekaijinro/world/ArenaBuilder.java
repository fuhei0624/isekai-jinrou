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
 * /setupworld でギルド広場＋共通アリーナ4種×2ウィング(計8面)＋魔王の玉座を一発構築する。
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

    /**
     * ギルド広場の安全地帯判定（中心から水平25m・高さ差18m以内）。
     */
    public boolean isInLobbySafeZone(Location loc) {
        if (lobbySpawn == null || loc == null || loc.getWorld() == null || lobbySpawn.getWorld() == null) return false;
        if (!loc.getWorld().equals(lobbySpawn.getWorld())) return false;
        double dx = loc.getX() - lobbySpawn.getX();
        double dz = loc.getZ() - lobbySpawn.getZ();
        double dy = Math.abs(loc.getY() - lobbySpawn.getY());
        return (dx * dx + dz * dz) <= 25.0 * 25.0 && dy <= 18.0;
    }

    public void setCustomLobby(Location loc) {
        this.lobbySpawn = loc.clone();
        saveConfig();
    }

    public void setCustomArena(ArenaType type, Location loc) {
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
     * 実行者の位置を基準に、上空 Y=180 へギルド広場＋8面の共通アリーナ＋魔王の玉座を自動建築する。
     */
    public void setupFullWorld(Player admin) {
        if (plugin.getDeathManager() != null) {
            plugin.getDeathManager().clearAllBarrels();
        }
        World world = admin.getWorld();
        int baseX = admin.getLocation().getBlockX();
        int baseY = 180;
        int baseZ = admin.getLocation().getBlockZ();

        arenaSlots.clear();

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

        world.setSpawnLocation(lobbySpawn.getBlockX(), lobbySpawn.getBlockY(), lobbySpawn.getBlockZ());
        admin.teleport(lobbySpawn);
    }

    private void setBlock(World w, int x, int y, int z, Material mat) {
        w.getBlockAt(x, y, z).setType(mat, false);
    }

    private void clearVolume(World w, int cx, int baseY, int cz, int halfSize, int height) {
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                for (int y = baseY - 2; y <= baseY + height; y++) {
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
        clearVolume(w, cx, baseY, cz, halfSize + 1, wallHeight + 4);
        for (int x = cx - halfSize; x <= cx + halfSize; x++) {
            for (int z = cz - halfSize; z <= cz + halfSize; z++) {
                boolean isBorder = (x == cx - halfSize || x == cx + halfSize || z == cz - halfSize || z == cz + halfSize);
                boolean isChecker = ((x + z) & 1) == 0;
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
    //  1. ギルド広場（45x45 王都ギルド広場）
    // ════════════════════════════════════════════════════════════
    private void buildGuildLobby(World w, int cx, int baseY, int cz) {
        int half = 22; // 45x45
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 5,
                Material.STONE_BRICKS, Material.POLISHED_ANDESITE, Material.STONE_BRICKS, Material.CHISELED_STONE_BRICKS);
        addPerimeterBarriers(w, cx, cz, half, baseY + 6, baseY + 8);

        // 外周の城壁・胸壁デザイン
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                boolean border = (Math.abs(x - cx) == half || Math.abs(z - cz) == half);
                if (border && ((x + z) & 1) == 0) {
                    setBlock(w, x, baseY + 6, z, Material.STONE_BRICK_WALL);
                }
            }
        }

        // 放射状の大通り＋広場舗装
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz);
                Material floorMat;
                if (ax <= 2 || az <= 2) {
                    floorMat = (ax == 2 || az == 2) ? Material.POLISHED_DEEPSLATE : Material.SMOOTH_QUARTZ;
                } else if (ax <= 6 && az <= 6) {
                    floorMat = Material.POLISHED_DIORITE;
                } else if (ax >= 17 || az >= 17) {
                    floorMat = ((dx + dz) & 1) == 0 ? Material.MOSSY_STONE_BRICKS : Material.SPRUCE_PLANKS;
                } else {
                    floorMat = ((dx + dz) & 1) == 0 ? Material.STONE_BRICKS : Material.CRACKED_STONE_BRICKS;
                }
                setBlock(w, cx + dx, baseY, cz + dz, floorMat);
            }
        }

        // 中央の噴水モニュメント（プレイヤー出現点はその南脇に確保）
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dz));
                if (dist == 3) {
                    setBlock(w, cx + dx, baseY + 1, cz + dz, Material.QUARTZ_STAIRS);
                } else if (dist == 2 || dist == 1) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY + 1, cz + dz, Material.WATER);
                }
            }
        }
        setBlock(w, cx, baseY, cz, Material.IRON_BLOCK);
        setBlock(w, cx, baseY + 1, cz, Material.SEA_LANTERN);
        setBlock(w, cx, baseY + 2, cz, Material.QUARTZ_PILLAR);
        setBlock(w, cx, baseY + 3, cz, Material.BEACON);

        // 4隅の見張り塔（高さ10＋屋根＋ランタン）
        int[][] watchTowers = {{-18, -18}, {18, -18}, {-18, 18}, {18, 18}};
        for (int[] t : watchTowers) {
            int tx = cx + t[0], tz = cz + t[1];
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                    boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    if (corner) {
                        for (int y = baseY + 1; y <= baseY + 8; y++) {
                            setBlock(w, tx + dx, y, tz + dz, Material.SPRUCE_LOG);
                        }
                    } else if (edge) {
                        for (int y = baseY + 1; y <= baseY + 7; y++) {
                            setBlock(w, tx + dx, y, tz + dz, y == baseY + 4 ? Material.GLASS_PANE : Material.DEEPSLATE_BRICKS);
                        }
                    }
                    setBlock(w, tx + dx, baseY + 9, tz + dz, Material.DARK_OAK_PLANKS);
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    setBlock(w, tx + dx, baseY + 10, tz + dz, Material.SPRUCE_PLANKS);
                }
            }
            setBlock(w, tx, baseY + 11, tz, Material.LANTERN);
        }

        // 北側：ギルド受付パビリオン（係員NPC）
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -19; dz <= -12; dz++) {
                setBlock(w, cx + dx, baseY, cz + dz, Material.DARK_OAK_PLANKS);
                setBlock(w, cx + dx, baseY + 6, cz + dz, Material.SPRUCE_PLANKS);
            }
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -17; dz <= -14; dz++) {
                setBlock(w, cx + dx, baseY + 7, cz + dz, Material.DARK_OAK_PLANKS);
            }
        }
        for (int dx : new int[]{-5, 5}) {
            for (int dz : new int[]{-18, -13}) {
                for (int y = baseY + 1; y <= baseY + 5; y++) {
                    setBlock(w, cx + dx, y, cz + dz, Material.SPRUCE_LOG);
                }
            }
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                setBlock(w, cx + dx, y, cz - 19, (y == 3 + baseY && Math.abs(dx) <= 2) ? Material.BOOKSHELF : Material.DARK_OAK_PLANKS);
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            setBlock(w, cx + dx, baseY + 1, cz - 16, Material.SPRUCE_SLAB);
        }
        setBlock(w, cx - 3, baseY + 1, cz - 13, Material.LECTERN);
        setBlock(w, cx + 3, baseY + 1, cz - 13, Material.LECTERN);
        setBlock(w, cx - 4, baseY + 5, cz - 12, Material.LANTERN);
        setBlock(w, cx + 4, baseY + 5, cz - 12, Material.LANTERN);

        // 西側：リアルタイム出撃掲示ボード（係員とは視線を完全に分離）
        for (int dz = -5; dz <= 5; dz++) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                setBlock(w, cx - 19, y, cz + dz, (Math.abs(dz) == 5) ? Material.SPRUCE_LOG : Material.DEEPSLATE_TILES);
            }
        }
        setBlock(w, cx - 18, baseY + 4, cz - 4, Material.SOUL_LANTERN);
        setBlock(w, cx - 18, baseY + 4, cz + 4, Material.SOUL_LANTERN);

        // 東側：推理・合図ルール碑文壁
        for (int dz = -5; dz <= 5; dz++) {
            for (int y = baseY + 1; y <= baseY + 5; y++) {
                setBlock(w, cx + 19, y, cz + dz, (Math.abs(dz) == 5) ? Material.SPRUCE_LOG : Material.CHISELED_STONE_BRICKS);
            }
        }
        setBlock(w, cx + 18, baseY + 4, cz - 4, Material.LANTERN);
        setBlock(w, cx + 18, baseY + 4, cz + 4, Material.LANTERN);

        // 南西：ギルド装備屋（赤×白テントの鍛冶屋）
        buildMarketStall(w, cx - 12, baseY, cz + 13, Material.RED_WOOL, Material.WHITE_WOOL);
        setBlock(w, cx - 15, baseY + 1, cz + 15, Material.BLAST_FURNACE);
        setBlock(w, cx - 14, baseY + 1, cz + 15, Material.ANVIL);
        setBlock(w, cx - 10, baseY + 1, cz + 15, Material.GRINDSTONE);
        setBlock(w, cx - 9, baseY + 1, cz + 15, Material.CAULDRON);

        // 南東：ギルド鑑定士（紫×赤紫の魔導鑑定テント）
        buildMarketStall(w, cx + 12, baseY, cz + 13, Material.PURPLE_WOOL, Material.MAGENTA_WOOL);
        setBlock(w, cx + 10, baseY + 1, cz + 15, Material.ENCHANTING_TABLE);
        setBlock(w, cx + 14, baseY + 1, cz + 15, Material.AMETHYST_BLOCK);
        setBlock(w, cx + 14, baseY + 2, cz + 15, Material.AMETHYST_CLUSTER);
        setBlock(w, cx + 15, baseY + 1, cz + 15, Material.BOOKSHELF);
        setBlock(w, cx + 9, baseY + 1, cz + 15, Material.SOUL_LANTERN);

        // 街灯と緑化プランター
        int[][] lamps = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}};
        for (int[] lp : lamps) {
            int lx = cx + lp[0], lz = cz + lp[1];
            setBlock(w, lx, baseY + 1, lz, Material.OAK_FENCE);
            setBlock(w, lx, baseY + 2, lz, Material.OAK_FENCE);
            setBlock(w, lx, baseY + 3, lz, Material.OAK_FENCE);
            setBlock(w, lx, baseY + 4, lz, Material.LANTERN);
        }
        int[][] planters = {{-6, -10}, {6, -10}, {-10, -4}, {10, -4}, {-10, 4}, {10, 4}};
        for (int[] pl : planters) {
            setBlock(w, cx + pl[0], baseY + 1, cz + pl[1], Material.MOSS_BLOCK);
            setBlock(w, cx + pl[0], baseY + 2, cz + pl[1], Material.FLOWERING_AZALEA);
        }

        // スポーンは噴水南の安全通路に配置
        Location lobbyCenter = new Location(w, cx + 0.5, baseY + 1, cz + 6.5, 180f, 0f);
        this.lobbySpawn = lobbyCenter;
        arenaSlots.put(ArenaType.GUILD_LOBBY, new ArrayList<>(List.of(
                new ArenaSlot(lobbyCenter.clone(), lobbyCenter.clone(), List.of())
        )));

        // 旧NPC・旧ホログラムを範囲拡大して完全削除
        for (Entity e : w.getNearbyEntities(new Location(w, cx + 0.5, baseY + 3, cz + 0.5), 32, 22, 32)) {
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

        // バニラ緑ネームタグと被らない高さ＆離れた視線位置にホログラムを配置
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
                "§d§l🔮 ギルド鑑定士\n§f未鑑定の秘宝を右手に持って右クリックで鑑定！");
    }

    private void buildMarketStall(World w, int sx, int baseY, int sz, Material woolA, Material woolB) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                setBlock(w, sx + dx, baseY, sz + dz, Material.OAK_PLANKS);
                boolean post = Math.abs(dx) == 3 && Math.abs(dz) == 2;
                if (post) {
                    for (int y = baseY + 1; y <= baseY + 4; y++) {
                        setBlock(w, sx + dx, y, sz + dz, Material.OAK_FENCE);
                    }
                }
                setBlock(w, sx + dx, baseY + 5, sz + dz, ((dx + 3) % 2 == 0) ? woolA : woolB);
            }
        }
        setBlock(w, sx, baseY + 4, sz - 2, Material.LANTERN);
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
        // TextDisplayホログラムと名前が二重に重ならないようバニラ頭上ネームタグは非表示
        v.setCustomNameVisible(false);
        v.setAI(false);
        v.setInvulnerable(true);
        v.setProfession(prof);
        v.setSilent(true);
    }

    // ════════════════════════════════════════════════════════════
    //  2. 草原の遺跡 (43x43 / 内側|dx|<=12,|dz|<=12の床は完全フラット)
    // ════════════════════════════════════════════════════════════
    private void buildMeadowRuins(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 8,
                Material.GRASS_BLOCK, Material.MOSS_BLOCK, Material.MOSSY_STONE_BRICKS, Material.CHISELED_STONE_BRICKS);
        addPerimeterBarriers(w, cx, cz, half, baseY + 9, baseY + 11);

        // フラットな石畳の十字路＆苔石床（ギミック領域内は凹凸ゼロ）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                Material m;
                if (Math.abs(dx) <= 2 || Math.abs(dz) <= 2) {
                    m = ((dx + dz) % 3 == 0) ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
                } else if (Math.abs(dx) <= 12 && Math.abs(dz) <= 12) {
                    m = ((dx + dz) & 1) == 0 ? Material.GRASS_BLOCK : Material.MOSS_BLOCK;
                } else {
                    m = ((dx * dz) % 5 == 0) ? Material.MOSSY_COBBLESTONE : Material.GRASS_BLOCK;
                }
                setBlock(w, cx + dx, baseY, cz + dz, m);
            }
        }

        // 外周リング (|d| >= 14): 崩壊した古代石柱＆アーチ
        int[][] archBases = {{-15, -15}, {15, -15}, {-15, 15}, {15, 15}, {-15, 0}, {15, 0}};
        for (int[] p : archBases) {
            int px = cx + p[0], pz = cz + p[1];
            setBlock(w, px, baseY + 1, pz, Material.CHISELED_STONE_BRICKS);
            for (int y = baseY + 2; y <= baseY + 6; y++) {
                setBlock(w, px, y, pz, Material.QUARTZ_PILLAR);
            }
            setBlock(w, px, baseY + 7, pz, Material.LANTERN);
        }

        // 外周リング (|d| >= 15): ツツジ花木＆焚き火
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
        for (int y = baseY + 1; y <= baseY + 4; y++) {
            setBlock(w, tx, y, tz, Material.OAK_LOG);
        }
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
    }

    // ════════════════════════════════════════════════════════════
    //  3. 暗闇の迷宮 (43x43 深層地下聖堂)
    // ════════════════════════════════════════════════════════════
    private void buildDarkDungeon(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 11,
                Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.CHISELED_DEEPSLATE);

        // ゴシック風の床模様（完全フラット）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                Material m;
                if (Math.abs(dx) == 13 || Math.abs(dz) == 13) {
                    m = Material.POLISHED_BASALT;
                } else if (Math.abs(dx) % 4 == 0 && Math.abs(dz) % 4 == 0) {
                    m = Material.CHISELED_DEEPSLATE;
                } else {
                    m = ((dx + dz) & 1) == 0 ? Material.DEEPSLATE_TILES : Material.CRACKED_DEEPSLATE_BRICKS;
                }
                setBlock(w, cx + dx, baseY, cz + dz, m);
            }
        }

        // 重厚な天蓋屋根 (baseY + 12)
        for (int x = cx - half; x <= cx + half; x++) {
            for (int z = cz - half; z <= cz + half; z++) {
                boolean beam = ((x - cx) % 6 == 0 || (z - cz) % 6 == 0);
                setBlock(w, x, baseY + 12, z, beam ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES);
            }
        }

        // 外周リング (14..20): リブ付き柱＆鉄格子付きスカルク霊廟アルコーブ
        int[][] gothicPillars = {
                {-15, -15}, {15, -15}, {-15, 15}, {15, 15},
                {-15, -7}, {-15, 7}, {15, -7}, {15, 7},
                {-7, -15}, {7, -15}, {-7, 15}, {7, 15}
        };
        for (int[] gp : gothicPillars) {
            int px = cx + gp[0], pz = cz + gp[1];
            for (int y = baseY + 1; y <= baseY + 11; y++) {
                setBlock(w, px, y, pz, (y == baseY + 1 || y == baseY + 11) ? Material.CHISELED_DEEPSLATE : Material.POLISHED_BASALT);
            }
            setBlock(w, px, baseY + 5, pz, Material.SOUL_LANTERN);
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

        // 天井吊り下げソウル・シャンデリア5基（height >= baseY+9 で邪魔にならない）
        int[][] chandeliers = {{0, 0}, {-9, -9}, {9, -9}, {-9, 9}, {9, 9}};
        for (int[] ch : chandeliers) {
            int hx = cx + ch[0], hz = cz + ch[1];
            setBlock(w, hx, baseY + 11, hz, Material.DEEPSLATE_BRICK_WALL);
            setBlock(w, hx, baseY + 10, hz, Material.IRON_BARS);
            setBlock(w, hx, baseY + 9, hz, Material.SOUL_LANTERN);
        }

        registerArenaCoords(ArenaType.DARK_DUNGEON, w, cx, baseY, cz);
    }

    // ════════════════════════════════════════════════════════════
    //  4. 溶岩の回廊 (43x43 火山黒曜要塞)
    // ════════════════════════════════════════════════════════════
    private void buildVolcanoFortress(World w, int cx, int baseY, int cz) {
        int half = 21; // 43x43
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 9,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.BLACKSTONE, Material.RED_NETHER_BRICKS, Material.GILDED_BLACKSTONE);
        addPerimeterBarriers(w, cx, cz, half, baseY + 10, baseY + 12);

        // 床面の溶岩裂け目装飾（baseY-1 にMAGMA、baseY に色付きガラスでフラットかつ安全！）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                boolean fissure = (Math.abs(dx) == 5 && Math.abs(dz) <= 16) || (Math.abs(dz) == 5 && Math.abs(dx) <= 16);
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

        // 四隅の溶岩フォール塔（鉄格子で囲って安全＆重厚に）
        int[][] corners = {{-17, -17}, {17, -17}, {-17, 17}, {17, 17}};
        for (int[] c : corners) {
            int tx = cx + c[0], tz = cz + c[1];
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean center = (dx == 0 && dz == 0);
                    boolean rim = (Math.abs(dx) == 2 || Math.abs(dz) == 2);
                    if (center) {
                        for (int y = baseY + 1; y <= baseY + 7; y++) {
                            setBlock(w, tx + dx, y, tz + dz, Material.SHROOMLIGHT);
                        }
                        setBlock(w, tx, baseY + 8, tz, Material.MAGMA_BLOCK);
                    } else if (rim) {
                        for (int y = baseY + 1; y <= baseY + 7; y++) {
                            Material mat = (y >= 2 + baseY && y <= 5 + baseY && (dx == 0 || dz == 0))
                                    ? Material.IRON_BARS
                                    : Material.POLISHED_BLACKSTONE_BRICKS;
                            setBlock(w, tx + dx, y, tz + dz, mat);
                        }
                    }
                }
            }
        }

        // 外周の篝火台 (15, ±8 / ±8, 15)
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
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 10,
                Material.OBSIDIAN, Material.POLISHED_BLACKSTONE, Material.CRYING_OBSIDIAN, Material.PURPUR_PILLAR);
        addPerimeterBarriers(w, cx, cz, half, baseY + 11, baseY + 13);

        // フラットな巨大魔法陣床（シーランタンを下敷きにしてガラスで発光）
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                int r2 = dx * dx + dz * dz;
                if ((r2 >= 32 && r2 <= 42) || (r2 >= 115 && r2 <= 135) || Math.abs(dx) == Math.abs(dz)) {
                    setBlock(w, cx + dx, baseY - 1, cz + dz, Material.SEA_LANTERN);
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.PURPLE_STAINED_GLASS : Material.MAGENTA_STAINED_GLASS);
                } else if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                    setBlock(w, cx + dx, baseY, cz + dz, Material.AMETHYST_BLOCK);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE : Material.OBSIDIAN);
                }
            }
        }

        // 外周の8本オベリスク＋エンドロッド
        int[][] obelisks = {
                {-16, -8}, {-16, 8}, {16, -8}, {16, 8},
                {-8, -16}, {8, -16}, {-8, 16}, {8, 16}
        };
        for (int[] ob : obelisks) {
            int ox = cx + ob[0], oz = cz + ob[1];
            setBlock(w, ox, baseY + 1, oz, Material.CRYING_OBSIDIAN);
            for (int y = baseY + 2; y <= baseY + 7; y++) {
                setBlock(w, ox, y, oz, Material.PURPUR_PILLAR);
            }
            setBlock(w, ox, baseY + 8, oz, Material.AMETHYST_BLOCK);
            setBlock(w, ox, baseY + 9, oz, Material.END_ROD);
        }

        // 頭上に浮かぶ星界リング（y = baseY + 10）
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -7; dz <= 7; dz++) {
                int r2 = dx * dx + dz * dz;
                if (r2 >= 40 && r2 <= 54) {
                    setBlock(w, cx + dx, baseY + 10, cz + dz, ((dx + dz) & 1) == 0 ? Material.AMETHYST_BLOCK : Material.SEA_LANTERN);
                }
            }
        }

        registerArenaCoords(ArenaType.FORBIDDEN_ALTAR, w, cx, baseY, cz);
    }

    // ════════════════════════════════════════════════════════════
    //  6. 魔王の玉座 (51x51 最終決戦シタデル)
    // ════════════════════════════════════════════════════════════
    private void buildDemonLordThrone(World w, int cx, int baseY, int cz) {
        int half = 25; // 51x51 大闘技場
        buildBoxFloorAndWalls(w, cx, baseY, cz, half, 13,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.DEEPSLATE_TILES, Material.OBSIDIAN, Material.CRYING_OBSIDIAN);
        addPerimeterBarriers(w, cx, cz, half, baseY + 14, baseY + 17);

        // 真紅の絨毯と金脈黒曜の床
        for (int dx = -half + 1; dx <= half - 1; dx++) {
            for (int dz = -half + 1; dz <= half - 1; dz++) {
                if (Math.abs(dx) <= 2 && dz >= -14 && dz <= 18) {
                    setBlock(w, cx + dx, baseY, cz + dz, Math.abs(dx) == 2 ? Material.GILDED_BLACKSTONE : Material.RED_CONCRETE);
                } else {
                    setBlock(w, cx + dx, baseY, cz + dz, ((dx + dz) & 1) == 0 ? Material.POLISHED_BLACKSTONE_BRICKS : Material.BLACKSTONE);
                }
            }
        }

        // 北奥の魔王の玉座＆角付き大祭壇
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -22; dz <= -15; dz++) {
                setBlock(w, cx + dx, baseY + 1, cz + dz, Math.abs(dx) >= 6 ? Material.GILDED_BLACKSTONE : Material.RED_NETHER_BRICKS);
            }
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -22; dz <= -18; dz++) {
                setBlock(w, cx + dx, baseY + 2, cz + dz, Material.POLISHED_BLACKSTONE_BRICKS);
            }
        }
        for (int y = baseY + 3; y <= baseY + 11; y++) {
            for (int dx = -2; dx <= 2; dx++) {
                setBlock(w, cx + dx, y, cz - 22, (Math.abs(dx) == 2 || y >= baseY + 9) ? Material.OBSIDIAN : Material.RED_NETHER_BRICKS);
            }
        }
        // 玉座の巨大な角
        for (int h = 0; h < 5; h++) {
            setBlock(w, cx - 4 - h, baseY + 7 + h, cz - 21, Material.CRYING_OBSIDIAN);
            setBlock(w, cx + 4 + h, baseY + 7 + h, cz - 21, Material.CRYING_OBSIDIAN);
        }
        setBlock(w, cx - 6, baseY + 2, cz - 16, Material.SOUL_CAMPFIRE);
        setBlock(w, cx + 6, baseY + 2, cz - 16, Material.SOUL_CAMPFIRE);

        // 東西の黒曜リブ柱
        for (int dz : new int[]{-15, -5, 5, 15}) {
            for (int sx : new int[]{-21, 21}) {
                for (int y = baseY + 1; y <= baseY + 11; y++) {
                    setBlock(w, cx + sx, y, cz + dz, Material.CRYING_OBSIDIAN);
                }
                setBlock(w, cx + sx + (sx < 0 ? 1 : -1), baseY + 8, cz + dz, Material.SOUL_LANTERN);
            }
        }

        // 光る守護クリスタル台座4基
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
        }

        Location center = new Location(w, cx + 0.5, baseY + 1, cz + 0.5);
        Location playerSpawn = new Location(w, cx + 0.5, baseY + 1, cz + 17.5, 180f, 0f);
        List<Location> targets = new ArrayList<>();
        targets.add(new Location(w, cx + 0.5, baseY + 2, cz - 12.5)); // 魔王スポーン位置
        for (int[] cb : crystalBases) {
            targets.add(new Location(w, cx + cb[0] + 0.5, baseY + 3, cz + cb[1] + 0.5));
        }
        arenaSlots.put(ArenaType.DEMON_LORD_THRONE, new ArrayList<>(List.of(
                new ArenaSlot(center, playerSpawn, targets)
        )));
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
            if (lobbySpawn != null) cfg.set("lobby", serializeLoc(lobbySpawn));

            for (ArenaType t : ArenaType.values()) {
                List<ArenaSlot> slots = arenaSlots.get(t);
                if (slots == null || slots.isEmpty()) continue;

                // 後方互換用に先頭スロットを従来パスにも出力
                ArenaSlot primary = slots.get(0);
                cfg.set("arenas." + t.name() + ".center", serializeLoc(primary.center()));
                cfg.set("arenas." + t.name() + ".player", serializeLoc(primary.playerSpawn()));
                List<String> primaryTargets = new ArrayList<>();
                for (Location l : primary.targetSpawns()) primaryTargets.add(serializeLoc(l));
                cfg.set("arenas." + t.name() + ".targets", primaryTargets);

                // 全ウィング(slots)保存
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
