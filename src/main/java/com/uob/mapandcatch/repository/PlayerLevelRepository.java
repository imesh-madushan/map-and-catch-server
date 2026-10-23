package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.enums.AttemptStatus;
import com.uob.mapandcatch.model.PlayerLevel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlayerLevelRepository extends JpaRepository<PlayerLevel, Long> {
    Optional<PlayerLevel> findByPlayer_IdAndLevelNoAndStatusIn(
            Long playerId, int levelNo, Collection<AttemptStatus> statuses);

    Optional<PlayerLevel> findByPlayer_IdAndStatus(Long playerId, AttemptStatus status);

    List<PlayerLevel> findByStatusIn(Collection<AttemptStatus> statuses);

    List<PlayerLevel> findByStatusInAndLevelNo(Collection<AttemptStatus> statuses, int levelNo);
}
