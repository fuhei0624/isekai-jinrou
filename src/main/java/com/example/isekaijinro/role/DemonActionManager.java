package com.example.isekaijinro.role;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.combat.DeathManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.item.ArtifactManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DemonActionManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final DeathManager deathManager;
    private final ArenaBuilder arenaBuilder;

    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> suppressAuraUntil = new HashMap<>();
    private final List<org.bukkit.scheduler.BukkitTask> activeTasks = new java.util.ArrayList<>();
    private Location lastDarkMagicLocation;
    private long lastDarkMagicTime = 0L;

    public DemonActionManager(IsekaiJinroPlugin plugin, GameManager gameManager,
                              PlayerManager playerManager, DeathManager deathManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
        this.deathManager = deathManager;
        this.arenaBuilder = arenaBuilder;
    }

    public static ItemStack createMagicBook() {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("暗殺の魔導書", NamedTextColor.DARK_PURPLE));
            meta.lore(List.of(
                    Component.text("対象を右クリックで闇の一撃を放つ", NamedTextColor.GRAY),
                    Component.text("・周囲7.5mに視認可能な目撃者がいなければ即死", NamedTextColor.RED),
                    Component.text("・盲目/暗闇状態の敵は目撃者にならない", NamedTextColor.LIGHT_PURPLE),
                    Component.text("・使用後10秒間、闇のオーラを纏う", NamedTextColor.DARK_PURPLE)
            ));
            book.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(book, ItemKeyUtil.DEMON_BOOK);
    }

    public void suppressDarkAura(UUID demonUuid, long durationMs) {
        suppressAuraUntil.put(demonUuid, System.currentTimeMillis() + durationMs);
    }

    public Location getRecentDarkMagicLocation(long withinMs) {
        if (lastDarkMagicLocation == null) return null;
        if (System.currentTimeMillis() - lastDarkMagicTime > withinMs) return null;
        return lastDarkMagicLocation.clone();
    }

    public void resetState() {
        cooldowns.clear();
        suppressAuraUntil.clear();
        for (org.bukkit.scheduler.BukkitTask t : activeTasks) t.cancel();
        activeTasks.clear();
        lastDarkMagicLocation = null;
        lastDarkMagicTime = 0L;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;

        Player attacker = event.getPlayer();
        ItemStack item = attacker.getInventory().getItemInMainHand();
        boolean isBook = ItemKeyUtil.hasId(item, ItemKeyUtil.DEMON_BOOK)
                || (item.getType() == Material.ENCHANTED_BOOK && item.hasItemMeta() && item.getItemMeta().displayName() != null
                && PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).contains("暗殺の魔導書"));
        if (!isBook) return;

        PlayerData atkPd = playerManager.getPlayerData(attacker.getUniqueId());
        if (!attacker.isOp() && (atkPd == null || atkPd.getRole() != Role.DEMON)) {
            attacker.sendMessage(Component.text("😈 この魔導書は魔族にしか扱えません！", NamedTextColor.RED));
            return;
        }

        if (gameManager.getCurrentState() == GameState.WAITING) {
            attacker.sendMessage(Component.text("ゲーム開始前はこの魔導書を使用できません。", NamedTextColor.RED));
            return;
        }
        if (gameManager.isStartProtectionActive()) {
            attacker.sendMessage(Component.text("開始保護タイム中です！（残り " + gameManager.getRemainingProtectionSeconds() + "秒）", NamedTextColor.AQUA));
            return;
        }
        if (arenaBuilder.isInLobbySafeZone(attacker.getLocation()) || arenaBuilder.isInLobbySafeZone(target.getLocation())) {
            attacker.sendMessage(Component.text("ギルド広場の安全地帯では暗殺できません！", NamedTextColor.RED));
            return;
        }
        if (target.getGameMode() == GameMode.SPECTATOR) return;
        PlayerData targetPd = playerManager.getPlayerData(target.getUniqueId());
        if (atkPd != null && atkPd.getRole() == Role.DEMON && targetPd != null && targetPd.getRole() == Role.DEMON) {
            attacker.sendMessage(Component.text("😈 仲間の魔族は暗殺できません！", NamedTextColor.RED));
            return;
        }

        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(attacker.getUniqueId(), 0L);
        if (until > now) {
            long left = (until - now) / 1000L + 1L;
            attacker.sendActionBar(Component.text("魔力充填中... あと " + left + "秒", NamedTextColor.RED));
            return;
        }

        long cdMillis = (gameManager.getCurrentState() == GameState.DAY) ? 60_000L : 35_000L;
        cooldowns.put(attacker.getUniqueId(), now + cdMillis);
        attacker.setCooldown(item.getType(), (int) (cdMillis / 50L));

        // 周囲7.5ブロックの目撃者判定（盲目・暗闇中のプレイヤーは目撃者にならない）
        int witnesses = 0;
        for (Player other : target.getWorld().getPlayers()) {
            if (other.equals(attacker) || other.equals(target)) continue;
            if (other.getGameMode() == GameMode.SPECTATOR) continue;
            PlayerData od = playerManager.getPlayerData(other.getUniqueId());
            if (od != null && !od.isAlive()) continue;
            if (other.hasPotionEffect(PotionEffectType.BLINDNESS) || other.hasPotionEffect(PotionEffectType.DARKNESS)) continue;
            if (other.getLocation().distanceSquared(target.getLocation()) <= 7.5 * 7.5) {
                witnesses++;
            }
        }

        lastDarkMagicLocation = target.getLocation().clone();
        lastDarkMagicTime = now;

        Location loc = target.getLocation().add(0, 1, 0);
        target.getWorld().spawnParticle(Particle.SOUL, loc, 30, 0.4, 0.6, 0.4, 0.02);
        target.getWorld().spawnParticle(Particle.SMOKE, loc, 20, 0.3, 0.5, 0.3, 0.02);
        target.getWorld().spawnParticle(Particle.SCULK_SOUL, loc, 15, 0.3, 0.5, 0.3, 0.01);
        target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0));
        attacker.playSound(attacker.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.6f, 0.5f);

        if (witnesses == 0) {
            if (ArtifactManager.consumeGuardProtection(target)) {
                target.playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.8f);
                target.sendMessage(Component.text("🛡 守護の護符が魔族の即死魔法を防いだ！（軽減ダメージ）", NamedTextColor.GOLD));
                attacker.sendMessage(Component.text("⚠ 対象は守護の護符で即死を防いだ！", NamedTextColor.YELLOW));
                target.damage(8.0, attacker);
            } else {
                target.playSound(target.getLocation(), Sound.ENTITY_WARDEN_DEATH, 1.0f, 1.2f);
                deathManager.markDemonKill(target.getUniqueId(), attacker);
                target.damage(9999.0, attacker);
                if (target.isDead() || target.getHealth() <= 0.0) {
                    PlayerData atkData = playerManager.getPlayerData(attacker.getUniqueId());
                    if (atkData != null) atkData.addAssassination();
                    attacker.sendMessage(Component.text("😈 孤立した対象を闇の魔力で暗殺した...", NamedTextColor.DARK_PURPLE));
                    applyDarkFootprints(attacker);
                } else {
                    attacker.sendMessage(Component.text("⚠ 対象は復活アイテムで即死を免れた！", NamedTextColor.YELLOW));
                }
            }
        } else {
            target.playSound(target.getLocation(), Sound.ENTITY_GENERIC_HURT, 1.0f, 0.7f);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
            attacker.sendMessage(Component.text("⚠ 周囲7.5m以内に目撃者がいるため即死させられなかった！（強襲ダメージ）", NamedTextColor.YELLOW));
            target.sendMessage(Component.text("💥 魔族の闇魔法に襲われた！！", NamedTextColor.RED));
            target.damage(8.0, attacker);
        }

        applyDarkAura(attacker);
    }

    private void applyDarkAura(Player attacker) {
        if (suppressAuraUntil.getOrDefault(attacker.getUniqueId(), 0L) > System.currentTimeMillis()) {
            attacker.sendMessage(Component.text("🫥 偽装ポーションの効果で闇のオーラを隠蔽した！", NamedTextColor.LIGHT_PURPLE));
            return;
        }
        attacker.sendMessage(Component.text("🌑 闇の魔力の残滓が10秒間あなたを包む...（目撃に注意！）", NamedTextColor.DARK_PURPLE));
        org.bukkit.scheduler.BukkitTask t = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks >= 200 || !attacker.isOnline() || attacker.getGameMode() == GameMode.SPECTATOR
                        || gameManager.getCurrentState() == GameState.WAITING) {
                    cancel();
                    return;
                }
                if (suppressAuraUntil.getOrDefault(attacker.getUniqueId(), 0L) > System.currentTimeMillis()) {
                    cancel();
                    return;
                }
                Location pLoc = attacker.getLocation().add(0, 1.0, 0);
                pLoc.getWorld().spawnParticle(Particle.SQUID_INK, pLoc, 6, 0.35, 0.6, 0.35, 0.01);
                pLoc.getWorld().spawnParticle(Particle.SCULK_SOUL, pLoc, 3, 0.3, 0.5, 0.3, 0.01);
                ticks += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
        activeTasks.add(t);
    }

    /**
     * 暗殺成功後15秒間、犯人の移動ルートに8秒間残る闇の足跡を残す。
     */
    private void applyDarkFootprints(Player attacker) {
        if (suppressAuraUntil.getOrDefault(attacker.getUniqueId(), 0L) > System.currentTimeMillis()) return;
        org.bukkit.scheduler.BukkitTask t = new BukkitRunnable() {
            int steps = 0;

            @Override
            public void run() {
                if (steps >= 37 || !attacker.isOnline() || attacker.getGameMode() == GameMode.SPECTATOR
                        || gameManager.getCurrentState() == GameState.WAITING) {
                    cancel();
                    return;
                }
                if (suppressAuraUntil.getOrDefault(attacker.getUniqueId(), 0L) > System.currentTimeMillis()) {
                    cancel();
                    return;
                }
                final Location footLoc = attacker.getLocation().clone().add(0, 0.15, 0);
                org.bukkit.scheduler.BukkitTask sub = new BukkitRunnable() {
                    int linger = 0;

                    @Override
                    public void run() {
                        if (linger >= 16 || gameManager.getCurrentState() == GameState.WAITING) {
                            cancel();
                            return;
                        }
                        footLoc.getWorld().spawnParticle(Particle.SQUID_INK, footLoc, 2, 0.12, 0.05, 0.12, 0.0);
                        footLoc.getWorld().spawnParticle(Particle.SCULK_SOUL, footLoc, 1, 0.08, 0.05, 0.08, 0.0);
                        linger++;
                    }
                }.runTaskTimer(plugin, 0L, 10L);
                activeTasks.add(sub);
                steps++;
            }
        }.runTaskTimer(plugin, 0L, 8L);
        activeTasks.add(t);
    }
}
