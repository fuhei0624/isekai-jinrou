package com.example.isekaijinro.quest;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ActiveQuest {
    private final Location signLocation;
    private final String questName;
    private final QuestType questType;
    private final String rank;
    private final int requiredAmount;
    private int currentAmount;
    private final int rewardEmeralds;
    private final int rewardPoints;
    private final EntityType targetEntity;
    private final Material targetMaterial;
    private boolean inProgress;
    private final List<UUID> participants = new ArrayList<>();

    public ActiveQuest(Location signLocation, String questName, QuestType questType,
                       String rank, int requiredAmount, int rewardEmeralds, int rewardPoints,
                       EntityType targetEntity, Material targetMaterial) {
        this.signLocation = signLocation;
        this.questName = questName;
        this.questType = questType;
        this.rank = rank;
        this.requiredAmount = requiredAmount;
        this.currentAmount = 0;
        this.rewardEmeralds = rewardEmeralds;
        this.rewardPoints = rewardPoints;
        this.targetEntity = targetEntity;
        this.targetMaterial = targetMaterial;
        this.inProgress = false;
    }

    public Location getSignLocation() { return signLocation; }
    public String getQuestName() { return questName; }
    public QuestType getQuestType() { return questType; }
    public String getRank() { return rank; }
    public int getRewardEmeralds() { return rewardEmeralds; }
    public int getRewardPoints() { return rewardPoints; }
    public EntityType getTargetEntity() { return targetEntity; }
    public Material getTargetMaterial() { return targetMaterial; }

    public boolean isInProgress() { return inProgress; }
    public void setInProgress(boolean inProgress) { this.inProgress = inProgress; }

    public void addPlayer(UUID uuid) { if (!participants.contains(uuid)) participants.add(uuid); }
    public void removePlayer(UUID uuid) { participants.remove(uuid); }
    public List<UUID> getParticipants() { return participants; }

    public void addProgress(int amount) { this.currentAmount += amount; }
    public boolean isCompleted() { return currentAmount >= requiredAmount; }
    public int getCurrentAmount() { return currentAmount; }
    public int getRequiredAmount() { return requiredAmount; }
}
