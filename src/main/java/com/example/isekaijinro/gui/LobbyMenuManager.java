package com.example.isekaijinro.gui;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.util.ItemKeyUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 試合開始前（ロビー待機中）の「参加者メニューコンパス」を管理するクラス。
 * 表示名（ニックネーム）変更・参加/観戦モード切替・遊び方＆役職ガイドをすべてアイテムGUIから完結させる。
 */
public class LobbyMenuManager implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;

    public static final String GUI_LOBBY_TITLE = "🏰 参加者ロビーメニュー";
    public static final String GUI_GUIDE_TITLE = "📖 遊び方・役職ガイド";

    private final Set<UUID> awaitingNicknameInput = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public LobbyMenuManager(IsekaiJinroPlugin plugin, GameManager gameManager, PlayerManager playerManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
    }

    public static ItemStack createLobbyCompass() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("🧭 参加者メニュー（準備・設定）", NamedTextColor.AQUA));
            meta.lore(List.of(
                    Component.text("右クリックでメニューを開く", NamedTextColor.YELLOW),
                    Component.text("・表示名（ニックネーム）変更", NamedTextColor.GRAY),
                    Component.text("・参加 / 観戦専モード切替", NamedTextColor.GRAY),
                    Component.text("・遊び方＆役職ガイド確認", NamedTextColor.GRAY)
            ));
            item.setItemMeta(meta);
        }
        return ItemKeyUtil.tag(item, ItemKeyUtil.LOBBY_MENU_COMPASS);
    }

    public void giveLobbyItems(Player player) {
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        boolean hasLobby = false;
        for (ItemStack it : player.getInventory().getContents()) {
            if (ItemKeyUtil.hasId(it, ItemKeyUtil.LOBBY_MENU_COMPASS)) {
                hasLobby = true;
                break;
            }
        }
        if (!hasLobby) {
            ItemStack existing = player.getInventory().getItem(0);
            if (existing == null || existing.getType().isAir()) {
                player.getInventory().setItem(0, createLobbyCompass());
            } else {
                player.getInventory().addItem(createLobbyCompass());
            }
        }
        if (plugin.getOpMenuManager() != null) {
            plugin.getOpMenuManager().giveOpItemIfOp(player);
        }
    }

    public void openLobbyMenu(Player player) {
        playerManager.addPlayer(player);
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        String currentName = (pd != null && pd.getNickname() != null) ? pd.getNickname() : player.getName();
        boolean specPref = pd != null && pd.isSpectatorPreferred();

        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_LOBBY_TITLE));

        inv.setItem(10, makeItem(Material.NAME_TAG, NamedTextColor.YELLOW,
                "🏷 表示名（ニックネーム）を変更",
                List.of(
                        Component.text("現在の表示名: " + currentName, NamedTextColor.AQUA),
                        Component.text("左クリック: チャット入力で変更", NamedTextColor.GREEN),
                        Component.text("右クリック: 元のID (" + player.getName() + ") に戻す", NamedTextColor.GRAY)
                )));

        inv.setItem(11, makeItem(
                specPref ? Material.SPYGLASS : Material.DIAMOND_SWORD,
                specPref ? NamedTextColor.GRAY : NamedTextColor.GREEN,
                "👁 参加 / 観戦モード切替",
                List.of(
                        Component.text(specPref ? "現在: 👁 観戦専（次の試合は観戦）" : "現在: ⚔ 参加予定（次の試合に参加）",
                                specPref ? NamedTextColor.YELLOW : NamedTextColor.GREEN),
                        Component.text("クリックで 参加 ⇔ 観戦 を切り替え", NamedTextColor.AQUA)
                )));

        inv.setItem(13, makeItem(Material.IRON_SWORD, NamedTextColor.GOLD,
                "⚔ クエスト練習（待機中の暇つぶし）",
                List.of(
                        Component.text("左クリック: クエスト掲示板を開いて練習出撃！", NamedTextColor.GREEN),
                        Component.text("右クリック: 練習を中断して待機ロビーへ戻る", NamedTextColor.YELLOW),
                        Component.text("※練習装備を自動貸与・本番報酬や戦績には影響しません", NamedTextColor.GRAY)
                )));

        inv.setItem(15, makeItem(Material.FEATHER, NamedTextColor.AQUA,
                "🏃 天空アスレチック / 待機ロビー",
                List.of(
                        Component.text("左クリック: アスレチックのスタートへワープ", NamedTextColor.GREEN),
                        Component.text("右クリック: 待機ロビー中央へ戻る", NamedTextColor.YELLOW)
                )));

        inv.setItem(16, makeItem(Material.KNOWLEDGE_BOOK, NamedTextColor.LIGHT_PURPLE,
                "📖 遊び方・役職ガイド",
                List.of(
                        Component.text("全4陣営の勝利条件・ギルド施設・", NamedTextColor.GRAY),
                        Component.text("推理ギミック・合図コンパスの使い方を確認！", NamedTextColor.GRAY)
                )));

        player.openInventory(inv);
    }

    public void openGuideGUI(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_GUIDE_TITLE));

        inv.setItem(10, makeItem(Material.CLOCK, NamedTextColor.GOLD,
                "⚔ 基本の流れ（投票なし・アクション人狼）",
                List.of(
                        Component.text("昼は仲間とクエストへ行き、E・pt・魔石を稼ぐ！", NamedTextColor.WHITE),
                        Component.text("夜は夜限定クエスト解放＆魔族の暗殺警戒タイム。", NamedTextColor.GRAY),
                        Component.text("ギルド討伐ゲージ100%で最終ボス「魔王アバドン」出現！", NamedTextColor.AQUA)
                )));

        inv.setItem(11, makeItem(Material.TOTEM_OF_UNDYING, NamedTextColor.LIGHT_PURPLE,
                "🎭 全4陣営の勝利条件",
                List.of(
                        Component.text("🛡 冒険者: 魔族を全滅 OR 魔王を討伐で勝利", NamedTextColor.GREEN),
                        Component.text("😈 魔族: 冒険者を全滅（闇の魔導書＆闇市で暗躍）", NamedTextColor.RED),
                        Component.text("🃏 狂人: 占いでは冒険者扱い。妨害アイテムで魔族援護", NamedTextColor.GOLD),
                        Component.text("🧪 ホムンクルス: 決着時に生存していれば単独勝利！", NamedTextColor.LIGHT_PURPLE)
                )));

        inv.setItem(12, makeItem(Material.VILLAGER_SPAWN_EGG, NamedTextColor.GREEN,
                "🏰 ギルド広場のNPC（すべて人から利用！）",
                List.of(
                        Component.text("👩‍💼 ギルド係員(北): クエスト受注・昇格・出撃台帳", NamedTextColor.YELLOW),
                        Component.text("⚔ ギルド装備屋(南西): 武器・防具・魔法・消耗品", NamedTextColor.AQUA),
                        Component.text("   (😈 魔族はスニーク+右クリックで闇市が開く！)", NamedTextColor.DARK_PURPLE),
                        Component.text("🔮 ギルド鑑定士(南東): 未鑑定の秘宝をガチャ鑑定（スニーク+右で一括鑑定）", NamedTextColor.LIGHT_PURPLE)
                )));

        inv.setItem(14, makeItem(Material.BARREL, NamedTextColor.RED,
                "🔍 推理・痕跡＆アリバイギミック",
                List.of(
                        Component.text("💀 遺体樽をスニーク+右クリックで死因＆犯行痕跡を鑑識", NamedTextColor.YELLOW),
                        Component.text("🐾 魔族が暗殺すると15秒間、紫黒の闇の足跡が残る！", NamedTextColor.DARK_PURPLE),
                        Component.text("📖 合図コンパス内の出撃台帳で誰が出撃・帰還したか確認", NamedTextColor.AQUA),
                        Component.text("⚠ 冒険者を誤爆キルするとランクがEへ転落！", NamedTextColor.RED)
                )));

        inv.setItem(15, makeItem(Material.RECOVERY_COMPASS, NamedTextColor.AQUA,
                "📡 合図コンパス（声なしOK・便利機能集約）",
                List.of(
                        Component.text("右クリック: 座標付き通報・名指し推理・エモート", NamedTextColor.WHITE),
                        Component.text("さらに「出撃台帳」「広場へ帰還」「突発襲撃へ参戦」も！", NamedTextColor.GREEN),
                        Component.text("スニーク+右クリック: 見ている場所/人に視線ピン", NamedTextColor.YELLOW)
                )));

        inv.setItem(16, makeItem(Material.ENCHANTED_BOOK, NamedTextColor.YELLOW,
                "🏅 ランク昇格＆魔法解放",
                List.of(
                        Component.text("係員メニューの昇格ボタンから E→D→C→B→A へ成長！", NamedTextColor.WHITE),
                        Component.text("強力な魔法は C/B/A ランク＆魔石で解放されます。", NamedTextColor.GRAY)
                )));

        inv.setItem(22, makeItem(Material.ARROW, NamedTextColor.WHITE,
                "⬅ ロビーメニューへ戻る",
                List.of(Component.text("クリックで戻る", NamedTextColor.GRAY))));

        player.openInventory(inv);
    }

    public void promptNicknameChange(Player player) {
        awaitingNicknameInput.add(player.getUniqueId());
        player.closeInventory();
        player.sendMessage(Component.text("🏷 チャット欄に新しい表示名（1〜16文字）を入力して送信してください！（『キャンセル』で中止）", NamedTextColor.AQUA));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.3f);
    }

    public void toggleSpectatorMode(Player player) {
        if (gameManager.getCurrentState() != GameState.WAITING) return;
        if (plugin.getWaitingParkourManager() != null) {
            plugin.getWaitingParkourManager().cancelParkour(player);
        }
        playerManager.addPlayer(player);
        PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
        boolean next = !pd.isSpectatorPreferred();
        pd.setSpectatorPreferred(next);
        if (next) {
            player.setGameMode(GameMode.SPECTATOR);
            player.getInventory().setItem(1, SpectatorCompassManager.createSpectatorCompass());
            player.sendMessage(Component.text("👁 観戦専モードに切り替えました。（次の試合は観戦になります）", NamedTextColor.AQUA));
        } else {
            player.setGameMode(GameMode.ADVENTURE);
            for (int i = 0; i < player.getInventory().getSize(); i++) {
                if (ItemKeyUtil.hasId(player.getInventory().getItem(i), ItemKeyUtil.SPECTATOR_COMPASS)) {
                    player.getInventory().setItem(i, null);
                }
            }
            if (plugin.getArenaBuilder() != null && plugin.getArenaBuilder().getWaitingLobbySpawn() != null) {
                player.teleport(plugin.getArenaBuilder().getWaitingLobbySpawn());
            }
            player.sendMessage(Component.text("⚔ 参加モードに切り替えました！（次の試合から参加します）", NamedTextColor.GREEN));
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, 1.2f);
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingNicknameInput.remove(player.getUniqueId())) return;
        event.setCancelled(true);

        String raw = PlainTextComponentSerializer.plainText().serialize(event.message()).replace("§", "").trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (gameManager.getCurrentState() != GameState.WAITING) {
                player.sendMessage(Component.text("⏳ 試合開始後は表示名を変更できません。", NamedTextColor.RED));
                return;
            }
            if (raw.equalsIgnoreCase("cancel") || raw.equals("キャンセル")) {
                player.sendMessage(Component.text("表示名の変更をキャンセルしました。", NamedTextColor.GRAY));
                return;
            }
            if (raw.isEmpty() || raw.length() > 16) {
                player.sendMessage(Component.text("⚠ 表示名は1〜16文字で入力してください。", NamedTextColor.RED));
                return;
            }
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (other.equals(player)) continue;
                PlayerData od = playerManager.getPlayerData(other.getUniqueId());
                String otherName = (od != null && od.getNickname() != null) ? od.getNickname() : other.getName();
                if (otherName.equalsIgnoreCase(raw) || other.getName().equalsIgnoreCase(raw)) {
                    player.sendMessage(Component.text("⚠ その表示名は他のプレイヤーと重複しているため使用できません。", NamedTextColor.RED));
                    return;
                }
            }
            playerManager.addPlayer(player);
            PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
            pd.setNickname(raw);
            player.playerListName(Component.text(raw));
            player.sendMessage(Component.text("✅ 表示名を「" + raw + "」に変更しました！", NamedTextColor.GREEN));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        awaitingNicknameInput.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (ItemKeyUtil.hasId(event.getItemDrop().getItemStack(), ItemKeyUtil.LOBBY_MENU_COMPASS)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onContainerProtect(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        if (ItemKeyUtil.hasId(event.getCurrentItem(), ItemKeyUtil.LOBBY_MENU_COMPASS)
                || ItemKeyUtil.hasId(event.getCursor(), ItemKeyUtil.LOBBY_MENU_COMPASS)) {
            event.setCancelled(true);
            return;
        }
        if (event.getHotbarButton() >= 0 && event.getWhoClicked() instanceof Player p) {
            if (ItemKeyUtil.hasId(p.getInventory().getItem(event.getHotbarButton()), ItemKeyUtil.LOBBY_MENU_COMPASS)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK
                && action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!ItemKeyUtil.hasId(player.getInventory().getItemInMainHand(), ItemKeyUtil.LOBBY_MENU_COMPASS)) return;
        event.setCancelled(true);
        openLobbyMenu(player);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!title.equals(GUI_LOBBY_TITLE) && !title.equals(GUI_GUIDE_TITLE)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;
        String name = PlainTextComponentSerializer.plainText().serialize(clicked.getItemMeta().displayName());

        if (title.equals(GUI_GUIDE_TITLE)) {
            if (name.contains("戻る")) {
                openLobbyMenu(player);
            }
            return;
        }

        if (name.contains("表示名")) {
            if (event.isRightClick()) {
                playerManager.addPlayer(player);
                PlayerData pd = playerManager.getPlayerData(player.getUniqueId());
                pd.setNickname(null);
                player.playerListName(Component.text(player.getName()));
                player.sendMessage(Component.text("🏷 表示名を元の名前（" + player.getName() + "）に戻しました。", NamedTextColor.YELLOW));
                openLobbyMenu(player);
            } else {
                promptNicknameChange(player);
            }
        } else if (name.contains("参加 / 観戦")) {
            toggleSpectatorMode(player);
            openLobbyMenu(player);
        } else if (name.contains("クエスト練習")) {
            player.closeInventory();
            if (gameManager.getCurrentState() != GameState.WAITING) {
                player.sendMessage(Component.text("⏳ 試合中は使用できません。", NamedTextColor.GRAY));
                return;
            }
            if (event.isRightClick()) {
                if (plugin.getQuestManager() != null) {
                    plugin.getQuestManager().leavePracticeQuest(player);
                }
            } else if (plugin.getQuestBoardGUI() != null) {
                plugin.getQuestBoardGUI().open(player);
            }
        } else if (name.contains("天空アスレチック")) {
            player.closeInventory();
            if (gameManager.getCurrentState() != GameState.WAITING) {
                player.sendMessage(Component.text("⏳ 試合中は使用できません。", NamedTextColor.GRAY));
                return;
            }
            if (event.isRightClick()) {
                if (plugin.getWaitingParkourManager() != null) {
                    plugin.getWaitingParkourManager().cancelParkour(player);
                }
                var waitLoc = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;
                if (waitLoc != null) {
                    player.teleport(waitLoc);
                    player.sendMessage(Component.text("⛅ 天空の待機ロビー中央へ移動しました。", NamedTextColor.AQUA));
                }
            } else if (plugin.getWaitingParkourManager() != null) {
                plugin.getWaitingParkourManager().teleportToParkourResumeOrStart(player);
            }
        } else if (name.contains("遊び方")) {
            openGuideGUI(player);
        }
    }

    private ItemStack makeItem(Material mat, NamedTextColor color, String name, List<Component> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name, color));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
