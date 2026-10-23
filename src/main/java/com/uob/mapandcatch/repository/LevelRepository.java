package com.uob.mapandcatch.repository;

import com.uob.mapandcatch.entity.Level;
import com.uob.mapandcatch.enums.LevelType;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LevelRepository extends JpaRepository<Level, Long> {

    Optional<Level> findByLevelNoAndType(int levelNo, LevelType type);

    Optional<Level> findFirstByTypeAndLevelNoLessThanEqualOrderByLevelNoDesc(
            LevelType type, int levelNo);

    Optional<Level> findByTypeAndLevelNoIsNull(LevelType type);
}
