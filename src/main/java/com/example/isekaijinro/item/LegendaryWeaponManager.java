package com.example.isekaijinro.item;

import com.example.isekaijinro.IsekaiJinroPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class LegendaryWeaponManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    // プレイヤーごと・武器ごとのクールダウン管理
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    // 武器名（識別用）
    public static final String NAME_MACE      = "【伝説】大地砕きのメイス";
    public static final String NAME_CROSSBOW  = "【伝説】爆裂のクロスボウ";
    public static final String NAME_SWORD     = "【伝説】業火の大剣";
    public static final String NAME_BOW       = "【伝説】静寂の弓";

    public LegendaryWeaponManager(IsekaiJinroPlugin plugin) {
        this.plugin = plugin;
    }

    // ════════════════════════════════════════
    //  武器生成メソッド
    // ════════════════════════════════════════

    public static ItemStack createHeavyMace() {
        ItemStack item = new ItemStack(Material.MACE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_MACE, NamedTextColor.GOLD));
            meta.lore(List.of(
                Component.text("高所からの落下攻撃で絶大なダメージを叩き込む。", NamedTextColor.GRAY),
                Component.text("右クリック: 高くジャンプ → 着地で地鳴らし（範囲スロー＋ダメージ）", NamedTextColor.GRAY),
                Component.text("通常攻撃: 周囲に衝撃波ダメージ", NamedTextColor.GRAY),
                Component.text("クールダウン: 8秒", NamedTextColor.DARK_GRAY)
            ));
            try { meta.addEnchant(Enchantment.DENSITY, 3, true); } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createExplosiveCrossbow() {
        ItemStack item = new ItemStack(Material.CROSSBOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_CROSSBOW, NamedTextColor.GOLD));
            meta.lore(List.of(
                Component.text("高速で装填され、放たれた矢は着弾点で爆発する。", NamedTextColor.GRAY),
                Component.text("（爆発で地形は壊れない）", NamedTextColor.DARK_GRAY)
            ));
            try {
                meta.addEnchant(Enchantment.QUICK_CHARGE, 3, true);
                meta.addEnchant(Enchantment.MULTISHOT, 1, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createFlameSword() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_SWORD, NamedTextColor.GOLD));
            meta.lore(List.of(
                Component.text("斬りつけた対象と、その周囲の敵を炎上させる業火の刃。", NamedTextColor.GRAY)
            ));
            try {
                meta.addEnchant(Enchantment.SHARPNESS, 3, true);
                meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createSilenceBow() {
        ItemStack item = new ItemStack(Material.BOW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(NAME_BOW, NamedTextColor.GOLD));
            meta.lore(List.of(
                Component.text("放たれた矢が命中した敵を強烈に鈍化させ、弱体化させる。", NamedTextColor.GRAY)
            ));
            try {
                meta.addEnchant(Enchantment.POWER, 3, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
            } catch (Exception ignored) {}
            item.setItemMeta(meta);
        }
        return item;
    }

    // ════════════════════════════════════════
    //  判定ヘルパー
    // ════════════════════════════════════════

    private boolean isNamed(ItemStack item, String name) {
        if (item == null || !item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return false;
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals(name);
    }

    private boolean onCooldown(Player player, String key, long cdMillis) {
        long now = System.currentTimeMillis();
        cooldowns.putIfAbsent(player.getUniqueId(), new HashMap<>());
        Map<String, Long> pcd = cooldowns.get(player.getUniqueId());
        if (pcd.containsKey(key) && pcd.get(key) > now) {
            long left = (pcd.get(key) - now) / 1000 + 1;
            player.sendActionBar(Component.text("武器のクールダウン中... あと " + left + "秒", NamedTextColor.RED));
            return true;
        }
        pcd.put(key, now + cdMillis);
        return false;
    }

    // ════════════════════════════════════════
    //  メイス：右クリックで跳躍＋着地地鳴らし
    // ════════════════════════════════════════

    @EventHandler
    public void onMaceRightClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!isNamed(item, NAME_MACE)) return;

        if (onCooldown(player, "mace_jump", 8000)) return;

        // 前方上方へ跳躍
        Vector dir = player.getLocation().getDirection().normalize();
        player.setVelocity(new Vector(dir.getX() * 0.6, 1.3, dir.getZ() * 0.6));
        player.playSound(player.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.0f, 1.0f);
        player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation(), 20, 0.3, 0.1, 0.3, 0.05);

        // 着地を監視して地鳴らしを発動
        new BukkitRunnable() {
            int ticks = 0;
            boolean leftGround = false;
            @Override
            public void run() {
                ticks++;
                if (!player.isOnGround() && ticks > 3) leftGround = true;
                if (leftGround && player.isOnGround()) {
                    Location loc = player.getLocation();
                    loc.getWorld().spawnParticle(Particle.EXPLOSION, loc, 3, 0.5, 0.1, 0.5, 0);
                    loc.getWorld().spawnParticle(Particle.BLOCK, loc, 60, 1.5, 0.2, 1.5,
                        loc.getBlock().getRelative(0, -1, 0).getBlockData());
                    loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.8f);
                    for (LivingEntity e : loc.getNearbyLivingEntities(6, 4, 6, en -> !en.equals(player))) {
                        e.damage(8.0, player);
                        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                    }
                    player.sendActionBar(Component.text("地鳴らし発動！", NamedTextColor.GOLD));
                    cancel();
                }
                if (ticks > 100) cancel(); // タイムアウト保険
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ════════════════════════════════════════
    //  近接攻撃：メイス衝撃波 / 業火の大剣
    // ════════════════════════════════════════

    @EventHandler
    public void onMeleeAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        ItemStack item = player.getInventory().getItemInMainHand();

        // メイスの衝撃波
        if (isNamed(item, NAME_MACE)) {
            Location loc = target.getLocation().add(0, 1, 0);
            loc.getWorld().spawnParticle(Particle.SWEEP_ATTACK, loc, 5, 1, 0.5, 1, 0);
            for (LivingEntity e : loc.getNearbyLivingEntities(3.5, 3, 3.5, en -> !en.equals(player) && !en.equals(target))) {
                e.damage(5.0, player);
                e.getWorld().spawnParticle(Particle.CRIT, e.getLocation().add(0, 1, 0), 8);
            }
        }

        // 業火の大剣
        if (isNamed(item, NAME_SWORD)) {
            target.setFireTicks(100);
            Location loc = target.getLocation().add(0, 1, 0);
            loc.getWorld().spawnParticle(Particle.FLAME, loc, 25, 0.5, 0.5, 0.5, 0.05);
            loc.getWorld().playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 0.8f, 1.0f);
            for (LivingEntity e : loc.getNearbyLivingEntities(3, 3, 3, en -> !en.equals(player) && !en.equals(target))) {
                e.setFireTicks(60);
                e.damage(3.0, player);
            }
        }
    }

    // ════════════════════════════════════════
    //  発射：クロスボウ爆裂矢 / 静寂の矢にタグ付け
    // ════════════════════════════════════════

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        ItemStack bow = event.getBow();
        if (!(event.getProjectile() instanceof Arrow arrow)) return;

        if (isNamed(bow, NAME_CROSSBOW)) {
            arrow.setMetadata("legendary_explosive", new FixedMetadataValue(plugin, true));
        } else if (isNamed(bow, NAME_BOW)) {
            arrow.setMetadata("legendary_silence", new FixedMetadataValue(plugin, true));
        }
    }

    // ════════════════════════════════════════
    //  着弾：爆発 / 鈍足弱体化
    // ════════════════════════════════════════

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Arrow arrow)) return;

        // クロスボウ：着弾点で爆発（地形破壊なし）
        if (arrow.hasMetadata("legendary_explosive")) {
            Location loc = arrow.getLocation();
            loc.getWorld().createExplosion(loc, 3.0f, false, false);
            loc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1);
            arrow.remove();
            return;
        }

        // 弓：命中した敵を鈍足＋弱体化
        if (arrow.hasMetadata("legendary_silence")) {
            if (event.getHitEntity() instanceof LivingEntity target) {
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 1));
                target.getWorld().spawnParticle(Particle.SONIC_BOOM, target.getLocation().add(0, 1, 0), 1);
                target.getWorld().playSound(target.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.5f);
            }
            arrow.remove();
        }
    }
}
