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

import java.time.Instant;

@Entity
@Table(name = "player_level")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlayerLevel {
    public static final int WORLD_HEARTS_LOST = 1;
    public static final int BONUS_HEARTS_LOST = 2;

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

    public PlayerLevel(Player player, Level level, int levelNo, boolean practice) {
        if (level.getType() == LevelType.BONUS) {
            throw new IllegalArgumentException("A bonus settings row cannot start a level");
        }

        this.player = player;
        this.level = level;
        this.levelNo = levelNo;
        this.practice = practice;
        this.status = AttemptStatus.IN_PROGRESS;
        this.heartsRemaining = level.getStartingHearts();
        this.bonusStatus = BonusStatus.NONE;
        this.startedAt = Instant.now();
    }

    public void loseHearts(int hearts, Instant at) {
        if (hearts < 1) {
            throw new IllegalArgumentException("Heart loss must be positive");
        }

        mistakes++;
        heartsRemaining = Math.max(0, heartsRemaining - hearts);

        if (heartsRemaining == 0) {
            reset(at);
        }
    }

    public void recordCorrectAnswer(int gained, Instant now) {
        points += gained;
        correctCount++;

        if (correctCount >= level.getRequiredCorrect()) {
            status = AttemptStatus.COMPLETED;
            completedAt = now;
        }
        else if (bonusStatus == BonusStatus.NONE && correctCount >= level.getBonusAfterCorrect()) {
            bonusStatus = heartsRemaining >= BONUS_HEARTS_LOST ? BonusStatus.PENDING : BonusStatus.DONE;
        }
    }

    public void addBonusPoints(int gained) {
        bonusPoints += gained;
    }

    public void startBonus() {
        bonusStatus = BonusStatus.ACTIVE;
    }

    public void finishBonus() {
        bonusStatus = BonusStatus.DONE;
    }

    public void reset(Instant at) {
        status = AttemptStatus.RESET;
        resetAt = at;
    }

    public void addPlayTime(long seconds) {
        totalTimeSec += (int) Math.min(seconds, Integer.MAX_VALUE - totalTimeSec);
    }
}
