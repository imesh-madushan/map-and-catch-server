package com.uob.mapandcatch.security;

import com.uob.mapandcatch.config.SessionProperties;
import com.uob.mapandcatch.entity.Player;

import lombok.RequiredArgsConstructor;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class JwtService {
    private final JwtEncoder encoder;
    private final SessionProperties sessions;

    public Duration lifetime() {
        return Duration.ofDays(sessions.lifetimeDays());
    }

    public String issue(Player player, String sessionId, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("map-and-catch")
                .issuedAt(now)
                .expiresAt(now.plus(lifetime()))
                .id(sessionId)
                .subject(player.getId().toString())
                .claim("username", player.getUsername())
                .claim("ver", player.getTokenVersion())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
