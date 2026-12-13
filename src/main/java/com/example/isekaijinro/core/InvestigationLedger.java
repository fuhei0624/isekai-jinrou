package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.ActiveQuest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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

    private record LedgerEntry(String timeStr, Material icon, NamedTextColor color, String title, String detail) {}

    private final Deque<LedgerEntry> entries = new ArrayDeque<>();
    private final Map<UUID, Long> alibiMaskUntil = new HashMap<>();
    private long matchStartMillis = System.currentTimeMillis();
    private BukkitTask hologramTask;

    public InvestigationLedger(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        startLiveHologramTask();
    }

    public void reset() {
        entries.clear();
        alibiMaskUntil.clear();
        matchStartMillis = System.currentTimeMillis();
        updateLiveHologram();
    }

    public void shutdown() {
        if (hologramTask != null) {
            hologramTask.cancel();
            hologramTask = null;
        }
    }

    public void activateAlibiMask(UUID playerUuid, long durationMs) {
        alibiMaskUntil.put(playerUuid, System.currentTimeMillis() + durationMs);
    }

    private String formatElapsed() {
        long sec = Math.max(0L, (System.currentTimeMillis() - matchStartMillis) / 1000L);
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }

    private String resolveName(UUID uuid) {
        if (alibiMaskUntil.getOrDefault(uuid, 0L) > System.currentTimeMillis()) {
            return "？？？（不明）";
        }
        PlayerData pd = playerManager.getPlayerData(uuid);
        if (pd != null && pd.getNickname() != null) return pd.getNickname();
        Player p = Bukkit.getPlayer(uuid);
        return p != null ? p.getName() : "不明";
    }

    private String joinNames(List<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) return "なし";
        List<String> names = new ArrayList<>();
        for (UUID id : uuids) names.add(resolveName(id));
        return String.join(", ", names);
    }

    private void addEntry(Material icon, NamedTextColor color, String title, String detail) {
        entries.addFirst(new LedgerEntry(formatElapsed(), icon, color, title, detail));
        while (entries.size() > 20) entries.removeLast();
    }

    public void recordQuestDepart(String questTitle, List<UUID> participantUuids) {
        addEntry(Material.COMPASS, NamedTextColor.AQUA,
                "▶ 出発: " + questTitle,
                "メンバー: " + joinNames(participantUuids));
    }

    public void recordQuestLateJoin(String questTitle, UUID playerUuid) {
        addEntry(Material.ENDER_PEARL, NamedTextColor.LIGHT_PURPLE,
                "⚡ 乱入: " + resolveName(playerUuid),
                "合流先: " + questTitle);
    }

    public void recordQuestEarlyReturn(String questTitle, UUID playerUuid) {
        addEntry(Material.FEATHER, NamedTextColor.YELLOW,
                "↩ 途中離脱: " + resolveName(playerUuid),
                "離脱元: " + questTitle);
    }

    public void recordQuestComplete(String questTitle, List<UUID> survivorUuids) {
        addEntry(Material.EMERALD, NamedTextColor.GREEN,
                "✅ 達成: " + questTitle,
                "生還者: " + joinNames(survivorUuids));
    }

    public void recordQuestFail(String questTitle, String reason) {
        addEntry(Material.BARRIER, NamedTextColor.RED,
                "❌ 失敗: " + questTitle,
                "理由: " + reason);
    }

    public void recordRankPromote(UUID playerUuid, String newRank) {
        addEntry(Material.GOLD_INGOT, NamedTextColor.GOLD,
                "🏅 昇格: " + resolveName(playerUuid),
                "新ランク: 【" + newRank + "級】");
    }

    public void recordFakeReturn(UUID playerUuid) {
        String fakeName = resolveName(playerUuid);
        addEntry(Material.EMERALD, NamedTextColor.GREEN,
                "✅ 帰還記録: " + fakeName,
                "ロビー付近に単独帰還した記録（※工作の可能性）");
    }

    public void openLedgerGUI(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_TITLE));

        if (entries.isEmpty()) {
            ItemStack empty = new ItemStack(Material.PAPER);
            ItemMeta meta = empty.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text("記録はまだありません", NamedTextColor.GRAY));
                meta.lore(List.of(Component.text("クエスト出発・途中離脱・達成・昇格がここに記録されます", NamedTextColor.DARK_GRAY)));
                empty.setItemMeta(meta);
            }
            inv.setItem(13, empty);
        } else {
            int slot = 0;
            for (LedgerEntry e : entries) {
                if (slot >= 18) break;
                ItemStack item = new ItemStack(e.icon());
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(Component.text("[" + e.timeStr() + "] " + e.title(), e.color()));
                    meta.lore(List.of(Component.text(e.detail(), NamedTextColor.GRAY)));
                    item.setItemMeta(meta);
                }
                inv.setItem(slot++, item);
            }
        }

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta im = info.getItemMeta();
        if (im != null) {
            im.displayName(Component.text("🔍 推理のヒント", NamedTextColor.AQUA));
            im.lore(List.of(
                    Component.text("・出発人数と達成時の生還者数を比較しよう！", NamedTextColor.WHITE),
                    Component.text("・途中離脱や無断単独行動は怪しいサインかも？", NamedTextColor.YELLOW),
                    Component.text("・遺体樽の現場痕跡(ランク/武器)と照合しよう！", NamedTextColor.GREEN)
            ));
            info.setItemMeta(im);
        }
        inv.setItem(22, info);
        player.openInventory(inv);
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
