package com.example.isekaijinro.player;

import com.example.isekaijinro.role.Role;
import org.bukkit.Location;
import java.util.UUID;

public class PlayerData {
    private final UUID uuid;
    private Role role;
    private int emeralds;
    private boolean isAlive;
    private boolean participating;
    private boolean spectatorPreferred;
    private Location roomLocation;
    private String discordId;

    private String nickname;
    private String rank;
    private int contributionPoints;
    private long lastLobbyReturnTime;

    // 試合MVP用戦績
    private int questsCompleted;
    private double totalDamageDealt;
    private int totalEmeraldsEarned;
    private int demonsKilled;
    private int assassinationsCount;

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
        this.role = Role.ADVENTURER;
        this.emeralds = 0;
        this.isAlive = true;
        this.participating = false;
        this.spectatorPreferred = false;
        this.rank = "E";
        this.contributionPoints = 0;
        this.lastLobbyReturnTime = 0L;
    }

    public UUID getUuid() { return uuid; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public int getEmeralds() { return emeralds; }
    public void addEmeralds(int amount) {
        this.emeralds = Math.max(0, this.emeralds + amount);
        if (amount > 0) this.totalEmeraldsEarned += amount;
    }
    public void receiveTransferEmeralds(int amount) {
        this.emeralds = Math.max(0, this.emeralds + amount);
    }
    public void removeEmeralds(int amount) { this.emeralds = Math.max(0, this.emeralds - amount); }
    public boolean isAlive() { return isAlive; }
    public void setAlive(boolean alive) { isAlive = alive; }
    public boolean isParticipating() { return participating; }
    public void setParticipating(boolean participating) { this.participating = participating; }
    public boolean isSpectatorPreferred() { return spectatorPreferred; }
    public void setSpectatorPreferred(boolean spectatorPreferred) { this.spectatorPreferred = spectatorPreferred; }
    public Location getRoomLocation() { return roomLocation; }
    public void setRoomLocation(Location roomLocation) { this.roomLocation = roomLocation; }
    public String getDiscordId() { return discordId; }
    public void setDiscordId(String discordId) { this.discordId = discordId; }

    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }

    public String getRank() { return rank; }
    public void setRank(String rank) { this.rank = rank; }

    public int getContributionPoints() { return contributionPoints; }
    public void addPoints(int amount) { this.contributionPoints = Math.max(0, this.contributionPoints + amount); }

    public long getLastLobbyReturnTime() { return lastLobbyReturnTime; }
    public void setLastLobbyReturnTime(long lastLobbyReturnTime) { this.lastLobbyReturnTime = lastLobbyReturnTime; }

    public int getQuestsCompleted() { return questsCompleted; }
    public void addQuestCompleted() { this.questsCompleted++; }
    public double getTotalDamageDealt() { return totalDamageDealt; }
    public void addDamageDealt(double dmg) { if (dmg > 0) this.totalDamageDealt += dmg; }
    public int getTotalEmeraldsEarned() { return totalEmeraldsEarned; }
    public int getDemonsKilled() { return demonsKilled; }
    public void addDemonKilled() { this.demonsKilled++; }
    public int getAssassinationsCount() { return assassinationsCount; }
    public void addAssassination() { this.assassinationsCount++; }

    public void resetMatchStats() {
        this.questsCompleted = 0;
        this.totalDamageDealt = 0.0;
        this.totalEmeraldsEarned = 0;
        this.demonsKilled = 0;
        this.assassinationsCount = 0;
    }

    public int getTargetPoints() {
        return switch (rank) {
            case "E" -> 80;
            case "D" -> 160;
            case "C" -> 320;
            case "B" -> 600;
            case "A" -> 9999;
            default -> 80;
        };
    }

    public void promoteRank() {
        int cost = getTargetPoints();
        if (this.contributionPoints >= cost) {
            this.contributionPoints -= cost;
        }
        switch (rank) {
            case "E" -> rank = "D";
            case "D" -> rank = "C";
            case "C" -> rank = "B";
            case "B" -> rank = "A";
        }
    }
}
