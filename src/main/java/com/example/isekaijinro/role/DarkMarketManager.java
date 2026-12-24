package com.example.isekaijinro.role;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import com.example.isekaijinro.world.ArenaBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;

import java.util.List;

/**
 * 魔族専用の「闇市」システム。
 * 魔族が稼いだエメラルドで暗躍アイテム（オーラ消し・暗黒霧・瞬間転移・偽占い）を購入できる。
 */
public class DarkMarketManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final DemonActionManager demonActionManager;
    private final CommunicationManager commManager;
    private final ArenaBuilder arenaBuilder;

    public static final String GUI_TITLE = "😈 魔族の闇市";

    public DarkMarketManager(IsekaiJinroPlugin plugin, PlayerManager playerManager,
                             DemonActionManager demonActionManager, CommunicationManager commManager,
                             ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.demonActionManager = demonActionManager;
        this.commManager = commManager;
        this.arenaBuilder = arenaBuilder;
    }

    public static ItemStack createAuraCloak() {
        return makeDarkItem(Material.GLASS_BOTTLE, "🫥 偽装ポーション", 3500, ItemKeyUtil.DARK_AURA_CLOAK,
                List.of("右クリック: 30秒間、魔導書使用後の闇オーラを完全消去"));
    }

    public static ItemStack createBlackoutMist() {
        return makeDarkItem(Material.INK_SAC, "🌑 暗黒の霧", 5000, ItemKeyUtil.DARK_BLACKOUT,
                List.of("右クリック: 周囲20mの敵に6秒間の盲目＋暗闇", "盲目中の相手は目撃者にならず孤立即死コンボ可能！"));
    }

    public static ItemStack createShadowBlink() {
        return makeDarkItem(Material.ECHO_SHARD, "⚡ 影歩きの魔石", 4000, ItemKeyUtil.DARK_BLINK,
                List.of("右クリック: 視線方向へ最大10m瞬間移動＋4秒透明化"));
    }

    public static ItemStack createFakeDivination() {
        return makeDarkItem(Material.FLOWER_BANNER_PATTERN, "🎭 偽の占い巻物", 4500, ItemKeyUtil.DARK_FAKE_DIVINATION,
                List.of("対象を右クリックで「冒険者」と表示する偽の占い結果と", "全体共有ボタンを生成する"));
    }

    public static ItemStack createAlibiForge() {
        return makeDarkItem(Material.WRITABLE_BOOK, "🎭 アリバイ改ざん書", 1000, ItemKeyUtil.DARK_ALIBI_FORGE,
                List.of("右クリック: 出撃台帳から自分が関わる", "最新の履歴を2件分消去する"));
    }

    public static ItemStack createDestroyCorpseAsh() {
        return makeDarkItem(Material.GUNPOWDER, "🔥 証拠隠滅の灰", 3500, ItemKeyUtil.DARK_DESTROY_CORPSE,
                List.of("遺体樽をスニーク+右クリックすると、", "遺体樽と現場痕跡を完全に消滅させる"));
    }

    private static ItemStack makeDarkItem(Material mat, String name, int price, String id, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, NamedTextColor.DARK_PURPLE));
            java.util.List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.text("価格: " + price + "E", NamedTextColor.AQUA));
            for (String s : lore) lines.add(Component.text(s, NamedTextColor.GRAY));
            meta.lore(lines);
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, id);
    }

    public void openDarkMarket(Player player) {
        if (plugin.getGameManager().getCurrentState() == GameState.WAITING && !player.isOp()) {
            player.sendMessage(Component.text("⏳ 試合開始まで闇市は利用できません。", NamedTextColor.YELLOW));
            return;
        }
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        if (!player.isOp() && (pd == null || (pd.getRole() != Role.DEMON && pd.getRole() != Role.MADMAN))) {
            player.sendMessage(Component.text("😈 魔族・狂人のみ闇市を利用できます。", NamedTextColor.RED));
            return;
        }
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_TITLE));
        inv.setItem(10, createAuraCloak());
        inv.setItem(11, createBlackoutMist());
        inv.setItem(12, createShadowBlink());
        inv.setItem(14, createFakeDivination());
        inv.setItem(15, createAlibiForge());
        inv.setItem(16, createDestroyCorpseAsh());
        player.openInventory(inv);
    }

    @EventHandler
    public void onShopSneakInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Villager villager) || villager.customName() == null) return;
        String npcName = PlainTextComponentSerializer.plainText().serialize(villager.customName());
        if (!npcName.equals("ギルド装備屋")) return;

        Player player = event.getPlayer();
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        if (player.isSneaking() && pd != null && (pd.getRole() == Role.DEMON || pd.getRole() == Role.MADMAN)) {
            event.setCancelled(true);
            openDarkMarket(player);
        }
    }

    @EventHandler
    public void onMarketClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!title.equals(GUI_TITLE)) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        String id = ItemKeyUtil.getId(clicked);
        if (id == null) return;

        int price;
        ItemStack give;
        switch (id) {
            case ItemKeyUtil.DARK_AURA_CLOAK -> { price = 3500; give = createAuraCloak(); }
            case ItemKeyUtil.DARK_BLACKOUT -> { price = 5000; give = createBlackoutMist(); }
            case ItemKeyUtil.DARK_BLINK -> { price = 4000; give = createShadowBlink(); }
            case ItemKeyUtil.DARK_FAKE_DIVINATION -> { price = 4500; give = createFakeDivination(); }
            case ItemKeyUtil.DARK_ALIBI_FORGE -> { price = 1000; give = createAlibiForge(); }
            case ItemKeyUtil.DARK_DESTROY_CORPSE -> { price = 3500; give = createDestroyCorpseAsh(); }
            default -> { return; }
        }

        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        if (pd == null) return;
        if (pd.getEmeralds() < price) {
            player.sendMessage(Component.text("エメラルドが足りません！(必要: " + price + "E)", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        pd.removeEmeralds(price);
        for (ItemStack left : player.getInventory().addItem(give).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 1f, 1.2f);
        player.sendMessage(Component.text("😈 闇市でアイテムを購入しました！", NamedTextColor.DARK_PURPLE));
    }

    @EventHandler
    public void onUseFakeDivination(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!(event.getRightClicked() instanceof Player target)) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || plugin.getGameManager().getCurrentState() == GameState.WAITING) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!ItemKeyUtil.hasId(item, ItemKeyUtil.DARK_FAKE_DIVINATION)) return;

        event.setCancelled(true);
        item.setAmount(item.getAmount() - 1);
        PlayerData td = playerManager.getPlayerData(target.getUniqueId());
        String targetName = (td != null && td.getNickname() != null) ? td.getNickname() : target.getName();
        String resultText = "「" + targetName + "」の役職は 【冒険者】";

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        player.sendMessage(Component.text("🎭 偽占い生成: " + resultText + " です！", NamedTextColor.GREEN)
                .append(commManager.createShareButton(player.getUniqueId(), "占い結果: " + resultText, "[📢 占い結果を全体に共有]")));
    }

    @EventHandler
    public void onUseDarkItems(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || plugin.getGameManager().getCurrentState() == GameState.WAITING) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        String id = ItemKeyUtil.getId(item);
        if (id == null) return;

        if (ItemKeyUtil.DARK_AURA_CLOAK.equals(id)) {
            event.setCancelled(true);
            item.setAmount(item.getAmount() - 1);
            demonActionManager.suppressDarkAura(player.getUniqueId(), 30_000L);
            player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1f, 1.2f);
            player.sendMessage(Component.text("🫥 偽装ポーション服用！30秒間、闇オーラが出ません。", NamedTextColor.LIGHT_PURPLE));
        } else if (ItemKeyUtil.DARK_BLACKOUT.equals(id)) {
            event.setCancelled(true);
            if (plugin.getGameManager().getCurrentState() == GameState.WAITING || arenaBuilder.isInLobbySafeZone(player.getLocation())) {
                player.sendMessage(Component.text("安全地帯・待機中は使用できません。", NamedTextColor.RED));
                return;
            }
            item.setAmount(item.getAmount() - 1);
            Location loc = player.getLocation();
            loc.getWorld().spawnParticle(Particle.SQUID_INK, loc.clone().add(0, 1, 0), 80, 4.0, 1.5, 4.0, 0.05);
            loc.getWorld().playSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 0.5f);
            for (Player other : loc.getWorld().getPlayers()) {
                if (other.equals(player) || other.getGameMode() == GameMode.SPECTATOR) continue;
                if (arenaBuilder.isInLobbySafeZone(other.getLocation())) continue;
                PlayerData od = playerManager.getPlayerData(other.getUniqueId());
                if (od != null && od.getRole() == Role.DEMON) continue;
                if (other.getLocation().distanceSquared(loc) <= 400.0) {
                    other.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 120, 0));
                    other.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 120, 0));
                }
            }
            player.sendMessage(Component.text("🌑 周囲20mに暗黒の霧を放った！", NamedTextColor.DARK_PURPLE));
        } else if (ItemKeyUtil.DARK_BLINK.equals(id)) {
            event.setCancelled(true);
            if (arenaBuilder.isInLobbySafeZone(player.getLocation())) {
                player.sendMessage(Component.text("ギルド広場では使用できません。", NamedTextColor.RED));
                return;
            }
            Location eye = player.getEyeLocation();
            RayTraceResult ray = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), 10.0);
            Location dest;
            if (ray != null && ray.getHitBlock() != null) {
                dest = ray.getHitPosition().toLocation(player.getWorld()).subtract(eye.getDirection().multiply(0.8));
            } else {
                dest = player.getLocation().add(eye.getDirection().multiply(10.0));
            }
            Block feet = dest.getBlock();
            Block head = feet.getRelative(0, 1, 0);
            if (feet.getType().isSolid() || head.getType().isSolid()) {
                dest.add(0, 1, 0);
                feet = dest.getBlock();
                head = feet.getRelative(0, 1, 0);
            }
            if (feet.getType().isSolid() || head.getType().isSolid() || arenaBuilder.isInLobbySafeZone(dest)) {
                player.sendMessage(Component.text("⚠ 移動先が塞がっているため影歩きに失敗しました。", NamedTextColor.RED));
                return;
            }
            item.setAmount(item.getAmount() - 1);
            dest.setYaw(player.getLocation().getYaw());
            dest.setPitch(player.getLocation().getPitch());
            player.getWorld().spawnParticle(Particle.SMOKE, player.getLocation().add(0, 1, 0), 25, 0.3, 0.5, 0.3, 0.05);
            player.teleport(dest);
            player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 80, 0));
            player.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.3f);
        } else if (ItemKeyUtil.DARK_ALIBI_FORGE.equals(id)) {
            event.setCancelled(true);
            int erased = plugin.getInvestigationLedger() != null
                    ? plugin.getInvestigationLedger().eraseLatestEntriesOf(player.getUniqueId(), 2) : 0;
            if (erased <= 0) {
                player.sendMessage(Component.text("📝 台帳にあなたの履歴がまだありません。（消費されませんでした）", NamedTextColor.GRAY));
                return;
            }
            item.setAmount(item.getAmount() - 1);
            player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 0.8f);
            player.sendMessage(Component.text("🎭 アリバイ改ざん書！出撃台帳から自分の履歴を " + erased + " 件消し去りました。", NamedTextColor.DARK_PURPLE));
        }
    }
}
