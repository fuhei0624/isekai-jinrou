package com.example.isekaijinro.quest;

import com.example.isekaijinro.world.ArenaType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ActiveQuest {
    private final int questId;
    private final Location signLocation;
    private final String questName;
    private final QuestType questType;
    private final String rank;
    private final int requiredAmount;
    private int currentAmount;
    private final int rewardEmeralds;
    private final int rewardPoints;
    private final int gaugeReward;
    private final EntityType targetEntity;
    private final Material targetMaterial;
    private final ArenaType arenaType;
    private final boolean nightOnly;
    private final int maxPlayers;
    private boolean inProgress;
    private final List<UUID> participants = new ArrayList<>();

    public ActiveQuest(int questId, Location signLocation, String questName, QuestType questType,
                       String rank, int requiredAmount, int rewardEmeralds, int rewardPoints,
                       int gaugeReward, EntityType targetEntity, Material targetMaterial,
                       ArenaType arenaType, boolean nightOnly, int maxPlayers) {
        this.questId = questId;
        this.signLocation = signLocation;
        this.questName = questName;
        this.questType = questType;
        this.rank = rank;
        this.requiredAmount = requiredAmount;
        this.currentAmount = 0;
        this.rewardEmeralds = rewardEmeralds;
        this.rewardPoints = rewardPoints;
        this.gaugeReward = gaugeReward;
        this.targetEntity = targetEntity;
        this.targetMaterial = targetMaterial;
        this.arenaType = arenaType;
        this.nightOnly = nightOnly;
        this.maxPlayers = Math.max(1, maxPlayers);
        this.inProgress = false;
    }

    public int getQuestId() { return questId; }
    public Location getSignLocation() { return signLocation; }
    public String getQuestName() { return questName; }
    public QuestType getQuestType() { return questType; }
    public String getRank() { return rank; }
    public int getRewardEmeralds() { return rewardEmeralds; }
    public int getRewardPoints() { return rewardPoints; }
    public int getGaugeReward() { return gaugeReward; }
    public EntityType getTargetEntity() { return targetEntity; }
    public Material getTargetMaterial() { return targetMaterial; }
    public ArenaType getArenaType() { return arenaType; }
    public boolean isNightOnly() { return nightOnly; }
    public int getMaxPlayers() { return maxPlayers; }
    public boolean isFull() { return participants.size() >= maxPlayers; }

    public boolean isInProgress() { return inProgress; }
    public void setInProgress(boolean inProgress) { this.inProgress = inProgress; }

    public void addPlayer(UUID uuid) { if (!participants.contains(uuid)) participants.add(uuid); }
    public void removePlayer(UUID uuid) { participants.remove(uuid); }
    public List<UUID> getParticipants() { return participants; }

    public void addProgress(int amount) { this.currentAmount += amount; }
    public void setProgress(int value) { this.currentAmount = value; }
    public boolean isCompleted() { return currentAmount >= requiredAmount; }
    public int getCurrentAmount() { return currentAmount; }
    public int getRequiredAmount() { return requiredAmount; }
}
