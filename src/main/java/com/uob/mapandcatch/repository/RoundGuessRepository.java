package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.RoundGuess;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoundGuessRepository extends JpaRepository<RoundGuess, Long> {
    List<RoundGuess> findByRound_Id(Long roundId);

    Optional<RoundGuess> findByRound_IdAndRequestId(Long roundId, String requestId);
}
