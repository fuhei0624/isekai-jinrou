package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.ActiveQuest;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * ギルド出撃台帳（アリバイ履歴GUI）とロビーのリアルタイム出撃状況ホログラムを管理するクラス。
 * 「誰がいつ・誰と・どのクエストに行き、誰が帰還したか」を可視化し、推理人狼の考察材料を提供する。
 */
public class InvestigationLedger implements Listener {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;

    public static final String GUI_TITLE = "📖 ギルド出撃台帳（アリバイ履歴）";

    /** 名前は表示のたびにニックネームを解決する（Supplier）。involved は関係プレイヤー（改ざん書の削除対象判定用）。 */
    private record LedgerEntry(String timeStr, Material icon, NamedTextColor color,
                               java.util.function.Supplier<String> titleSup,
                               java.util.function.Supplier<String> detailSup,
                               Set<UUID> involved) {
        String title() { return titleSup.get(); }
        String detail() { return detailSup.get(); }
    }

    private final Deque<LedgerEntry> entries = new ArrayDeque<>();
    private long matchStartMillis = System.currentTimeMillis();
    private BukkitTask hologramTask;

    public InvestigationLedger(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        startLiveHologramTask();
    }

    public void reset() {
        entries.clear();
        matchStartMillis = System.currentTimeMillis();
        updateLiveHologram();
    }

    public void shutdown() {
        if (hologramTask != null) {
            hologramTask.cancel();
            hologramTask = null;
        }
    }

    /**
     * アリバイ改ざん書: 指定プレイヤーが関わる最新の台帳記録を count 件（既定2件）削除する。
     * @return 実際に削除した件数
     */
    public int eraseLatestEntriesOf(UUID playerUuid, int count) {
        int removed = 0;
        for (Iterator<LedgerEntry> it = entries.iterator(); it.hasNext() && removed < count; ) {
            LedgerEntry e = it.next();
            if (e.involved().contains(playerUuid)) {
                it.remove();
                removed++;
            }
        }
        updateLiveHologram();
        return removed;
    }

    private String formatElapsed() {
        long sec = Math.max(0L, (System.currentTimeMillis() - matchStartMillis) / 1000L);
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }

    private String resolveName(UUID uuid) {
        PlayerData pd = playerManager.getPlayerData(uuid);
        if (pd != null && pd.getNickname() != null && !pd.getNickname().isBlank()) return pd.getNickname();
        Player p = Bukkit.getPlayer(uuid);
        return p != null ? p.getName() : "不明";
    }

    private String joinNames(List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "なし";
        List<String> names = new ArrayList<>();
        for (UUID id : uuids) names.add(resolveName(id));
        return String.join(", ", names);
    }

    private void addEntry(Material icon, NamedTextColor color,
                          java.util.function.Supplier<String> title,
                          java.util.function.Supplier<String> detail,
                          Collection<UUID> involved) {
        Set<UUID> inv = new HashSet<>();
        if (involved != null) inv.addAll(involved);
        entries.addFirst(new LedgerEntry(formatElapsed(), icon, color, title, detail, inv));
        while (entries.size() > 40) entries.removeLast();
    }

    public void recordQuestDepart(String questTitle, List<UUID> participantUuids) {
        List<UUID> members = new ArrayList<>(participantUuids);
        addEntry(Material.COMPASS, NamedTextColor.AQUA,
                () -> "▶ 出発: " + questTitle,
                () -> "メンバー: " + joinNames(members), members);
    }

    public void recordQuestLateJoin(String questTitle, UUID playerUuid) {
        addEntry(Material.ENDER_PEARL, NamedTextColor.LIGHT_PURPLE,
                () -> "⚡ 乱入: " + resolveName(playerUuid),
                () -> "合流先: " + questTitle, List.of(playerUuid));
    }

    public void recordQuestEarlyReturn(String questTitle, UUID playerUuid) {
        addEntry(Material.FEATHER, NamedTextColor.YELLOW,
                () -> "↩ 途中離脱: " + resolveName(playerUuid),
                () -> "離脱元: " + questTitle, List.of(playerUuid));
    }

    public void recordQuestComplete(String questTitle, List<UUID> survivorUuids) {
        List<UUID> members = new ArrayList<>(survivorUuids);
        addEntry(Material.EMERALD, NamedTextColor.GREEN,
                () -> "✅ 達成: " + questTitle,
                () -> "生還者: " + joinNames(members), members);
    }

    public void recordQuestFail(String questTitle, String reason) {
        addEntry(Material.BARRIER, NamedTextColor.RED,
                () -> "❌ 失敗: " + questTitle,
                () -> "理由: " + reason, List.of());
    }

    public void recordRankPromote(UUID playerUuid, String newRank) {
        addEntry(Material.GOLD_INGOT, NamedTextColor.GOLD,
                () -> "🏅 昇格: " + resolveName(playerUuid),
                () -> "新ランク: 【" + newRank + "級】", List.of(playerUuid));
    }

