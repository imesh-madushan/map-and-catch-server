package com.uob.mapandcatch.entity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "login_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "player_id", nullable = false)
    private Player player;

    @Column(nullable = false, length = 45)
    private String ip;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(nullable = false, length = 100)
    private String country;

    @Column(nullable = false, length = 100)
    private String city;

    @Column
    private Double latitude;

    @Column
    private Double longitude;

    @Column(nullable = false, length = 100)
    private String device;

    @Column(name = "logged_in_at", nullable = false)
    private Instant loggedInAt;

    public LoginRecord(
            Player player,
            String ip,
            String countryCode,
            String country,
            String city,
            Double latitude,
            Double longitude,
            String device,
            Instant loggedInAt) {
        this.player = player;
        this.ip = ip;
        this.countryCode = countryCode;
        this.country = country;
        this.city = city;
        this.latitude = latitude;
        this.longitude = longitude;
        this.device = device;
        this.loggedInAt = loggedInAt;
    }
}
