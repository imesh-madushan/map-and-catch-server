package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.GameRound;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.RoundStatus;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface GameRoundRepository extends JpaRepository<GameRound, Long> {
    Optional<GameRound> findFirstByPlayerLevel_IdAndStatus(Long attemptId, RoundStatus status);

    long countByPlayerLevel_Id(Long attemptId);

    List<GameRound> findByGameTypeAndPreparedAtBeforeAndAnswerDataNot(GameType type, Instant cutoff, String answerData);

    List<GameRound> findByStatusAndPreparedAtBefore(RoundStatus status, Instant cutoff);
}
