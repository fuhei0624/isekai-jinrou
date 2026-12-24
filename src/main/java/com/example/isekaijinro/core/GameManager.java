package com.example.isekaijinro.core;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.Role;
import com.example.isekaijinro.util.AttributeUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Random;

public class GameManager {
    private final IsekaiJinroPlugin plugin;
    private final PlayerManager playerManager;
    private GameState currentState;
    private final TimeManager timeManager;

    private boolean autoRoleBalance = true;
    private int demonCount = 1;
    private int madmanCount = 0;
    private int homunculusChance = 0;
    private int dayDurationMinutes = 3;
    private int nightDurationMinutes = 2;
    private int currentDay = 1;

    // 開始45秒間の暗殺/PvP保護 ＆ 昼開始20秒間の話し合いタイム（クエスト受注ロック）
    private long gameStartMillis = 0L;
    private static final long START_PROTECTION_MS = 45_000L;
    private long dayDiscussionUntilMillis = 0L;
    private static final long DAY_DISCUSSION_MS = 20_000L;

    // ギルド討伐ゲージ（内部精度 10000 = 100.00%、A級到達後も推理・装備強化の余裕を残して100%になる設計）
    public static final int GAUGE_INTERNAL_TARGET = 10_000;
    private static final double TARGET_RANK_A_POINTS_PER_PLAYER = 1900.0;
    private int guildGauge = 0;
    private int guildGaugeTarget = GAUGE_INTERNAL_TARGET;
    private int initialNonDemonCount = 1;
    private BossBar guildGaugeBar;

    public GameManager(IsekaiJinroPlugin plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
        this.currentState = GameState.WAITING;
        this.timeManager = new TimeManager(plugin, this);
    }

    public int countEligiblePlayers() {
        return playerManager.countEligiblePlayers();
    }

    public int computeEffectiveDemonCount(int playerCount) {
        if (autoRoleBalance) {
            return Math.max(1, (int) Math.round(playerCount / 5.0));
        }
        return Math.min(demonCount, Math.max(1, playerCount));
    }

    public int computeEffectiveMadmanCount(int playerCount) {
        if (autoRoleBalance) {
            return playerCount >= 6 ? Math.max(1, playerCount / 9) : 0;
        }
        return madmanCount;
    }

    public int computeEffectiveHomunculusCount(int playerCount) {
        if (autoRoleBalance) {
            if (playerCount < 8) return 0;
            return playerCount >= 24 ? 2 : 1;
        }
        return (homunculusChance > 0 && new Random().nextInt(100) < homunculusChance) ? 1 : 0;
    }

    public void startGame() {
        if (currentState != GameState.WAITING) return;

        if (plugin.getArenaBuilder() != null && !plugin.getArenaBuilder().isSetupComplete()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendMessage(Component.text("⚠ 先にOPが『主催者メニュー』からワールド自動構築を実行してください！", NamedTextColor.RED));
            }
            return;
        }

        cleanupActiveSystems();
        if (plugin.getWaitingParkourManager() != null) plugin.getWaitingParkourManager().resetAll();
        playerManager.resetAll();

        int eligible = Math.max(1, playerManager.countEligiblePlayers());
        int demons = computeEffectiveDemonCount(eligible);
        int madmen = computeEffectiveMadmanCount(eligible);
        int homunculi = computeEffectiveHomunculusCount(eligible);
        playerManager.assignRoles(demons, madmen, homunculi);

