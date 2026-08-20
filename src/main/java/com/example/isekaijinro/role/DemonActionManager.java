package com.example.isekaijinro.role;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;

public class DemonActionManager implements Listener {

    public static ItemStack createMagicBook() {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("暗殺の魔導書", NamedTextColor.DARK_PURPLE));
            meta.lore(List.of(Component.text("プレイヤーを右クリックで即死させる", NamedTextColor.GRAY)));
            book.setItemMeta(meta);
        }
        return book;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;

        Player attacker = event.getPlayer();
        ItemStack item = attacker.getInventory().getItemInMainHand();

        if (item.getType() == Material.ENCHANTED_BOOK && item.hasItemMeta() && item.getItemMeta().displayName() != null) {
            String name = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());

            if (name.contains("[使用済み]")) {
                attacker.sendMessage(Component.text("この魔導書は魔力切れです。次の日まで使えません！", NamedTextColor.RED));
                return;
            }

            if (name.equals("暗殺の魔導書")) {
                Location loc = target.getLocation().add(0, 1, 0);

                // 暗殺演出（局所的：周囲にいる人には見える＝目撃リスクあり）
                target.getWorld().spawnParticle(Particle.SOUL, loc, 30, 0.4, 0.6, 0.4, 0.02);
                target.getWorld().spawnParticle(Particle.SMOKE, loc, 20, 0.3, 0.5, 0.3, 0.02);
                target.getWorld().spawnParticle(Particle.SCULK_SOUL, loc, 15, 0.3, 0.5, 0.3, 0.01);

                // 被害者本人：闇に包まれる演出
                target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 40, 0));
                target.playSound(target.getLocation(), Sound.ENTITY_WARDEN_DEATH, 1.0f, 1.2f);

                // 暗殺者本人：暗黒魔法の確定演出
                attacker.playSound(attacker.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.6f, 0.5f);
                attacker.sendMessage(Component.text("闇の魔力で対象を暗殺した...", NamedTextColor.DARK_PURPLE));

                // 実際のキル
                target.damage(9999.0, attacker);

                // 使用済みにする
                ItemMeta meta = item.getItemMeta();
                meta.displayName(Component.text("[使用済み] 暗殺の魔導書", NamedTextColor.GRAY));
                meta.lore(List.of(Component.text("魔力切れ。次の日に回復する。", NamedTextColor.DARK_GRAY)));
                item.setItemMeta(meta);
            }
        }
    }
}
