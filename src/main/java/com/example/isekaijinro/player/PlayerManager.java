package com.example.isekaijinro.player;

import com.example.isekaijinro.comm.CommunicationManager;
import com.example.isekaijinro.comm.SpectatorCompassManager;
import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.MadmanActionManager;
import com.example.isekaijinro.role.Role;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class PlayerManager {
    private final Map<UUID, PlayerData> playerDataMap = new HashMap<>();

    public void addPlayer(Player player) {
        playerDataMap.putIfAbsent(player.getUniqueId(), new PlayerData(player.getUniqueId()));
    }

    public PlayerData getPlayerData(UUID uuid) {
        return playerDataMap.get(uuid);
    }

    public Collection<PlayerData> getAllPlayerData() {
        return playerDataMap.values();
    }

    public List<PlayerData> getParticipatingPlayers() {
        List<PlayerData> list = new ArrayList<>();
        for (PlayerData data : playerDataMap.values()) {
            if (data.isParticipating()) list.add(data);
        }
        return list;
    }

    public int countEligiblePlayers() {
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            addPlayer(p);
            PlayerData d = getPlayerData(p.getUniqueId());
            if (d != null && !d.isSpectatorPreferred()) count++;
        }
        return count;
    }

    public void resetAll() {
        for (PlayerData data : playerDataMap.values()) {
            data.setRole(Role.ADVENTURER);
            data.removeEmeralds(data.getEmeralds());
            data.setRank("E");
            data.addPoints(-data.getContributionPoints());
            data.setAlive(true);
            data.setParticipating(false);
            data.resetMatchStats();

            Player p = Bukkit.getPlayer(data.getUuid());
            if (p != null) {
                p.getInventory().clear();
            }
        }
    }

    public void assignRoles(int demonCount, int madmanCount, int homunculusCount) {
        List<PlayerData> participants = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            addPlayer(p);
            p.getInventory().clear();
            PlayerData data = getPlayerData(p.getUniqueId());
            data.setRank("E");
            data.addPoints(-data.getContributionPoints());
            data.removeEmeralds(data.getEmeralds());
            data.resetMatchStats();

            if (data.isSpectatorPreferred()) {
                data.setParticipating(false);
                data.setAlive(false);
                p.setGameMode(GameMode.SPECTATOR);
                p.getInventory().setItem(0, SpectatorCompassManager.createSpectatorCompass());
                p.sendMessage(Component.text("👁 観戦専設定のため観戦モードで開始しました。（試合後に『参加者メニュー』で解除可能）", NamedTextColor.GRAY));
                continue;
            }

            data.setParticipating(true);
            data.setAlive(true);
            data.addEmeralds(500); // 初期所持金 500E
            participants.add(data);
        }

        Collections.shuffle(participants);

        int demonsAssigned = 0;
        int madmenAssigned = 0;
        int homunculiAssigned = 0;

        List<String> demonNames = new ArrayList<>();

        for (PlayerData data : participants) {
            Player player = Bukkit.getPlayer(data.getUuid());
            if (player == null) continue;

            // 全員共通の初期アイテム（合図コンパス＋初期装備＋パン）
            player.getInventory().setItem(8, CommunicationManager.createSignalItem());
            player.getInventory().addItem(new ItemStack(Material.WOODEN_SWORD));
            player.getInventory().addItem(new ItemStack(Material.BREAD, 5));

            if (demonsAssigned < demonCount) {
                data.setRole(Role.DEMON);
                demonsAssigned++;
                demonNames.add(data.getNickname() != null ? data.getNickname() : player.getName());
                sendRoleNotification(player, Role.DEMON, NamedTextColor.RED,
                        "周囲に人がいない隙に『暗殺の魔導書』で仕留めろ！");
                player.getInventory().addItem(DemonActionManager.createMagicBook());
            } else if (madmenAssigned < madmanCount) {
                data.setRole(Role.MADMAN);
                madmenAssigned++;
                sendRoleNotification(player, Role.MADMAN, NamedTextColor.GOLD,
                        "妨害アイテムで冒険者を混乱させ、魔族を勝利に導け！");
                player.getInventory().addItem(MadmanActionManager.createSmokeBomb());
                player.getInventory().addItem(MadmanActionManager.createFakeBarrel());
                player.getInventory().addItem(MadmanActionManager.createSnareTrap());
            } else if (homunculiAssigned < homunculusCount) {
                data.setRole(Role.HOMUNCULUS);
                homunculiAssigned++;
                sendRoleNotification(player, Role.HOMUNCULUS, NamedTextColor.LIGHT_PURPLE,
                        "どちらの陣営が決着しても生き残れば単独勝利！遺体樽漁りで稼げ！");
            } else {
                data.setRole(Role.ADVENTURER);
                sendRoleNotification(player, Role.ADVENTURER, NamedTextColor.GREEN,
                        "クエストで装備を整え、魔族を見破って討伐するか魔王を倒せ！");
            }
        }

        // 魔族が複数いる場合、仲間を通知する
        if (demonNames.size() > 1) {
            String mates = String.join(", ", demonNames);
            for (PlayerData data : participants) {
                if (data.getRole() == Role.DEMON) {
                    Player p = Bukkit.getPlayer(data.getUuid());
                    if (p != null) {
                        p.sendMessage(Component.text("😈 【魔族の仲間】 魔族メンバー: " + mates, NamedTextColor.RED));
                    }
                }
            }
        }
    }

    private void sendRoleNotification(Player player, Role role, NamedTextColor color, String hint) {
        Component titleText = Component.text(role.getDisplayName(), color);
        Component subTitle = Component.text("あなたの役職です", NamedTextColor.WHITE);
        player.showTitle(Title.title(titleText, subTitle));
        player.sendMessage(Component.text("【ゲーム開始】 あなたの役職は ", NamedTextColor.YELLOW)
                .append(Component.text(role.getDisplayName(), color))
                .append(Component.text(" です。", NamedTextColor.YELLOW)));
        player.sendMessage(Component.text("💡 " + hint, NamedTextColor.GRAY));
    }
}
