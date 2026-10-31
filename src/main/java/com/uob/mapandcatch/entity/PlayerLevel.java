package com.uob.mapandcatch.entity;

import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.enums.BonusStatus;
import com.uob.mapandcatch.enums.LevelType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "player_level")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlayerLevel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Column(name = "level_no", nullable = false)
    private int levelNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "level_id", nullable = false)
    private Level level;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private AttemptStatus status;

    @Column(name = "hearts_remaining", nullable = false)
    private int heartsRemaining;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "mistakes", nullable = false)
    private int mistakes;

    @Column(name = "points", nullable = false)
    private int points;

    @Column(name = "bonus_points", nullable = false)
    private int bonusPoints;

    @Column(name = "total_time_sec", nullable = false)
    private int totalTimeSec;

    @Enumerated(EnumType.STRING)
    @Column(name = "bonus_status", nullable = false, length = 10)
    private BonusStatus bonusStatus;

    @Column(name = "practice", nullable = false)
    private boolean practice;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "reset_at")
    private Instant resetAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public PlayerLevel(Player player, Level level, int levelNo) {
        if (level.getType() == LevelType.BONUS) {
            throw new IllegalArgumentException("A bonus settings row cannot start a level");
        }
        this.player = player;
        this.level = level;
        this.levelNo = levelNo;
        this.status = AttemptStatus.IN_PROGRESS;
        this.heartsRemaining = level.getStartingHearts();
        this.bonusStatus = BonusStatus.NONE;
        this.startedAt = Instant.now();
    }
}
