package com.uob.mapandcatch.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** One sign in of a player. Its id is the id of the token it belongs to. */
@Entity
@Table(name = "player_session")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlayerSession {
    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(nullable = false, length = 45)
    private String ip;

    @Column(nullable = false, length = 200)
    private String location = "";

    @Column(nullable = false, length = 100)
    private String device;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public PlayerSession(String id, Player player, Instant createdAt, Instant expiresAt, String ip, String device) {
        this.id = id;
        this.player = player;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.lastSeenAt = createdAt;
        this.ip = ip;
        this.device = device;
    }

    public void end(Instant now) {
        this.revokedAt = now;
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }
}