    public void openLedgerGUI(Player player) {
        player.closeInventory();
        List<Component> pages = new ArrayList<>();

        // 1ページ目：現在出撃中のパーティ＆推理ガイド
        Component p1 = Component.text("📖 ギルド出撃台帳\n", NamedTextColor.DARK_BLUE, TextDecoration.BOLD)
                .append(Component.text("━━━━━━━━━━━━\n", NamedTextColor.DARK_GRAY));

        List<ActiveQuest> running = plugin.getQuestManager() != null
                ? plugin.getQuestManager().getRunningQuests()
                : Collections.emptyList();
        p1 = p1.append(Component.text("【現在出撃中】\n", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        if (running.isEmpty()) {
            p1 = p1.append(Component.text("出撃中のパーティなし\n\n", NamedTextColor.DARK_GRAY));
        } else {
            int shown = 0;
            for (ActiveQuest aq : running) {
                if (shown >= 3) break;
                p1 = p1.append(Component.text("▶ " + aq.getQuestName() + "\n", NamedTextColor.DARK_BLUE))
                        .append(Component.text("  " + joinNames(aq.getParticipants()) + "\n", NamedTextColor.BLACK));
                shown++;
            }
            p1 = p1.append(Component.text("\n"));
        }

        p1 = p1.append(Component.text("【記録件数】 " + entries.size() + "件\n", NamedTextColor.DARK_GREEN, TextDecoration.BOLD))
                .append(Component.text("次のページから新しい順\nにアリバイ履歴を確認！\n\n", NamedTextColor.BLACK))
                .append(Component.text("🔍 推理のコツ:\n", NamedTextColor.DARK_RED, TextDecoration.BOLD))
                .append(Component.text("出発人数と生還者数の\n違いや途中離脱に注目！", NamedTextColor.DARK_GRAY));
        pages.add(p1);

        // 2ページ目以降：1ページ3件ずつ見やすく表示
        if (entries.isEmpty()) {
            pages.add(Component.text("【アリバイ履歴】\n\n", NamedTextColor.DARK_BLUE, TextDecoration.BOLD)
                    .append(Component.text("まだ記録はありません。\nクエスト出発・離脱・達成\n・昇格が自動で記録されます。", NamedTextColor.DARK_GRAY)));
        } else {
            List<LedgerEntry> list = new ArrayList<>(entries);
            int perPage = 3;
            int totalHistoryPages = (int) Math.ceil(list.size() / (double) perPage);
            for (int i = 0; i < list.size(); i += perPage) {
                int pageNum = (i / perPage) + 1;
                Component page = Component.text("アリバイ履歴 (" + pageNum + "/" + totalHistoryPages + ")\n",
                                NamedTextColor.DARK_BLUE, TextDecoration.BOLD)
                        .append(Component.text("━━━━━━━━━━━━\n", NamedTextColor.DARK_GRAY));
                int end = Math.min(i + perPage, list.size());
                for (int j = i; j < end; j++) {
                    LedgerEntry e = list.get(j);
                    NamedTextColor ink = toBookInkColor(e.color());
                    page = page.append(Component.text("[" + e.timeStr() + "] ", NamedTextColor.DARK_GRAY))
                            .append(Component.text(e.title() + "\n", ink, TextDecoration.BOLD))
                            .append(Component.text(" ↳ " + e.detail() + "\n\n", NamedTextColor.BLACK));
                }
                pages.add(page);
            }
        }

        Book book = Book.book(
                Component.text("ギルド出撃台帳"),
                Component.text("冒険者ギルド"),
                pages
        );
        player.openBook(book);
    }

    private NamedTextColor toBookInkColor(NamedTextColor c) {
        if (c == NamedTextColor.AQUA) return NamedTextColor.DARK_BLUE;
        if (c == NamedTextColor.GREEN) return NamedTextColor.DARK_GREEN;
        if (c == NamedTextColor.YELLOW || c == NamedTextColor.GOLD) return NamedTextColor.GOLD;
        if (c == NamedTextColor.LIGHT_PURPLE) return NamedTextColor.DARK_PURPLE;
        if (c == NamedTextColor.RED) return NamedTextColor.DARK_RED;
        return NamedTextColor.BLACK;
    }

    @EventHandler
    public void onLedgerClick(InventoryClickEvent event) {
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        if (title.equals(GUI_TITLE)) {
            event.setCancelled(true);
        }
    }

    private void startLiveHologramTask() {
        hologramTask = new BukkitRunnable() {
            @Override
            public void run() {
                updateLiveHologram();
            }
        }.runTaskTimer(plugin, 40L, 40L);
    }

    private void updateLiveHologram() {
        if (plugin.getArenaBuilder() == null) return;
        TextDisplay td = plugin.getArenaBuilder().getLiveStatusHologram();
        if (td == null || !td.isValid()) return;

        StringBuilder sb = new StringBuilder();
        sb.append("§b📡 ギルド出撃状況（リアルタイム）\n");

        List<ActiveQuest> running = plugin.getQuestManager() != null
                ? plugin.getQuestManager().getRunningQuests()
                : Collections.emptyList();

        if (running.isEmpty()) {
            sb.append("§7現在、出撃中のパーティはありません\n");
        } else {
            int shown = 0;
            for (ActiveQuest aq : running) {
                if (shown >= 3) break;
                sb.append("§e▶ ").append(aq.getQuestName())
                        .append(" §f(").append(joinNames(aq.getParticipants())).append(")\n");
                shown++;
            }
        }

        sb.append("§8──────────────\n");
        sb.append("§6📖 直近のアリバイ記録:\n");
        if (entries.isEmpty()) {
            sb.append("§7(まだ記録はありません)");
        } else {
            int count = 0;
            for (LedgerEntry e : entries) {
                if (count >= 3) break;
                sb.append("§f[").append(e.timeStr()).append("] ").append(e.title()).append("\n");
                count++;
            }
        }
        td.text(Component.text(sb.toString().trim()));
    }
}
