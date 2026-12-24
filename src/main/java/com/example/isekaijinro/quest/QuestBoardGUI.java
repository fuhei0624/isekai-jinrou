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
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 54枠の「ギルドクエスト掲示板GUI」。
 * 21枠×複数ページ対応・各クエストの最大定員表示・重複受注防止・ランク昇格・出撃台帳を1画面に統合する。
 */
public class QuestBoardGUI implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final QuestManager questManager;
    private final NamespacedKey questIdKey;

    public static final String GUI_TITLE = "📜 ギルドクエスト掲示板";
    private final List<QuestRegistry.QuestData> currentBoardQuests = new ArrayList<>();
    private final Map<UUID, Integer> playerPage = new HashMap<>();

    private static final int[] BOARD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    public QuestBoardGUI(IsekaiJinroPlugin plugin, GameManager gameManager, QuestManager questManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.questManager = questManager;
        this.questIdKey = new NamespacedKey(plugin, "board_quest_id");
        refreshBoardQuests("E", false);
    }

    private int getActivePlayerCount() {
        var pm = plugin.getPlayerManager();
        if (pm == null) {
            return Math.max(1, Bukkit.getOnlinePlayers().size());
        }
        GameState state = gameManager != null ? gameManager.getCurrentState() : GameState.WAITING;
        if (state == GameState.DAY || state == GameState.NIGHT) {
            int alive = 0;
            for (PlayerData d : pm.getParticipatingPlayers()) {
                if (d.isAlive()) alive++;
            }
            if (alive > 0) return alive;
        }
        return Math.max(1, pm.countEligiblePlayers());
    }

    public void refreshBoardQuests(String dailyRank, boolean isNight) {
        currentBoardQuests.clear();
        int players = getActivePlayerCount();
        int baseDayLimit = Math.max(4, Math.min(16, 3 + (int) Math.ceil(players / 2.0)));
        int dayLimit = baseDayLimit;

        if (isNight) {
            List<QuestRegistry.QuestData> nightPool = new ArrayList<>(QuestRegistry.getNightQuests());
            Collections.shuffle(nightPool);
            int nightLimit = Math.max(2, Math.min(nightPool.size(), 1 + (int) Math.ceil(players / 4.0)));
            List<QuestRegistry.QuestData> pickedNight = new ArrayList<>(nightPool.subList(0, nightLimit));
            pickedNight.sort(Comparator.comparingInt((QuestRegistry.QuestData q) -> rankOrder(q.rank)).thenComparingInt(q -> q.id));
            currentBoardQuests.addAll(pickedNight);
            dayLimit = Math.max(3, baseDayLimit - (nightLimit / 2));
        }

        List<QuestRegistry.QuestData> dayPool = new ArrayList<>(QuestRegistry.getDayQuestsForRank(dailyRank));
        Collections.shuffle(dayPool);

        List<QuestRegistry.QuestData> pickedDay = new ArrayList<>();
        Set<QuestType> seenTypes = new HashSet<>();

        // 初心者・E級転落者向けにE/D級クエストを最低1枠確保
        for (QuestRegistry.QuestData q : dayPool) {
            if ("E".equals(q.rank) || "D".equals(q.rank)) {
                pickedDay.add(q);
                seenTypes.add(q.type);
                break;
            }
        }

        // ギミック種類が偏らないよう、異なるQuestTypeを優先してランダム選出
        for (QuestRegistry.QuestData q : dayPool) {
            if (pickedDay.size() >= dayLimit) break;
            if (!pickedDay.contains(q) && seenTypes.add(q.type)) {
                pickedDay.add(q);
            }
        }
        for (QuestRegistry.QuestData q : dayPool) {
            if (pickedDay.size() >= dayLimit) break;
            if (!pickedDay.contains(q)) {
                pickedDay.add(q);
            }
        }
        pickedDay.sort(Comparator.comparingInt((QuestRegistry.QuestData q) -> rankOrder(q.rank)).thenComparingInt(q -> q.id));
        currentBoardQuests.addAll(pickedDay);
    }

    /**
     * 同日の昼→夜切替時に、その日の昼クエスト（クリア済み含む）を保ったまま夜限定クエストだけを追加する。
     */
    public void appendNightQuests() {
        int players = getActivePlayerCount();
        List<QuestRegistry.QuestData> nightPool = new ArrayList<>(QuestRegistry.getNightQuests());
        Collections.shuffle(nightPool);
        int nightLimit = Math.max(2, Math.min(nightPool.size(), 1 + (int) Math.ceil(players / 4.0)));
        List<QuestRegistry.QuestData> toAdd = new ArrayList<>();
        for (QuestRegistry.QuestData nq : nightPool) {
            if (toAdd.size() >= nightLimit) break;
            boolean already = false;
            for (QuestRegistry.QuestData existing : currentBoardQuests) {
                if (existing.id == nq.id) { already = true; break; }
            }
            if (!already) toAdd.add(nq);
        }
        toAdd.sort(Comparator.comparingInt((QuestRegistry.QuestData q) -> rankOrder(q.rank)).thenComparingInt(q -> q.id));
        currentBoardQuests.addAll(0, toAdd);
    }

    /**
     * 完了したクエストの枠を、30秒後に1件だけ新しいランダムクエストへ差し替える。
     */
    public QuestRegistry.QuestData replenishClearedQuest(int clearedQuestId, String dailyRank, boolean isNight) {
        int replaceIdx = -1;
        Set<Integer> onBoardIds = new HashSet<>();
        for (int i = 0; i < currentBoardQuests.size(); i++) {
            int id = currentBoardQuests.get(i).id;
            onBoardIds.add(id);
            if (id == clearedQuestId) replaceIdx = i;
        }

        List<QuestRegistry.QuestData> pool = new ArrayList<>(QuestRegistry.getDayQuestsForRank(dailyRank));
        if (isNight) {
            pool.addAll(QuestRegistry.getNightQuests());
        }
        Collections.shuffle(pool);

        QuestRegistry.QuestData picked = null;
        for (QuestRegistry.QuestData q : pool) {
            if (!onBoardIds.contains(q.id) && !questManager.isQuestCompletedToday(q.id)) {
                picked = q;
                break;
            }
        }
        if (picked == null) {
            for (QuestRegistry.QuestData q : pool) {
                if (!onBoardIds.contains(q.id)) {
                    picked = q;
                    break;
                }
            }
        }
        if (picked == null && !pool.isEmpty()) {
            picked = pool.get(0);
        }
        if (picked == null) return null;

        if (replaceIdx >= 0) {
            currentBoardQuests.set(replaceIdx, picked);
        } else {
            currentBoardQuests.add(picked);
        }
        return picked;
    }

    private int rankOrder(String r) {
        return switch (r) {
            case "E" -> 1;
            case "D" -> 2;
            case "C" -> 3;
            case "B" -> 4;
            case "A" -> 5;
            default -> 6;
        };
    }

    public void open(Player player) {
        open(player, 0);
    }

    public void open(Player player, int page) {
        boolean isWaiting = gameManager.getCurrentState() == GameState.WAITING;
        List<QuestRegistry.QuestData> displayQuests;
        if (isWaiting) {
            displayQuests = new ArrayList<>(QuestRegistry.getAllQuests());
            displayQuests.sort(Comparator
                    .comparing((QuestRegistry.QuestData q) -> q.nightOnly)
                    .thenComparingInt(q -> rankOrder(q.rank))
                    .thenComparingInt(q -> q.id));
        } else {
            if (currentBoardQuests.isEmpty()) {
                refreshBoardQuests(gameManager.getDailyRank(), gameManager.getCurrentState() == GameState.NIGHT);
            }
            displayQuests = currentBoardQuests;
        }

        int perPage = BOARD_SLOTS.length;
        int maxPage = Math.max(0, (displayQuests.size() - 1) / perPage);
        int safePage = Math.max(0, Math.min(page, maxPage));
        playerPage.put(player.getUniqueId(), safePage);

        Inventory inv = Bukkit.createInventory(null, 54, Component.text(GUI_TITLE));
        boolean isRaid = gameManager.getCurrentState() == GameState.RAID;
        boolean isInvasion = !isRaid && !isWaiting && plugin.getWorldInvasionManager() != null && plugin.getWorldInvasionManager().isActive();

        if (isRaid) {
            ItemStack frame = createNavButton(Material.RED_STAINED_GLASS_PANE, NamedTextColor.DARK_RED, " ", "魔王レイド決戦中");
            for (int slot : new int[]{12, 13, 14, 21, 23, 30, 31, 32}) {
                inv.setItem(slot, frame);
            }
            ItemStack raidBtn = new ItemStack(Material.NETHER_STAR);
            ItemMeta rm = raidBtn.getItemMeta();
            if (rm != null) {
                rm.displayName(Component.text("⚔ 魔王レイド決戦場へワープ！", NamedTextColor.DARK_RED));
                rm.lore(List.of(
                        Component.text("ギルド討伐ゲージが100%に到達し、魔王が降臨しました！", NamedTextColor.GOLD),
                        Component.text("クリックで魔王の玉座（最終決戦場）へ即移動します", NamedTextColor.YELLOW)
                ));
                raidBtn.setItemMeta(rm);
            }
            inv.setItem(22, raidBtn);
        } else if (isInvasion) {
            ItemStack frame = createNavButton(Material.ORANGE_STAINED_GLASS_PANE, NamedTextColor.GOLD, " ", "突発襲撃イベント発生中");
            for (int slot : new int[]{12, 13, 14, 21, 23, 30, 31, 32}) {
                inv.setItem(slot, frame);
            }
            ItemStack invBtn = new ItemStack(Material.IRON_AXE);
            ItemMeta ivm = invBtn.getItemMeta();
            if (ivm != null) {
                ivm.displayName(Component.text("🚨 盗賊団襲撃イベントへ迎撃参戦！", NamedTextColor.GOLD));
                ivm.lore(List.of(
                        Component.text("突発襲撃イベント発生中！（撃退するまで他クエスト停止）", NamedTextColor.RED),
                        Component.text("クリックで襲撃現場へワープして迎撃に参戦します！", NamedTextColor.YELLOW),
                        Component.text("撃退報酬: +3000E / +120pt / 魔石×1 / 銀の秘宝", NamedTextColor.GREEN)
                ));
                invBtn.setItemMeta(ivm);
            }
            inv.setItem(22, invBtn);
        } else {
            int start = safePage * perPage;
            int end = Math.min(start + perPage, displayQuests.size());

            for (int i = start; i < end; i++) {
                QuestRegistry.QuestData q = displayQuests.get(i);
                inv.setItem(BOARD_SLOTS[i - start], createQuestIcon(q));
            }

            if (safePage > 0) {
                inv.setItem(45, createNavButton(Material.ARROW, NamedTextColor.YELLOW, "◀ 前のページ",
                        "ページ " + safePage + " へ戻る"));
            }
        }

        inv.setItem(47, createRankUpButton(player));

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

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        if (im != null) {
            im.displayName(Component.text("💡 遊び方ガイド", NamedTextColor.GREEN));
            String phaseText = isInvasion
                    ? "🚨 突発襲撃発生中！"
                    : switch (gameManager.getCurrentState()) {
                case NIGHT -> "🌙 夜(夜クエ解放)";
                case RAID -> "⚔ 魔王レイド決戦中！";
                case WAITING -> "🧪 待機中（全" + displayQuests.size() + "種クエスト練習モード）";
                default -> "☀ 昼";
            };
            long cdSec = isWaiting ? 0L : questManager.getRemainingQuestCooldownSeconds(player.getUniqueId());
            List<Component> guideLore = new ArrayList<>(List.of(
                    Component.text(isWaiting
                            ? "クリックで練習クエストへ出発！（練習装備を自動貸与・報酬なし）"
                            : "クエストクリックで8秒後に出発！(同時受注は1つまで)", NamedTextColor.WHITE),
                    Component.text(isWaiting
                            ? "右下の矢印で全" + displayQuests.size() + "種切替・中断はメニュー右クリック！"
                            : "完了したクエストは次の日まで再受注不可・終了後15秒クールダウン", NamedTextColor.YELLOW),
                    Component.text(isWaiting
                            ? "全" + displayQuests.size() + "種（全ギミック＆夜クエスト含む）を自由に練習可能！"
                            : "掲示中: " + displayQuests.size() + "件（1日単位で更新・人数に合わせて自動調整）", NamedTextColor.AQUA),
                    Component.text("現在フェーズ: " + phaseText
                            + "  |  表示: " + (safePage + 1) + "/" + (maxPage + 1) + "頁", NamedTextColor.GRAY)
            ));
            if (gameManager.isDayDiscussionActive()) {
                guideLore.add(Component.text("💬 朝の話し合いタイム中（あと " + gameManager.getRemainingDayDiscussionSeconds() + "秒で受注解禁）", NamedTextColor.GOLD));
            }
            if (cdSec > 0) {
                guideLore.add(Component.text("⏳ 次のクエストまであと " + cdSec + "秒", NamedTextColor.RED));
            }
            im.lore(guideLore);
            info.setItemMeta(im);
        }
        inv.setItem(51, info);

        if (!isRaid && !isInvasion && safePage < maxPage) {
            inv.setItem(53, createNavButton(Material.ARROW, NamedTextColor.YELLOW, "次のページ ▶",
                    "ページ " + (safePage + 2) + " を見る"));
        }

        player.openInventory(inv);
    }

    private ItemStack createNavButton(Material mat, NamedTextColor color, String title, String hint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(title, color));
            meta.lore(List.of(Component.text(hint, NamedTextColor.GRAY)));
            item.setItemMeta(meta);
        }
        return item;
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
        boolean completedToday = gameManager.getCurrentState() != GameState.WAITING
                && questManager.isQuestCompletedToday(q.id);
        if (completedToday) {
            ItemStack doneItem = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta dm = doneItem.getItemMeta();
            if (dm != null) {
                dm.displayName(Component.text("✅ [クリア済み・補充待ち] " + q.title, NamedTextColor.DARK_GRAY));
                dm.lore(List.of(
                        Component.text("ランク: " + q.rank + "級  |  種別: " + q.type.getDisplayName(), NamedTextColor.DARK_GRAY),
                        Component.text("このクエストはすでに達成されました。", NamedTextColor.GRAY),
                        Component.text("完了から30秒後に新しいクエストが1件補充されます。", NamedTextColor.AQUA)
                ));
                dm.getPersistentDataContainer().set(questIdKey, PersistentDataType.INTEGER, q.id);
                doneItem.setItemMeta(dm);
            }
            return doneItem;
        }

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
            case PARKOUR_RELIC -> Material.FEATHER;
            case CRYSTAL_SHATTER -> Material.AMETHYST_SHARD;
            case WAVE_SURVIVAL -> Material.TRIDENT;
            case SOUL_RITUAL -> Material.SOUL_LANTERN;
            case SPEED_RINGS -> Material.SUGAR;
            case BOSS_RUSH -> Material.DRAGON_HEAD;
            case NIGHT_ALTAR -> Material.BEACON;
            case NIGHT_BOUNTY -> Material.NETHER_STAR;
        };

        boolean occupied = !questManager.hasFreeArenaSlot(q.arenaType);
        ActiveQuest runningHere = questManager.getBoardActiveQuest(q.id);
        int currentCount = runningHere != null ? runningHere.getParticipants().size() : 0;
        boolean full = runningHere != null && runningHere.isFull();

        String statusLine;
        if (full) {
            statusLine = "🔴 定員満員（" + currentCount + " / " + q.maxPlayers + "人）";
        } else if (runningHere != null && runningHere.isInProgress()) {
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
        lore.add(Component.text("舞台: " + q.arenaType.getDisplayName() + "  |  定員: " + currentCount + " / " + q.maxPlayers + "人", NamedTextColor.AQUA));
        if (gameManager.getCurrentState() == GameState.WAITING) {
            lore.add(Component.text("🧪 待機中クエスト練習（報酬なし・練習装備を自動貸与）", NamedTextColor.LIGHT_PURPLE));
        } else {
            double estPct = gameManager.estimateGaugePercentExact(q.rewardPoints, 1);
            String estStr = estPct >= 10.0
                    ? ("+" + Math.round(estPct) + "%")
                    : String.format(java.util.Locale.ROOT, "+%.1f%%", estPct);
            lore.add(Component.text("報酬: " + q.rewardEmeralds + "E / " + q.rewardPoints + "pt / ゲージ約" + estStr + "/人", NamedTextColor.GREEN));
        }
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
            meta.displayName(Component.text(q.title, q.nightOnly ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.GOLD));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(questIdKey, PersistentDataType.INTEGER, q.id);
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
            case SNIPER_TRIAL -> "弓で高所の的ブロックを規定回数射抜け！";
            case PARKOUR_RELIC -> "空中遺跡の足場を駆け上がり聖遺物を回収！";
            case CRYSTAL_SHATTER -> "浮遊する呪いの魔晶石を全て破壊せよ！";
            case WAVE_SURVIVAL -> "3段階の魔物ウェーブを全て迎え撃て！";
            case SOUL_RITUAL -> "青く灯るソウルランタンを集め亡霊を鎮めよ";
            case SPEED_RINGS -> "俊足状態で時間内に光るチェックポイントを走破！";
            case BOSS_RUSH -> "連続出現する強敵ボスを次々討伐せよ！";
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

        if (name.contains("前のページ")) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.1f);
            open(player, playerPage.getOrDefault(player.getUniqueId(), 0) - 1);
            return;
        }
        if (name.contains("次のページ")) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.1f);
            open(player, playerPage.getOrDefault(player.getUniqueId(), 0) + 1);
            return;
        }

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

        if (name.contains("魔王レイド決戦場")) {
            player.closeInventory();
            if (plugin.getDemonLordRaidManager() != null) {
                plugin.getDemonLordRaidManager().teleportToRaid(player);
            }
            return;
        }

        if (name.contains("盗賊団襲撃イベント")) {
            player.closeInventory();
            if (plugin.getWorldInvasionManager() != null) {
                plugin.getWorldInvasionManager().joinInvasion(player);
            }
            return;
        }

        if (gameManager.getCurrentState() == GameState.RAID) {
            player.sendMessage(Component.text("⚔ 魔王レイド決戦中はクエストを受注できません！", NamedTextColor.RED));
            return;
        }
        if (plugin.getWorldInvasionManager() != null && plugin.getWorldInvasionManager().isActive()) {
            player.sendMessage(Component.text("🚨 突発襲撃イベント発生中は他のクエストを受注できません！中央のボタンから迎撃に参戦してください！", NamedTextColor.RED));
            return;
        }

        Integer qId = clicked.getItemMeta().getPersistentDataContainer().get(questIdKey, PersistentDataType.INTEGER);
        if (qId == null) return;
        QuestRegistry.QuestData qData = QuestRegistry.getQuestById(qId);
        if (qData == null) return;
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
        questManager.joinOrStartFromBoard(player, qData);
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
            open(player, playerPage.getOrDefault(player.getUniqueId(), 0));
        } else {
            player.sendMessage(Component.text("貢献度ポイントが足りません！（現在: " + data.getContributionPoints() + " / 必要: " + data.getTargetPoints() + " pt）", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        }
    }
}
