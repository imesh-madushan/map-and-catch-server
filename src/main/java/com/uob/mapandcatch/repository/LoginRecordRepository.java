package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.LoginRecord;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface LoginRecordRepository extends JpaRepository<LoginRecord, Long> {
    List<LoginRecord> findByPlayer_IdOrderByLoggedInAtDescIdDesc(Long playerId, Pageable page);

    long countByPlayer_Id(Long playerId);

    @Modifying
    @Query("delete from LoginRecord r where r.player.id = :playerId and r.id not in :keep")
    int deleteAllExcept(@Param("playerId") Long playerId, @Param("keep") Collection<Long> keep);
}
