package com.uob.mapandcatch.entity;

import com.uob.mapandcatch.enums.LevelType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.Immutable;

import java.time.Duration;
import java.time.Instant;

@Entity
@Immutable
@Table(name = "level")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Level {

    @Id private Long id;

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

    public int pointsFor(Instant shownAt, Instant answeredAt) {
        double used = Duration.between(shownAt, answeredAt).toMillis() / 1000.0;
        double remaining = Math.max(0, 1 - used / secondsPerRound);
        return (int) Math.round(basePoints + timeBonusPoints * remaining);
    }
}
