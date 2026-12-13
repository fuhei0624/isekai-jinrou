package com.example.isekaijinro.util;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;

/**
 * Paper 26.4 / Java 25 向け Attribute 解決・操作ヘルパー。
 */
public final class AttributeUtil {

    private AttributeUtil() {}

    public static Attribute resolve(String registryKey, String legacyEnumName) {
        try {
            return Registry.ATTRIBUTE.get(NamespacedKey.minecraft(registryKey));
        } catch (Throwable ignored) {}
        return null;
    }

    public static Attribute maxHealth() {
        return resolve("max_health", "GENERIC_MAX_HEALTH");
    }

    public static Attribute attackDamage() {
        return resolve("attack_damage", "GENERIC_ATTACK_DAMAGE");
    }

    public static Attribute scale() {
        return resolve("scale", "GENERIC_SCALE");
    }

    public static Attribute movementSpeed() {
        return resolve("movement_speed", "GENERIC_MOVEMENT_SPEED");
    }

    public static double getMaxHealth(LivingEntity entity) {
        Attribute attr = maxHealth();
        if (attr != null) {
            AttributeInstance inst = entity.getAttribute(attr);
            if (inst != null) return inst.getValue();
        }
        return 20.0;
    }

    public static void setMaxHealth(LivingEntity entity, double hp) {
        Attribute attr = maxHealth();
        if (attr == null) return;
        try {
            AttributeInstance inst = entity.getAttribute(attr);
            if (inst != null) {
                inst.setBaseValue(hp);
                entity.setHealth(Math.min(hp, inst.getValue()));
            }
        } catch (Throwable ignored) {}
    }

    public static void setAttackDamage(LivingEntity entity, double dmg) {
        Attribute attr = attackDamage();
        if (attr == null) return;
        try {
            AttributeInstance inst = entity.getAttribute(attr);
            if (inst != null) inst.setBaseValue(dmg);
        } catch (Throwable ignored) {}
    }

    public static void setScale(LivingEntity entity, double scaleVal) {
        Attribute attr = scale();
        if (attr == null) return;
        try {
            AttributeInstance inst = entity.getAttribute(attr);
            if (inst != null) inst.setBaseValue(scaleVal);
        } catch (Throwable ignored) {}
    }

    public static void setMovementSpeed(LivingEntity entity, double speed) {
        Attribute attr = movementSpeed();
        if (attr == null) return;
        try {
            AttributeInstance inst = entity.getAttribute(attr);
            if (inst != null) inst.setBaseValue(speed);
        } catch (Throwable ignored) {}
    }
}
