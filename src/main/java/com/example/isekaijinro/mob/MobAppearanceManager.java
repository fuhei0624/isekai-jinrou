package com.example.isekaijinro.mob;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.QuestRegistry;
import com.example.isekaijinro.quest.QuestType;
import com.example.isekaijinro.util.AttributeUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * クエストMOB・ボスの装備/見た目カスタマイズ、ボス固有スキル、
 * ダメージ数値ポップアップ(TextDisplay)、頭上HPバーを統括管理するクラス。
 */
public class MobAppearanceManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;

    private final Map<UUID, Double> mobBaseMaxHp = new HashMap<>();
    private final Map<UUID, String> mobBaseTitle = new HashMap<>();
    private final Map<UUID, BukkitTask> bossSkillTasks = new HashMap<>();
    private final Set<UUID> activePopups = new HashSet<>();
    private final Random rng = new Random();

    public MobAppearanceManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
    }

    public void registerTrackedMob(LivingEntity mob, String title, double maxHp) {
        mobBaseTitle.put(mob.getUniqueId(), title);
        mobBaseMaxHp.put(mob.getUniqueId(), maxHp);
        updateHpDisplay(mob);
    }

    public void customizeQuestMob(LivingEntity mob, QuestRegistry.QuestData qData, double maxHp) {
        String title = "【" + qData.rank + "級】" + qData.title;
        EntityEquipment eq = mob.getEquipment();

        switch (mob.getType()) {
            case ZOMBIE -> {
                title = "ゴブリン兵";
                AttributeUtil.setScale(mob, 0.85);
                if (eq != null) {
                    eq.setHelmet(dyedLeather(Material.LEATHER_HELMET, Color.fromRGB(60, 120, 60)));
                    eq.setChestplate(dyedLeather(Material.LEATHER_CHESTPLATE, Color.fromRGB(70, 130, 50)));
                    eq.setItemInMainHand(new ItemStack(Material.STONE_SWORD));
                    zeroDrops(eq);
                }
            }
            case SKELETON -> {
                title = "魔導スケルトン";
                if (eq != null) {
                    eq.setHelmet(new ItemStack(Material.WITHER_SKELETON_SKULL));
                    eq.setChestplate(dyedLeather(Material.LEATHER_CHESTPLATE, Color.fromRGB(110, 40, 160)));
                    eq.setLeggings(dyedLeather(Material.LEATHER_LEGGINGS, Color.fromRGB(90, 30, 140)));
                    ItemStack bow = new ItemStack(Material.BOW);
                    try { bow.addEnchantment(Enchantment.POWER, 1); } catch (Exception ignored) {}
                    eq.setItemInMainHand(bow);
                    zeroDrops(eq);
                }
            }
            case PIGLIN_BRUTE -> {
                title = "略奪王の親衛隊";
                if (eq != null) {
                    eq.setHelmet(trimmedArmor(Material.IRON_HELMET, TrimMaterial.GOLD, TrimPattern.SENTRY));
                    eq.setChestplate(trimmedArmor(Material.IRON_CHESTPLATE, TrimMaterial.GOLD, TrimPattern.SENTRY));
                    eq.setItemInMainHand(new ItemStack(Material.IRON_AXE));
                    zeroDrops(eq);
                }
            }
            case WITHER_SKELETON -> {
                title = "黒騎士";
                if (eq != null) {
                    eq.setHelmet(trimmedArmor(Material.IRON_HELMET, TrimMaterial.REDSTONE, TrimPattern.SILENCE));
                    eq.setChestplate(trimmedArmor(Material.CHAINMAIL_CHESTPLATE, TrimMaterial.REDSTONE, TrimPattern.SILENCE));
                    eq.setItemInMainHand(new ItemStack(Material.IRON_SWORD));
                    zeroDrops(eq);
                }
            }
            case EVOKER -> {
                title = "🌙 闇の邪術師";
                if (eq != null) {
                    eq.setHelmet(dyedLeather(Material.LEATHER_HELMET, Color.fromRGB(45, 10, 70)));
                    eq.setItemInMainHand(new ItemStack(Material.BLAZE_ROD));
                    zeroDrops(eq);
                }
            }
            default -> {
                if (qData.type == QuestType.BOSS) {
                    title = "👑 " + qData.title;
                }
            }
        }

        if (qData.type == QuestType.BOSS || qData.type == QuestType.NIGHT_BOUNTY || qData.type == QuestType.BOSS_RUSH) {
            title = "👑 " + qData.title;
            attachBossSkills(mob, qData);
        }

        mob.setCustomNameVisible(true);
        registerTrackedMob(mob, title, maxHp);
    }

    public void customizeGhost(LivingEntity mob, String title, double maxHp) {
        mob.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 20 * 300, 0, false, false));
        EntityEquipment eq = mob.getEquipment();
        if (eq != null) {
            ItemStack helm = new ItemStack(Material.IRON_HELMET);
            try { helm.addUnsafeEnchantment(Enchantment.UNBREAKING, 1); } catch (Exception ignored) {}
            eq.setHelmet(helm);
            eq.setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            zeroDrops(eq);
        }
        mob.setCustomNameVisible(true);
        registerTrackedMob(mob, title, maxHp);
    }

    public void customizeBandit(LivingEntity mob, boolean leader, double maxHp) {
        EntityEquipment eq = mob.getEquipment();
        if (eq != null) {
            if (leader) {
                eq.setHelmet(trimmedArmor(Material.IRON_HELMET, TrimMaterial.REDSTONE, TrimPattern.RAISER));
                eq.setChestplate(dyedLeather(Material.LEATHER_CHESTPLATE, Color.fromRGB(130, 30, 30)));
                eq.setItemInMainHand(new ItemStack(Material.STONE_AXE));
                AttributeUtil.setScale(mob, 1.25);
            } else {
                eq.setHelmet(dyedLeather(Material.LEATHER_HELMET, Color.fromRGB(130, 30, 30)));
                eq.setItemInMainHand(new ItemStack(Material.STONE_SWORD));
            }
            zeroDrops(eq);
        }
        mob.setCustomNameVisible(true);
        registerTrackedMob(mob, leader ? "☠ 盗賊団首領" : "🗡 盗賊団員", maxHp);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCreatureSpawn(org.bukkit.event.entity.CreatureSpawnEvent event) {
        var reason = event.getSpawnReason();
        if (reason != org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM
                && reason != org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.COMMAND
                && reason != org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChangeBlock(org.bukkit.event.entity.EntityChangeBlockEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(org.bukkit.event.entity.EntityExplodeEvent event) {
        event.blockList().clear();
    }

    private void attachBossSkills(LivingEntity boss, QuestRegistry.QuestData qData) {
        BukkitTask task = new BukkitRunnable() {
            int sec = 0;

            @Override
            public void run() {
                if (boss.isDead() || !boss.isValid()) {
                    bossSkillTasks.remove(boss.getUniqueId());
                    cancel();
                    return;
                }
                sec++;
                Location loc = boss.getLocation();

                // 常時オーラパーティクル
                switch (boss.getType()) {
                    case BLAZE -> loc.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 1.4, 0), 10, 0.7, 0.7, 0.7, 0.02);
                    case ELDER_GUARDIAN -> loc.getWorld().spawnParticle(Particle.SCULK_SOUL, loc.clone().add(0, 1.2, 0), 6, 0.8, 0.6, 0.8, 0.02);
                    case IRON_GOLEM -> loc.getWorld().spawnParticle(Particle.WAX_ON, loc.clone().add(0, 1.5, 0), 8, 0.7, 0.7, 0.7, 0);
                    default -> loc.getWorld().spawnParticle(Particle.SMOKE, loc.clone().add(0, 1.2, 0), 8, 0.6, 0.6, 0.6, 0.02);
                }

                // 7秒ごとにボス固有スキル発動
                if (sec % 7 != 0) return;

                switch (boss.getType()) {
                    case RAVAGER -> {
                        loc.getWorld().playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 1.2f, 0.8f);
                        loc.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 1, 0), 2);
                        for (LivingEntity le : loc.getNearbyLivingEntities(5.5, 3.0, 5.5)) {
                            if (le instanceof Player p) {
                                Vector push = p.getLocation().toVector().subtract(loc.toVector()).normalize().multiply(1.3).setY(0.5);
                                p.setVelocity(push);
                                p.damage(6.0, boss);
                            }
                        }
                    }
                    case BLAZE -> {
                        List<Player> nearby = new ArrayList<>();
                        for (LivingEntity le : loc.getNearbyLivingEntities(12.0, 6.0, 12.0)) {
                            if (le instanceof Player p && p.getGameMode() != GameMode.SPECTATOR) nearby.add(p);
                        }
                        if (!nearby.isEmpty()) {
                            Player t = nearby.get(rng.nextInt(nearby.size()));
                            Location pLoc = t.getLocation().clone();
                            pLoc.getWorld().spawnParticle(Particle.DUST, pLoc.clone().add(0, 0.3, 0), 20, 1.2, 0.2, 1.2,
                                    new Particle.DustOptions(Color.ORANGE, 1.6f));
                            new BukkitRunnable() {
                                @Override
                                public void run() {
                                    if (!boss.isDead()) {
                                        pLoc.getWorld().spawnParticle(Particle.FLAME, pLoc.clone().add(0, 1, 0), 50, 1.0, 1.5, 1.0, 0.08);
                                        pLoc.getWorld().playSound(pLoc, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 0.7f);
                                        for (LivingEntity le : pLoc.getNearbyLivingEntities(2.8, 3.0, 2.8)) {
                                            if (le instanceof Player p) {
                                                p.setFireTicks(80);
                                                p.damage(7.0, boss);
                                            }
                                        }
                                    }
                                }
                            }.runTaskLater(plugin, 25L);
                        }
                    }
                    case IRON_GOLEM -> {
                        loc.getWorld().playSound(loc, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.6f);
                        loc.getWorld().spawnParticle(Particle.BLOCK, loc, 40, 1.5, 0.3, 1.5, Material.STONE.createBlockData());
                        for (LivingEntity le : loc.getNearbyLivingEntities(6.0, 3.0, 6.0)) {
                            if (le instanceof Player p) {
                                p.damage(6.5, boss);
                                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                            }
                        }
                    }
                    case ELDER_GUARDIAN -> {
                        loc.getWorld().playSound(loc, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1.0f, 0.9f);
                        for (LivingEntity le : loc.getNearbyLivingEntities(10.0, 6.0, 10.0)) {
                            if (le instanceof Player p) {
                                Vector pull = loc.toVector().subtract(p.getLocation().toVector()).normalize().multiply(0.9).setY(0.3);
                                p.setVelocity(pull);
                                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0));
                                p.damage(5.0, boss);
                            }
                        }
                    }
                    default -> {}
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        bossSkillTasks.put(boss.getUniqueId(), task);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDealDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (target instanceof ArmorStand) return;

        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(target)) return;

        double dmg = event.getFinalDamage();
        if (dmg <= 0.1) return;

        PlayerData pd = playerManager.getPlayerData(attacker.getUniqueId());
        if (pd != null) pd.addDamageDealt(dmg);

        spawnDamagePopup(target, dmg);

        if (mobBaseMaxHp.containsKey(target.getUniqueId())) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!target.isDead() && target.isValid()) updateHpDisplay(target);
                }
            }.runTaskLater(plugin, 1L);
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        mobBaseMaxHp.remove(id);
        mobBaseTitle.remove(id);
        BukkitTask t = bossSkillTasks.remove(id);
        if (t != null) t.cancel();
    }

    private void updateHpDisplay(LivingEntity mob) {
        String title = mobBaseTitle.get(mob.getUniqueId());
        Double maxHp = mobBaseMaxHp.get(mob.getUniqueId());
        if (title == null || maxHp == null || maxHp <= 0) return;

        double hp = Math.max(0.0, mob.getHealth());
        int bars = 8;
        int filled = (int) Math.round((hp / maxHp) * bars);
        String barStr = "█".repeat(Math.max(0, Math.min(bars, filled)))
                + "░".repeat(Math.max(0, bars - Math.max(0, Math.min(bars, filled))));

        mob.customName(Component.text(title + " ", NamedTextColor.RED)
                .append(Component.text("[" + barStr + " " + (int) Math.ceil(hp) + "/" + (int) Math.ceil(maxHp) + "]", NamedTextColor.GOLD)));
    }

    private void spawnDamagePopup(LivingEntity target, double dmg) {
        double ox = (rng.nextDouble() - 0.5) * 0.9;
        double oz = (rng.nextDouble() - 0.5) * 0.9;
        Location loc = target.getLocation().add(ox, target.getHeight() + 0.35, oz);
        TextDisplay td = (TextDisplay) loc.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        boolean crit = dmg >= 10.0;
        String text = String.format("-%.1f %s", dmg, crit ? "💥" : "");
        td.text(Component.text(text, crit ? NamedTextColor.GOLD : NamedTextColor.RED));
        td.setBillboard(Display.Billboard.CENTER);
        td.setBackgroundColor(Color.fromARGB(120, 15, 10, 10));
        activePopups.add(td.getUniqueId());

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (step >= 8 || !td.isValid()) {
                    td.remove();
                    activePopups.remove(td.getUniqueId());
                    cancel();
                    return;
                }
                td.teleport(td.getLocation().add(0, 0.06, 0));
                step++;
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private ItemStack dyedLeather(Material mat, Color color) {
        ItemStack item = new ItemStack(mat);
        if (item.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(color);
            item.setItemMeta(lm);
        }
        return item;
    }

    private ItemStack trimmedArmor(Material mat, TrimMaterial tMat, TrimPattern tPat) {
        ItemStack item = new ItemStack(mat);
        if (item.getItemMeta() instanceof ArmorMeta am) {
            try {
                am.setTrim(new ArmorTrim(tMat, tPat));
                item.setItemMeta(am);
            } catch (Throwable ignored) {}
        }
        return item;
    }

    private void zeroDrops(EntityEquipment eq) {
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHandDropChance(0f);
    }

    public void cleanup() {
        for (BukkitTask t : bossSkillTasks.values()) t.cancel();
        bossSkillTasks.clear();
        mobBaseMaxHp.clear();
        mobBaseTitle.clear();
        for (UUID id : new ArrayList<>(activePopups)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        activePopups.clear();
    }
}
