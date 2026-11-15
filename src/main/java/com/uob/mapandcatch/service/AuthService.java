package com.uob.mapandcatch.service;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.repository.PlayerRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    // BCrypt only reads the first 72 bytes of a password.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final PlayerRepository players;
    private final PasswordEncoder passwords;
    private final JwtService tokens;
    private final SessionService sessions;

    /** Where a sign in came from. Only the session list shows it. */
    public record Origin(String ip, String userAgent) {
        /** For code that has no web request, such as tests and the local demo seed. The web path never uses it. */
        public static final Origin UNKNOWN = new Origin("unknown", null);
    }

    /**
     * Shortcut for tests and the local demo seed, which have no web request, so no address or browser. The web path
     * calls the two argument method. This one calls it from inside the class, so it skips its @Transactional.
     */
    public ApiDtos.Token register(ApiDtos.Register input) {
        return register(input, Origin.UNKNOWN);
    }

    @Transactional
    public ApiDtos.Token register(ApiDtos.Register input, Origin origin) {
        String username = input.username().trim();
        requireUsablePassword(input.password());

        if (players.existsByUsernameIgnoreCase(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is taken");
        }

        Player player = new Player(username, input.displayName().trim(), passwords.encode(input.password()));
        return token(players.save(player), origin);
    }

    /** Shortcut used only by tests, which sign in without a web request. Like register, it skips @Transactional. */
    public ApiDtos.Token login(ApiDtos.Login input) {
        return login(input, Origin.UNKNOWN);
    }

    @Transactional
    public ApiDtos.Token login(ApiDtos.Login input, Origin origin) {
        Player player = players.findByUsernameIgnoreCase(input.username().trim()).orElse(null);

        if (player == null || tooLong(input.password()) || !passwords.matches(input.password(), player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        return token(player, origin);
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
    public void changePassword(Player player, String sessionId, ApiDtos.PasswordUpdate input) {
        requireUsablePassword(input.newPassword());
        sessions.requireSeasoned(sessionId, player.getId());

        if (tooLong(input.currentPassword()) || !passwords.matches(input.currentPassword(), player.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }

        player.changePassword(passwords.encode(input.newPassword()));
        players.save(player);
        sessions.revokeAll(player.getId(), sessionId);
    }

    private boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private void requireUsablePassword(String password) {
        if (tooLong(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is too long");
        }
    }

    private ApiDtos.Token token(Player player, Origin origin) {
        String sessionId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        sessions.start(sessionId, player, origin.ip(), DeviceLabel.of(origin.userAgent()), now.plus(tokens.lifetime()));
        return new ApiDtos.Token(tokens.issue(player, sessionId, now), player.getId(), player.getUsername(), player.getDisplayName());
    }
}
