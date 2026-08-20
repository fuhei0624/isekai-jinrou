package com.example.isekaijinro.player;

import com.example.isekaijinro.role.Role;
import org.bukkit.Location;
import java.util.UUID;

public class PlayerData {
    private final UUID uuid;
    private Role role;
    private int emeralds;
    private boolean isAlive;
    private Location roomLocation;
    private String discordId;

    private String nickname;
    private String rank;
    private int contributionPoints;

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
        this.emeralds = 0;
        this.isAlive = true;
        this.rank = "E";
        this.contributionPoints = 0;
    }

    public UUID getUuid() { return uuid; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public int getEmeralds() { return emeralds; }
    public void addEmeralds(int amount) { this.emeralds += amount; }
    public void removeEmeralds(int amount) { this.emeralds = Math.max(0, this.emeralds - amount); }
    public boolean isAlive() { return isAlive; }
    public void setAlive(boolean alive) { isAlive = alive; }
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


    // 次のランクに上がるために必要なポイント
    public int getTargetPoints() {
        switch (rank) {
            case "E": return 100;
            case "D": return 200;
            case "C": return 500;
            case "B": return 1000;
            case "A": return 9999; // AはMAXとする
            default: return 100;
        }
    }

    // ランクアップ処理（貯めたポイントを消費して次のランクへ！）
    public void promoteRank() {
        int cost = getTargetPoints();
        if (this.contributionPoints >= cost) {
            this.contributionPoints -= cost;
        }

        switch (rank) {
            case "E": rank = "D"; break;
            case "D": rank = "C"; break;
            case "C": rank = "B"; break;
            case "B": rank = "A"; break;
        }
    }
}
