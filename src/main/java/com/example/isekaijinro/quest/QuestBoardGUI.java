package com.example.isekaijinro.quest;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 54枠の「ギルドクエスト掲示板GUI」。
 * クエスト受注・参加メンバー確認・冒険者ランク昇格・ギルド出撃台帳の閲覧を1画面に統合する。
 */
public class QuestBoardGUI implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final QuestManager questManager;

    public static final String GUI_TITLE = "📜 ギルドクエスト掲示板";
    private final List<QuestRegistry.QuestData> currentBoardQuests = new ArrayList<>();

    public QuestBoardGUI(IsekaiJinroPlugin plugin, GameManager gameManager, QuestManager questManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.questManager = questManager;
        refreshBoardQuests("E", false);
    }

    public void refreshBoardQuests(String dailyRank, boolean isNight) {
        currentBoardQuests.clear();
        List<QuestRegistry.QuestData> dayPool = new ArrayList<>(QuestRegistry.getDayQuestsForRank(dailyRank));
        Collections.shuffle(dayPool);

        int daySlots = isNight ? 8 : 10;
        for (int i = 0; i < Math.min(daySlots, dayPool.size()); i++) {
            currentBoardQuests.add(dayPool.get(i));
        }
        if (isNight) {
            currentBoardQuests.addAll(QuestRegistry.getNightQuests());
        }
    }

    public void open(Player player) {
        if (currentBoardQuests.isEmpty()) {
            refreshBoardQuests(gameManager.getDailyRank(), gameManager.getCurrentState() == GameState.NIGHT);
        }

        Inventory inv = Bukkit.createInventory(null, 54, Component.text(GUI_TITLE));
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};

        for (int i = 0; i < Math.min(currentBoardQuests.size(), slots.length); i++) {
            QuestRegistry.QuestData q = currentBoardQuests.get(i);
            inv.setItem(slots[i], createQuestIcon(q));
        }

        // 47: 冒険者ランク昇格ボタン
        inv.setItem(47, createRankUpButton(player));

        // 49: ギルド出撃台帳ボタン
        ItemStack ledgerBtn = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta lm = ledgerBtn.getItemMeta();
        if (lm != null) {
            lm.displayName(Component.text("📖 ギルド出撃台帳（アリバイ履歴）", NamedTextColor.AQUA));
            lm.lore(List.of(
                    Component.text("誰がどのクエストに出発・途中離脱・生還したかを確認", NamedTextColor.GRAY),
                    Component.text("クリックで台帳を開く", NamedTextColor.YELLOW)
            ));
            ledgerBtn.setItemMeta(lm);
        }
        inv.setItem(49, ledgerBtn);

        // 51: 遊び方ガイド
        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        if (im != null) {
            im.displayName(Component.text("💡 遊び方ガイド", NamedTextColor.GREEN));
            im.lore(List.of(
                    Component.text("クエストクリックで4秒後に出発！", NamedTextColor.WHITE),
                    Component.text("同クエストが進行中なら途中乱入も可能", NamedTextColor.YELLOW),
                    Component.text("現在フェーズ: " + (gameManager.getCurrentState() == GameState.NIGHT ? "🌙 夜(夜クエ解放)" : "☀ 昼"), NamedTextColor.GRAY)
            ));
            info.setItemMeta(im);
        }
        inv.setItem(51, info);

        player.openInventory(inv);
    }

    private ItemStack createRankUpButton(Player player) {
        var pm = plugin.getPlayerManager();
        PlayerData data = pm.getPlayerData(player.getUniqueId());
        if (data == null) {
            pm.addPlayer(player);
            data = pm.getPlayerData(player.getUniqueId());
        }
        ItemStack item = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if ("A".equals(data.getRank())) {
                meta.displayName(Component.text("🏅 冒険者ランク昇格 (MAX: A級)", NamedTextColor.GOLD));
                meta.lore(List.of(Component.text("最高ランクに到達しています！", NamedTextColor.YELLOW)));
            } else {
                boolean canPromote = data.getContributionPoints() >= data.getTargetPoints();
                meta.displayName(Component.text("🏅 冒険者ランク昇格 (現在: " + data.getRank() + "級)",
                        canPromote ? NamedTextColor.GOLD : NamedTextColor.YELLOW));
                meta.lore(List.of(
                        Component.text("貢献度: " + data.getContributionPoints() + " / 必要 " + data.getTargetPoints() + " pt", NamedTextColor.AQUA),
                        Component.text(canPromote ? "✅ クリックで今すぐランク昇格！" : "❌ ポイントが足りません",
                                canPromote ? NamedTextColor.GREEN : NamedTextColor.RED)
                ));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createQuestIcon(QuestRegistry.QuestData q) {
        Material icon = switch (q.type) {
            case SUBJUGATION -> Material.IRON_SWORD;
            case BOSS -> Material.WITHER_SKELETON_SKULL;
            case DEFENSE -> Material.SHIELD;
            case STEALTH -> Material.SCULK_SENSOR;
            case COLLAPSE_RUN -> Material.MAGMA_BLOCK;
            case MIMIC_HUNT -> Material.CHEST;
            case COOP_SWITCH -> Material.LODESTONE;
            case DARK_MAZE -> Material.CRYING_OBSIDIAN;
            case MEMORY_PUZZLE -> Material.NOTE_BLOCK;
            case GATHER_DELIVERY -> Material.FLOWERING_AZALEA;
            case MINING_RUSH -> Material.IRON_PICKAXE;
            case ESCORT -> Material.EMERALD;
            case SNIPER_TRIAL -> Material.BOW;
            case NIGHT_ALTAR -> Material.BEACON;
            case NIGHT_BOUNTY -> Material.NETHER_STAR;
        };

        boolean occupied = !questManager.hasFreeArenaSlot(q.arenaType);
        ActiveQuest runningHere = questManager.getBoardActiveQuest(q.id);
        String statusLine;
        if (runningHere != null && runningHere.isInProgress()) {
            statusLine = "🟡 進行中（クリックで途中乱入OK！）";
        } else if (runningHere != null) {
            statusLine = "🟢 出発準備中（クリックで合流！）";
        } else if (occupied) {
            statusLine = "🔴 同種アリーナ全ウィング満員";
        } else {
            statusLine = "🟢 受注可能（クリックで出発）";
        }

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("ランク: " + q.rank + "級  |  種別: " + q.type.getDisplayName(), NamedTextColor.YELLOW));
        lore.add(Component.text("舞台: " + q.arenaType.getDisplayName(), NamedTextColor.AQUA));
        int estPct = gameManager.estimateGaugePercent(q.gaugeReward, 1);
        lore.add(Component.text("報酬: " + q.rewardEmeralds + "E / " + q.rewardPoints + "pt / ゲージ約+" + estPct + "% (同行でUP)", NamedTextColor.GREEN));
        lore.add(Component.text(getGimmickHint(q.type), NamedTextColor.GRAY));
        if (runningHere != null && !runningHere.getParticipants().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (UUID uid : runningHere.getParticipants()) {
                PlayerData pd = plugin.getPlayerManager().getPlayerData(uid);
                Player p = Bukkit.getPlayer(uid);
                names.add(pd != null && pd.getNickname() != null ? pd.getNickname() : (p != null ? p.getName() : "???"));
            }
            lore.add(Component.text("👥 参加中: " + String.join(", ", names), NamedTextColor.LIGHT_PURPLE));
        }
        lore.add(Component.text(statusLine, NamedTextColor.WHITE));

        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("[" + q.id + "] " + q.title, q.nightOnly ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GOLD));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String getGimmickHint(QuestType type) {
        return switch (type) {
            case SUBJUGATION -> "魔物を規定数討伐せよ！未鑑定素材ドロップあり";
            case BOSS -> "固有技を持つ大型ボス戦！魔石・伝説武器の好機";
            case DEFENSE -> "中央クリスタルを45秒間守り抜け！";
            case STEALTH -> "スニーク移動で音を立てずに財宝回収";
            case COLLAPSE_RUN -> "崩れる空中橋を渡り対岸ゴールを目指せ！";
            case MIMIC_HUNT -> "9個の宝箱から3つの本物を引き当てろ";
            case COOP_SWITCH -> "3か所のスイッチを12秒以内に同時起動";
            case DARK_MAZE -> "暗闇の迷宮内で3つの封印を破壊";
            case MEMORY_PUZZLE -> "光った順番通りに4色ブロックを叩け";
            case GATHER_DELIVERY -> "採取して中央エンダーチェストへ納品";
            case MINING_RUSH -> "岩盤塊を掘り進み光る鉱石結晶を発掘せよ！";
            case ESCORT -> "行商人に寄り添いゴールまで護衛せよ！";
            case SNIPER_TRIAL -> "弓で高所の的ブロックを6回射抜け！";
            case NIGHT_ALTAR -> "全プレイヤーに通知される祭壇を25秒チャージ";
            case NIGHT_BOUNTY -> "夜の強敵！撃破で伝説武器の大チャンス";
        };
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (!title.equals(GUI_TITLE)) return;
        event.setCancelled(true);

        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;
        String name = PlainTextComponentSerializer.plainText().serialize(clicked.getItemMeta().displayName());

        if (name.contains("ギルド出撃台帳")) {
            if (plugin.getInvestigationLedger() != null) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
                plugin.getInvestigationLedger().openLedgerGUI(player);
            }
            return;
        }

        if (name.contains("冒険者ランク昇格")) {
            handleRankUpClick(player);
            return;
        }

        if (gameManager.getCurrentState() == GameState.RAID) {
            player.sendMessage(Component.text("⚔ 魔王レイド決戦中はクエストを受注できません！", NamedTextColor.RED));
            return;
        }
        if (gameManager.getCurrentState() == GameState.WAITING && !player.isOp()) {
            player.sendMessage(Component.text("⏳ ゲーム開始までお待ちください。", NamedTextColor.YELLOW));
            return;
        }

        if (!name.startsWith("[")) return;
        int closeIdx = name.indexOf(']');
        if (closeIdx <= 1) return;
        try {
            int qId = Integer.parseInt(name.substring(1, closeIdx));
            QuestRegistry.QuestData qData = QuestRegistry.getQuestById(qId);
            if (qData == null) return;
            player.closeInventory();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            questManager.joinOrStartFromBoard(player, qData);
        } catch (NumberFormatException ignored) {}
    }

    private void handleRankUpClick(Player player) {
        var pm = plugin.getPlayerManager();
        PlayerData data = pm.getPlayerData(player.getUniqueId());
        if (data == null) {
            pm.addPlayer(player);
            data = pm.getPlayerData(player.getUniqueId());
        }
        if ("A".equals(data.getRank())) {
            player.sendMessage(Component.text("すでに最高ランク(A級)です！", NamedTextColor.YELLOW));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        if (data.getContributionPoints() >= data.getTargetPoints()) {
            data.promoteRank();
            if (plugin.getInvestigationLedger() != null) {
                plugin.getInvestigationLedger().recordRankPromote(player.getUniqueId(), data.getRank());
            }
            player.sendMessage(Component.text("🎉 冒険者ランクが【" + data.getRank() + "級】に昇格しました！", NamedTextColor.GOLD));
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            open(player);
        } else {
            player.sendMessage(Component.text("貢献度ポイントが足りません！（現在: " + data.getContributionPoints() + " / 必要: " + data.getTargetPoints() + " pt）", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
    }
}
