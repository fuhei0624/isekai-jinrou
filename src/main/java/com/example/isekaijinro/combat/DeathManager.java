package com.example.isekaijinro.combat;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

public class DeathManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final GameManager gameManager;
    private final ArenaBuilder arenaBuilder;
    private final CommunicationManager commManager;

    private static class CorpseRecord {
        final String victimName;
        final Role victimRole;
        final String cause;
        final long deathMillis;
        final boolean fake;
        final List<String> forensicHints;
        boolean lootedByHomunculus;

        CorpseRecord(String victimName, Role victimRole, String cause, long deathMillis,
                     boolean fake, List<String> forensicHints) {
            this.victimName = victimName;
            this.victimRole = victimRole;
            this.cause = cause;
            this.deathMillis = deathMillis;
            this.fake = fake;
            this.forensicHints = forensicHints;
            this.lootedByHomunculus = false;
        }
    }

    private record PendingDemonKill(UUID attackerUuid, long timestamp) {}

    private final Map<UUID, PendingDemonKill> recentDemonKills = new HashMap<>();
    private final Map<Location, CorpseRecord> corpseRecords = new HashMap<>();

    public DeathManager(IsekaiJinroPlugin plugin, PlayerManager playerManager, GameManager gameManager,
                        ArenaBuilder arenaBuilder, CommunicationManager commManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.gameManager = gameManager;
        this.arenaBuilder = arenaBuilder;
        this.commManager = commManager;
    }

    public void markDemonKill(UUID victimUuid, Player attacker) {
        recentDemonKills.put(victimUuid, new PendingDemonKill(attacker.getUniqueId(), System.currentTimeMillis()));
    }

    public void registerFakeBarrel(Location blockLoc, String placerName) {
        Location key = blockLoc.getBlock().getLocation();
        corpseRecords.put(key, new CorpseRecord(placerName, Role.ADVENTURER, "偽の罠", System.currentTimeMillis(), true, List.of()));
    }

    public Location getNearestRealBarrel(Location from) {
        if (from == null || from.getWorld() == null) return null;
        Location best = null;
        double bestDist = Double.MAX_VALUE;
        for (Map.Entry<Location, CorpseRecord> e : corpseRecords.entrySet()) {
            if (e.getValue().fake) continue;
            Location loc = e.getKey();
            if (!from.getWorld().equals(loc.getWorld())) continue;
            double d = loc.distanceSquared(from);
            if (d < bestDist) {
                bestDist = d;
                best = loc.clone();
            }
        }
        return best;
    }

    public void clearAllBarrels() {
        for (Location loc : new ArrayList<>(corpseRecords.keySet())) {
            Block b = loc.getBlock();
            if (b.getType() == Material.BARREL) {
                if (b.getState() instanceof Barrel barrel) {
                    barrel.getInventory().clear();
                }
                b.setType(Material.AIR, false);
            }
        }
        corpseRecords.clear();
        recentDemonKills.clear();
        sweepGroundDrops();
    }

    /**
     * 試合終了・開始時にワールド上のドロップアイテム・経験値オーブ・刺さった矢をすべて除去し、
     * 前の試合の残骸が次の試合に持ち越されないようにする。
     */
    public void sweepGroundDrops() {
        for (World w : Bukkit.getWorlds()) {
            for (org.bukkit.entity.Entity e : w.getEntities()) {
                if (e instanceof org.bukkit.entity.Item
                        || e instanceof org.bukkit.entity.ExperienceOrb
                        || e instanceof org.bukkit.entity.AbstractArrow) {
                    e.remove();
                }
            }
        }
    }

    @EventHandler
    public void onPvpProtect(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker == null || attacker.equals(victim)) return;

        if (gameManager.getCurrentState() == GameState.WAITING) {
            event.setCancelled(true);
            return;
        }
        if (gameManager.isStartProtectionActive()) {
            event.setCancelled(true);
            attacker.sendActionBar(Component.text("🛡 開始保護タイム中は攻撃できません", NamedTextColor.AQUA));
            return;
        }
        if (arenaBuilder.isInLobbySafeZone(victim.getLocation()) || arenaBuilder.isInLobbySafeZone(attacker.getLocation())) {
            event.setCancelled(true);
            attacker.sendActionBar(Component.text("🛡 ギルド広場（安全地帯）では攻撃できません", NamedTextColor.AQUA));
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (gameManager.getCurrentState() == GameState.WAITING) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            event.deathMessage(null);
            Player victim = event.getEntity();
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().removeActiveQuest(victim);
                plugin.getQuestManager().cleanTempQuestItems(victim);
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!victim.isOnline() || gameManager.getCurrentState() != GameState.WAITING) return;
                Location waitLoc = arenaBuilder != null ? arenaBuilder.getWaitingLobbySpawn() : null;
                if (waitLoc != null) victim.teleport(waitLoc);
                victim.setGameMode(GameMode.ADVENTURE);
                if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(victim);
            }, 3L);
            return;
        }

        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().removeActiveQuest(victim);
        }

        PlayerData victimData = playerManager.getPlayerData(victim.getUniqueId());
        if (victimData != null) {
            victimData.setAlive(false);
        }

        PendingDemonKill demonKill = recentDemonKills.remove(victim.getUniqueId());
        boolean isDemonMagic = demonKill != null && (System.currentTimeMillis() - demonKill.timestamp()) <= 3000L;
        Player actualKiller = killer != null ? killer : (isDemonMagic ? Bukkit.getPlayer(demonKill.attackerUuid()) : null);

        String causeText;
        if (isDemonMagic) {
            causeText = "魔族の闇魔法（暗殺）";
        } else if (killer != null && !killer.equals(victim)) {
            causeText = "プレイヤーとの戦闘";
        } else {
            causeText = "モンスター / 環境";
        }

        if (killer != null && killer != victim) {
            PlayerData killerData = playerManager.getPlayerData(killer.getUniqueId());
            if (victimData != null && killerData != null) {
                int stolenAmount = victimData.getEmeralds() / 2;
                if (stolenAmount > 0) {
                    victimData.removeEmeralds(stolenAmount);
                    killerData.addEmeralds(stolenAmount);
                    killer.sendMessage(Component.text("対象をキルし、所持金 " + stolenAmount + "E を奪い取りました！", NamedTextColor.GOLD));
                }

                if (victimData.getRole() == Role.DEMON && killerData.getRole() != Role.DEMON) {
                    killerData.addEmeralds(5000);
                    killerData.addPoints(200);
                    killerData.addDemonKilled();
                    double maxHp = AttributeUtil.getMaxHealth(killer);
                    killer.setHealth(Math.min(maxHp, killer.getHealth() + 6.0));
                    int remDemons = 0;
                    for (PlayerData d : playerManager.getParticipatingPlayers()) {
                        if (d.isAlive() && d.getRole() == Role.DEMON) remDemons++;
                    }
                    String killerName = killerData.getNickname() != null ? killerData.getNickname() : killer.getName();
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage(Component.text("🔥 【魔族討伐】 " + killerName + " が魔族を1体討伐した！（残り魔族: " + remDemons + "体）", NamedTextColor.GOLD));
                        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
                    }
                    killer.sendMessage(Component.text("🏆 魔族討伐ボーナス: +5000E / +200pt / 体力回復！", NamedTextColor.GREEN));
                } else if (victimData.getRole() == Role.ADVENTURER && killerData.getRole() == Role.ADVENTURER) {
                    killerData.setRank("E");
                    killerData.addPoints(-killerData.getContributionPoints());
                    killer.sendMessage(Component.text("仲間の冒険者を手にかけた！ギルドの信頼を失い、ランクがEに転落した...", NamedTextColor.DARK_RED));
                    killer.playSound(killer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.5f);
                }
            }
        }

        List<String> forensicHints = collectForensicHints(victim, actualKiller);

        List<ItemStack> drops = new ArrayList<>(event.getDrops());
        event.getDrops().clear();

        Block block = victim.getLocation().getBlock();
        block.setType(Material.BARREL);
        if (block.getState() instanceof Barrel barrel) {
            Inventory barrelInv = barrel.getInventory();
            for (ItemStack item : drops) {
                if (item == null || item.getType() == Material.AIR) continue;
                String itemId = ItemKeyUtil.getId(item);
                if (CommunicationManager.isSignalItem(item)
                        || ItemKeyUtil.SPECTATOR_COMPASS.equals(itemId)
                        || ItemKeyUtil.LOBBY_MENU_COMPASS.equals(itemId)
                        || ItemKeyUtil.OP_MENU_ITEM.equals(itemId)
                        || ItemKeyUtil.TEMP_QUEST_TOOL.equals(itemId)
                        || ItemKeyUtil.QUEST_GATHER_ONLY.equals(itemId)
                        || ItemKeyUtil.DEMON_BOOK.equals(itemId)
                        || ItemKeyUtil.MADMAN_SMOKE.equals(itemId)
                        || ItemKeyUtil.MADMAN_BARREL.equals(itemId)
                        || ItemKeyUtil.MADMAN_SNARE.equals(itemId)
                        || ItemKeyUtil.DARK_AURA_CLOAK.equals(itemId)
                        || ItemKeyUtil.DARK_BLACKOUT.equals(itemId)
                        || ItemKeyUtil.DARK_BLINK.equals(itemId)
                        || ItemKeyUtil.DARK_FAKE_DIVINATION.equals(itemId)
                        || ItemKeyUtil.DARK_ALIBI_FORGE.equals(itemId)
                        || ItemKeyUtil.DARK_DESTROY_CORPSE.equals(itemId)) {
                    continue;
                }
                for (ItemStack overflow : barrelInv.addItem(item).values()) {
                    block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 1.0, 0.5), overflow);
                }
            }
        }

        String victimDisplay = (victimData != null && victimData.getNickname() != null) ? victimData.getNickname() : victim.getName();
        Role victimRole = victimData != null ? victimData.getRole() : Role.ADVENTURER;
        corpseRecords.put(block.getLocation(),
                new CorpseRecord(victimDisplay, victimRole, causeText, System.currentTimeMillis(), false, forensicHints));

        event.deathMessage(null);
        gameManager.checkWinCondition();
    }

    private List<String> collectForensicHints(Player victim, Player killer) {
        List<String> hints = new ArrayList<>();
        int nearbyAlive = 0;
        for (Player other : victim.getWorld().getPlayers()) {
            if (other.equals(victim) || other.getGameMode() == GameMode.SPECTATOR) continue;
            PlayerData od = playerManager.getPlayerData(other.getUniqueId());
            if (od != null && !od.isAlive()) continue;
            if (other.getLocation().distanceSquared(victim.getLocation()) <= 225.0) {
                nearbyAlive++;
            }
        }
        hints.add("犯行時 周囲15m以内の生存者数: " + nearbyAlive + "人");

        if (killer != null && !killer.equals(victim)) {
            PlayerData kd = playerManager.getPlayerData(killer.getUniqueId());
            List<String> profilePool = new ArrayList<>();
            if (kd != null) {
                boolean highRank = kd.getRank().equals("C") || kd.getRank().equals("B") || kd.getRank().equals("A");
                profilePool.add("犯人のランク傾向: " + (highRank ? "C級以上" : "D級以下"));
                profilePool.add("犯人の所持金傾向: " + (kd.getEmeralds() >= 3000 ? "3000E以上" : "3000E未満"));
            }
            boolean hasMelee = false, hasBow = false, hasMagic = false;
            for (ItemStack it : killer.getInventory().getContents()) {
                if (it == null) continue;
                String mat = it.getType().name();
                if (mat.endsWith("_SWORD") || mat.endsWith("_AXE") || it.getType() == Material.TRIDENT || it.getType() == Material.MACE) {
                    hasMelee = true;
                }
                if (it.getType() == Material.BOW || it.getType() == Material.CROSSBOW) hasBow = true;
                if (ItemKeyUtil.hasId(it, ItemKeyUtil.MAGIC_SPELL) || (it.hasItemMeta() && it.getItemMeta().hasDisplayName()
                        && PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName()).contains("の魔法"))) {
                    hasMagic = true;
                }
            }
            if (hasMagic) profilePool.add("犯人の装備痕跡: 属性魔法を所持");
            else if (hasBow) profilePool.add("犯人の装備痕跡: 弓/クロスボウを所持");
            else if (hasMelee) profilePool.add("犯人の装備痕跡: 近接武器を所持");

            Collections.shuffle(profilePool);
            for (int i = 0; i < Math.min(2, profilePool.size()); i++) {
                hints.add(profilePool.get(i));
            }
        }
        return hints;
    }

    @EventHandler
    public void onBarrelInspect(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.BARREL) return;

        CorpseRecord record = corpseRecords.get(block.getLocation());
        if (record == null) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;

        if (player.isSneaking()) {
            event.setCancelled(true);
            if (record.fake) {
                corpseRecords.remove(block.getLocation());
                if (block.getState() instanceof Barrel barrel) barrel.getInventory().clear();
                block.setType(Material.AIR, false);
                player.getWorld().spawnParticle(Particle.LARGE_SMOKE, block.getLocation().add(0.5, 0.5, 0.5), 30, 0.5, 0.5, 0.5, 0.02);
                player.playSound(player.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 1.0f, 0.7f);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                player.sendMessage(Component.text("⚠ 偽の遺体樽だった！（狂人の罠）", NamedTextColor.RED));
                return;
            }

            ItemStack held = player.getInventory().getItemInMainHand();

            // 1. 霊媒の香炉：死者の役職を鑑定
            if (ItemKeyUtil.hasId(held, ItemKeyUtil.MEDIUM_INCENSE)) {
                held.setAmount(held.getAmount() - 1);
                String text = "霊媒結果: " + record.victimName + " の正体は 【" + record.victimRole.getDisplayName() + "】";
                player.playSound(player.getLocation(), Sound.BLOCK_SOUL_SAND_BREAK, 1.2f, 0.8f);
                player.getWorld().spawnParticle(Particle.SOUL, block.getLocation().add(0.5, 1.0, 0.5), 25, 0.3, 0.4, 0.3, 0.02);
                player.sendMessage(Component.text("🪦 " + text + " だった！", NamedTextColor.LIGHT_PURPLE)
                        .append(commManager.createShareButton(player.getUniqueId(), text, "[📢 霊媒結果を全体に共有]")));
                return;
            }

            // 2. 証拠隠滅の灰（魔族/OP）：樽と痕跡を完全消滅
            if (ItemKeyUtil.hasId(held, ItemKeyUtil.DARK_DESTROY_CORPSE)) {
                PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
                if (!player.isOp() && (pd == null || pd.getRole() != Role.DEMON)) {
                    player.sendMessage(Component.text("😈 魔族にしか使用できません！", NamedTextColor.RED));
                    return;
                }
                held.setAmount(held.getAmount() - 1);
                corpseRecords.remove(block.getLocation());
                if (block.getState() instanceof Barrel barrel) barrel.getInventory().clear();
                block.setType(Material.AIR, false);
                block.getWorld().spawnParticle(Particle.LARGE_SMOKE, block.getLocation().add(0.5, 0.7, 0.5), 40, 0.4, 0.4, 0.4, 0.03);
                block.getWorld().playSound(block.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 0.9f, 0.8f);
                player.sendMessage(Component.text("🔥 証拠隠滅の灰で「" + record.victimName + "」の遺体樽を消滅させた！", NamedTextColor.DARK_PURPLE));
                return;
            }

            // 3. 通常の現場痕跡調査
            long elapsedSec = Math.max(0L, (System.currentTimeMillis() - record.deathMillis) / 1000L);
            String hintJoined = record.forensicHints.isEmpty() ? "" : (" | " + String.join(" / ", record.forensicHints));
            String summary = record.victimName + " の遺体 / 死因: " + record.cause + " / 約" + elapsedSec + "秒前" + hintJoined;

            player.sendMessage(Component.text("🔍 【遺体調査】 " + record.victimName + " の遺体 / 死因: " + record.cause + " / 約" + elapsedSec + "秒前", NamedTextColor.AQUA));
            for (String h : record.forensicHints) {
                player.sendMessage(Component.text("   └ 痕跡: " + h, NamedTextColor.YELLOW));
            }
            player.sendMessage(Component.text("   ")
                    .append(commManager.createShareButton(player.getUniqueId(), "遺体調査: " + summary, "[📢 調査・痕跡を全体に共有]")));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.2f);
        } else {
            if (!record.fake && !record.lootedByHomunculus) {
                PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
                if (pd != null && pd.isAlive() && pd.getRole() == Role.HOMUNCULUS) {
                    record.lootedByHomunculus = true;
                    pd.addEmeralds(1500);
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1));
                    player.sendMessage(Component.text("🧪 【ホムンクルス特性】 遺品から +1500E と俊足を得た！", NamedTextColor.LIGHT_PURPLE));
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
                }
            }
            player.sendActionBar(Component.text("💡 スニーク+右クリックで現場痕跡を調査 / 霊媒香炉で役職鑑定", NamedTextColor.YELLOW));
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (gameManager.getCurrentState() == GameState.WAITING) {
            Location waitingLoc = arenaBuilder != null ? arenaBuilder.getWaitingLobbySpawn() : null;
            if (waitingLoc != null) event.setRespawnLocation(waitingLoc);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || gameManager.getCurrentState() != GameState.WAITING) return;
                PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
                if (pd != null && pd.isSpectatorPreferred()) {
                    player.setGameMode(GameMode.SPECTATOR);
                } else {
                    player.setGameMode(GameMode.ADVENTURE);
                }
                if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(player);
            }, 1L);
            return;
        }
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        if (pd != null && pd.isParticipating() && !pd.isAlive()) {
            Location specLoc = arenaBuilder != null ? arenaBuilder.getLobbySpawn() : null;
            if (gameManager.getCurrentState() == GameState.RAID && arenaBuilder != null) {
                Location raidSpawn = arenaBuilder.getArenaPlayerSpawn(com.example.isekaijinro.world.ArenaType.DEMON_LORD_THRONE);
                if (raidSpawn != null) specLoc = raidSpawn;
            }
            if (specLoc != null) event.setRespawnLocation(specLoc);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || gameManager.getCurrentState() == GameState.WAITING) return;
                player.setGameMode(GameMode.SPECTATOR);
                player.getInventory().setItem(0, SpectatorCompassManager.createSpectatorCompass());
                if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(player);
                player.sendMessage(Component.text("💀 あなたは脱落しました。手元の『観戦ワープコンパス』で生存者のもとへ移動できます。", NamedTextColor.GRAY));
            }, 1L);
        }
    }
}