        int count = Math.max(1, playerManager.getParticipatingPlayers().size());
        int nonDemon = 0;
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            if (d.getRole() != Role.DEMON) nonDemon++;
        }
        this.initialNonDemonCount = Math.max(1, nonDemon);
        this.guildGauge = 0;
        this.guildGaugeTarget = GAUGE_INTERNAL_TARGET;
        this.gameStartMillis = System.currentTimeMillis();
        this.currentDay = 1;
        this.currentState = GameState.DAY;

        // 参加者をロビーへ＆サバイバル化（観戦予約プレイヤーは観戦維持、OPには管理アイテム配布）
        Location lobby = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getLobbySpawn() : null;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            for (var effect : p.getActivePotionEffects()) {
                p.removePotionEffect(effect.getType());
            }
            if (lobby != null) p.teleport(lobby);
            if (pd != null && pd.isSpectatorPreferred()) {
                p.setGameMode(GameMode.SPECTATOR);
                if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(p);
                continue;
            }
            p.setGameMode(GameMode.ADVENTURE);
            AttributeUtil.setMaxHealth(p, 20.0);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            if (plugin.getOpMenuManager() != null) plugin.getOpMenuManager().giveOpItemIfOp(p);
            p.sendMessage(Component.text("🛡 開始45秒間は安全保護タイムです（PvP・暗殺無効）", NamedTextColor.AQUA));
        }

        initGuildGaugeBar();
        timeManager.startDayPhase(dayDurationMinutes);
    }

    public void stopGame() {
        if (currentState == GameState.WAITING) return;
        timeManager.stopTimer();
        currentState = GameState.WAITING;
        currentDay = 1;
        cleanupActiveSystems();
        if (plugin.getWaitingParkourManager() != null) plugin.getWaitingParkourManager().resetAll();
        playerManager.resetAll();

        Location waiting = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (var effect : p.getActivePotionEffects()) {
                p.removePotionEffect(effect.getType());
            }
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd != null && pd.isSpectatorPreferred()) {
                p.setGameMode(GameMode.SPECTATOR);
                p.getInventory().setItem(1, SpectatorCompassManager.createSpectatorCompass());
            } else {
                p.setGameMode(GameMode.ADVENTURE);
            }
            AttributeUtil.setMaxHealth(p, 20.0);
            p.setHealth(20.0);
            p.setFoodLevel(20);
            if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(p);
            if (waiting != null) p.teleport(waiting);
        }
    }

    private void cleanupActiveSystems() {
        clearDayDiscussionTime();
        removeGuildGaugeBar();
        if (plugin.getQuestManager() != null) plugin.getQuestManager().resetAllQuests();
        if (plugin.getDemonLordRaidManager() != null) plugin.getDemonLordRaidManager().cleanup();
        if (plugin.getDeathManager() != null) plugin.getDeathManager().clearAllBarrels();
        if (plugin.getCommunicationManager() != null) plugin.getCommunicationManager().cleanup();
        if (plugin.getMobAppearanceManager() != null) plugin.getMobAppearanceManager().cleanup();
        if (plugin.getWorldInvasionManager() != null) plugin.getWorldInvasionManager().cleanup();
        if (plugin.getDemonActionManager() != null) plugin.getDemonActionManager().resetState();
        if (plugin.getMagicManager() != null) plugin.getMagicManager().clearCooldowns();
        if (plugin.getArtifactManager() != null) plugin.getArtifactManager().clearCooldowns();
        if (plugin.getLegendaryWeaponManager() != null) plugin.getLegendaryWeaponManager().clearCooldowns();
        if (plugin.getMadmanActionManager() != null) plugin.getMadmanActionManager().clearCooldowns();
        if (plugin.getPlayerSessionListener() != null) plugin.getPlayerSessionListener().cleanup();
        if (plugin.getInvestigationLedger() != null) plugin.getInvestigationLedger().reset();
    }

    /**
     * 魔族の最大HPを昼1.5倍(30.0)・夜2.0倍(40.0)に同期する（現在HP比率を維持）。
     */
    public void syncDemonMaxHealth(boolean isNight) {
        if (currentState == GameState.WAITING) return;
        double targetMax = isNight ? 40.0 : 30.0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
            if (pd == null || !pd.isParticipating() || !pd.isAlive()) continue;
            if (pd.getRole() == Role.DEMON) {
                double oldMax = AttributeUtil.getMaxHealth(p);
                double ratio = oldMax > 0.0 ? Math.min(1.0, p.getHealth() / oldMax) : 1.0;
                AttributeUtil.setMaxHealth(p, targetMax);
                double nextHp = Math.max(1.0, Math.min(targetMax, Math.round(targetMax * ratio * 2.0) / 2.0));
                p.setHealth(nextHp);
                p.sendMessage(Component.text(
                        isNight ? "🌙 夜の魔力で最大HPが2倍（♥20）に強化された！" : "☀ 昼の魔力で最大HPが1.5倍（♥15）になった。",
                        NamedTextColor.DARK_PURPLE));
            }
        }
    }

    public void syncBossBarForPlayer(Player player) {
        if (guildGaugeBar != null && !guildGaugeBar.getPlayers().contains(player)) {
            guildGaugeBar.addPlayer(player);
        }
    }

    public void startDayDiscussionTime() {
        this.dayDiscussionUntilMillis = System.currentTimeMillis() + DAY_DISCUSSION_MS;
    }

    public void clearDayDiscussionTime() {
        this.dayDiscussionUntilMillis = 0L;
    }

    public boolean isDayDiscussionActive() {
        if (currentState != GameState.DAY) return false;
        return System.currentTimeMillis() < dayDiscussionUntilMillis;
    }

    public long getRemainingDayDiscussionSeconds() {
        if (currentState != GameState.DAY) return 0L;
        long diff = dayDiscussionUntilMillis - System.currentTimeMillis();
        if (diff <= 0L) return 0L;
        return (diff + 999L) / 1000L;
    }

    public boolean isStartProtectionActive() {
        if (currentState == GameState.WAITING) return true;
        return (System.currentTimeMillis() - gameStartMillis) < START_PROTECTION_MS;
    }

    public long getRemainingProtectionSeconds() {
        long elapsed = System.currentTimeMillis() - gameStartMillis;
        return Math.max(0L, (START_PROTECTION_MS - elapsed) / 1000L + 1L);
    }

    // ════════════════════════════════════════════════════════════
    //  ギルド討伐ゲージ ＆ 魔王レイド発動
    // ════════════════════════════════════════════════════════════
    private void initGuildGaugeBar() {
        removeGuildGaugeBar();
        guildGaugeBar = Bukkit.createBossBar("⚔ ギルド討伐ゲージ: 0% (100%で魔王決戦！)", BarColor.BLUE, BarStyle.SEGMENTED_10);
        guildGaugeBar.setProgress(0.0);
        for (Player p : Bukkit.getOnlinePlayers()) {
            guildGaugeBar.addPlayer(p);
        }
    }

    public void removeGuildGaugeBar() {
        if (guildGaugeBar != null) {
            guildGaugeBar.removeAll();
            guildGaugeBar.setVisible(false);
            guildGaugeBar = null;
        }
    }

    public void addGuildGauge(int amount, String reason) {
        if (currentState != GameState.DAY && currentState != GameState.NIGHT) return;
        if (amount <= 0) return;

        double prevExact = (guildGauge * 100.0) / Math.max(1, guildGaugeTarget);
        guildGauge = Math.min(guildGaugeTarget, guildGauge + amount);
        double ratio = Math.max(0.0, Math.min(1.0, (double) guildGauge / Math.max(1, guildGaugeTarget)));
        double nowExact = ratio * 100.0;
        int pct = (int) Math.min(100L, Math.round(nowExact));
        double deltaExact = Math.max(0.1, nowExact - prevExact);
        String deltaStr = deltaExact >= 10.0
                ? String.valueOf(Math.round(deltaExact))
                : String.format(java.util.Locale.ROOT, "%.1f", deltaExact);

        if (guildGaugeBar != null) {
            guildGaugeBar.setProgress(ratio);
            guildGaugeBar.setTitle("⚔ ギルド討伐ゲージ: " + pct + "% (100%で魔王決戦！)");
            if (pct >= 75) guildGaugeBar.setColor(BarColor.YELLOW);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!guildGaugeBar.getPlayers().contains(p)) guildGaugeBar.addPlayer(p);
            }
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendMessage(Component.text("📈 [" + reason + "] ギルド討伐ゲージ +" + deltaStr + "%（現在 " + pct + "%）", NamedTextColor.AQUA));
        }

        if (guildGauge >= guildGaugeTarget) {
            removeGuildGaugeBar();
            if (plugin.getDemonLordRaidManager() != null) {
                plugin.getDemonLordRaidManager().scheduleRaidStart(30);
            }
        }
    }

    /**
     * 生存中のクエスト稼働換算人数を算出する。
     * 非魔族は 1.0人分、魔族は偽装クエスト分として 0.55人分で計算（ソロテスト等の魔族のみ生存時は最低1.0人分）。
     */
    public double computeEffectiveAliveQuestPlayers() {
        if (currentState == GameState.WAITING) {
            int eligible = Math.max(1, countEligiblePlayers());
            int estDemons = computeEffectiveDemonCount(eligible);
            int estNonDemons = Math.max(0, eligible - estDemons);
            return estNonDemons > 0 ? (estNonDemons + 0.55 * estDemons) : Math.max(1.0, eligible);
        }
        int aliveNonDemon = 0;
        int aliveDemon = 0;
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            if (!d.isAlive()) continue;
            if (d.getRole() == Role.DEMON) aliveDemon++;
            else aliveNonDemon++;
        }
        if (aliveNonDemon > 0) {
            return aliveNonDemon + 0.55 * aliveDemon;
        }
        return Math.max(1.0, aliveDemon);
    }

    /**
     * クエスト1人あたり獲得貢献度(pt) × 生還人数 に基づき、
     * 生存メンバー全員がA級(累計1,160pt＋余裕分=1,350pt/人)に到達する頃に100%になるよう内部ゲージ増加量を算出する。
     */
    public int computeScaledQuestGauge(int rewardPointsPerPlayer, int partySurvivors) {
        double totalPointsEarned = Math.max(1, rewardPointsPerPlayer) * Math.max(1, partySurvivors);
        double effectivePlayers = Math.max(1.0, computeEffectiveAliveQuestPlayers());
        double totalTargetPoints = effectivePlayers * TARGET_RANK_A_POINTS_PER_PLAYER;
        return Math.max(1, (int) Math.round((totalPointsEarned / totalTargetPoints) * GAUGE_INTERNAL_TARGET));
    }

    public double estimateGaugePercentExact(int rewardPointsPerPlayer, int partySize) {
        int scaled = computeScaledQuestGauge(rewardPointsPerPlayer, partySize);
        return (scaled * 100.0) / GAUGE_INTERNAL_TARGET;
    }

    public int estimateGaugePercent(int rewardPointsPerPlayer, int partySize) {
        return Math.max(1, (int) Math.round(estimateGaugePercentExact(rewardPointsPerPlayer, partySize)));
    }

    public int getGuildGaugePercent() {
        if (guildGaugeTarget <= 0) return 0;
        return (int) Math.min(100L, Math.round((double) guildGauge * 100.0 / guildGaugeTarget));
    }

    // ════════════════════════════════════════════════════════════
    //  勝利判定（参加者のみ集計・狂人は冒険者に含めない）
    // ════════════════════════════════════════════════════════════
    public void checkWinCondition() {
        if (currentState == GameState.WAITING) return;
        int adventurerCount = 0;
        int demonAliveCount = 0;
        boolean homunculusAlive = false;

        for (PlayerData data : playerManager.getParticipatingPlayers()) {
            if (!data.isAlive()) continue;
            if (data.getRole() == Role.ADVENTURER) adventurerCount++;
            else if (data.getRole() == Role.DEMON) demonAliveCount++;
            else if (data.getRole() == Role.HOMUNCULUS) homunculusAlive = true;
        }

        if (demonAliveCount == 0) {
            endGameWithWinner(homunculusAlive ? Role.HOMUNCULUS : Role.ADVENTURER);
        } else if (adventurerCount == 0) {
            endGameWithWinner(homunculusAlive ? Role.HOMUNCULUS : Role.DEMON);
        }
    }

    public void onDemonLordDefeated() {
        if (currentState == GameState.WAITING) return;
        boolean homunculusAlive = false;
        for (PlayerData data : playerManager.getParticipatingPlayers()) {
            if (data.isAlive() && data.getRole() == Role.HOMUNCULUS) {
                homunculusAlive = true;
                break;
            }
        }
        endGameWithWinner(homunculusAlive ? Role.HOMUNCULUS : Role.ADVENTURER);
    }

    private void endGameWithWinner(Role winner) {
        timeManager.stopTimerSilent();
        currentState = GameState.WAITING;
        cleanupActiveSystems();

        String winnerTitle;
        NamedTextColor color;
        if (winner == Role.ADVENTURER) {
            winnerTitle = "🛡 冒険者陣営の勝利！";
            color = NamedTextColor.GREEN;
        } else if (winner == Role.DEMON) {
            winnerTitle = "😈 魔王軍(魔族)の勝利！";
            color = NamedTextColor.RED;
        } else {
            winnerTitle = "🧪 ホムンクルス 単独勝利！";
            color = NamedTextColor.LIGHT_PURPLE;
        }

        StringBuilder roleReveal = new StringBuilder("【役職公開】 ");
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            Player p = Bukkit.getPlayer(d.getUuid());
            String name = d.getNickname() != null ? d.getNickname() : (p != null ? p.getName() : "???");
            roleReveal.append(name).append("(").append(d.getRole().getDisplayName()).append(")  ");
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() != GameMode.SPECTATOR) {
                p.setGameMode(GameMode.ADVENTURE);
            }
            p.showTitle(Title.title(Component.text(winnerTitle, color), Component.text("ゲームが終了しました", NamedTextColor.GRAY)));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            p.sendMessage(Component.text(roleReveal.toString(), NamedTextColor.GOLD));
        }
        broadcastMvpSummary();

        new BukkitRunnable() {
            @Override
            public void run() {
                currentDay = 1;
                try { playerManager.resetAll(); } catch (Exception ex) { plugin.getLogger().warning("resetAll失敗: " + ex.getMessage()); }
                clearStageDebris();
                Location waiting = plugin.getArenaBuilder() != null ? plugin.getArenaBuilder().getWaitingLobbySpawn() : null;
                if (waiting == null && plugin.getArenaBuilder() != null) waiting = plugin.getArenaBuilder().getLobbySpawn();
                final Location dest = waiting;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    try {
                        for (var effect : p.getActivePotionEffects()) {
                            p.removePotionEffect(effect.getType());
                        }
                        p.sendMessage(Component.text("新しいゲームの受付を開始します！待機ロビーでアスレチックや準備をお楽しみください。", NamedTextColor.AQUA));
                        PlayerData pd = playerManager.getPlayerData(p.getUniqueId());
                        if (dest != null) {
                            p.setFallDistance(0f);
                            p.teleport(dest);
                        }
                        if (pd != null && pd.isSpectatorPreferred()) {
                            p.setGameMode(GameMode.SPECTATOR);
                            p.getInventory().setItem(1, SpectatorCompassManager.createSpectatorCompass());
                        } else {
                            p.setGameMode(GameMode.ADVENTURE);
                        }
                        AttributeUtil.setMaxHealth(p, 20.0);
                        p.setHealth(20.0);
                        p.setFoodLevel(20);
                        p.getInventory().clear();
                        p.setLevel(0);
                        p.setExp(0f);
                        if (plugin.getLobbyMenuManager() != null) plugin.getLobbyMenuManager().giveLobbyItems(p);
                        final Player target = p;
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (target.isOnline() && dest != null && currentState == GameState.WAITING) {
                                target.setFallDistance(0f);
                                target.teleport(dest);
                            }
                        }, 10L);
                    } catch (Exception ex) {
                        plugin.getLogger().warning("ロビー帰還処理失敗(" + p.getName() + "): " + ex.getMessage());
                    }
                }
            }
        }.runTaskLater(plugin, 100L);
    }

    /**
     * ステージに落ちている残骸（ドロップアイテム・経験値オーブ・矢）を一掃する。
     */
    public void clearStageDebris() {
        for (org.bukkit.World w : Bukkit.getWorlds()) {
            for (org.bukkit.entity.Entity e : w.getEntities()) {
                if (e instanceof org.bukkit.entity.Item
                        || e instanceof org.bukkit.entity.ExperienceOrb
                        || e instanceof org.bukkit.entity.AbstractArrow) {
                    e.remove();
                }
            }
        }
    }

    public void resetDemonMagicBooks() {
        for (PlayerData data : playerManager.getParticipatingPlayers()) {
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

    public boolean isAutoRoleBalance() { return autoRoleBalance; }
    public void toggleAutoRoleBalance() { autoRoleBalance = !autoRoleBalance; }

    public int getDemonCount() { return demonCount; }
    public void cycleDemonCount() { demonCount = demonCount >= 12 ? 1 : demonCount + 1; }
    public void adjustDemonCount(int delta) { demonCount = Math.max(1, Math.min(12, demonCount + delta)); }

    public int getMadmanCount() { return madmanCount; }
    public void cycleMadmanCount() { madmanCount = madmanCount >= 6 ? 0 : madmanCount + 1; }
    public void adjustMadmanCount(int delta) { madmanCount = Math.max(0, Math.min(6, madmanCount + delta)); }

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
        int rankVal = switch (currentDay) {
            case 1 -> 1;
            case 2 -> 2;
            case 3 -> 3;
            case 4 -> 4;
            default -> 5;
        };
        for (PlayerData d : playerManager.getParticipatingPlayers()) {
            if (!d.isAlive()) continue;
            int pVal = switch (d.getRank()) {
                case "D" -> 2;
                case "C" -> 3;
                case "B" -> 4;
                case "A" -> 5;
                default -> 1;
            };
            rankVal = Math.max(rankVal, pVal);
        }
        return switch (rankVal) {
            case 1 -> "E";
            case 2 -> "D";
            case 3 -> "C";
            case 4 -> "B";
            default -> "A";
        };
    }

    public TimeManager getTimeManager() { return timeManager; }

    private void broadcastMvpSummary() {
        var list = playerManager.getParticipatingPlayers();
        if (list.isEmpty()) return;

        PlayerData topQuest = null, topDamage = null, topRich = null, topHunter = null, topAssassin = null;
        for (PlayerData d : list) {
            if (topQuest == null || d.getQuestsCompleted() > topQuest.getQuestsCompleted()) topQuest = d;
            if (topDamage == null || d.getTotalDamageDealt() > topDamage.getTotalDamageDealt()) topDamage = d;
            if (topRich == null || d.getTotalEmeraldsEarned() > topRich.getTotalEmeraldsEarned()) topRich = d;
            if (topHunter == null || d.getDemonsKilled() > topHunter.getDemonsKilled()) topHunter = d;
            if (topAssassin == null || d.getAssassinationsCount() > topAssassin.getAssassinationsCount()) topAssassin = d;
        }

        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("🏆 ══════ 試合MVP発表 ══════");
        if (topQuest != null && topQuest.getQuestsCompleted() > 0)
            lines.add("  📜 最多クエスト: " + nameOf(topQuest) + " (" + topQuest.getQuestsCompleted() + "回)");
        if (topDamage != null && topDamage.getTotalDamageDealt() > 0)
            lines.add("  ⚔ 最多ダメージ: " + nameOf(topDamage) + " (" + (int) Math.round(topDamage.getTotalDamageDealt()) + ")");
        if (topRich != null && topRich.getTotalEmeraldsEarned() > 0)
            lines.add("  💰 最多獲得E: " + nameOf(topRich) + " (" + topRich.getTotalEmeraldsEarned() + "E)");
        if (topHunter != null && topHunter.getDemonsKilled() > 0)
            lines.add("  🔥 魔族ハンター: " + nameOf(topHunter) + " (" + topHunter.getDemonsKilled() + "体)");
        if (topAssassin != null && topAssassin.getAssassinationsCount() > 0)
            lines.add("  😈 最多暗殺: " + nameOf(topAssassin) + " (" + topAssassin.getAssassinationsCount() + "回)");

        for (Player p : Bukkit.getOnlinePlayers()) {
            for (String line : lines) p.sendMessage(Component.text(line, NamedTextColor.YELLOW));
        }
    }

    private String nameOf(PlayerData d) {
        if (d.getNickname() != null) return d.getNickname();
        Player p = Bukkit.getPlayer(d.getUuid());
        return p != null ? p.getName() : "???";
    }
}
