# Map & Catch backend

Java 21, Spring Boot, JPA and Flyway. The existing migrations use PostgreSQL; H2 is used only for isolated tests. Copy `.env.example` to `.env` and set the database credentials, a random JWT secret of at least 32 bytes, and the REST Countries API key. Never commit `.env`.

The single Maven project uses `controller`, `dto`, `entity`, `enums`, `repository`, `service`, `rules`, `client`, `security`, `config`, and `exception` packages under `com.uob.mapandcatch`. Spring Security verifies bearer tokens before controllers run. Controllers get the verified player ID through `CurrentPlayer`; `JwtService` issues tokens during registration and login. Business errors use a common response with `timestamp`, `status`, `code`, `message`, and `path`.

## Authenticated requests

Send `Authorization: Bearer <token>` after registration or login. The token expires after 24 hours.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/auth/register` | `username`, `displayName`, `password` |
| POST | `/auth/login` | `username`, `password` |
| GET, PUT | `/me` | Read or change display name |
| PUT | `/me/password` | `currentPassword`, `newPassword` |
| GET | `/levels` | Level progress and settings |
| POST | `/levels/{number}/start` | Start, resume, or fetch the next World round |
| POST | `/levels/{number}/reset` | Restart an unfinished level |
| POST | `/game/answer` | `roundId`, `choice` |
| POST | `/game/bonus/{levelNo}/play` | Start Fish bonus |
| POST | `/game/bonus/{levelNo}/skip` | Skip pending bonus |
| POST | `/game/bonus/{levelNo}/leave` | Leave active bonus and lose two hearts |
| POST | `/game/bonus/answer` | `roundId`, `fish`, `chest` |
| GET | `/leaderboard?level=1` | Overall or numbered-level ranking |

The browser displays `deadlineAt` but the server decides whether an answer was timely. A correct World answer closes the round. A wrong answer costs one heart and keeps the same round open. Call `/levels/{number}/start` after a closed round to receive the next question. A pending Fish offer has no active question until the player chooses. A Fish bonus left by browser close is settled as a two-heart loss when the player next resumes.

Only public choices and image URLs appear in API responses. Correct answers stay in `game_round.answer_data`. Country question data is cleared before the provider's three-day retention limit. The backend requires the country API key for World questions; an upstream failure creates no timed round and removes no hearts.

## Running

On Windows, `.\mvnw.cmd spring-boot:run` starts the server. Flyway adds tables on the first successful PostgreSQL connection and applies new migrations on later starts. `.\mvnw.cmd test` runs isolated H2 tests without your PostgreSQL credentials.
