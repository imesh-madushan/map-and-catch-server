package com.uob.mapandcatch.entity;

import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.QuestionType;
import com.uob.mapandcatch.enums.RoundStatus;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "game_round")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GameRound {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_level_id", nullable = false)
    private PlayerLevel playerLevel;

    @Column(name = "round_no", nullable = false)
    private int roundNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "game_type", nullable = false, length = 12)
    private GameType gameType;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 24)
    private QuestionType questionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RoundStatus status;

    @Column(nullable = false, length = 300)
    private String prompt;

    @Column(name = "image_url", columnDefinition = "text")
    private String imageUrl;

    @Column(name = "question_data", nullable = false, columnDefinition = "text")
    private String questionData;

    @Column(name = "answer_data", nullable = false, columnDefinition = "text")
    private String answerData;

    @Column(name = "prepared_at", nullable = false)
    private Instant preparedAt;

    @Column(name = "shown_at")
    private Instant shownAt;

    @Column(name = "deadline_at")
    private Instant deadlineAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Version
    @Column(nullable = false)
    private long version;

    public GameRound(
            PlayerLevel playerLevel,
            int roundNo,
            GameType gameType,
            QuestionType questionType,
            String prompt,
            String imageUrl,
            String questionData,
            String answerData,
            Instant preparedAt) {
        this.playerLevel = playerLevel;
        this.roundNo = roundNo;
        this.gameType = gameType;
        this.questionType = questionType;
        this.status = RoundStatus.PREPARED;
        this.prompt = prompt;
        this.imageUrl = imageUrl;
        this.questionData = questionData;
        this.answerData = answerData;
        this.preparedAt = preparedAt;
    }

    public void start(Instant now, int seconds) {
        this.status = RoundStatus.ACTIVE;
        this.shownAt = now;
        this.deadlineAt = now.plusSeconds(seconds);
    }
}
