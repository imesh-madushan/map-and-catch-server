package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlayerLevelRepository extends JpaRepository<PlayerLevel, Long> {

    Optional<PlayerLevel> findByPlayer_IdAndLevelNoAndStatusIn(
            Long playerId, int levelNo, Collection<AttemptStatus> statuses);

    Optional<PlayerLevel> findByPlayer_IdAndStatus(Long playerId, AttemptStatus status);

    List<PlayerLevel> findByStatusIn(Collection<AttemptStatus> statuses);

    List<PlayerLevel> findByStatusInAndLevelNo(Collection<AttemptStatus> statuses, int levelNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PlayerLevel> findWithLockByPlayer_IdAndLevelNoAndStatusIn(
            Long playerId, int levelNo, Collection<AttemptStatus> statuses);

    boolean existsByPlayer_IdAndLevelNoAndStatus(Long playerId, int levelNo, AttemptStatus status);

    List<PlayerLevel> findByPlayer_IdOrderByLevelNoAsc(Long playerId);

    Optional<PlayerLevel> findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(
            Long playerId, int levelNo, AttemptStatus status);
}
