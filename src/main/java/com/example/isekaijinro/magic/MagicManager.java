package com.example.isekaijinro.magic;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MagicManager implements Listener {
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    @EventHandler
    public void onMagicUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();

        if (event.getItem() == null || event.getItem().getItemMeta() == null) return;

        Component displayNameComponent = event.getItem().getItemMeta().displayName();
        if (displayNameComponent == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(displayNameComponent);
        if (!itemName.contains("魔法")) return;

        event.setCancelled(true);

        long currentTime = System.currentTimeMillis();
        cooldowns.putIfAbsent(player.getUniqueId(), new HashMap<>());
        Map<String, Long> pCooldowns = cooldowns.get(player.getUniqueId());

        if (pCooldowns.containsKey(itemName) && pCooldowns.get(itemName) > currentTime) {
            long left = (pCooldowns.get(itemName) - currentTime) / 1000;
            player.sendActionBar(Component.text("魔力充填中... あと " + left + "秒", NamedTextColor.RED));
            return;
        }

        boolean success = castMagic(player, itemName);

        if (success) {
            pCooldowns.put(itemName, currentTime + 15000); // 15秒クールダウン
        }
    }

    private boolean castMagic(Player player, String magicName) {
        Location eyeLoc = player.getEyeLocation();
        Vector dir = eyeLoc.getDirection();

        if (magicName.equals("回復の魔法")) {
            double maxHealth = 20.0;
            try {
                AttributeInstance attr = player.getAttribute(Attribute.GENERIC_MAX_HEALTH);

                if (attr != null) maxHealth = attr.getValue();
            } catch (Exception ignored) {}

            player.setHealth(Math.min(player.getHealth() + 10.0, maxHealth));
            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
            player.sendMessage(Component.text("体力を大幅に回復した！", NamedTextColor.GREEN));
            return true;
        }

        RayTraceResult ray = player.getWorld().rayTraceBlocks(eyeLoc, dir, 15);
        Location hitLoc;
        if (ray != null && ray.getHitPosition() != null) {
            hitLoc = ray.getHitPosition().toLocation(player.getWorld());
        } else {
            hitLoc = eyeLoc.clone().add(dir.multiply(15));
        }

        Collection<LivingEntity> targets = hitLoc.getNearbyLivingEntities(5.0, 5.0, 5.0, entity -> entity != player);

        if (targets.isEmpty()) {
            player.sendActionBar(Component.text("効果範囲(半径5ブロック)にターゲットがいません！", NamedTextColor.GRAY));
            return false;
        }

        for (LivingEntity target : targets) {
            double damage = 10.0;
            String element = getTargetElement(target);

            switch (magicName) {
                case "旋風の魔法":
                    if (element.equals("WATER")) { damage *= 1.5; player.sendMessage(Component.text("弱点特効！(風 ➔ 水)", NamedTextColor.YELLOW)); }
                    target.damage(damage, player);
                    target.setVelocity(new Vector(0, 1.5, 0));
                    target.getWorld().spawnParticle(Particle.EXPLOSION, target.getLocation(), 5);
                    break;

                case "津波の魔法":
                    if (element.equals("FIRE")) { damage *= 1.5; player.sendMessage(Component.text("弱点特効！(水 ➔ 火)", NamedTextColor.YELLOW)); }
                    target.damage(damage, player);
                    target.setRemainingAir(0);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
                    target.getWorld().spawnParticle(Particle.SPLASH, target.getLocation().add(0, 1, 0), 50);
                    break;

                case "爆発の魔法":
                    if (element.equals("WIND")) { damage *= 1.5; player.sendMessage(Component.text("弱点特効！(火 ➔ 風)", NamedTextColor.YELLOW)); }
                    target.damage(damage, player);
                    target.setFireTicks(100);
                    break;

                case "砂漠化の魔法":
                    target.damage(5.0, player);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 3));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                    target.getWorld().spawnParticle(Particle.FALLING_DUST, target.getLocation().add(0, 1, 0), 20, Bukkit.createBlockData(Material.SAND));
                    break;

                case "静寂の魔法":
                    target.damage(5.0, player);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 255));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 60, 200));
                    target.getWorld().spawnParticle(Particle.SONIC_BOOM, target.getLocation().add(0, 1, 0), 1);
                    break;
            }
        }

        if (magicName.equals("爆発の魔法")) {
            hitLoc.getWorld().createExplosion(hitLoc, 3.0f, false, false, player);
        } else if (magicName.equals("旋風の魔法")) {
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.0f);
        } else if (magicName.equals("津波の魔法")) {
            player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_SPLASH, 1.0f, 1.0f);
        } else if (magicName.equals("砂漠化の魔法")) {
            player.playSound(player.getLocation(), Sound.BLOCK_SAND_BREAK, 1.0f, 1.0f);
        } else if (magicName.equals("静寂の魔法")) {
            player.playSound(player.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.0f);
        }

        player.sendMessage(Component.text(targets.size() + " 体の敵を魔法に巻き込んだ！", NamedTextColor.LIGHT_PURPLE));
        return true;
    }

    private String getTargetElement(LivingEntity entity) {
        EntityType type = entity.getType();
        if (type == EntityType.ZOMBIE || type == EntityType.DROWNED || type == EntityType.GUARDIAN) return "WATER";
        if (type == EntityType.BLAZE || type == EntityType.MAGMA_CUBE || type == EntityType.ZOMBIFIED_PIGLIN) return "FIRE";
        if (type == EntityType.PHANTOM || type == EntityType.GHAST || type == EntityType.SKELETON) return "WIND";
        return "NONE";
    }
}
