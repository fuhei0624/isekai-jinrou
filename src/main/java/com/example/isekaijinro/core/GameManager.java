package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.Role;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

public class GameManager {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private GameState currentState;
    private final TimeManager timeManager;

    private int demonCount = 1;
    private int madmanCount = 0;
    private int homunculusChance = 0;
    private int dayDurationMinutes = 5;
    private int nightDurationMinutes = 1;
    private int currentDay = 1;

    public GameManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.currentState = GameState.WAITING;
        this.timeManager = new TimeManager(plugin, this);
    }

    public void startGame() {
        if (currentState != GameState.WAITING) return;
        playerManager.resetAll();
        playerManager.assignRoles(demonCount, madmanCount, homunculusChance);
        currentState = GameState.DAY;
        currentDay = 1;
        timeManager.startDayPhase(dayDurationMinutes);
    }

    public void stopGame() {
        if (currentState == GameState.WAITING) return;
        timeManager.stopTimer();
        currentState = GameState.WAITING;
        currentDay = 1;
        playerManager.resetAll();
    }

    public void checkWinCondition() {
        if (currentState == GameState.WAITING) return;
        int adventurerCount = 0;
        int demonCount = 0;
        boolean homunculusAlive = false;

        for (PlayerData data : playerManager.getAllPlayerData()) {
            if (!data.isAlive()) continue;
            if (data.getRole() == Role.ADVENTURER || data.getRole() == Role.MADMAN) adventurerCount++;
            else if (data.getRole() == Role.DEMON) demonCount++;
            else if (data.getRole() == Role.HOMUNCULUS) homunculusAlive = true;
        }

        if (demonCount == 0) endGameWithWinner(homunculusAlive ? Role.HOMUNCULUS : Role.ADVENTURER);
        else if (adventurerCount == 0) endGameWithWinner(homunculusAlive ? Role.HOMUNCULUS : Role.DEMON);
    }

    private void endGameWithWinner(Role winner) {
        timeManager.stopTimer();
        currentState = GameState.WAITING;
        String winnerTitle = "";
        NamedTextColor color = NamedTextColor.WHITE;

        if (winner == Role.ADVENTURER) { winnerTitle = "冒険者陣営の勝利！"; color = NamedTextColor.GREEN; }
        else if (winner == Role.DEMON) { winnerTitle = "魔王軍(魔族)の勝利！"; color = NamedTextColor.RED; }
        else if (winner == Role.HOMUNCULUS) { winnerTitle = "ホムンクルス 単独勝利！"; color = NamedTextColor.LIGHT_PURPLE; }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(Title.title(Component.text(winnerTitle, color), Component.text("ゲームが終了しました", NamedTextColor.GRAY)));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.sendMessage(Component.text("新しいゲームの受付を開始します！", NamedTextColor.AQUA));
                    if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.SURVIVAL);
                }
                currentDay = 1;
                playerManager.resetAll();
            }
        }.runTaskLater(plugin, 200L);
    }

    // 昼フェーズ開始時に魔族の「使用済み」魔導書を復活させる
    public void resetDemonMagicBooks() {
        for (PlayerData data : playerManager.getAllPlayerData()) {
            if (data.getRole() != Role.DEMON) continue;
            Player p = Bukkit.getPlayer(data.getUuid());
            if (p == null || !p.isOnline()) continue;

            for (int i = 0; i < p.getInventory().getSize(); i++) {
                ItemStack item = p.getInventory().getItem(i);
                if (item == null || !item.hasItemMeta() || item.getItemMeta().displayName() == null) continue;
                String name = PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName());
                if (name.contains("[使用済み]") && name.contains("暗殺の魔導書")) {
                    p.getInventory().setItem(i, DemonActionManager.createMagicBook());
                    p.sendMessage(Component.text("暗殺の魔導書の魔力が回復した...", NamedTextColor.DARK_PURPLE));
                    break;
                }
            }
        }
    }

    public GameState getCurrentState() { return currentState; }
    public void setCurrentState(GameState currentState) { this.currentState = currentState; }

    public int getDemonCount() { return demonCount; }
    public void cycleDemonCount() { demonCount = demonCount >= 3 ? 1 : demonCount + 1; }

    public int getMadmanCount() { return madmanCount; }
    public void cycleMadmanCount() { madmanCount = madmanCount >= 2 ? 0 : madmanCount + 1; }

    public int getHomunculusChance() { return homunculusChance; }
    public void cycleHomunculusChance() {
        if (homunculusChance == 0) homunculusChance = 50;
        else if (homunculusChance == 50) homunculusChance = 100;
        else homunculusChance = 0;
    }

    public int getDayDurationMinutes() { return dayDurationMinutes; }
    public void cycleDayDuration() { dayDurationMinutes = dayDurationMinutes >= 10 ? 1 : dayDurationMinutes + 1; }

    public int getNightDurationMinutes() { return nightDurationMinutes; }
    public void cycleNightDuration() { nightDurationMinutes = nightDurationMinutes >= 5 ? 1 : nightDurationMinutes + 1; }

    public int getCurrentDay() { return currentDay; }
    public void advanceDay() { currentDay++; }

    public String getDailyRank() {
        switch (currentDay) {
            case 1: return "E";
            case 2: return "D";
            case 3: return "C";
            case 4: return "B";
            default: return "A";
        }
    }

    public TimeManager getTimeManager() { return timeManager; }
}
