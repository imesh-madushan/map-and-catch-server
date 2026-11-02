# Map & Catch backend

Java 21, Spring Boot, JPA and Flyway. The migrations and the tests both use PostgreSQL. Copy `.env.example` to `.env` and set the database credentials, a random JWT secret of at least 32 bytes, and the REST Countries API key. Never commit `.env`.

Every setting in `.env.example` is required, and nothing has a built-in default: the database address, the ports, the country and Fish API addresses, the allowed web addresses and the mode. The server stops at startup and names any setting that is missing or empty.

The single Maven project uses `controller`, `dto`, `entity`, `enums`, `repository`, `service`, `client`, `security`, `config`, and `exception` packages under `com.uob.mapandcatch`. Spring Security verifies bearer tokens before controllers run. Controllers get the verified player ID through `CurrentPlayer`; `JwtService` issues tokens during registration and login. Business errors use a common response with `timestamp`, `status`, `code`, `message`, and `path`.

## Authenticated requests

Registration and login answer with `playerId`, `username` and `displayName`. The token is **never** in the body: it arrives only as the httpOnly cookie `mc_session` (`Set-Cookie`), so scripts on a web page cannot read it. A browser app sends the cookie by itself (use `credentials: 'include'`). Other clients, such as Postman, tests or a phone app, read the token from the `Set-Cookie` header and send it as `Authorization: Bearer <token>`. If both are sent, the header wins. A sign in lasts `SESSION_LIFETIME_DAYS` (7) days, for the token, the session and the cookie alike.

