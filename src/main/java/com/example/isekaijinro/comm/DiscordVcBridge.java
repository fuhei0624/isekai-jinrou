package com.example.isekaijinro.comm;

import com.example.isekaijinro.IsekaiJinroPlugin;
import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.core.GameState;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.quest.ActiveQuest;
import com.example.isekaijinro.world.ArenaBuilder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * ローカルの Discord VC 自動移動Bot (discord-vc-bot) へ
 * プレイヤーの現在エリア・昼夜・生死状態を非同期HTTP送信するブリッジ。
 * Botが未起動のときは完全無害（エラーログを出さず静かにスキップ）で動作する。
 */
public class DiscordVcBridge {
    private final IsekaiJinroPlugin plugin;
    private final GameManager gameManager;
    private final PlayerManager playerManager;
    private final ArenaBuilder arenaBuilder;

    private final HttpClient httpClient;
    private boolean enabled = true;
    private String endpoint = "http://127.0.0.1:25580/sync";
    private String secret = "isekai-vc-secret";

    private BukkitTask syncTask;
    private String lastPayload = "";
    private long lastSentAt = 0L;
    private final Map<Location, Integer> questRoomSlots = new HashMap<>();

    public DiscordVcBridge(IsekaiJinroPlugin plugin, GameManager gameManager,
                           PlayerManager playerManager, ArenaBuilder arenaBuilder) {
        this.plugin = plugin;
        this.gameManager = gameManager;
        this.playerManager = playerManager;
        this.arenaBuilder = arenaBuilder;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        loadOrCreateConfig();
        startSyncLoop();
    }

    private void loadOrCreateConfig() {
        File cfgFile = new File(plugin.getDataFolder(), "discord_vc.yml");
        if (!cfgFile.exists()) {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("enabled", true);
            cfg.set("endpoint", "http://127.0.0.1:25580/sync");
            cfg.set("secret", "isekai-vc-secret");
            try {
                cfg.save(cfgFile);
            } catch (Exception ignored) {}
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.endpoint = cfg.getString("endpoint", "http://127.0.0.1:25580/sync");
        this.secret = cfg.getString("secret", "isekai-vc-secret");
    }

    private void startSyncLoop() {
        if (!enabled) return;
        this.syncTask = new BukkitRunnable() {
            @Override
            public void run() {
                syncNow(false);
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    public void shutdown() {
        if (syncTask != null) {
            syncTask.cancel();
            syncTask = null;
        }
        // プラグイン終了・リロード時は全員ロビー・ミュート解除状態を送信
        sendResetPayload();
    }

    private void sendResetPayload() {
        if (!enabled) return;
        StringBuilder sb = new StringBuilder();
        sb.append("{\"state\":\"WAITING\",\"players\":[");
        boolean first = true;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"mc\":\"").append(escapeJson(p.getName()))
              .append("\",\"zone\":\"LOBBY\",\"mute\":false,\"deaf\":false}");
        }
        sb.append("]}");
        postAsync(sb.toString());
    }

    public void syncNow(boolean force) {
        if (!enabled) return;
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        if (online.isEmpty()) return;

        GameState state = gameManager != null ? gameManager.getCurrentState() : GameState.WAITING;
        var qm = plugin.getQuestManager();
        var inv = plugin.getWorldInvasionManager();
        boolean invasionActive = (inv != null && inv.isActive());

        // 終了したクエストのVC部屋割当を掃除
        Set<Location> activeSignLocs = new HashSet<>();
        if (qm != null) {
            for (ActiveQuest aq : qm.getRunningQuests()) {
                activeSignLocs.add(aq.getSignLocation());
            }
        }
        questRoomSlots.keySet().retainAll(activeSignLocs);

        StringBuilder sb = new StringBuilder();
        sb.append("{\"state\":\"").append(state.name()).append("\",\"players\":[");
        boolean first = true;

        List<Player> sorted = new ArrayList<>(online);
        sorted.sort(Comparator.comparing(Player::getName));

        for (Player p : sorted) {
            PlayerData pd = playerManager != null ? playerManager.getPlayerData(p.getUniqueId()) : null;
            boolean isSpec = (p.getGameMode() == GameMode.SPECTATOR)
                    || (state != GameState.WAITING && pd != null && (!pd.isParticipating() || !pd.isAlive()));

            String zone;
            boolean mute = false;
            boolean deaf = false;

            if (state == GameState.WAITING) {
                zone = "LOBBY";
            } else if (isSpec) {
                zone = "SPECTATOR";
            } else if (state == GameState.NIGHT) {
                // 夜は生存者VC不可（サーバーミュート＆スピーカーミュート）
                zone = resolveAliveDayZone(p, qm, invasionActive);
                mute = true;
                deaf = true;
            } else if (state == GameState.RAID) {
                zone = "RAID";
            } else {
                // 昼（DAY）：ロビー / クエスト部屋ごと / 襲撃戦
                zone = resolveAliveDayZone(p, qm, invasionActive);
            }

            if (!first) sb.append(',');
            first = false;
            sb.append("{\"mc\":\"").append(escapeJson(p.getName()))
              .append("\",\"zone\":\"").append(zone)
              .append("\",\"mute\":").append(mute)
              .append(",\"deaf\":").append(deaf).append('}');
        }
        sb.append("]}");

        String payload = sb.toString();
        long now = System.currentTimeMillis();
        if (!force && payload.equals(lastPayload) && (now - lastSentAt) < 15_000L) {
            return;
        }
        lastPayload = payload;
        lastSentAt = now;
        postAsync(payload);
    }

    private String resolveAliveDayZone(Player p, com.example.isekaijinro.quest.QuestManager qm, boolean invasionActive) {
        if (qm != null) {
            ActiveQuest aq = qm.getQuestOfPlayer(p);
            if (aq != null) {
                int roomNo = assignQuestRoomSlot(aq.getSignLocation());
                return "QUEST_" + roomNo;
            }
        }
        if (arenaBuilder != null && arenaBuilder.isInLobbySafeZone(p.getLocation())) {
            return "LOBBY";
        }
        if (invasionActive) {
            return "RAID";
        }
        return "LOBBY";
    }

    private int assignQuestRoomSlot(Location signLoc) {
        Integer existing = questRoomSlots.get(signLoc);
        if (existing != null) return existing;
        Set<Integer> used = new HashSet<>(questRoomSlots.values());
        for (int i = 1; i <= 6; i++) {
            if (!used.contains(i)) {
                questRoomSlots.put(signLoc, i);
                return i;
            }
        }
        int fallback = Math.floorMod(signLoc.hashCode(), 6) + 1;
        questRoomSlots.put(signLoc, fallback);
        return fallback;
    }

    private void postAsync(String json) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("X-Isekai-Secret", secret)
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            httpClient.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                    .exceptionally(ex -> null);
        } catch (Exception ignored) {}
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
