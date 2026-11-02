package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.PlayerLevel;
import com.uob.mapandcatch.enums.AttemptStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlayerLevelRepository extends JpaRepository<PlayerLevel, Long> {
    Optional<PlayerLevel> findByPlayer_IdAndLevelNoAndStatusIn(Long playerId, int levelNo, Collection<AttemptStatus> statuses);

    Optional<PlayerLevel> findByPlayer_IdAndStatus(Long playerId, AttemptStatus status);

    @Query("""
            select new com.uob.mapandcatch.dto.ApiDtos$LeaderboardEntry(
                    0, p.id, p.displayName, sum(a.points + a.bonusPoints), sum(a.totalTimeSec), sum(a.mistakes), max(a.levelNo))
            from PlayerLevel a join a.player p
            where a.status in :statuses and a.practice = false
            group by p.id, p.displayName
            order by sum(a.points + a.bonusPoints) desc, sum(a.totalTimeSec), sum(a.mistakes), p.displayName, p.id
            """)
    List<ApiDtos.LeaderboardEntry> overallLeaderboard(@Param("statuses") Collection<AttemptStatus> statuses);

    @Query("""
            select new com.uob.mapandcatch.dto.ApiDtos$LeaderboardEntry(
                    0, p.id, p.displayName, sum(a.points + a.bonusPoints), sum(a.totalTimeSec), sum(a.mistakes), a.levelNo)
            from PlayerLevel a join a.player p
            where a.status in :statuses and a.practice = false and a.levelNo = :levelNo
            group by p.id, p.displayName, a.levelNo
            order by sum(a.points + a.bonusPoints) desc, sum(a.totalTimeSec), sum(a.mistakes), p.displayName, p.id
            """)
    List<ApiDtos.LeaderboardEntry> levelLeaderboard(@Param("statuses") Collection<AttemptStatus> statuses, @Param("levelNo") int levelNo);

    @Query("select distinct a.levelNo from PlayerLevel a where a.status in :statuses and a.practice = false order by a.levelNo desc")
    List<Integer> levelsWithScores(@Param("statuses") Collection<AttemptStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PlayerLevel> findWithLockByPlayer_IdAndLevelNoAndStatusIn(Long playerId, int levelNo, Collection<AttemptStatus> statuses);

    boolean existsByPlayer_IdAndLevelNoAndStatus(Long playerId, int levelNo, AttemptStatus status);

    List<PlayerLevel> findByPlayer_IdOrderByLevelNoAsc(Long playerId);

    Optional<PlayerLevel> findFirstByPlayer_IdAndLevelNoAndStatusOrderByIdDesc(Long playerId, int levelNo, AttemptStatus status);
}
