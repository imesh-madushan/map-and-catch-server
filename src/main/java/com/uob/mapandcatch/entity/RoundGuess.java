package com.uob.mapandcatch.entity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "round_guess", uniqueConstraints = @UniqueConstraint(columnNames = {"round_id", "request_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoundGuess {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false)
    private GameRound round;

    @Column(name = "submitted_answer", nullable = false, columnDefinition = "text")
    @Setter
    private String submittedAnswer;

    @Column(nullable = false)
    private boolean correct;

    @Column(name = "hearts_lost", nullable = false)
    private int heartsLost;

    @Column(name = "points_earned", nullable = false)
    private int pointsEarned;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "request_id", length = 64)
    private String requestId;

    public RoundGuess(
            GameRound round,
            String submittedAnswer,
            boolean correct,
            int heartsLost,
            int pointsEarned,
            Instant submittedAt,
            String requestId) {
        this.round = round;
        this.submittedAnswer = submittedAnswer;
        this.correct = correct;
        this.heartsLost = heartsLost;
        this.pointsEarned = pointsEarned;
        this.submittedAt = submittedAt;
        this.requestId = requestId;
    }
}
