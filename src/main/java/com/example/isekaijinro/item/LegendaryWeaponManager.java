package com.example.isekaijinro.item;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

public class LegendaryWeaponManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final ArenaBuilder arenaBuilder;
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Long> daggerEmpoweredUntil = new HashMap<>();

    public static final String NAME_MACE     = "【伝説】大地砕きのメイス";
    public static final String NAME_CROSSBOW = "【伝説】爆裂のクロスボウ";
    public static final String NAME_SWORD    = "【伝説】業火の大剣";
    public static final String NAME_BOW      = "【伝説】静寂の弓";
    public static final String NAME_STAFF    = "【伝説】星屑の杖";
    public static final String NAME_SHIELD   = "【伝説】イージスの盾";
    public static final String NAME_DAGGER   = "【伝説】影歩きの短剣";

    public LegendaryWeaponManager(IsekaiJinroPlugin plugin, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.arenaBuilder = arenaBuilder;
    }

    public void clearCooldowns() {
        cooldowns.clear();
        daggerEmpoweredUntil.clear();
    }

    public static ItemStack createHeavyMace() {
        ItemStack item = new ItemStack(Material.MACE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_MACE, NamedTextColor.GOLD));
            meta.lore(List.of(
                    Component.text("高所からの落下攻撃で絶大なダメージを叩き込む。", NamedTextColor.GRAY),
                    Component.text("右クリック: 高くジャンプ → 着地で地鳴らし (CT: 8秒)", NamedTextColor.GRAY)
            ));
            try { meta.addEnchant(Enchantment.DENSITY, 3, true); } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_MACE);
    }

    public static ItemStack createExplosiveCrossbow() {
        ItemStack item = new ItemStack(Material.CROSSBOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_CROSSBOW, NamedTextColor.GOLD));
            meta.lore(List.of(
                    Component.text("高速装填され、放たれた矢は着弾点で爆風を放つ。", NamedTextColor.GRAY),
                    Component.text("（地形破壊なし・クエスト共闘時は味方安全）", NamedTextColor.DARK_GRAY)
            ));
            try {
                meta.addEnchant(Enchantment.QUICK_CHARGE, 3, true);
                meta.addEnchant(Enchantment.MULTISHOT, 1, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_CROSSBOW);
    }

    public static ItemStack createFlameSword() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_SWORD, NamedTextColor.GOLD));
            meta.lore(List.of(Component.text("斬りつけた対象と周囲の敵を炎上させる業火の刃。", NamedTextColor.GRAY)));
            try {
                meta.addEnchant(Enchantment.SHARPNESS, 3, true);
                meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_SWORD);
    }

    public static ItemStack createSilenceBow() {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_BOW, NamedTextColor.GOLD));
            meta.lore(List.of(Component.text("命中した敵を強烈に鈍化・弱体化させる。", NamedTextColor.GRAY)));
            try {
                meta.addEnchant(Enchantment.POWER, 3, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_BOW);
    }

    public static ItemStack createStarStaff() {
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_STAFF, NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリック: 20m貫通星屑ビームを放つ (CT: 7秒)", NamedTextColor.GRAY),
                    Component.text("敵に14ダメージ＋周囲の味方を回復", NamedTextColor.GREEN)
            ));
            try { meta.addEnchant(Enchantment.UNBREAKING, 3, true); } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_STAFF);
    }

    public static ItemStack createAegisShield() {
        ItemStack item = new ItemStack(Material.SHIELD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_SHIELD, NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("右クリック: 6秒間 耐性II＋衝撃波ノックバック (CT: 12秒)", NamedTextColor.GRAY)
            ));
            try { meta.addEnchant(Enchantment.UNBREAKING, 5, true); } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_SHIELD);
    }

    public static ItemStack createShadowDagger() {
        ItemStack item = new ItemStack(Material.IRON_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_DAGGER, NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                    Component.text("右クリック: 前方へ高速ダッシュ＋次の攻撃強化 (+6ダメ)", NamedTextColor.GRAY),
                    Component.text("CT: 10秒", NamedTextColor.DARK_GRAY)
            ));
            try { meta.addEnchant(Enchantment.SHARPNESS, 4, true); } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LEGENDARY_DAGGER);
    }

    public static ItemStack createRandomLegendary() {
        int r = new Random().nextInt(7);
        return switch (r) {
            case 0 -> createHeavyMace();
            case 1 -> createExplosiveCrossbow();
            case 2 -> createFlameSword();
            case 3 -> createSilenceBow();
            case 4 -> createStarStaff();
            case 5 -> createAegisShield();
            default -> createShadowDagger();
        };
    }

    private boolean isWeapon(ItemStack item, String keyId, String fallbackName) {
        if (ItemKeyUtil.hasId(item, keyId)) return true;
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals(fallbackName);
    }

    private final Set<UUID> inMeleeAoE = new HashSet<>();

    private boolean isCoopContext(Player player) {
        if (player == null) return false;
        if (plugin.getGameManager().getCurrentState() == GameState.RAID) return true;
        if (plugin.getWorldInvasionManager() != null && plugin.getWorldInvasionManager().isActive()) return true;
        return plugin.getQuestManager() != null && plugin.getQuestManager().getQuestOfPlayer(player) != null;
    }

    private boolean shouldSkipAoETarget(LivingEntity e, Player caster) {
        if (e.equals(caster)) return true;
        if (e instanceof Villager && e.isInvulnerable()) return true;
        if (e instanceof Player tp) {
            if (tp.getGameMode() == GameMode.SPECTATOR) return true;
            if (plugin.getGameManager().getCurrentState() == GameState.WAITING) return true;
            if (plugin.getGameManager().isStartProtectionActive()) return true;
            if (arenaBuilder.isInLobbySafeZone(tp.getLocation())) return true;
            if (isCoopContext(caster)) return true;
        }
        return false;
    }

    private boolean onCooldown(Player player, String key, long cdMillis, Material visualMat) {
        long now = System.currentTimeMillis();
        cooldowns.putIfAbsent(player.getUniqueId(), new HashMap<>());
        Map<String, Long> pcd = cooldowns.get(player.getUniqueId());
        if (pcd.containsKey(key) && pcd.get(key) > now) {
            long left = (pcd.get(key) - now) / 1000 + 1;
            player.sendActionBar(Component.text("武器のクールダウン中... あと " + left + "秒", NamedTextColor.RED));
            return true;
        }
        pcd.put(key, now + cdMillis);
        if (visualMat != null) {
            player.setCooldown(visualMat, (int) (cdMillis / 50L));
        }
        return false;
    }

    @EventHandler
    public void onWeaponRightClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (plugin.getGameManager().getCurrentState() == GameState.WAITING) return;
        ItemStack item = player.getInventory().getItemInMainHand();

        // メイス：跳躍＋着地地鳴らし
        if (isWeapon(item, ItemKeyUtil.LEGENDARY_MACE, NAME_MACE)) {
            if (onCooldown(player, "mace_jump", 8000, item.getType())) return;
            Vector dir = player.getLocation().getDirection().normalize();
            player.setVelocity(new Vector(dir.getX() * 0.6, 1.3, dir.getZ() * 0.6));
            player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.0f, 1.0f);
            player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 20, 0.3, 0.1, 0.3, 0.05);

            new BukkitRunnable() {
                int ticks = 0;
                boolean leftGround = false;

                @Override
                public void run() {
                    ticks++;
                    if (!player.isOnline() || player.isDead() || plugin.getGameManager().getCurrentState() == GameState.WAITING) {
                        cancel();
                        return;
                    }
                    if (!player.isOnGround() && ticks > 3) leftGround = true;
                    if (leftGround && player.isOnGround()) {
                        Location loc = player.getLocation();
                        loc.getWorld().spawnParticle(Particle.EXPLOSION, loc, 3, 0.5, 0.1, 0.5, 0);
                        loc.getWorld().spawnParticle(Particle.BLOCK, loc, 60, 1.5, 0.2, 1.5,
                                loc.getBlock().getRelative(0, -1, 0).getBlockData());
                        loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
                        for (LivingEntity e : loc.getNearbyLivingEntities(6, 4, 6)) {
                            if (shouldSkipAoETarget(e, player)) continue;
                            e.damage(8.0, player);
                            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                        }
                        player.sendActionBar(Component.text("地鳴らし発動！", NamedTextColor.GOLD));
                        cancel();
                    }
                    if (ticks > 100) cancel();
                }
            }.runTaskTimer(plugin, 0L, 1L);
            return;
        }

        // 星屑の杖：貫通ビーム＋味方回復
        if (isWeapon(item, ItemKeyUtil.LEGENDARY_STAFF, NAME_STAFF)) {
            event.setCancelled(true);
            if (onCooldown(player, "star_staff", 7000, item.getType())) return;
            Location eye = player.getEyeLocation();
            Vector dir = eye.getDirection().normalize();
            player.playSound(eye, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.5f);
            player.playSound(eye, Sound.ENTITY_ALLAY_AMBIENT_WITH_ITEM, 1.0f, 1.2f);

            Set<UUID> hitEntities = new HashSet<>();
            for (double d = 1.0; d <= 20.0; d += 0.8) {
                Location pt = eye.clone().add(dir.clone().multiply(d));
                if (pt.getBlock().getType().isSolid()) break;
                pt.getWorld().spawnParticle(Particle.END_ROD, pt, 2, 0.1, 0.1, 0.1, 0.01);
                for (LivingEntity le : pt.getNearbyLivingEntities(1.5)) {
                    if (le.equals(player) || (le instanceof Villager && le.isInvulnerable()) || !hitEntities.add(le.getUniqueId())) continue;
                    if (le instanceof Player tp) {
                        if (tp.getGameMode() == GameMode.SPECTATOR) continue;
                        if (isCoopContext(player)) {
                            double maxHp = AttributeUtil.getMaxHealth(tp);
                            tp.setHealth(Math.min(maxHp, tp.getHealth() + 4.0));
                            tp.getWorld().spawnParticle(Particle.HEART, tp.getLocation().add(0, 1.2, 0), 8, 0.3, 0.3, 0.3);
                        } else if (!arenaBuilder.isInLobbySafeZone(tp.getLocation()) && !plugin.getGameManager().isStartProtectionActive()) {
                            tp.damage(10.0, player);
                        }
                    } else {
                        le.damage(14.0, player);
                    }
                }
            }
            return;
        }

        // イージスの盾：防御バフ＋周囲ノックバック
        if (isWeapon(item, ItemKeyUtil.LEGENDARY_SHIELD, NAME_SHIELD)) {
            if (onCooldown(player, "aegis_shield", 12000, null)) return;
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 1));
            player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 120, 1));
            player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.2f, 0.7f);
            player.getWorld().spawnParticle(Particle.WAX_ON, player.getLocation().add(0, 1, 0), 30, 1.2, 0.8, 1.2);
            for (LivingEntity le : player.getLocation().getNearbyLivingEntities(5.0, 3.0, 5.0)) {
                if (shouldSkipAoETarget(le, player)) continue;
                Vector diff = le.getLocation().toVector().subtract(player.getLocation().toVector());
                Vector push = (diff.lengthSquared() < 0.0001)
                        ? new Vector(0, 0.45, 0)
                        : diff.normalize().multiply(1.4).setY(0.45);
                le.setVelocity(push);
                le.damage(4.0, player);
            }
            player.sendActionBar(Component.text("🛡 イージスの加護発動！", NamedTextColor.YELLOW));
            return;
        }

        // 影歩きの短剣：高速ダッシュ＋次撃強化
        if (isWeapon(item, ItemKeyUtil.LEGENDARY_DAGGER, NAME_DAGGER)) {
            if (onCooldown(player, "shadow_dagger", 10000, item.getType())) return;
            Vector dash = player.getLocation().getDirection().normalize().multiply(1.5).setY(0.25);
            player.setVelocity(dash);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 1));
            daggerEmpoweredUntil.put(player.getUniqueId(), System.currentTimeMillis() + 5000L);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.6f);
            player.getWorld().spawnParticle(Particle.SMOKE, player.getLocation().add(0, 1, 0), 25, 0.3, 0.5, 0.3, 0.05);
            player.sendActionBar(Component.text("⚡ 影歩き発動！（次の攻撃 +6ダメージ）", NamedTextColor.LIGHT_PURPLE));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMeleeAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (plugin.getGameManager().getCurrentState() == GameState.WAITING) return;
        if (!inMeleeAoE.add(player.getUniqueId())) return;
        try {
            ItemStack item = player.getInventory().getItemInMainHand();

            if (isWeapon(item, ItemKeyUtil.LEGENDARY_MACE, NAME_MACE)) {
                Location loc = target.getLocation().add(0, 1, 0);
                loc.getWorld().spawnParticle(Particle.SWEEP_ATTACK, loc, 5, 1, 0.5, 1, 0);
                for (LivingEntity e : loc.getNearbyLivingEntities(3.5, 3, 3.5)) {
                    if (e.equals(target) || shouldSkipAoETarget(e, player)) continue;
                    e.damage(5.0, player);
                    e.getWorld().spawnParticle(Particle.CRIT, e.getLocation().add(0, 1, 0), 8);
                }
            }

            if (isWeapon(item, ItemKeyUtil.LEGENDARY_SWORD, NAME_SWORD)) {
                if (!shouldSkipAoETarget(target, player)) {
                    target.setFireTicks(100);
                }
                Location loc = target.getLocation().add(0, 1, 0);
                loc.getWorld().spawnParticle(Particle.FLAME, loc, 25, 0.5, 0.5, 0.5, 0.05);
                loc.getWorld().playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 0.8f, 1.0f);
                for (LivingEntity e : loc.getNearbyLivingEntities(3, 3, 3)) {
                    if (e.equals(target) || shouldSkipAoETarget(e, player)) continue;
                    e.setFireTicks(60);
                    e.damage(3.0, player);
                }
            }

            if (isWeapon(item, ItemKeyUtil.LEGENDARY_DAGGER, NAME_DAGGER)) {
                long until = daggerEmpoweredUntil.getOrDefault(player.getUniqueId(), 0L);
                if (until > System.currentTimeMillis()) {
                    daggerEmpoweredUntil.remove(player.getUniqueId());
                    event.setDamage(event.getDamage() + 6.0);
                    target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1, 0), 20, 0.3, 0.4, 0.3, 0.1);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.3f);
                }
            }
        } finally {
            inMeleeAoE.remove(player.getUniqueId());
        }
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        ItemStack bow = event.getBow();
        if (!(event.getProjectile() instanceof Arrow arrow)) return;

        if (isWeapon(bow, ItemKeyUtil.LEGENDARY_CROSSBOW, NAME_CROSSBOW)) {
            arrow.setMetadata("legendary_explosive", new FixedMetadataValue(plugin, true));
        } else if (isWeapon(bow, ItemKeyUtil.LEGENDARY_BOW, NAME_BOW)) {
            arrow.setMetadata("legendary_silence", new FixedMetadataValue(plugin, true));
        }
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;
        Player shooter = (arrow.getShooter() instanceof Player p) ? p : null;

        if (arrow.hasMetadata("legendary_explosive")) {
            Location loc = arrow.getLocation();
            loc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1);
            loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.1f);
            for (LivingEntity le : loc.getNearbyLivingEntities(3.5, 3.5, 3.5)) {
                if (shooter != null && shouldSkipAoETarget(le, shooter)) continue;
                if (arenaBuilder.isInLobbySafeZone(le.getLocation())) continue;
                le.damage(10.0, shooter != null ? shooter : arrow);
            }
            arrow.remove();
            return;
        }

        if (arrow.hasMetadata("legendary_silence")) {
            if (event.getHitEntity() instanceof LivingEntity target) {
                if (shooter == null || !shouldSkipAoETarget(target, shooter)) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 1));
                    target.getWorld().spawnParticle(Particle.SONIC_BOOM, target.getLocation().add(0, 1, 0), 1);
                    target.getWorld().playSound(target.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.5f);
                }
            }
            arrow.remove();
        }
    }
}
