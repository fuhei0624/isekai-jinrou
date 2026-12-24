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

import java.time.Duration;

/**
 * 昼夜シームレス進行タイマー。
 * 強制会議や罰金没収は行わず、昼は通常クエスト育成、夜は高リスク夜限定クエスト＆魔族CT短縮のサバイバルになる。
 */
public class TimeManager {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private BukkitTask currentTimer;
    private int remainingSeconds;

    public TimeManager(IsekaiJinroPlugin plugin, GameManager gameManager) {
        this.plugin = plugin;
        this.gameManager = gameManager;
    }

    public void stopTimer() {
        stopTimerSilent();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendActionBar(Component.text("ゲームが強制終了されました", NamedTextColor.RED));
        }
    }

    public void stopTimerSilent() {
        if (currentTimer != null) {
            currentTimer.cancel();
            currentTimer = null;
        }
    }

    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    private void setOverworldTime(long time) {
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == World.Environment.NORMAL) {
                try {
                    w.setTime(time);
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    private void animateTime(long fromTime, long toTime, int durationTicks, Runnable onComplete) {
        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (tick >= durationTicks) {
                    setOverworldTime(toTime);
                    if (onComplete != null) onComplete.run();
                    cancel();
                    return;
                }
                double ratio = (double) tick / durationTicks;
                long current = (long) (fromTime + (toTime - fromTime) * ratio);
                setOverworldTime(current);
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public void startDayPhase(int minutes) {
        if (gameManager.getCurrentState() == GameState.RAID || gameManager.getCurrentState() == GameState.WAITING) return;
        remainingSeconds = minutes * 60;
        gameManager.setCurrentState(GameState.DAY);

        if (gameManager.getCurrentDay() > 1) {
            gameManager.resetDemonMagicBooks();
        }

        animateTime(23000, 25000, 40, () -> setOverworldTime(1000));

        plugin.getQuestManager().refreshAllQuests(gameManager.getCurrentDay(), gameManager.getDailyRank(), false);
        gameManager.syncDemonMaxHealth(false);
        gameManager.startDayDiscussionTime();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            p.showTitle(Title.title(
                    Component.text("☀ 第" + gameManager.getCurrentDay() + "日 昼 ☀", NamedTextColor.GOLD),
                    Component.text("💬 最初の20秒は話し合いタイム！（終了後クエスト解禁）", NamedTextColor.YELLOW),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(600))));
            p.sendMessage(Component.text("💬 【朝の話し合いタイム】 最初の20秒間はクエストを受注できません。情報共有や推理をしよう！", NamedTextColor.AQUA));
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 1.2f);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.5f);
            p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 25, 0.5, 1, 0.5, 0.05);
        }

        stopTimerSilent();
        final boolean[] discussionAnnouncedEnd = {false};
        currentTimer = new BukkitRunnable() {
            @Override
            public void run() {
                if (gameManager.getCurrentState() != GameState.DAY) {
                    cancel();
                    return;
                }
                if (remainingSeconds <= 0) {
                    endDayPhase();
                    cancel();
                    return;
                }
                long discLeft = gameManager.getRemainingDayDiscussionSeconds();
                if (discLeft <= 0 && !discussionAnnouncedEnd[0]) {
                    discussionAnnouncedEnd[0] = true;
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.sendMessage(Component.text("⚔ 朝の話し合いタイム終了！クエスト受注が解禁されました！", NamedTextColor.GREEN));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.3f);
                    }
                }
                String timeString = String.format("%02d:%02d", remainingSeconds / 60, remainingSeconds % 60);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (discLeft > 0) {
                        p.sendActionBar(Component.text("💬 朝の話し合いタイム！ クエスト解禁まであと " + discLeft + "秒", NamedTextColor.AQUA));
                    } else if (remainingSeconds <= 5) {
                        p.sendActionBar(Component.text("🌙 魔族の夜まで... " + remainingSeconds + "秒", NamedTextColor.LIGHT_PURPLE));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, remainingSeconds == 1 ? 1.5f : 1.0f);
                    } else {
                        p.sendActionBar(Component.text("☀ 昼残り: " + timeString + "  |  ゲージ: " + gameManager.getGuildGaugePercent() + "%", NamedTextColor.WHITE));
                    }
                }
                remainingSeconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void endDayPhase() {
        if (gameManager.getCurrentState() == GameState.RAID || gameManager.getCurrentState() == GameState.WAITING) return;
        gameManager.clearDayDiscussionTime();
        gameManager.setCurrentState(GameState.NIGHT);

        animateTime(6000, 14000, 50, null);
        plugin.getQuestManager().refreshAllQuests(gameManager.getCurrentDay(), gameManager.getDailyRank(), true);
        gameManager.syncDemonMaxHealth(true);
        if (plugin.getWorldInvasionManager() != null) {
            plugin.getWorldInvasionManager().tryRandomInvasion();
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            p.showTitle(Title.title(
                    Component.text("🌙 魔族の夜が訪れた 🌙", NamedTextColor.DARK_PURPLE),
                    Component.text("夜限定クエスト解放！ 魔族の魔導書CT短縮に警戒せよ！", NamedTextColor.LIGHT_PURPLE),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(600))));
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.0f, 0.6f);
            p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, 0.8f, 0.8f);
        }

        startNightPhase(gameManager.getNightDurationMinutes());
    }

    public void startNightPhase(int minutes) {
        remainingSeconds = minutes * 60;
        stopTimerSilent();

        currentTimer = new BukkitRunnable() {
            @Override
            public void run() {
                if (gameManager.getCurrentState() != GameState.NIGHT) {
                    cancel();
                    return;
                }
                if (remainingSeconds <= 0) {
                    gameManager.advanceDay();
                    startDayPhase(gameManager.getDayDurationMinutes());
                    cancel();
                    return;
                }
                String timeString = String.format("%02d:%02d", remainingSeconds / 60, remainingSeconds % 60);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendActionBar(Component.text("🌙 夜残り: " + timeString + " (夜クエ解放中 / 魔族CT短縮)", NamedTextColor.DARK_PURPLE));
                }
                remainingSeconds--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public boolean isPenaltyTime() {
        return false;
    }
}