The cookie is `HttpOnly`, `Path=/`, and `Secure` and `SameSite` follow `COOKIE_SECURE` and `COOKIE_SAME_SITE`. Use `Lax` when the web app and the API share one site, for example `app.example.com` and `api.example.com`. `None` is only for different sites and needs `COOKIE_SECURE=true`. The API allows credentials only for the origins in `CORS_ALLOWED_ORIGINS`, and a browser request from any other origin is refused (403), which also stops other sites from using the cookie.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/auth/register` | `username`, `displayName`, `password` |
| POST | `/auth/login` | `username`, `password` |
| POST | `/auth/logout` | Ends this session on the server and clears the cookie. Always answers 204, even when there is nothing to end, so a stale cookie can always be cleared |
| GET, PUT | `/me` | Read or change display name |
| PUT | `/me/password` | `currentPassword`, `newPassword` (8 to 72 characters); ends all older sessions |
| GET | `/me/logins` | The latest 10 sign ins, newest first: `ip`, `location` (such as "New York, United States"), `countryCode`, `latitude`, `longitude`, `device` and `at` |
| GET | `/me/events` | A live stream (Server-Sent Events, `text/event-stream`) of the signed in player. A `ready` event opens it, a `login` event arrives at once when someone else signs in to the account. At most 5 open streams per player, otherwise 429 |
| GET | `/me/sessions` | Where the account is signed in, newest first: `id`, `current` (true for the caller), `device`, `location`, `ip`, `startedAt`, `lastSeenAt`, plus `olderAllowedAt`, the time from which this session may sign out older ones |
| DELETE | `/me/sessions/{id}` | Signs one session out. Its token stops working at once and its stream gets a `signed-out` event. Needs no body for the caller's own session or a newer one. An older one needs `{"password": "..."}` and a session at least `SESSION_COOLING_OFF_MINUTES` old, otherwise 403. Another player's session is 404 |
| DELETE | `/me/sessions` | Signs out every other session. Body `{"password": "..."}`, and the same age rule as above |
| GET | `/levels` | Level settings and the player's progress: `state`, `heartsRemaining`, `correctCount`, `mistakes`, `points` and `totalTimeSec` |
| POST | `/levels/{number}/start` | Start, resume, or fetch the next World round |
| POST | `/levels/{number}/reset` | Restart an unfinished level (repeating it before anything is played returns the same fresh attempt) |
| POST | `/levels/{number}/replay` | Plays a completed level again. Body `{"confirmClear": true}` is required, otherwise 400. The finished attempt becomes RESET, so its points (and Fish bonus points) leave the total and the leaderboard, and a fresh attempt with full hearts starts. Only what the new attempt earns counts. Another level in progress, or a level that is not completed, gives 409. Repeating it before anything is played returns the same fresh attempt |
| POST | `/game/rounds/{roundId}/ready` | Start the timer for a prepared question and reveal it |
| POST | `/game/answer` | `roundId`, `choice`, `requestId` |
| POST | `/game/bonus/{levelNo}/play` | Prepare the Fish bonus image (call `ready` to start it) |
| POST | `/game/bonus/{levelNo}/skip` | Skip pending bonus |
| POST | `/game/bonus/{levelNo}/leave` | Leave the active bonus on purpose and lose two hearts |
| POST | `/game/bonus/answer` | `roundId`, `fish`, `chest`, `requestId` |
| GET | `/health` | Public. `{"status":"UP"}` when the database answers, otherwise 503 with `DOWN` |
| GET | `/leaderboard?level=1` | Overall or numbered-level ranking with `rank`, `points`, `totalTimeSec` and `mistakes`. `levelNo` is the level of a numbered ranking, and in the overall ranking the highest level the player reached. A level outside 1 to 1000 is 400 |
| GET | `/leaderboard/levels` | The level numbers that have scores, highest first |

A new question is first returned as `PREPARED`: only `imageUrl` is sent, `prompt` and `options` are empty and there is no timer. The browser preloads the image, enables a Ready button, and calls `/game/rounds/{roundId}/ready`. The server then sets `shownAt` and `deadlineAt` and returns the full question. Calling Ready again keeps the same deadline. A prepared round costs no hearts, is returned again on resume, and is released after five minutes without Ready.

Every answer needs a `requestId` (any unique text up to 64 characters, for example a UUID). Create a new one for each click or guess and reuse the same one only when you resend a request after a network failure. The server saves it with the guess; a repeated `requestId` returns the saved result without charging a heart or awarding points again, even after the round has closed.

The browser displays `deadlineAt` but the server decides whether an answer was timely. A correct World answer closes the round. A wrong answer costs one heart and keeps the same round open. Call `/levels/{number}/start` after a closed round to receive the next question. A pending Fish offer has no question until the player chooses. A refresh or reopened page never costs hearts: calling `start` returns the same running round with the same `deadlineAt`, and the timer keeps running while the page was away. This is the same for World and Fish rounds. A Fish bonus costs two hearts only when the player presses Leave, answers wrongly, or returns after the deadline (one loss, settled once); leaving before Ready costs nothing.

The browser origins allowed to call the API are set with `mapandcatch.cors.allowed-origins` (a comma separated list, default the Vite dev addresses on ports 5173 and 5174, for `localhost` and `127.0.0.1`). For hosting, set `MAPANDCATCH_CORS_ALLOWED_ORIGINS` to your frontend address.

The server listens on the port set by `PORT` in `.env` (default 8080). Clients use `http://localhost:<PORT>`.

Requests are rate limited. Login and register allow 10 requests per minute per client address, everything under `/game` and `/levels` allows 120 per minute per player, and the calls that check the password (`PUT /me/password` and the sign out calls under `/me/sessions`) allow 5 per minute per player (`mapandcatch.rate-limit.*` in `application.properties`; set `mapandcatch.rate-limit.enabled=false` to turn it off). Over the limit the server answers 429 with code `RATE_LIMITED` and a `Retry-After` header in seconds. Counts are kept in memory and reset when the server restarts; the client address is the direct connection address, so behind a reverse proxy the proxy address is used until forwarded headers are configured.

