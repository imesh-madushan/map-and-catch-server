package com.uob.mapandcatch.model;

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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "player_level")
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

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "reset_at")
    private Instant resetAt;

    @Column(name = "current_question_id")
    private UUID currentQuestionId;

    @Column(name = "current_image_url", columnDefinition = "text")
    private String currentImageUrl;

    @Column(name = "current_fish")
    private Integer currentFish;

    @Column(name = "current_chest")
    private Integer currentChest;

    @Column(name = "question_shown_at")
    private Instant questionShownAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected PlayerLevel() {
    }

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

    public Long getId() { return id; }
    public Player getPlayer() { return player; }
    public int getLevelNo() { return levelNo; }
    public Level getLevel() { return level; }
    public AttemptStatus getStatus() { return status; }
    public int getHeartsRemaining() { return heartsRemaining; }
    public int getCorrectCount() { return correctCount; }
    public int getMistakes() { return mistakes; }
    public int getPoints() { return points; }
    public int getBonusPoints() { return bonusPoints; }
    public int getTotalTimeSec() { return totalTimeSec; }
    public BonusStatus getBonusStatus() { return bonusStatus; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getResetAt() { return resetAt; }
    public UUID getCurrentQuestionId() { return currentQuestionId; }
    public String getCurrentImageUrl() { return currentImageUrl; }
    public Integer getCurrentFish() { return currentFish; }
    public Integer getCurrentChest() { return currentChest; }
    public Instant getQuestionShownAt() { return questionShownAt; }
    public long getVersion() { return version; }

    public void setStatus(AttemptStatus status) { this.status = status; }
    public void setHeartsRemaining(int heartsRemaining) { this.heartsRemaining = heartsRemaining; }
    public void setCorrectCount(int correctCount) { this.correctCount = correctCount; }
    public void setMistakes(int mistakes) { this.mistakes = mistakes; }
    public void setPoints(int points) { this.points = points; }
    public void setBonusPoints(int bonusPoints) { this.bonusPoints = bonusPoints; }
    public void setTotalTimeSec(int totalTimeSec) { this.totalTimeSec = totalTimeSec; }
    public void setBonusStatus(BonusStatus bonusStatus) { this.bonusStatus = bonusStatus; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public void setResetAt(Instant resetAt) { this.resetAt = resetAt; }
    public void setCurrentQuestionId(UUID currentQuestionId) { this.currentQuestionId = currentQuestionId; }
    public void setCurrentImageUrl(String currentImageUrl) { this.currentImageUrl = currentImageUrl; }
    public void setCurrentFish(Integer currentFish) { this.currentFish = currentFish; }
    public void setCurrentChest(Integer currentChest) { this.currentChest = currentChest; }
    public void setQuestionShownAt(Instant questionShownAt) { this.questionShownAt = questionShownAt; }
}
