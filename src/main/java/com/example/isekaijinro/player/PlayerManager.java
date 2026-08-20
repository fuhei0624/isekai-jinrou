package com.example.isekaijinro.player;

import com.example.isekaijinro.role.DemonActionManager;
import com.example.isekaijinro.role.Role;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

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

    public void resetAll() {
        for (PlayerData data : playerDataMap.values()) {
            data.setRole(Role.ADVENTURER);
            data.removeEmeralds(data.getEmeralds());
            data.setRank("E");
            data.addPoints(-data.getContributionPoints());
            data.setAlive(true);

            Player p = Bukkit.getPlayer(data.getUuid());
            if (p != null) p.getInventory().clear();
        }
    }

    public void assignRoles(int demonCount, int madmanCount, int homunculusChance) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            addPlayer(p);
            p.getInventory().clear();
        }

        List<PlayerData> participants = new ArrayList<>(playerDataMap.values());
        Collections.shuffle(participants);

        int demonsAssigned = 0;
        int madmenAssigned = 0;
        boolean homunculusAssigned = false;

        if (homunculusChance > 0 && new Random().nextInt(100) < homunculusChance) {
            homunculusAssigned = true;
        }

        for (PlayerData data : participants) {
            Player player = Bukkit.getPlayer(data.getUuid());
            if (player == null) continue;

            if (demonsAssigned < demonCount) {
                data.setRole(Role.DEMON);
                demonsAssigned++;
                sendRoleNotification(player, Role.DEMON, NamedTextColor.RED);
                player.getInventory().addItem(DemonActionManager.createMagicBook());
                player.sendMessage(Component.text("あなたの手元に『暗殺の魔導書』が具現化した...", NamedTextColor.DARK_PURPLE));
            } else if (madmenAssigned < madmanCount) {
                data.setRole(Role.MADMAN);
                madmenAssigned++;
                sendRoleNotification(player, Role.MADMAN, NamedTextColor.GOLD);
            } else if (homunculusAssigned) {
                data.setRole(Role.HOMUNCULUS);
                homunculusAssigned = false;
                sendRoleNotification(player, Role.HOMUNCULUS, NamedTextColor.LIGHT_PURPLE);
            } else {
                data.setRole(Role.ADVENTURER);
                sendRoleNotification(player, Role.ADVENTURER, NamedTextColor.GREEN);
            }

            data.setAlive(true);
        }
    }

    private void sendRoleNotification(Player player, Role role, NamedTextColor color) {
        Component titleText = Component.text(role.getDisplayName(), color);
        Component subTitle = Component.text("あなたの役職です", NamedTextColor.WHITE);
        player.showTitle(Title.title(titleText, subTitle));
        player.sendMessage(Component.text("【ゲーム開始】 あなたの役職は ", NamedTextColor.YELLOW)
                .append(Component.text(role.getDisplayName(), color)).append(Component.text(" です。")));
    }
}
