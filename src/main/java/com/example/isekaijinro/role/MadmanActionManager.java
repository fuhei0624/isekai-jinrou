package com.example.isekaijinro.role;

import com.example.isekaijinro.combat.DeathManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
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
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class MadmanActionManager implements Listener {
    private final GameManager gameManager;
    private final DeathManager deathManager;
    private final ArenaBuilder arenaBuilder;

    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();

    public static final String NAME_SMOKE = "【妨害】煙幕玉";
    public static final String NAME_FAKE_BARREL = "【妨害】偽の死体樽";
    public static final String NAME_SNARE = "【妨害】足止めの罠";

    public MadmanActionManager(GameManager gameManager, DeathManager deathManager, ArenaBuilder arenaBuilder) {
        this.gameManager = gameManager;
        this.deathManager = deathManager;
        this.arenaBuilder = arenaBuilder;
    }

    public void clearCooldowns() {
        cooldowns.clear();
    }

    public static ItemStack createSmokeBomb() {
        return ItemKeyUtil.tag(createGadget(Material.FIREWORK_STAR, NAME_SMOKE, NamedTextColor.GRAY,
                List.of("右クリックで周囲6mに濃霧＋盲目をばらまく", "盲目中の敵は魔族の目撃者にならない！ (CT: 30秒)")),
                ItemKeyUtil.MADMAN_SMOKE);
    }

    public static ItemStack createFakeBarrel() {
        return ItemKeyUtil.tag(createGadget(Material.BARREL, NAME_FAKE_BARREL, NamedTextColor.GOLD,
                List.of("右クリックで足元に偽の遺体樽を設置する", "調査した冒険者に鈍足罠＋撹乱！ (CT: 45秒)")),
                ItemKeyUtil.MADMAN_BARREL);
    }

    public static ItemStack createSnareTrap() {
        return ItemKeyUtil.tag(createGadget(Material.COBWEB, NAME_SNARE, NamedTextColor.DARK_GRAY,
                List.of("右クリックで周囲5mの敵に強烈な鈍足を付与", "CT: 30秒")),
                ItemKeyUtil.MADMAN_SNARE);
    }

    private static ItemStack createGadget(Material mat, String name, NamedTextColor color, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(loreLines.stream().map(s -> (Component) Component.text(s, NamedTextColor.GRAY)).toList());
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!item.hasItemMeta() || !item.getItemMeta().hasDisplayName()) return;

        String id = ItemKeyUtil.getId(item);
        String name = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());

        boolean isSmoke = ItemKeyUtil.MADMAN_SMOKE.equals(id) || name.equals(NAME_SMOKE);
        boolean isBarrel = ItemKeyUtil.MADMAN_BARREL.equals(id) || name.equals(NAME_FAKE_BARREL);
        boolean isSnare = ItemKeyUtil.MADMAN_SNARE.equals(id) || name.equals(NAME_SNARE);
        if (!isSmoke && !isBarrel && !isSnare) return;

        event.setCancelled(true);

        if (gameManager.getCurrentState() == GameState.WAITING) {
            player.sendMessage(Component.text("ゲーム開始前は使用できません。", NamedTextColor.RED));
            return;
        }
        if (gameManager.isStartProtectionActive()) {
            player.sendMessage(Component.text("🛡 開始保護タイム中は妨害アイテムを使用できません！", NamedTextColor.AQUA));
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (arenaBuilder.isInLobbySafeZone(player.getLocation())) {
            player.sendMessage(Component.text("ギルド広場の安全地帯では使用できません！", NamedTextColor.RED));
            return;
        }

        long cd = isBarrel ? 45_000L : 30_000L;
        if (checkCooldownOnly(player, name)) return;

        Location loc = player.getLocation();
        if (isSmoke) {
            setCooldown(player, name, item.getType(), cd);
            loc.getWorld().spawnParticle(Particle.LARGE_SMOKE, loc.clone().add(0, 1, 0), 80, 2.5, 1.2, 2.5, 0.02);
            loc.getWorld().playSound(loc, Sound.ENTITY_CREEPER_PRIMED, 1.0f, 0.7f);
            for (Player target : loc.getWorld().getPlayers()) {
                if (target.equals(player) || target.getGameMode() == GameMode.SPECTATOR) continue;
                if (arenaBuilder.isInLobbySafeZone(target.getLocation())) continue;
                if (target.getLocation().distanceSquared(loc) <= 36.0) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 80, 0));
                }
            }
            player.sendMessage(Component.text("💨 煙幕玉を展開した！", NamedTextColor.GRAY));
        } else if (isBarrel) {
            Block b = loc.getBlock();
            if (b.getType() != Material.AIR && !b.isPassable()) {
                b = b.getRelative(0, 1, 0);
            }
            if (b.getType() != Material.AIR && !b.isPassable()) {
                player.sendMessage(Component.text("ここには偽の樽を設置できません！", NamedTextColor.RED));
                return;
            }
            setCooldown(player, name, item.getType(), cd);
            b.setType(Material.BARREL);
            deathManager.registerFakeBarrel(b.getLocation(), player.getName());
            player.playSound(loc, Sound.BLOCK_WOOD_PLACE, 1.0f, 0.8f);
            player.sendMessage(Component.text("🪵 偽の遺体樽を設置した！調査した者は罠にかかる。", NamedTextColor.GOLD));
        } else {
            setCooldown(player, name, item.getType(), cd);
            loc.getWorld().spawnParticle(Particle.SOUL, loc.clone().add(0, 0.5, 0), 40, 2.0, 0.5, 2.0, 0.05);
            loc.getWorld().playSound(loc, Sound.BLOCK_COBWEB_PLACE, 1.2f, 0.7f);
            for (Player target : loc.getWorld().getPlayers()) {
                if (target.equals(player) || target.getGameMode() == GameMode.SPECTATOR) continue;
                if (arenaBuilder.isInLobbySafeZone(target.getLocation())) continue;
                if (target.getLocation().distanceSquared(loc) <= 25.0) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 100, 1));
                    target.sendMessage(Component.text("🕸 狂人の足止め罠にかかった！", NamedTextColor.RED));
                }
            }
            player.sendMessage(Component.text("🕸 足止めの罠を発動した！", NamedTextColor.DARK_GRAY));
        }
    }

    private boolean checkCooldownOnly(Player player, String key) {
        long now = System.currentTimeMillis();
        Map<String, Long> map = cooldowns.get(player.getUniqueId());
        if (map == null) return false;
        long until = map.getOrDefault(key, 0L);
        if (until > now) {
            long left = (until - now) / 1000L + 1L;
            player.sendActionBar(Component.text(key + " クールダウン中... あと " + left + "秒", NamedTextColor.RED));
            return true;
        }
        return false;
    }

    private void setCooldown(Player player, String key, Material mat, long cdMillis) {
        cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>())
                .put(key, System.currentTimeMillis() + cdMillis);
        player.setCooldown(mat, (int) (cdMillis / 50L));
    }
}
