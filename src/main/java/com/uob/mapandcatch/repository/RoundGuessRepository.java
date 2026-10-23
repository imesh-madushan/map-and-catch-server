package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.RoundGuess;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoundGuessRepository extends JpaRepository<RoundGuess, Long> {

    List<RoundGuess> findByRound_Id(Long roundId);
}
