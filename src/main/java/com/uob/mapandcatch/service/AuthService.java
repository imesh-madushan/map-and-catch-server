package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.security.JwtService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final PlayerRepository players;

    private final PasswordEncoder passwords;

    private final JwtService tokens;

    @Transactional
    public ApiDtos.Token register(ApiDtos.Register input) {
        String username = input.username().trim();
        if (players.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is taken");
        }
        Player player =
                players.save(
                        new Player(
                                username,
                                input.displayName().trim(),
                                passwords.encode(input.password())));
        return token(player);
    }

    public ApiDtos.Token login(ApiDtos.Login input) {
        Player player = players.findByUsername(input.username().trim()).orElse(null);
        if (player == null || !passwords.matches(input.password(), player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        return token(player);
    }

    public Player player(long id) {
        return players.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    public ApiDtos.Profile profile(Player player) {
        return new ApiDtos.Profile(
                player.getId(),
                player.getUsername(),
                player.getDisplayName(),
                player.getCreatedAt());
    }

    @Transactional
    public ApiDtos.Profile updateProfile(Player player, ApiDtos.ProfileUpdate input) {
        player.setDisplayName(input.displayName().trim());
        return profile(players.save(player));
    }

    @Transactional
    public void changePassword(Player player, ApiDtos.PasswordUpdate input) {
        if (!passwords.matches(input.currentPassword(), player.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        player.setPasswordHash(passwords.encode(input.newPassword()));
        players.save(player);
    }

    private ApiDtos.Token token(Player player) {
        return new ApiDtos.Token(
                tokens.issue(player),
                player.getId(),
                player.getUsername(),
                player.getDisplayName());
    }
}
