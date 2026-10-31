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

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class AuthService {
    // BCrypt only reads the first 72 bytes of a password.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final PlayerRepository players;
    private final PasswordEncoder passwords;
    private final JwtService tokens;

    @Transactional
    public ApiDtos.Token register(ApiDtos.Register input) {
        String username = input.username().trim();
        requireUsablePassword(input.password());

        if (players.existsByUsernameIgnoreCase(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is taken");
        }

        Player player = new Player(username, input.displayName().trim(), passwords.encode(input.password()));
        return token(players.save(player));
    }

    public ApiDtos.Token login(ApiDtos.Login input) {
        Player player = players.findByUsernameIgnoreCase(input.username().trim()).orElse(null);

        if (player == null || tooLong(input.password()) || !passwords.matches(input.password(), player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        return token(player);
    }

    public Player player(long id) {
        return players.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    public ApiDtos.Profile profile(Player player) {
        return new ApiDtos.Profile(player.getId(), player.getUsername(), player.getDisplayName(), player.getCreatedAt());
    }

    @Transactional
    public ApiDtos.Profile updateProfile(Player player, ApiDtos.ProfileUpdate input) {
        player.setDisplayName(input.displayName().trim());
        return profile(players.save(player));
    }

    @Transactional
    public void changePassword(Player player, ApiDtos.PasswordUpdate input) {
        requireUsablePassword(input.newPassword());

        if (tooLong(input.currentPassword()) || !passwords.matches(input.currentPassword(), player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }

        player.setPasswordHash(passwords.encode(input.newPassword()));
        players.save(player);
    }

    private boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private void requireUsablePassword(String password) {
        if (tooLong(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is too long");
        }
    }

    private ApiDtos.Token token(Player player) {
        return new ApiDtos.Token(tokens.issue(player), player.getId(), player.getUsername(), player.getDisplayName());
    }
}
