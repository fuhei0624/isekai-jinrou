package com.example.isekaijinro.combat;

import com.example.isekaijinro.core.GameManager;
import com.example.isekaijinro.player.PlayerData;
import com.example.isekaijinro.player.PlayerManager;
import com.example.isekaijinro.role.Role;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class DeathManager implements Listener {

    private final PlayerManager playerManager;
    private final GameManager gameManager;

    public DeathManager(PlayerManager playerManager, GameManager gameManager) {
        this.playerManager = playerManager;
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();

        PlayerData victimData = playerManager.getPlayerData(victim.getUniqueId());
        if (victimData != null) {
            victimData.setAlive(false);
        }

        if (killer != null && killer != victim) {
            PlayerData killerData = playerManager.getPlayerData(killer.getUniqueId());

            if (victimData != null && killerData != null) {
                int victimMoney = victimData.getEmeralds();
                int stolenAmount = victimMoney / 2;

                if (stolenAmount > 0) {
                    victimData.removeEmeralds(stolenAmount);
                    killerData.addEmeralds(stolenAmount);
                    killer.sendMessage(Component.text("対象をキルし、所持金 " + stolenAmount + "E を奪い取りました！", NamedTextColor.GOLD));
                }

                // 同士討ちペナルティ：冒険者(村人)を、魔族以外が殺した場合
                if (victimData.getRole() == Role.ADVENTURER && killerData.getRole() != Role.DEMON) {
                    killerData.setRank("E");
                    killerData.addPoints(-killerData.getContributionPoints()); // 貢献度を0に
                    killer.sendMessage(Component.text("仲間の冒険者を手にかけた！ギルドの信頼を失い、ランクがEに転落した...", NamedTextColor.DARK_RED));
                    killer.playSound(killer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.5f);
                }
            }
        }

        List<ItemStack> drops = new ArrayList<>(event.getDrops());
        event.getDrops().clear();

        Location loc = victim.getLocation();
        Block block = loc.getBlock();
        block.setType(Material.BARREL);

        if (block.getState() instanceof org.bukkit.block.Barrel barrel) {
            Inventory barrelInv = barrel.getInventory();
            for (ItemStack item : drops) {
                if (item != null && item.getType() != Material.AIR) {
                    barrelInv.addItem(item);
                }
            }
        }
        event.deathMessage(null);

        gameManager.checkWinCondition();
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        player.setGameMode(GameMode.SPECTATOR);
    }
}