Every successful login is announced inside the server as a `LoginSucceeded` event. Two listeners hear it and run in the background, so a slow location lookup never delays the login: one saves the sign in in `login_history` (the latest 10 per player are kept) with the country and city of the IP address, the other pushes a `login` event to the player's other open streams, except the session that just signed in. The location comes from the IP location service at `GEOIP_API_URL` (`GET {address}/{ip}`, JSON). Addresses of the local machine or network are never sent to it and show as "Local network", answers are kept for a day, and any failure shows "Unknown location". The address is the direct connection address, as in the rate limit. In the local environment an `X-Demo-IP` header can stand in for it, so a developer on one computer can show a sign in from abroad. The live stream ends when its token expires or the password is changed, and the list of open streams is kept in memory, so it works for one server.

Usernames are case-insensitive: `Imesh` and `imesh` are the same account, and the spelling typed at registration is kept. Passwords may be 8 to 72 characters (and at most 72 bytes). Changing the password makes every older token, including the one used for the change, return 401, so the client logs in again with the new password.

The leaderboard orders players by more points, then less total playing time, then fewer mistakes. Players equal on all three share the same `rank` (1, 1, 3) and are listed alphabetically. RESET attempts are never counted.

The server runs in one of two environments, set with `ENVIRONMENT` in `.env` (`local` or `production`, no default). Both use the real country API and the real Fish API. `production` uses the database `map_and_catch`. `local` uses its own database, `map_and_catch_local`, which is created on first start, so real players and real progress are never touched. In `local` the question also carries an `answer` field with the correct answer once the player pressed Ready, so developers can test without guessing; production never sends it. Because of that the server refuses to start in `local` when `CORS_ALLOWED_ORIGINS` lists anything but localhost addresses. Local play counts on the local leaderboard like any other, because `local` has its own database. Both environments use the same port (`PORT`). The environment is logged when the server starts.

In `local` the server also creates a demo player once, on a database that does not have it yet: username `demo`, password `demo1234`, with levels 1 and 2 finished, so you land on level 3. Eight more players (same password) have finished between 1 and 5 levels, each with their own pace and mistakes, so the local leaderboard looks real and no two scores match. It is never created in production, and `LOCAL_SEED=false` turns it off. Restarts keep any progress made afterwards, and `LOCAL_RESET=true` brings the demo player back. Data every environment needs, such as the level settings, stays in the Flyway migrations.

Local data stays between restarts. To empty it, start once with `LOCAL_RESET=true`: the local database is dropped and created again empty. `LOCAL_RESET` is ignored in production and only ever touches a database whose name ends in `_local`. Remove it before the next start.

Only public choices and image URLs appear in API responses. Correct answers stay in `game_round.answer_data`. Country question data is cleared before the provider's three-day retention limit. The backend requires the country API key for World questions; an upstream failure creates no timed round and removes no hearts. The country and Fish calls run outside any database transaction, so a slow provider does not block the player's other requests. If loading fails for a level that was just started, the level stays started and the next `start` call tries again.

## Sessions

Every login and registration creates a row in `player_session`. Its id is the `jti` claim of the token, so a token only works while its session is active (not signed out, not expired). Every request checks this, and `last_seen_at` is refreshed at most every 5 minutes. Tokens issued before this table existed have no session and stop working, so everyone signs in once more. `login_history` stays as the record of past sign ins, `player_session` is the live state, and signed out or expired rows are deleted after 7 days.

Signing out is limited so that someone who only just got into the account cannot throw the owner out of it: a session may always sign itself out and may sign out a newer one at once ("not me?"), but signing out an older session, signing out all others, and changing the password need a session that is at least `SESSION_COOLING_OFF_MINUTES` old and the account password. A password change signs out every session. Signing a session out publishes a `SessionRevoked` event, and a listener pushes `signed-out` to that session's stream and closes it, so its page returns to the sign in screen without waiting.

## Running

On Windows, `.\mvnw.cmd spring-boot:run` starts the server. Flyway adds tables on the first successful PostgreSQL connection and applies new migrations on later starts. `.\mvnw.cmd test` needs PostgreSQL running and your `.env` credentials. The tests use their own database, `map_and_catch_test`, which is created if missing and migrated by Flyway, so your real `map_and_catch` data is never touched.
