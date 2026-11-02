package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.PlayerSession;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PlayerSessionRepository extends JpaRepository<PlayerSession, String> {
    @Query("select s from PlayerSession s where s.player.id = :playerId and s.revokedAt is null and s.expiresAt > :now "
            + "order by s.createdAt desc")
    List<PlayerSession> findActive(@Param("playerId") Long playerId, @Param("now") Instant now);

    Optional<PlayerSession> findByIdAndPlayer_Id(String id, Long playerId);

    @Query("select count(s) > 0 from PlayerSession s where s.id = :id and s.player.id = :playerId "
            + "and s.revokedAt is null and s.expiresAt > :now")
    boolean isActive(@Param("id") String id, @Param("playerId") Long playerId, @Param("now") Instant now);

    @Modifying
    @Query("update PlayerSession s set s.lastSeenAt = :now where s.id = :id and s.lastSeenAt < :before")
    int touch(@Param("id") String id, @Param("now") Instant now, @Param("before") Instant before);

    @Modifying
    @Query("update PlayerSession s set s.location = :location where s.id = :id")
    int setLocation(@Param("id") String id, @Param("location") String location);

    @Modifying
    @Query("delete from PlayerSession s where s.expiresAt < :cutoff or s.revokedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
