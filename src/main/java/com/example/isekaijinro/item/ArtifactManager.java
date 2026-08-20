package com.example.isekaijinro.item;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public class ArtifactManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final Map<UUID, Long> crystalCooldowns = new HashMap<>();

    public ArtifactManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
    }

    public static ItemStack createPhoenixFeather() {
        ItemStack item = new ItemStack(Material.FEATHER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【復活】不死鳥の羽", NamedTextColor.RED));
            meta.lore(List.of(Component.text("所持していると、致死ダメージを受けた際に", NamedTextColor.GRAY), Component.text("身代わりとなって1度だけ完全復活する。", NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createCrystal() {
        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【透視】真実の水晶", NamedTextColor.LIGHT_PURPLE));
            meta.lore(List.of(Component.text("右クリックで10秒間、他のプレイヤーが壁越しに見える。", NamedTextColor.GRAY), Component.text("何度でも使えるが、クールダウン(60秒)がある。", NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createEscapeScroll() {
        ItemStack item = new ItemStack(Material.FLOW_BANNER_PATTERN);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【離脱】帰還の巻物", NamedTextColor.AQUA));
            meta.lore(List.of(Component.text("右クリックで即座に自分の個室へ緊急ワープする。", NamedTextColor.GRAY), Component.text("※使い捨てアイテム", NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createDivinationScroll() {
        ItemStack item = new ItemStack(Material.FLOWER_BANNER_PATTERN);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("【占い】真実の巻物", NamedTextColor.YELLOW));
            meta.lore(List.of(
                    Component.text("誰かの個室の看板を右クリックすると、", NamedTextColor.GRAY),
                    Component.text("その部屋の主の役職を暴き出す。", NamedTextColor.GRAY),
                    Component.text("※使い捨てアイテム", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack getRandomArtifact() {
        int r = new Random().nextInt(3);
        if (r == 0) return createPhoenixFeather();
        else if (r == 1) return createCrystal();
        else return createEscapeScroll();
    }

    @EventHandler
    public void onFatalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (player.getHealth() - event.getFinalDamage() <= 0) {
            for (int i = 0; i < player.getInventory().getSize(); i++) {
                ItemStack item = player.getInventory().getItem(i);
                if (item != null && item.hasItemMeta() && item.getItemMeta().displayName() != null) {
                    String name = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
                    if (name.equals("【復活】不死鳥の羽")) {
                        event.setCancelled(true);
                        player.setHealth(player.getAttribute(org.bukkit.attribute.Attribute.GENERIC_MAX_HEALTH).getValue());

                        item.setAmount(item.getAmount() - 1);
                        player.getWorld().spawnParticle(Particle.FLAME, player.getLocation().add(0, 1, 0), 100, 0.5, 1.0, 0.5, 0.1);
                        player.playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
                        player.sendMessage(Component.text("不死鳥の羽が身代わりになり、死を免れた！！", NamedTextColor.GOLD));
                        return;
                    }
                }
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta() || item.getItemMeta().displayName() == null) return;

        String itemName = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());

        if (itemName.equals("【透視】真実の水晶")) {
            long currentTime = System.currentTimeMillis();
            if (crystalCooldowns.containsKey(player.getUniqueId()) && crystalCooldowns.get(player.getUniqueId()) > currentTime) {
                long left = (crystalCooldowns.get(player.getUniqueId()) - currentTime) / 1000;
                player.sendMessage(Component.text("水晶に魔力が戻るまで あと " + left + "秒", NamedTextColor.RED));
                return;
            }
            crystalCooldowns.put(player.getUniqueId(), currentTime + 60000);
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (target.equals(player)) continue;
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0));
            }
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.0f);
            player.sendMessage(Component.text("真実の水晶が輝き、他者の気配を可視化した！", NamedTextColor.LIGHT_PURPLE));
        }

        else if (itemName.equals("【離脱】帰還の巻物")) {
            item.setAmount(item.getAmount() - 1);
            player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 50);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
            plugin.getRoomManager().teleportToRoom(player);
        }

        else if (itemName.equals("【占い】真実の巻物")) {
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
                player.sendMessage(Component.text("占いたい個室の看板を右クリックしてください！", NamedTextColor.RED));
                return;
            }
            Block block = event.getClickedBlock();
            if (block == null || !(block.getState() instanceof org.bukkit.block.Sign sign)) return;

            String line1 = PlainTextComponentSerializer.plainText().serialize(sign.getSide(Side.FRONT).line(0));
            if (!line1.contains("[個室]")) {
                player.sendMessage(Component.text("これは個室の看板ではありません！", NamedTextColor.RED));
                return;
            }

            String targetName = PlainTextComponentSerializer.plainText().serialize(sign.getSide(Side.FRONT).line(1)).replace(" の部屋", "").trim();
            PlayerData targetData = null;
            for (PlayerData d : playerManager.getAllPlayerData()) {
                String n = d.getNickname() != null ? d.getNickname() : (Bukkit.getPlayer(d.getUuid()) != null ? Bukkit.getPlayer(d.getUuid()).getName() : "");
                if (n.equals(targetName)) { targetData = d; break; }
            }

            if (targetData == null) {
                player.sendMessage(Component.text("この部屋の主のデータが見つかりません。", NamedTextColor.RED));
                return;
            }

            item.setAmount(item.getAmount() - 1);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);

            Role role = targetData.getRole();
            String roleName = role.getDisplayName();
            NamedTextColor roleColor = NamedTextColor.GREEN;

            if (role == Role.DEMON) {
                roleColor = NamedTextColor.RED;
            } else if (role == Role.HOMUNCULUS) {
                roleColor = NamedTextColor.LIGHT_PURPLE;
            } else if (role == Role.MADMAN) {
                roleName = Role.ADVENTURER.getDisplayName();
                roleColor = NamedTextColor.GREEN;
            }

            player.sendMessage(Component.text("占い結果: 「" + targetName + "」の役職は 【" + roleName + "】 です！", roleColor));
        }
    }
}
