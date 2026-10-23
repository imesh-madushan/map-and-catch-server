package com.uob.mapandcatch.model;

import com.uob.mapandcatch.enums.LevelType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

@Entity
@Immutable
@Table(name = "level")
public class Level {

    @Id
    private Long id;

    @Column(name = "level_no")
    private Integer levelNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private LevelType type;

    @Column(name = "required_correct", nullable = false)
    private int requiredCorrect;

    @Column(name = "seconds_per_round", nullable = false)
    private int secondsPerRound;

    @Column(name = "starting_hearts")
    private Integer startingHearts;

    @Column(name = "base_points", nullable = false)
    private int basePoints;

    @Column(name = "time_bonus_points", nullable = false)
    private int timeBonusPoints;

    @Column(name = "bonus_after_correct")
    private Integer bonusAfterCorrect;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Level() {
    }

    public Long getId() { return id; }
    public Integer getLevelNo() { return levelNo; }
    public LevelType getType() { return type; }
    public int getRequiredCorrect() { return requiredCorrect; }
    public int getSecondsPerRound() { return secondsPerRound; }
    public Integer getStartingHearts() { return startingHearts; }
    public int getBasePoints() { return basePoints; }
    public int getTimeBonusPoints() { return timeBonusPoints; }
    public Integer getBonusAfterCorrect() { return bonusAfterCorrect; }
    public Instant getCreatedAt() { return createdAt; }
}
