package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public class TimeManager {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private BukkitTask currentTimer;
    private int remainingSeconds;
    private boolean isPenaltyTime = false;

    public TimeManager(IsekaiJinroPlugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
    }

    public void stopTimer() {
        if (currentTimer != null) {
            currentTimer.cancel();
            currentTimer = null;
        }
        for (Player p : Bukkit.getOnlinePlayers()) p.sendActionBar(Component.text("ゲームが強制終了されました", NamedTextColor.RED));
    }

    // 時間を滑らかに変化させる（朝焼け・夕焼け演出）
    private void animateTime(long fromTime, long toTime, int durationTicks, Runnable onComplete) {
        new BukkitRunnable() {
            int tick = 0;
            @Override
            public void run() {
                if (tick >= durationTicks) {
                    for (World w : Bukkit.getWorlds()) w.setTime(toTime);
                    if (onComplete != null) onComplete.run();
                    cancel();
                    return;
                }
                double ratio = (double) tick / durationTicks;
                long current = (long) (fromTime + (toTime - fromTime) * ratio);
                for (World w : Bukkit.getWorlds()) w.setTime(current);
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public void startDayPhase(int minutes) {
        remainingSeconds = minutes * 60;
        isPenaltyTime = false;
        gameManager.setCurrentState(GameState.DAY);

        // 2日目以降、魔導書をリセット
        if (gameManager.getCurrentDay() > 1) {
            gameManager.resetDemonMagicBooks();
        }

        // 朝焼け演出
        animateTime(23000, 25000, 40, () -> {
            for (World w : Bukkit.getWorlds()) w.setTime(1000);
        });

        plugin.getQuestManager().refreshAllQuests(gameManager.getCurrentDay(), gameManager.getDailyRank());

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            p.showTitle(Title.title(
                Component.text("☀ 第" + gameManager.getCurrentDay() + "日 ☀", NamedTextColor.GOLD),
                Component.text("昼フェーズ開始 / 推奨ランク: " + gameManager.getDailyRank() + "級", NamedTextColor.YELLOW),
                Title.Times.times(
                    java.time.Duration.ofMillis(500),
                    java.time.Duration.ofSeconds(3),
                    java.time.Duration.ofMillis(800))));
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 1.2f);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
            p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.05);
        }

        if (currentTimer != null) currentTimer.cancel();

        currentTimer = new BukkitRunnable() {
            @Override
            public void run() {
                if (remainingSeconds <= 0) {
                    endDayPhase();
                    cancel();
                    return;
                }
                // 罰金タイム開始（残り60秒）
                if (remainingSeconds == 60) {
                    isPenaltyTime = true;
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.showTitle(Title.title(
                            Component.text("⚠ 罰金タイム ⚠", NamedTextColor.RED),
                            Component.text("残り1分！帰還に20%のペナルティ", NamedTextColor.GOLD),
                            Title.Times.times(
                                java.time.Duration.ofMillis(300),
                                java.time.Duration.ofSeconds(2),
                                java.time.Duration.ofMillis(500))));
                        p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.0f);
                    }
                }
                // 終了直前カウントダウン（残り5秒〜1秒）
                if (remainingSeconds <= 5 && remainingSeconds > 0) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendActionBar(Component.text("夜まで... " + remainingSeconds + "秒", NamedTextColor.RED));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f,
                            remainingSeconds == 1 ? 1.5f : 1.0f);
                    }
                }
                String timeString = String.format("%02d:%02d", remainingSeconds / 60, remainingSeconds % 60);
                NamedTextColor color = isPenaltyTime ? NamedTextColor.RED : NamedTextColor.WHITE;
                if (remainingSeconds > 5) {
                    for (Player p : Bukkit.getOnlinePlayers()) p.sendActionBar(Component.text("昼フェーズ残り時間: " + timeString, color));
                }

                remainingSeconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void endDayPhase() {
        gameManager.setCurrentState(GameState.NIGHT);

        // 夕焼け演出
        animateTime(6000, 13000, 50, null);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            p.showTitle(Title.title(
                Component.text("🌙 夜の会議 🌙", NamedTextColor.DARK_PURPLE),
                Component.text("自分の部屋に帰還します...", NamedTextColor.GRAY),
                Title.Times.times(
                    java.time.Duration.ofMillis(500),
                    java.time.Duration.ofSeconds(3),
                    java.time.Duration.ofMillis(800))));
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.0f, 0.6f);
            p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, 0.8f, 0.8f);
            // 生存者を個室へTP
            plugin.getRoomManager().teleportToRoom(p);
        }

        startNightPhase(gameManager.getNightDurationMinutes());
    }

    public void startNightPhase(int minutes) {
        remainingSeconds = minutes * 60;
        isPenaltyTime = false;

        currentTimer = new BukkitRunnable() {
            @Override
            public void run() {
                if (remainingSeconds <= 0) {
                    gameManager.advanceDay();
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (p.getGameMode() != GameMode.SPECTATOR) plugin.getRoomManager().teleportToRoom(p);
                    }
                    startDayPhase(gameManager.getDayDurationMinutes());
                    cancel();
                    return;
                }
                String timeString = String.format("%02d:%02d", remainingSeconds / 60, remainingSeconds % 60);
                for (Player p : Bukkit.getOnlinePlayers()) p.sendActionBar(Component.text("夜フェーズ(会議中): " + timeString, NamedTextColor.DARK_PURPLE));
                remainingSeconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public boolean isPenaltyTime() { return isPenaltyTime; }
}
