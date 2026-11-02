# Database setup and level settings

PostgreSQL must be running before starting the backend. Start the backend with
`.\mvnw.cmd spring-boot:run` from the project root. Flyway applies the numbered
files in `migration/` automatically, in order, and records each successful file
in `flyway_schema_history`.

| Migration | Purpose |
| --- | --- |
| V1 | Create players, level settings, and player level attempts. |
| V2 | Insert the six shared level settings rows. |
| V3 | Move current questions out of `player_level` into `game_round` and add `round_guess`. |
| V4 | Add `prepared_at` to `game_round` and allow empty `shown_at` and `deadline_at` for prepared questions. |
| V5 | Add `practice` to `player_level` so practice attempts can be kept off the leaderboard. |
| V6 | Add `request_id` to `round_guess` (unique per round) so a repeated answer returns the saved result. |
| V7 | Add a unique index on `lower(username)` so usernames are case-insensitive. It fails if two existing usernames differ only by case. |
| V8 | Add `token_version` to `player`; a password change raises it so older tokens stop working. |
| V9 | Add `login_history`, the latest sign ins of each player with where they came from. |
| V10 | Add `player_session`, one row per sign in, so a session can be signed out. |
| V11 | Remove `practice` from `player_level`. Local play counts like any other, it has its own database. |

## Do not run applied migrations manually

These files are one-time migrations. Rerunning V2 after it has succeeded causes
duplicate key errors. Rerunning V3 causes missing constraint/column errors and
table/index already exists errors. These errors do not mean the original
migrations failed; check Flyway's history and the current tables first.

Do not edit an applied migration, delete its history row, or reset the database
to fix a repeat-run error. Put future schema or seed corrections in a new
numbered migration, starting with V4. This preserves existing data and lets
Flyway apply the same correction on every installation.

The project uses Flyway, so a Liquibase `databasechangelog` table is not expected.

## Current level settings

| ID | Level | Type | Correct rounds | Seconds | Starting hearts | Base points | Maximum time points | Bonus after correct |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 1 | NORMAL | 3 | 40 | 5 | 50 | 50 | 2 |
| 2 | 2 | NORMAL | 5 | 30 | 5 | 50 | 50 | 3 |
| 3 | 3 | NORMAL | 7 | 25 | 5 | 50 | 50 | 4 |
| 4 | 4 | NORMAL | 10 | 20 | 5 | 50 | 50 | 5 |
| 5 | 5 and up | ENDLESS | 12 | 18 | 5 | 10 | 10 | 6 |
| 6 | Shared bonus | BONUS | 1 | 10 | NULL | 50 | 200 | NULL |

`ENDLESS` supplies settings for every numbered level from 5 onward; it does not
mean a level has unlimited rounds. `player_level.level_no` stores the actual
level number. The BONUS row supplies Fish bonus settings for all levels and
does not start a separate player level attempt.

Levels 5 and up retain the last agreed provisional settings. Change them only
after choosing new game rules. No sample players, attempts, questions, or guesses
are inserted by these migrations; those rows are created through gameplay.

## Safe checks in a SQL editor

The following queries can be run repeatedly without changing data:

```sql
SELECT current_database();

SELECT version, script, success
FROM flyway_schema_history
ORDER BY installed_rank;

SELECT id, level_no, type, required_correct, seconds_per_round,
       starting_hearts, base_points, time_bonus_points, bonus_after_correct
FROM level
ORDER BY id;

SELECT 'player' AS table_name, COUNT(*) AS row_count FROM player
UNION ALL SELECT 'player_level', COUNT(*) FROM player_level
UNION ALL SELECT 'game_round', COUNT(*) FROM game_round
UNION ALL SELECT 'round_guess', COUNT(*) FROM round_guess;
```
