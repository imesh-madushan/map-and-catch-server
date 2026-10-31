package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public check for hosting and monitoring: UP when the database answers, otherwise 503 DOWN. */
@RestController
@RequiredArgsConstructor
public class HealthController {
    private final JdbcTemplate jdbc;

    @GetMapping("/health")
    public ResponseEntity<ApiDtos.Health> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(new ApiDtos.Health("UP"));
        }
        catch (DataAccessException error) {
            return ResponseEntity.status(503).body(new ApiDtos.Health("DOWN"));
        }
    }
}
