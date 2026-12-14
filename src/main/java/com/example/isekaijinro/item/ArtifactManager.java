package com.example.isekaijinro.item;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import com.example.isekaijinro.util.AttributeUtil;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

public class ArtifactManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final CommunicationManager commManager;
    private final Map<UUID, Long> crystalCooldowns = new HashMap<>();
    private static final Map<UUID, Long> guardProtectionUntil = new HashMap<>();

    public ArtifactManager(IsekaiJinroPlugin plugin, PlayerManager playerManager, CommunicationManager commManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.commManager = commManager;
    }

    public void clearCooldowns() {
        crystalCooldowns.clear();
        guardProtectionUntil.clear();
    }

    public static ItemStack createPhoenixFeather() {
        ItemStack item = new ItemStack(Material.FEATHER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【復活】不死鳥の羽", NamedTextColor.RED));
            meta.lore(List.of(
                    Component.text("所持していると、致死ダメージを受けた際に", NamedTextColor.GRAY),
                    Component.text("身代わりとなって1度だけ完全復活する。", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.ARTIFACT_FEATHER);
    }

    public static ItemStack createCrystal() {
        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【透視】真実の水晶", NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                    Component.text("右クリックで10秒間、他のプレイヤーが壁越しに見える。", NamedTextColor.GRAY),
                    Component.text("何度でも使えるが、クールダウン(60秒)がある。", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.ARTIFACT_CRYSTAL);
    }

    public static ItemStack createEscapeScroll() {
        ItemStack item = new ItemStack(Material.FLOW_BANNER_PATTERN);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【離脱】帰還の巻物", NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリックで即座にギルド広場へ緊急ワープする。", NamedTextColor.GRAY),
                    Component.text("※使い捨てアイテム", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.ARTIFACT_ESCAPE);
    }

    public static ItemStack createDivinationScroll() {
        ItemStack item = new ItemStack(Material.FLOWER_BANNER_PATTERN);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【占い】真実の巻物", NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("対象プレイヤーを右クリックすると、", NamedTextColor.GRAY),
                    Component.text("その相手の役職を即座に看破する。", NamedTextColor.GRAY),
                    Component.text("※使い捨てアイテム / 狂人は冒険者表示", NamedTextColor.DARK_GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.ARTIFACT_DIVINATION);
    }

    public static ItemStack createFlare() {
        ItemStack item = new ItemStack(Material.GLOWSTONE_DUST);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🔦 発光フレア", NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("右クリック: 半径18mの全員を12秒間発光させる", NamedTextColor.GRAY),
                    Component.text("さらに味方の盲目・暗闇も解除する (使い捨て)", NamedTextColor.AQUA)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.FLARE_ITEM);
    }

    public static ItemStack createBloodCompass() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🩸 血痕コンパス", NamedTextColor.RED));
            meta.lore(List.of(
                    Component.text("右クリック: 最寄りの遺体樽と直近の闇魔法痕跡を探知", NamedTextColor.GRAY),
                    Component.text("※使い捨てアイテム", NamedTextColor.DARK_GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.BLOOD_COMPASS);
    }

    public static ItemStack createGuardCharm() {
        ItemStack item = new ItemStack(Material.PRISMARINE_CRYSTALS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🛡 守護の護符", NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリック: 25秒間、魔族の即死暗殺を1回無効化", NamedTextColor.GRAY),
                    Component.text("（即死を8ダメージに軽減 / 使い捨て）", NamedTextColor.DARK_GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.GUARD_CHARM);
    }

    public static ItemStack createMediumIncense() {
        ItemStack item = new ItemStack(Material.SOUL_TORCH);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🪦 霊媒の香炉", NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(
                    Component.text("遺体樽をスニーク+右クリックすると、", NamedTextColor.GRAY),
                    Component.text("その死者の生前の役職を看破する（使い捨て）", NamedTextColor.AQUA)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.MEDIUM_INCENSE);
    }

    public static boolean consumeGuardProtection(Player target) {
        Long until = guardProtectionUntil.get(target.getUniqueId());
        if (until != null && until > System.currentTimeMillis()) {
            guardProtectionUntil.remove(target.getUniqueId());
            return true;
        }
        return false;
    }

    public static ItemStack getRandomArtifact() {
        int r = new Random().nextInt(7);
        return switch (r) {
            case 0 -> createPhoenixFeather();
            case 1 -> createCrystal();
            case 2 -> createEscapeScroll();
            case 3 -> createDivinationScroll();
            case 4 -> createFlare();
            case 5 -> createGuardCharm();
            default -> createMediumIncense();
        };
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void onFatalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.WAITING) return;
        if (player.getHealth() - event.getFinalDamage() <= 0) {
            for (int i = 0; i < player.getInventory().getSize(); i++) {
                ItemStack item = player.getInventory().getItem(i);
                if (item == null || !item.hasItemMeta()) continue;
                boolean isFeather = ItemKeyUtil.hasId(item, ItemKeyUtil.ARTIFACT_FEATHER)
                        || (item.getItemMeta().displayName() != null
                        && PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals("【復活】不死鳥の羽"));
                if (isFeather) {
                    event.setCancelled(true);
                    player.setHealth(AttributeUtil.getMaxHealth(player));
                    item.setAmount(item.getAmount() - 1);
                    player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().add(0, 1, 0), 100, 0.5, 1.0, 0.5, 0.1);
                    player.playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
                    player.sendMessage(Component.text("🔥 不死鳥の羽が身代わりになり、死を免れた！！", NamedTextColor.GOLD));
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;
        if (target.getGameMode() == GameMode.SPECTATOR) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!item.hasItemMeta()) return;

        String id = ItemKeyUtil.getId(item);
        String itemName = item.getItemMeta().displayName() != null
                ? PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()) : "";

        boolean isRealDivination = ItemKeyUtil.ARTIFACT_DIVINATION.equals(id) || itemName.equals("【占い】真実の巻物");
        if (!isRealDivination) return;

        event.setCancelled(true);
        PlayerData targetData = playerManager.getPlayerData(target.getUniqueId());
        if (targetData == null) {
            player.sendMessage(Component.text("対象のデータが見つかりません。", NamedTextColor.RED));
            return;
        }

        item.setAmount(item.getAmount() - 1);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        player.getWorld().spawnParticle(Particle.ENCHANT, target.getLocation().add(0, 1.2, 0), 30, 0.4, 0.6, 0.4, 0.1);

        Role role = targetData.getRole();
        String roleName = role.getDisplayName();
        NamedTextColor roleColor = NamedTextColor.GREEN;
        if (role == Role.DEMON) roleColor = NamedTextColor.RED;
        else if (role == Role.HOMUNCULUS) roleColor = NamedTextColor.LIGHT_PURPLE;
        else if (role == Role.MADMAN) roleName = Role.ADVENTURER.getDisplayName();

        String targetDisplay = targetData.getNickname() != null ? targetData.getNickname() : target.getName();
        String resultText = "「" + targetDisplay + "」の役職は 【" + roleName + "】";

        player.sendMessage(Component.text("🔮 占い結果: " + resultText + " です！", roleColor)
                .append(commManager.createShareButton(player.getUniqueId(), "占い結果: " + resultText, "[📢 占い結果を全体に共有]")));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR
                || plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.WAITING) return;
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) return;

        String id = ItemKeyUtil.getId(item);
        String itemName = item.getItemMeta().displayName() != null
                ? PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()) : "";

        if (ItemKeyUtil.ARTIFACT_CRYSTAL.equals(id) || itemName.equals("【透視】真実の水晶")) {
            long currentTime = System.currentTimeMillis();
            if (crystalCooldowns.containsKey(player.getUniqueId()) && crystalCooldowns.get(player.getUniqueId()) > currentTime) {
                long left = (crystalCooldowns.get(player.getUniqueId()) - currentTime) / 1000 + 1;
                player.sendMessage(Component.text("水晶に魔力が戻るまで あと " + left + "秒", NamedTextColor.RED));
                return;
            }
            crystalCooldowns.put(player.getUniqueId(), currentTime + 60000);
            player.setCooldown(item.getType(), 60 * 20);
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (target.equals(player) || target.getGameMode() == GameMode.SPECTATOR) continue;
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0));
            }
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.0f);
            player.sendMessage(Component.text("真実の水晶が輝き、他者の気配を可視化した！", NamedTextColor.LIGHT_PURPLE));
        } else if (ItemKeyUtil.ARTIFACT_ESCAPE.equals(id) || itemName.equals("【離脱】帰還の巻物")) {
            if (plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.RAID) {
                player.sendMessage(Component.text("⚔ 魔王レイド決戦中は帰還の巻物を使用できません！", NamedTextColor.RED));
                return;
            }
            item.setAmount(item.getAmount() - 1);
            player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 50);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
            plugin.getRoomManager().teleportToLobby(player, true);
        } else if (ItemKeyUtil.ARTIFACT_DIVINATION.equals(id) || itemName.equals("【占い】真実の巻物")) {
            player.sendMessage(Component.text("💡 占いたいプレイヤーを直接右クリックしてください！", NamedTextColor.YELLOW));
        } else if (ItemKeyUtil.FLARE_ITEM.equals(id) || itemName.equals("🔦 発光フレア")) {
            event.setCancelled(true);
            item.setAmount(item.getAmount() - 1);
            Location loc = player.getLocation();
            loc.getWorld().spawnParticle(Particle.FLASH, loc.clone().add(0, 1, 0), 2);
            loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 1, 0), 40, 3.0, 1.0, 3.0, 0.05);
            loc.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.0f, 1.4f);
            for (LivingEntity le : loc.getNearbyLivingEntities(18.0, 10.0, 18.0)) {
                if (!le.equals(player)) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 240, 0));
                }
                if (le instanceof Player tp) {
                    tp.removePotionEffect(PotionEffectType.BLINDNESS);
                    tp.removePotionEffect(PotionEffectType.DARKNESS);
                }
            }
            player.sendMessage(Component.text("🔦 発光フレアを起動！周囲18mの敵を照らし出し、暗闇を晴らした！", NamedTextColor.YELLOW));
        } else if (ItemKeyUtil.BLOOD_COMPASS.equals(id) || itemName.equals("🩸 血痕コンパス")) {
            event.setCancelled(true);
            item.setAmount(item.getAmount() - 1);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 0.8f);
            Location barrel = plugin.getDeathManager().getNearestRealBarrel(player.getLocation());
            Location darkTrace = plugin.getDemonActionManager().getRecentDarkMagicLocation(60_000L);
            if (barrel == null && darkTrace == null) {
                player.sendMessage(Component.text("🩸 周囲に遺体樽や新しい闇魔法の痕跡は検知されませんでした。", NamedTextColor.GRAY));
                return;
            }
            if (barrel != null) {
                player.sendMessage(Component.text("💀 最寄りの遺体樽: " + formatDirectionDistance(player.getLocation(), barrel), NamedTextColor.GOLD));
            }
            if (darkTrace != null && darkTrace.getWorld().equals(player.getWorld())) {
                player.sendMessage(Component.text("🌑 直近60秒以内の闇魔法痕跡: " + formatDirectionDistance(player.getLocation(), darkTrace), NamedTextColor.DARK_PURPLE));
            }
        } else if (ItemKeyUtil.GUARD_CHARM.equals(id) || itemName.equals("🛡 守護の護符")) {
            event.setCancelled(true);
            item.setAmount(item.getAmount() - 1);
            guardProtectionUntil.put(player.getUniqueId(), System.currentTimeMillis() + 25_000L);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1.0f, 1.2f);
            player.getWorld().spawnParticle(Particle.WAX_ON, player.getLocation().add(0, 1, 0), 20, 0.5, 0.5, 0.5);
            player.sendMessage(Component.text("🛡 守護の護符を展開！(25秒間、魔族の即死暗殺を1回軽減)", NamedTextColor.AQUA));
        }
    }

    private String formatDirectionDistance(Location from, Location to) {
        int dist = (int) Math.round(from.distance(to));
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        String ns = Math.abs(dz) < 3 ? "" : (dz < 0 ? "北" : "南");
        String ew = Math.abs(dx) < 3 ? "" : (dx > 0 ? "東" : "西");
        String dir = (ns + ew).isEmpty() ? "すぐ近く" : (ns + ew);
        return String.format("%s方向 約%dm (%d, %d, %d)", dir, dist, to.getBlockX(), to.getBlockY(), to.getBlockZ());
    }
}
