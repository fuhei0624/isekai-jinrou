package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.*;

/**
 * サイドバー＆タブ名表示管理（大人数対応：プレイヤーごとにScoreboardを再利用し変化時のみ更新）。
 */
public class ScoreboardManager {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private final Map<UUID, Scoreboard> playerBoards = new HashMap<>();
    private final Map<UUID, List<String>> lastLines = new HashMap<>();
    private final Map<UUID, String> lastTabNames = new HashMap<>();

    public ScoreboardManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        startUpdateTask();
    }

    private void startUpdateTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                playerBoards.keySet().removeIf(uid -> Bukkit.getPlayer(uid) == null);
                lastLines.keySet().removeIf(uid -> Bukkit.getPlayer(uid) == null);
                lastTabNames.keySet().removeIf(uid -> Bukkit.getPlayer(uid) == null);
                for (Player player : Bukkit.getOnlinePlayers()) {
                    updateScoreboard(player);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void updateScoreboard(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        String displayName = data.getNickname() != null ? data.getNickname() : player.getName();
        if (!displayName.equals(lastTabNames.get(player.getUniqueId()))) {
            lastTabNames.put(player.getUniqueId(), displayName);
            player.playerListName(Component.text(displayName));
        }

        GameManager gm = plugin.getGameManager();
        GameState state = gm.getCurrentState();
        String phaseStr = switch (state) {
            case WAITING -> "⏳ 待機中";
            case DAY     -> "☀ 第" + gm.getCurrentDay() + "日 昼";
            case NIGHT   -> "🌙 第" + gm.getCurrentDay() + "日 夜";
            case RAID    -> "☠ 魔王レイド戦";
        };

        String roleStr;
        if (state == GameState.WAITING) {
            roleStr = data.isSpectatorPreferred() ? "👁 観戦予約" : "未決定";
        } else if (!data.isParticipating() || !data.isAlive()) {
            roleStr = "👁 観戦中";
        } else {
            roleStr = data.getRole().getDisplayName();
        }

        int aliveCount = 0;
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            if (d.isAlive()) aliveCount++;
        }

        int current = data.getContributionPoints();
        int target = data.getTargetPoints();
        String pointStr;
        if (data.getRank().equals("A")) {
            pointStr = "⭐ 貢献度: " + current + " pt (MAX)";
        } else if (current >= target) {
            pointStr = "§e⭐ 貢献度: " + current + "/" + target + " (昇格可)";
        } else {
            pointStr = "⭐ 貢献度: " + current + "/" + target + " pt";
        }

        List<String> lines = List.of(
                "📅 状態: " + phaseStr,
                "🎭 役職: " + roleStr,
                " ",
                "💰 所持金: " + data.getEmeralds() + " E",
                "🏅 ランク: " + data.getRank(),
                pointStr,
                "  ",
                "📈 魔王ゲージ: " + gm.getGuildGaugePercent() + "%",
                "👥 生存者: " + aliveCount + "人"
        );

        UUID uid = player.getUniqueId();
        List<String> prev = lastLines.get(uid);
        Scoreboard board = playerBoards.get(uid);
        if (board != null && lines.equals(prev)) {
            if (player.getScoreboard() != board) {
                player.setScoreboard(board);
            }
            return;
        }

        if (board == null) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective obj = board.registerNewObjective("isekai_status", "dummy",
                    Component.text("⚔ 異世界冒険者×人狼 ⚔", NamedTextColor.AQUA));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            playerBoards.put(uid, board);
        }

        Objective obj = board.getObjective("isekai_status");
        if (obj == null) {
            obj = board.registerNewObjective("isekai_status", "dummy",
                    Component.text("⚔ 異世界冒険者×人狼 ⚔", NamedTextColor.AQUA));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        }

        for (String entry : new ArrayList<>(board.getEntries())) {
            board.resetScores(entry);
        }
        int score = lines.size() - 1;
        for (String line : lines) {
            obj.getScore(line).setScore(score--);
        }

        lastLines.put(uid, lines);
        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }
    }
}
