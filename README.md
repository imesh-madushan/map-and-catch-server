# Map & Catch: Server

A country quiz game with a timed Fish bonus round. This is the backend: a Spring Boot API with PostgreSQL, cookie-based login and live notifications.

![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6db33f)
![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-336791)

---

## Contents

- [What it is](#what-it-is)
- [How it works](#how-it-works)
- [Quick start](#quick-start)
- [Settings](#settings)
- [Environments and databases](#environments-and-databases)
- [Try it](#try-it)
- [Game rules](#game-rules)
- [Running the tests](#running-the-tests)
- [Project structure](#project-structure)
- [Security in short](#security-in-short)
- [Troubleshooting](#troubleshooting)
- [More documentation](#more-documentation)

---

## What it is

Players guess a country from its flag, capital, region or currency before a countdown ends. Every wrong answer or timeout costs a heart. After a few correct answers a **Fish bonus** is offered: count the fish and the treasure chests in a picture within 10 seconds.

**Main features**

- Levels with hearts, timers and points, plus an endless mode from level 5
- A Fish bonus round powered by an outside game API
- Replay of a finished level, which clears its points and counts only the new play
- A leaderboard, overall and per level, with the highest level each player reached
- Sign in with a password, kept in an `httpOnly` cookie
- A list of everywhere you are signed in, with sign out for each one
- Live notices: when someone signs in to your account, your other open pages hear about it at once
- Every rule and every correct answer stays on the server, so the page cannot cheat

---

## How it works

```mermaid
flowchart LR
  B["Browser: React app"] -- "HTTPS, JSON, httpOnly cookie" --> API["Spring Boot API"]
  API -. "server-sent events" .-> B
  API --> DB[("PostgreSQL")]
  API -- "REST + JSON" --> C["REST Countries API"]
  API -- "REST + JSON" --> F["Fish game API"]
  API -- "REST + JSON" --> G["IP location API"]
```

The code is split into layers. A request only ever goes one way: controller, then service, then repository.

| Layer | What it does |
|---|---|
| `controller` | Receives the HTTP request, calls one service, returns JSON |
| `service` | All the rules: game, bonus, sign in, sessions, leaderboard |
| `repository` | Reads and writes the database |
| `entity` | The database tables as Java classes |
| `client` | Talks to the three outside services, each behind an interface |
| `security` | Token checking, cookie, rate limit |
| `config` | Settings read from `.env` and startup checks |

---

## Quick start

### What you need

- Java 21
- PostgreSQL (tested with 18) and an account that is allowed to create databases
- A [REST Countries](https://restcountries.com) API key

### Steps

1. **Create your settings file.** Copy `.env.example` to `.env` and fill it in. The values are explained in [Settings](#settings).

   ```bash
   cp .env.example .env
   ```

2. **Start the server.**

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

   On Linux or macOS use `./mvnw spring-boot:run`. If you already have Maven installed, `mvn spring-boot:run` works too.

3. **Check that it is running.** Open `http://localhost:8080/health` (use your own `PORT`). You should see:

   ```json
   {"status":"UP"}
   ```

The first start creates the database and all its tables by itself.

> [!WARNING]
> Never commit `.env`. It holds your database password, your signing key and your API key.

---

## Settings

Every setting is **required**. If one is empty, the server stops at startup and tells you which one.

| Setting | Example | What it does |
|---|---|---|
| `ENVIRONMENT` | `local` | `local` for development, `production` for real players. See [Environments](#environments-and-databases) |
| `LOCAL_RESET` | `false` | Set to `true` for one start to empty the local database. Ignored in production |
| `LOCAL_SEED` | `true` | In local, create the demo players when they do not exist yet |
| `PORT` | `8080` | The port the API listens on |
| `DB_HOST` | `localhost` | PostgreSQL address |
| `DB_PORT` | `5432` | PostgreSQL port |
| `DB_USERNAME` | `postgres` | PostgreSQL account |
| `DB_PASSWORD` | `your_password` | PostgreSQL password |
| `JWT_SECRET` | 32+ random characters | The key that signs login tokens. Keep it secret |
| `COUNTRIES_API_URL` | `https://api.restcountries.com/countries/v5` | Address of the countries API |
| `COUNTRIES_API_KEY` | `your_key` | Your countries API key |
| `FISH_API_URL` | `https://marcconrad.com/uob/fish/api.php` | Address of the Fish game API |
| `GEOIP_API_URL` | `https://json.geoiplookup.io` | IP location service, used to say where a sign in came from |
| `SESSION_COOLING_OFF_MINUTES` | `30` | How old a session must be before it may sign out older ones or change the password |
| `SESSION_LIFETIME_DAYS` | `7` | How long a sign in lasts (token, session and cookie) |
| `COOKIE_SECURE` | `false` | `true` sends the cookie over HTTPS only. Use `true` in production |
| `COOKIE_SAME_SITE` | `Lax` | `Lax` or `Strict` when the web app and the API share one site. `None` needs `COOKIE_SECURE=true` |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Web addresses allowed to call the API, separated by commas |

> [!TIP]
> There are no built-in defaults on purpose. Nothing is guessed, so a missing or wrong value is found at startup, not in the middle of a game.

---

## Environments and databases

The server keeps three separate PostgreSQL databases with the same tables:

| Database | Used when | What is in it |
|---|---|---|
| `map_and_catch` | `ENVIRONMENT=production` | Real players |
| `map_and_catch_local` | `ENVIRONMENT=local` | Your development data and the demo players |
| `map_and_catch_test` | `mvn test` | Throwaway players created by the tests |

Each database is created on the first start in that mode, and its tables are built by the Flyway migrations in `src/main/resources/db/migration`.

**What local mode adds**

- The correct answer is sent with each question, so you can test without guessing. Production never does this.
- The server refuses to start unless `CORS_ALLOWED_ORIGINS` lists only `localhost` addresses.
- The demo player `demo` (password `demo1234`) and eight more players with finished levels are created, so the leaderboard is not empty.
- `LOCAL_RESET=true` wipes the local database for one start. It only ever acts on a database whose name ends in `_local`.

---

## Try it

Sign in as the demo player and keep the cookie:

```bash
curl -i -c cookies.txt -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"demo","password":"demo1234"}'
```

The answer has a `Set-Cookie: mc_session=...` header, and the body holds only the player's id and names. Now call a protected address with the saved cookie:

```bash
curl -b cookies.txt http://localhost:8080/me
curl -b cookies.txt http://localhost:8080/levels
curl http://localhost:8080/leaderboard -b cookies.txt
```

Other tools can send the same token as a header instead: `Authorization: Bearer <token>`.

The full list of addresses is in [API.md](API.md).

---

## Game rules

| Level | Correct answers needed | Seconds per question | Points per question | Bonus offered after |
|---|---|---|---|---|
| 1 | 3 | 40 | 50 + up to 50 for speed | 2 correct |
| 2 | 5 | 30 | 50 + up to 50 | 3 correct |
| 3 | 7 | 25 | 50 + up to 50 | 4 correct |
| 4 | 10 | 20 | 50 + up to 50 | 5 correct |
| 5 and up | 12 | 18 | 10 + up to 10 | 6 correct |

Every level starts with 5 hearts.

- A wrong answer or a timeout costs **1 heart**. At 0 hearts the attempt is reset and the level starts again.
- The **Fish bonus** gives 50 to 250 points for the exact fish and chest counts within 10 seconds. Leaving it, answering wrongly or running out of time costs **2 hearts**. Skipping it is free.
- The timer starts when the player presses **Ready**, after the picture has loaded.
- A finished level can be **replayed**. Its old points are removed, and only the new play counts.

---

## Running the tests

```powershell
.\mvnw.cmd test
```

You need PostgreSQL running and your `.env` in place, because the tests use real database calls. They run against their own database, `map_and_catch_test`, which is created and migrated automatically, so your other data is never touched.

There are about 130 automated tests. They cover sign in, cookies and sessions, the game and bonus rules, replay, the leaderboard, live events, outside-service parsing and the startup checks. Outside services are replaced by fakes, so no internet is needed.

---

## Project structure

```text
src/main/java/com/uob/mapandcatch/
├── MapAndCatchApplication.java   starts the app
├── controller/                   HTTP addresses
├── service/                      game rules, sessions, tokens, listeners
├── repository/                   database queries
├── entity/                       database tables
├── dto/                          the JSON shapes
├── client/
│   ├── country/                  Country, CountryProvider, CountryApiClient
│   ├── fish/                     FishQuestion, FishProvider, FishApiClient
│   └── geo/                      Location, GeoLocator, GeoIpLookupClient
├── security/                     filters, cookie, rate limit
├── config/                       settings and startup checks
├── event/                        LoginSucceeded, SessionRevoked
├── exception/                    one handler for all errors
└── seed/                         local demo data

src/main/resources/db/migration/  database changes (V1 to V11)
```

---

## Security in short

- **Passwords** are stored only as BCrypt hashes, with a 72 byte limit.
- **Login** is a signed token (JWT) inside an `httpOnly` cookie, so scripts on a page cannot read it. It is never in a response body.
- **Sessions:** every sign in is a row in the database, checked on every request, so a session can be ended at once.
- **Sensitive actions** (signing out older sessions, changing the password) need the password and a session that is old enough.
- **Rate limits** (per minute, kept in memory):
  - Sign in and register: **10 per IP address** of the connection. It is the network address, not a device or a browser, so devices on the same network share one limit.
  - Game calls: **120 per player**.
  - Password checks (changing the password, signing out sessions): **5 per player**.
- **CORS** allows only the web addresses you list, and refuses any other origin.
- **Secrets** live in `.env`, which is not committed.

---

## Troubleshooting

| Problem | Likely cause | What to do |
|---|---|---|
| Server stops at startup and names a setting | A value in `.env` is empty or missing | Fill it in. Every setting is required |
| `JWT_SECRET must contain at least 32 bytes` | The key is too short | Use a longer random text |
| `Cannot connect to PostgreSQL` | PostgreSQL is not running, or the account details are wrong | Start PostgreSQL and check `DB_*` in `.env` |
| `Cannot create database ...` | The PostgreSQL account cannot create databases | Give the account the `CREATEDB` permission |
| `Port ... already in use` | Another program uses the port | Change `PORT` in `.env` |
| Local mode refuses to start | `CORS_ALLOWED_ORIGINS` lists a non-localhost address | In local mode, list only `localhost` addresses |
| The browser shows a CORS error | The web address is not in `CORS_ALLOWED_ORIGINS` | Add the exact address, including the port |
| `Country questions are temporarily unavailable` (503) | The countries API did not answer, or the key is wrong | Check `COUNTRIES_API_KEY` and your connection |
| `429 Too Many Requests` | A rate limit was reached | Wait for the number of seconds in the `Retry-After` header |
| You want a clean local database | | Start once with `LOCAL_RESET=true`, then set it back to `false` |

---

## More documentation

- [API.md](API.md) lists every address, what it needs and what it returns.
- `.env.example` is the template for your settings.
- `src/main/resources/db/README.md` explains the database migrations.
