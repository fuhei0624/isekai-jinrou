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

public class ScoreboardManager {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;

    public ScoreboardManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        startUpdateTask();
    }

    private void startUpdateTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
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
        player.playerListName(Component.text(displayName));

        org.bukkit.scoreboard.ScoreboardManager manager = Bukkit.getScoreboardManager();
        Scoreboard board = manager.getNewScoreboard();

        Objective obj = board.registerNewObjective("isekai_status", "dummy", Component.text("【ギルドカード】", NamedTextColor.AQUA));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        int current = data.getContributionPoints();
        int target = data.getTargetPoints();
        String pointStr;

        if (data.getRank().equals("A")) {
            pointStr = "⭐ 貢献度: " + current + " pt (MAX)";
        } else if (current >= target) {
            pointStr = "§e⭐ 貢献度: " + current + " / " + target + " pt (昇格可)";
        } else {
            pointStr = "⭐ 貢献度: " + current + " / " + target + " pt";
        }

        obj.getScore(" ").setScore(5);
        obj.getScore("💰 所持金: " + data.getEmeralds() + " E").setScore(4);
        obj.getScore("  ").setScore(3);
        obj.getScore("🏅 ランク: " + data.getRank()).setScore(2);
        obj.getScore(pointStr).setScore(1);

        player.setScoreboard(board);
    }
}
