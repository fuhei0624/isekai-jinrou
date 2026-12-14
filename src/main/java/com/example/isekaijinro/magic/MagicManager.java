package com.example.isekaijinro.magic;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MagicManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final ArenaBuilder arenaBuilder;
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    public MagicManager(IsekaiJinroPlugin plugin, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.arenaBuilder = arenaBuilder;
    }

    public void clearCooldowns() {
        cooldowns.clear();
    }

    @EventHandler
    public void onMagicUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
        if (plugin.getGameManager().getCurrentState() == GameState.WAITING) return;

        if (event.getItem() == null || event.getItem().getItemMeta() == null) return;
        Component displayNameComponent = event.getItem().getItemMeta().displayName();
        if (displayNameComponent == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(displayNameComponent);
        if (!itemName.contains("の魔法")) return;

        event.setCancelled(true);

        long currentTime = System.currentTimeMillis();
        cooldowns.putIfAbsent(player.getUniqueId(), new HashMap<>());
        Map<String, Long> pCooldowns = cooldowns.get(player.getUniqueId());

        if (pCooldowns.containsKey(itemName) && pCooldowns.get(itemName) > currentTime) {
            long left = (pCooldowns.get(itemName) - currentTime) / 1000 + 1;
            player.sendActionBar(Component.text("魔力充填中... あと " + left + "秒", NamedTextColor.RED));
            return;
        }

        boolean success = castMagic(player, itemName);
        if (success) {
            pCooldowns.put(itemName, currentTime + 18000);
            player.setCooldown(event.getItem().getType(), 18 * 20);
        }
    }

    private double getRankMultiplier(Player player) {
        PlayerData data = plugin.getPlayerManager().getPlayerData(player.getUniqueId());
        if (data == null) return 1.0;
        return switch (data.getRank()) {
            case "D" -> 1.15;
            case "C" -> 1.35;
            case "B" -> 1.60;
            case "A" -> 1.90;
            default -> 1.0;
        };
    }

    private boolean isCoopContext(Player caster) {
        if (plugin.getGameManager().getCurrentState() == GameState.RAID) return true;
        if (plugin.getWorldInvasionManager() != null && plugin.getWorldInvasionManager().isActive()) return true;
        return plugin.getQuestManager() != null && plugin.getQuestManager().getQuestOfPlayer(caster) != null;
    }

    private boolean castMagic(Player player, String magicName) {
        Location eyeLoc = player.getEyeLocation();
        Vector dir = eyeLoc.getDirection();
        double mult = getRankMultiplier(player);

        if (magicName.equals("回復の魔法")) {
            double maxHealth = AttributeUtil.getMaxHealth(player);
            double healAmount = 7.0 * mult;
            player.setHealth(Math.min(player.getHealth() + healAmount, maxHealth));
            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
            player.sendMessage(Component.text(String.format("体力を %.1f 回復した！(ランク倍率 x%.2f)", healAmount, mult), NamedTextColor.GREEN));
            return true;
        }

        RayTraceResult ray = player.getWorld().rayTraceBlocks(eyeLoc, dir, 15);
        Location hitLoc = (ray != null && ray.getHitPosition() != null)
                ? ray.getHitPosition().toLocation(player.getWorld())
                : eyeLoc.clone().add(dir.multiply(15));

        boolean skipPlayerAllies = isCoopContext(player);

        Collection<LivingEntity> targets = hitLoc.getNearbyLivingEntities(5.0, 5.0, 5.0, entity -> {
            if (entity.equals(player)) return false;
            if (entity instanceof org.bukkit.entity.Villager && entity.isInvulnerable()) return false;
            if (entity instanceof Player tp) {
                if (tp.getGameMode() == org.bukkit.GameMode.SPECTATOR) return false;
                if (plugin.getGameManager().isStartProtectionActive()) return false;
                if (arenaBuilder.isInLobbySafeZone(tp.getLocation())) return false;
                if (skipPlayerAllies) return false; // 共闘中の爆発・魔法誤爆を防止
            }
            return true;
        });

        if (targets.isEmpty()) {
            player.sendActionBar(Component.text("効果範囲(半径5ブロック)にターゲットがいません！", NamedTextColor.GRAY));
            return false;
        }

        for (LivingEntity target : targets) {
            double baseDamage = 6.5 * mult;
            if (target instanceof Player) baseDamage *= 0.65;
            double ccDamage = (target instanceof Player ? 3.5 : 5.0) * mult;
            String element = getTargetElement(target);

            switch (magicName) {
                case "旋風の魔法" -> {
                    if (element.equals("WATER")) {
                        baseDamage *= 1.5;
                        player.sendMessage(Component.text("弱点特効！(風 ➔ 水)", NamedTextColor.YELLOW));
                    }
                    target.damage(baseDamage, player);
                    target.setVelocity(new Vector(0, 1.2, 0));
                    target.getWorld().spawnParticle(Particle.CLOUD, target.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5, 0.1);
                }
                case "津波の魔法" -> {
                    if (element.equals("FIRE")) {
                        baseDamage *= 1.5;
                        player.sendMessage(Component.text("弱点特効！(水 ➔ 火)", NamedTextColor.YELLOW));
                    }
                    target.damage(baseDamage, player);
                    target.setRemainingAir(0);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
                    target.getWorld().spawnParticle(Particle.SPLASH, target.getLocation().add(0, 1, 0), 50);
                }
                case "爆発の魔法" -> {
                    if (element.equals("WIND")) {
                        baseDamage *= 1.5;
                        player.sendMessage(Component.text("弱点特効！(火 ➔ 風)", NamedTextColor.YELLOW));
                    }
                    target.damage(baseDamage * 1.15, player);
                    target.setFireTicks(100);
                }
                case "砂漠化の魔法" -> {
                    target.damage(ccDamage, player);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                    target.getWorld().spawnParticle(Particle.FALLING_DUST, target.getLocation().add(0, 1, 0), 20, Bukkit.createBlockData(Material.SAND));
                }
                case "静寂の魔法" -> {
                    target.damage(ccDamage, player);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 80, 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 80, 0));
                    target.getWorld().spawnParticle(Particle.SONIC_BOOM, target.getLocation().add(0, 1, 0), 1);
                }
            }
        }

        switch (magicName) {
            case "爆発の魔法" -> {
                hitLoc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, hitLoc, 1);
                hitLoc.getWorld().playSound(hitLoc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
            }
            case "旋風の魔法" -> player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.0f);
            case "津波の魔法" -> player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_SPLASH, 1.0f, 1.0f);
            case "砂漠化の魔法" -> player.playSound(player.getLocation(), Sound.BLOCK_SAND_BREAK, 1.0f, 1.0f);
            case "静寂の魔法" -> player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.0f);
        }

        player.sendMessage(Component.text(targets.size() + " 体の敵を魔法に巻き込んだ！", NamedTextColor.LIGHT_PURPLE));
        return true;
    }

    private String getTargetElement(LivingEntity entity) {
        EntityType type = entity.getType();
        if (type == EntityType.ZOMBIE || type == EntityType.DROWNED || type == EntityType.GUARDIAN
                || type == EntityType.ELDER_GUARDIAN || type == EntityType.HUSK) return "WATER";
        if (type == EntityType.BLAZE || type == EntityType.MAGMA_CUBE || type == EntityType.ZOMBIFIED_PIGLIN
                || type == EntityType.PIGLIN_BRUTE || type == EntityType.WITHER_SKELETON) return "FIRE";
        if (type == EntityType.PHANTOM || type == EntityType.GHAST || type == EntityType.SKELETON
                || type == EntityType.EVOKER || type == EntityType.RAVAGER || type == EntityType.WARDEN) return "WIND";
        return "NONE";
    }
}
