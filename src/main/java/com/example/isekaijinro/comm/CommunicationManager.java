package com.example.isekaijinro.comm;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;

import java.util.*;

/**
 * 声を出せない（聞き専・チャット勢）プレイヤー向けの多機能意思疎通ツールキット。
 * - 合図コンパス（右クリックでGUI、スニーク+右クリックで視線ピン）
 * - 名指し推理GUI（怪しい / 白 / アリバイ）
 * - 頭上TextDisplayエモート
 * - 証拠ワンクリック全体共有（/shareinfo <token>）
 */
public class CommunicationManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;

    private static final String SIGNAL_ITEM_NAME = "📡 合図コンパス";
    private static final String GUI_MAIN_TITLE = "📡 合図・意思疎通メニュー";
    private static final String GUI_TARGET_PREFIX = "🎯 対象を選択: ";

    private final Map<UUID, Long> signalCooldowns = new HashMap<>();
    private final Map<UUID, String> pendingTargetMode = new HashMap<>();
    private final Map<UUID, Integer> targetSelectorPages = new HashMap<>();
    private final Set<UUID> activeDisplays = new HashSet<>();

    private record ShareEntry(UUID owner, String text, long expireMillis) {}
    private final Map<String, ShareEntry> shareTokens = new HashMap<>();

    public CommunicationManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
    }

    public static ItemStack createSignalItem() {
        ItemStack item = new ItemStack(Material.RECOVERY_COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(SIGNAL_ITEM_NAME, NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリック: 合図・名指し推理・エモートGUI", NamedTextColor.YELLOW),
                    Component.text("スニーク+右クリック: 見ている場所/人に視線ピン", NamedTextColor.GREEN),
                    Component.text("※声なしでも連携・通報ができます", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.SIGNAL_COMPASS);
    }

    public static boolean isSignalItem(ItemStack item) {
        if (ItemKeyUtil.hasId(item, ItemKeyUtil.SIGNAL_COMPASS)) return true;
        if (item == null || item.getType() != Material.RECOVERY_COMPASS || !item.hasItemMeta()) return false;
        if (!item.getItemMeta().hasDisplayName()) return false;
        return PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals(SIGNAL_ITEM_NAME);
    }

    // ════════════════════════════════════════════════════════════
    //  証拠のワンクリック共有トークン
    // ════════════════════════════════════════════════════════════
    public Component createShareButton(UUID ownerUuid, String broadcastText, String buttonLabel) {
        String token = UUID.randomUUID().toString().substring(0, 8);
        shareTokens.put(token, new ShareEntry(ownerUuid, broadcastText, System.currentTimeMillis() + 60_000L));
        return Component.text(" " + buttonLabel, NamedTextColor.GREEN)
                .clickEvent(ClickEvent.runCommand("/shareinfo " + token))
                .hoverEvent(HoverEvent.showText(Component.text("クリックして全員のチャットに共有", NamedTextColor.YELLOW)));
    }

    public void handleShareCommand(Player player, String token) {
        if (player.getGameMode() == GameMode.SPECTATOR
                || plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.WAITING) {
            player.sendMessage(Component.text("観戦中・待機中は情報を共有できません。", NamedTextColor.GRAY));
            return;
        }
        ShareEntry entry = shareTokens.remove(token);
        if (entry == null || entry.expireMillis() < System.currentTimeMillis()) {
            player.sendMessage(Component.text("この共有リンクは期限切れまたは使用済みです。", NamedTextColor.GRAY));
            return;
        }
        if (!entry.owner().equals(player.getUniqueId())) {
            player.sendMessage(Component.text("他人の共有リンクは使用できません。", NamedTextColor.RED));
            return;
        }
        String senderName = getDisplayName(player);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(Component.text("📢 [" + senderName + " の情報共有] ", NamedTextColor.GOLD)
                    .append(Component.text(entry.text(), NamedTextColor.WHITE)));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.3f);
        }
    }

    // ════════════════════════════════════════════════════════════
    //  コンパス操作（GUI / 視線ピン）
    // ════════════════════════════════════════════════════════════
    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isSignalItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR
                || plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.WAITING) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isSignalItem(held)) return;

        event.setCancelled(true);

        if (player.isSneaking()) {
            castSightPin(player);
        } else {
            openMainMenu(player);
        }
    }

    private boolean checkCooldown(Player player) {
        long now = System.currentTimeMillis();
        long until = signalCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (until > now) {
            long left = (until - now) / 1000 + 1;
            player.sendActionBar(Component.text("合図クールダウン中... あと " + left + "秒", NamedTextColor.GRAY));
            return false;
        }
        signalCooldowns.put(player.getUniqueId(), now + 3000L);
        player.setCooldown(Material.RECOVERY_COMPASS, 60);
        return true;
    }

    private void castSightPin(Player player) {
        if (!checkCooldown(player)) return;

        Location eye = player.getEyeLocation();
        RayTraceResult entityRay = player.getWorld().rayTraceEntities(eye, eye.getDirection(), 30.0,
                e -> !e.equals(player) && e instanceof LivingEntity);
        RayTraceResult blockRay = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), 30.0);

        Location pinLoc;
        String targetLabel;

        if (entityRay != null && entityRay.getHitEntity() != null) {
            Entity hit = entityRay.getHitEntity();
            pinLoc = hit.getLocation().clone().add(0, 2.3, 0);
            if (hit instanceof Player tp) {
                targetLabel = getDisplayName(tp);
            } else {
                targetLabel = hit.customName() != null
                        ? PlainTextComponentSerializer.plainText().serialize(hit.customName())
                        : hit.getType().name();
            }
        } else if (blockRay != null && blockRay.getHitBlock() != null) {
            Block b = blockRay.getHitBlock();
            pinLoc = b.getLocation().clone().add(0.5, 1.5, 0.5);
            targetLabel = (b.getType() == Material.BARREL) ? "死体(樽)" : "注目地点";
        } else {
            pinLoc = eye.clone().add(eye.getDirection().multiply(15.0));
            targetLabel = "前方地点";
        }

        String senderName = getDisplayName(player);
        spawnPinDisplay(pinLoc, "📍 " + senderName + " → " + targetLabel);

        // 光の柱パーティクル
        new BukkitRunnable() {
            int count = 0;

            @Override
            public void run() {
                if (count >= 8) {
                    cancel();
                    return;
                }
                for (double y = 0; y < 4.0; y += 0.5) {
                    pinLoc.getWorld().spawnParticle(Particle.END_ROD, pinLoc.clone().add(0, y - 1.0, 0), 2, 0.05, 0.05, 0.05, 0);
                }
                count++;
            }
        }.runTaskTimer(plugin, 0L, 10L);

        String coords = String.format("(%d, %d, %d)", pinLoc.getBlockX(), pinLoc.getBlockY(), pinLoc.getBlockZ());
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getWorld().equals(pinLoc.getWorld()) && p.getLocation().distanceSquared(pinLoc) <= 45 * 45) {
                p.sendMessage(Component.text("📍 [ピン] " + senderName + " が『" + targetLabel + "』を指差した！ " + coords, NamedTextColor.YELLOW));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.6f);
            }
        }
    }

    // ════════════════════════════════════════════════════════════
    //  GUI メニュー
    // ════════════════════════════════════════════════════════════
    public void openMainMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_MAIN_TITLE));

        // 緊急・協力シグナル (上段)
        inv.setItem(0, makeGuiItem(Material.IRON_SWORD, NamedTextColor.RED, "⚔ 魔族発見！", "現在座標と魔族発見を全体通知"));
        inv.setItem(1, makeGuiItem(Material.BARREL, NamedTextColor.GOLD, "💀 死体(樽)を発見！", "現在座標と遺体発見を全体通知"));
        inv.setItem(2, makeGuiItem(Material.BELL, NamedTextColor.RED, "🆘 助けて！", "現在座標で救援を要請"));
        inv.setItem(3, makeGuiItem(Material.SHIELD, NamedTextColor.GREEN, "🛡 クエスト同行募集", "一緒に行く仲間を募集"));
        inv.setItem(4, makeGuiItem(Material.GOLDEN_APPLE, NamedTextColor.LIGHT_PURPLE, "💊 回復ほしい！", "周囲に回復を要請"));
        inv.setItem(5, makeGuiItem(Material.NETHER_STAR, NamedTextColor.DARK_RED, "👑 魔王戦・集合！", "決戦への集合を呼びかけ"));

        // 名指し推理シグナル＋出撃台帳＋帰還・襲撃参戦 (中段)
        inv.setItem(10, makeGuiItem(Material.WITHER_SKELETON_SKULL, NamedTextColor.RED, "😈 [誰か] が怪しい / 魔族！", "プレイヤーを選んで警戒通知"));
        inv.setItem(11, makeGuiItem(Material.EMERALD, NamedTextColor.GREEN, "✨ [誰か] は白（冒険者）！", "プレイヤーを選んで白確を共有"));
        inv.setItem(12, makeGuiItem(Material.COMPASS, NamedTextColor.AQUA, "🤝 [誰か] と一緒にいた", "プレイヤーを選んでアリバイ共有"));
        boolean raidActive = plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.RAID
                || (plugin.getDemonLordRaidManager() != null && plugin.getDemonLordRaidManager().isRaidActive());
        inv.setItem(13, makeGuiItem(
                raidActive ? Material.NETHER_STAR : Material.GRAY_DYE,
                raidActive ? NamedTextColor.DARK_RED : NamedTextColor.GRAY,
                "⚔ 魔王レイド決戦場へワープ",
                raidActive ? "魔王降臨中！クリックで決戦場（魔王の玉座）へ即移動！" : "ギルド討伐ゲージ100%で自動開幕（現在待機中）"));
        inv.setItem(14, makeGuiItem(Material.WRITABLE_BOOK, NamedTextColor.AQUA, "📖 ギルド出撃台帳を見る", "誰がどのクエストへ行ったかのアリバイ履歴を確認"));
        inv.setItem(15, makeGuiItem(Material.ENDER_PEARL, NamedTextColor.AQUA, "🏠 ギルド広場へ帰還する", "現在地から安全地帯のギルド広場へ帰還"));

        // 頭上吹き出しエモート (下段)
        inv.setItem(18, makeGuiItem(Material.LIME_DYE, NamedTextColor.GREEN, "💬 👍 OK!", "頭上に3.5秒間吹き出し表示"));
        inv.setItem(19, makeGuiItem(Material.YELLOW_DYE, NamedTextColor.YELLOW, "💬 ❓ 誰？", "頭上に3.5秒間吹き出し表示"));
        inv.setItem(20, makeGuiItem(Material.RED_DYE, NamedTextColor.RED, "💬 ❗ 魔族だ！", "頭上に3.5秒間吹き出し表示"));
        inv.setItem(21, makeGuiItem(Material.PINK_DYE, NamedTextColor.LIGHT_PURPLE, "💬 ❤ ありがとう！", "頭上に3.5秒間吹き出し表示"));
        inv.setItem(22, makeGuiItem(Material.ORANGE_DYE, NamedTextColor.GOLD, "💬 🏃 逃げろ！", "頭上に3.5秒間吹き出し表示"));

        player.openInventory(inv);
    }

    private void openTargetSelector(Player player, String modeLabel) {
        openTargetSelector(player, modeLabel, 0);
    }

    private void openTargetSelector(Player player, String modeLabel, int requestedPage) {
        pendingTargetMode.put(player.getUniqueId(), modeLabel);
        List<Player> targets = new ArrayList<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (target.equals(player) || target.getGameMode() == GameMode.SPECTATOR) continue;
            targets.add(target);
        }

        int perPage = 45;
        int totalPages = Math.max(1, (int) Math.ceil(targets.size() / (double) perPage));
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        targetSelectorPages.put(player.getUniqueId(), page);

        Inventory inv = Bukkit.createInventory(null, 54, Component.text(GUI_TARGET_PREFIX + modeLabel));
        int start = page * perPage;
        int end = Math.min(start + perPage, targets.size());
        int idx = 0;
        for (int i = start; i < end; i++) {
            Player target = targets.get(i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                meta.setOwningPlayer(target);
                meta.displayName(Component.text(getDisplayName(target), NamedTextColor.YELLOW));
                meta.lore(List.of(Component.text("クリックして選択", NamedTextColor.GRAY)));
                head.setItemMeta(meta);
            }
            inv.setItem(idx++, head);
        }
        if (page > 0) {
            inv.setItem(45, makeGuiItem(Material.ARROW, NamedTextColor.AQUA, "◀ 前のページ", "前ページを表示"));
        }
        inv.setItem(49, makeGuiItem(Material.ARROW, NamedTextColor.WHITE, "戻る", "メインメニューに戻る (" + (page + 1) + "/" + totalPages + ")"));
        if (page + 1 < totalPages) {
            inv.setItem(53, makeGuiItem(Material.ARROW, NamedTextColor.AQUA, "次のページ ▶", "次ページを表示"));
        }
        player.openInventory(inv);
    }

    private ItemStack makeGuiItem(Material mat, NamedTextColor color, String name, String lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onContainerProtect(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        if (isSignalItem(event.getCurrentItem()) || isSignalItem(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
        if (event.getHotbarButton() >= 0 && event.getWhoClicked() instanceof Player p) {
            if (isSignalItem(p.getInventory().getItem(event.getHotbarButton()))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!title.equals(GUI_MAIN_TITLE) && !title.startsWith(GUI_TARGET_PREFIX)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (player.getGameMode() == GameMode.SPECTATOR
                || plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.WAITING) {
            player.closeInventory();
            return;
        }
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;
        String itemName = PlainTextComponentSerializer.plainText().serialize(clicked.getItemMeta().displayName());

        if (title.equals(GUI_MAIN_TITLE)) {
            if (itemName.contains("ギルド出撃台帳")) {
                if (plugin.getInvestigationLedger() != null) {
                    plugin.getInvestigationLedger().openLedgerGUI(player);
                }
                return;
            }
            if (itemName.contains("ギルド広場へ帰還")) {
                player.closeInventory();
                if (plugin.getRoomManager() != null) {
                    plugin.getRoomManager().teleportToLobby(player, false);
                }
                return;
            }
            if (itemName.contains("魔王レイド決戦場")) {
                player.closeInventory();
                if (plugin.getDemonLordRaidManager() != null) {
                    plugin.getDemonLordRaidManager().teleportToRaid(player);
                }
                return;
            }
            if (itemName.contains("[誰か]")) {
                openTargetSelector(player, itemName);
                return;
            }
            if (!checkCooldown(player)) return;
            player.closeInventory();

            if (itemName.startsWith("💬 ")) {
                String emote = itemName.substring(3);
                spawnOverheadEmote(player, emote);
                return;
            }

            Location loc = player.getLocation();
            String coords = String.format("(%d, %d, %d)", loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            String sender = getDisplayName(player);
            String msg;
            Sound sound = Sound.BLOCK_NOTE_BLOCK_PLING;

            if (itemName.contains("魔族発見")) {
                msg = "⚔ [緊急] " + sender + ": 「ここに魔族がいる！」 " + coords;
                sound = Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
            } else if (itemName.contains("死体")) {
                msg = "💀 [発見] " + sender + ": 「死体(樽)を発見した！」 " + coords;
                sound = Sound.BLOCK_BELL_USE;
            } else if (itemName.contains("助けて")) {
                msg = "🆘 [救援] " + sender + ": 「助けてくれ！！」 " + coords;
                sound = Sound.ENTITY_ENDER_DRAGON_GROWL;
            } else if (itemName.contains("同行募集")) {
                msg = "🛡 [協力] " + sender + ": 「一緒にクエストに行こう！」 " + coords;
            } else if (itemName.contains("回復ほしい")) {
                msg = "💊 [支援] " + sender + ": 「回復をお願い！」 " + coords;
            } else {
                msg = "👑 [決戦] " + sender + ": 「全員集合しよう！」 " + coords;
            }

            broadcastSignal(player, msg, NamedTextColor.YELLOW, sound);
            return;
        }

        // 対象選択サブメニュー
        if (itemName.equals("戻る")) {
            pendingTargetMode.remove(player.getUniqueId());
            openMainMenu(player);
            return;
        }
        if (itemName.equals("◀ 前のページ")) {
            String curMode = pendingTargetMode.get(player.getUniqueId());
            if (curMode != null) openTargetSelector(player, curMode, targetSelectorPages.getOrDefault(player.getUniqueId(), 0) - 1);
            return;
        }
        if (itemName.equals("次のページ ▶")) {
            String curMode = pendingTargetMode.get(player.getUniqueId());
            if (curMode != null) openTargetSelector(player, curMode, targetSelectorPages.getOrDefault(player.getUniqueId(), 0) + 1);
            return;
        }
        String mode = pendingTargetMode.remove(player.getUniqueId());
        if (mode == null) return;
        if (!checkCooldown(player)) return;
        player.closeInventory();

        String sender = getDisplayName(player);
        if (mode.contains("怪しい")) {
            broadcastSignal(player, "😈 [警戒] " + sender + ": 「" + itemName + " が怪しい / 魔族だ！」", NamedTextColor.RED, Sound.ENTITY_VILLAGER_NO);
        } else if (mode.contains("白")) {
            broadcastSignal(player, "✨ [白確] " + sender + ": 「" + itemName + " は白（冒険者）だ！」", NamedTextColor.GREEN, Sound.ENTITY_PLAYER_LEVELUP);
        } else {
            broadcastSignal(player, "🤝 [アリバイ] " + sender + ": 「" + itemName + " と一緒にクエストにいた！」", NamedTextColor.AQUA, Sound.BLOCK_NOTE_BLOCK_CHIME);
        }
    }

    /**
     * 送信者と同じエリア（同じクエスト内 / ロビー内 / 同じ戦闘アリーナ内）にいるプレイヤーだけに
     * クイックチャットを届ける（別クエストやロビーへ貫通させない）。
     */
    private void broadcastSignal(Player sender, String msg, NamedTextColor color, Sound sound) {
        var qm = plugin.getQuestManager();
        var ab = plugin.getArenaBuilder();
        var senderQuest = (qm != null) ? qm.getQuestOfPlayer(sender) : null;
        boolean senderInLobby = (senderQuest == null) && (ab != null) && ab.isInLobbySafeZone(sender.getLocation());
        Location senderLoc = sender.getLocation();

        String zoneLabel;
        if (senderQuest != null) {
            zoneLabel = "[クエスト内] ";
        } else if (senderInLobby) {
            zoneLabel = "[ロビー] ";
        } else if (plugin.getGameManager() != null
                && plugin.getGameManager().getCurrentState() == com.example.isekaijinro.core.GameState.RAID) {
            zoneLabel = "[魔王戦] ";
        } else {
            zoneLabel = "[付近] ";
        }

        Component line = Component.text(zoneLabel, NamedTextColor.GRAY).append(Component.text(msg, color));

        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean deliver = false;
            if (p.equals(sender)) {
                deliver = true;
            } else if (p.getGameMode() == GameMode.SPECTATOR) {
                deliver = p.getWorld().equals(senderLoc.getWorld())
                        && p.getLocation().distanceSquared(senderLoc) <= 55.0 * 55.0;
            } else if (senderQuest != null) {
                deliver = senderQuest.getParticipants().contains(p.getUniqueId());
            } else if (senderInLobby) {
                var targetQuest = (qm != null) ? qm.getQuestOfPlayer(p) : null;
                deliver = (targetQuest == null) && (ab != null) && ab.isInLobbySafeZone(p.getLocation());
            } else {
                var targetQuest = (qm != null) ? qm.getQuestOfPlayer(p) : null;
                boolean targetInLobby = (ab != null) && ab.isInLobbySafeZone(p.getLocation());
                deliver = (targetQuest == null) && !targetInLobby
                        && p.getWorld().equals(senderLoc.getWorld())
                        && p.getLocation().distanceSquared(senderLoc) <= 50.0 * 50.0;
            }
            if (deliver) {
                p.sendMessage(line);
                p.playSound(p.getLocation(), sound, 0.8f, 1.2f);
            }
        }
    }

    private void spawnOverheadEmote(Player player, String emoteText) {
        Location loc = player.getLocation().add(0, 2.35, 0);
        TextDisplay display = (TextDisplay) player.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        display.text(Component.text(emoteText, NamedTextColor.YELLOW));
        display.setBillboard(Display.Billboard.CENTER);
        display.setBackgroundColor(Color.fromARGB(180, 20, 20, 30));
        activeDisplays.add(display.getUniqueId());

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks >= 70 || !player.isOnline() || !display.isValid()) {
                    display.remove();
                    activeDisplays.remove(display.getUniqueId());
                    cancel();
                    return;
                }
                display.teleport(player.getLocation().add(0, 2.35, 0));
                ticks += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void spawnPinDisplay(Location loc, String text) {
        TextDisplay display = (TextDisplay) loc.getWorld().spawnEntity(loc, EntityType.TEXT_DISPLAY);
        display.text(Component.text(text, NamedTextColor.GOLD));
        display.setBillboard(Display.Billboard.CENTER);
        display.setBackgroundColor(Color.fromARGB(200, 30, 10, 10));
        activeDisplays.add(display.getUniqueId());

        new BukkitRunnable() {
            @Override
            public void run() {
                display.remove();
                activeDisplays.remove(display.getUniqueId());
            }
        }.runTaskLater(plugin, 80L);
    }

    private String getDisplayName(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        return (data != null && data.getNickname() != null) ? data.getNickname() : player.getName();
    }

    public void cleanup() {
        for (UUID id : new ArrayList<>(activeDisplays)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        activeDisplays.clear();
        shareTokens.clear();
        pendingTargetMode.clear();
        signalCooldowns.clear();
        targetSelectorPages.clear();
    }
}
