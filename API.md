# Map & Catch: API

Every address the server offers, what it needs and what it returns. For setup and settings see the [README](README.md).

---

## Contents

- [The basics](#the-basics)
- [Signing in and the cookie](#signing-in-and-the-cookie)
- [Endpoints](#endpoints)
  - [Health](#health)
  - [Sign in and out](#sign-in-and-out)
  - [Account](#account)
  - [Sessions](#sessions)
  - [Live events](#live-events)
  - [Levels](#levels)
  - [Questions](#questions)
  - [Fish bonus](#fish-bonus)
  - [Leaderboard](#leaderboard)
- [How a question works](#how-a-question-works)
- [Rules worth knowing](#rules-worth-knowing)
- [Sign in notices and history](#sign-in-notices-and-history)
- [Sessions in detail](#sessions-in-detail)
- [Rate limits](#rate-limits)
- [Web addresses allowed (CORS)](#web-addresses-allowed-cors)
- [Environments](#environments)
- [Data and privacy](#data-and-privacy)

---

## The basics

| | |
|---|---|
| **Base address** | `http://localhost:<PORT>`, using the `PORT` from your `.env` |
| **Format** | JSON in, JSON out (`Content-Type: application/json`) |
| **Login** | An `httpOnly` cookie, see [Signing in and the cookie](#signing-in-and-the-cookie) |
| **Times** | ISO 8601 in UTC, for example `2026-11-17T10:00:00Z` |

### Errors

Every error has the same shape:

```json
{
  "timestamp": "2026-11-17T10:00:00Z",
  "status": 409,
  "code": "CONFLICT",
  "message": "Round is no longer active",
  "path": "/game/answer"
}
```

| Status | Meaning |
|---|---|
| `400` | The request is wrong: a missing or invalid field, or a broken JSON body (`VALIDATION_FAILED`, `MALFORMED_REQUEST`) |
| `401` | Not signed in, the session ended, or wrong sign in details |
| `403` | Not allowed: wrong password for a sensitive action, a session that is too new, or a web origin that is not allowed |
| `404` | Not found, including another player's session |
| `409` | A game or account rule stops it (for example "Another level is in progress") |
| `429` | Too many requests, see [Rate limits](#rate-limits) |
| `503` | An outside service is down, or the database is (`/health`) |

---

## Signing in and the cookie

Registration and sign in answer with the player's details only:

```json
{ "playerId": 7, "username": "john", "displayName": "John Dave" }
```

The **token is never in the body**. It arrives only in the `Set-Cookie` header as `mc_session`, so scripts on a web page cannot read it.

| Client | How it signs in |
|---|---|
| **A browser app** | Does nothing special. The browser keeps the cookie and sends it by itself. Call with `credentials: 'include'` |
| **Postman, tests, other apps** | Read the token from the `Set-Cookie` header and send `Authorization: Bearer <token>` |

If both are sent, the **header wins**.

### The cookie

| Property | Value |
|---|---|
| Name | `mc_session` |
| `HttpOnly` | Always. Scripts cannot read it |
| `Path` | `/` |
| Lifetime | `SESSION_LIFETIME_DAYS` (7 days), the same as the token and the session |
| `Secure` | Follows `COOKIE_SECURE` (use `true` in production) |
| `SameSite` | Follows `COOKIE_SAME_SITE` |

> [!NOTE]
> Use `Lax` when the web app and the API share one site, such as `app.example.com` and `api.example.com`. `None` is only for different sites and needs `COOKIE_SECURE=true`.

The sign in, register and logout calls ignore the cookie, so an old cookie can never stop you signing in again.

### How each request is checked

Before a controller runs, Spring Security checks the token's signature, issuer and expiry, then your own rules: the player's token version matches, and the session row is still active. Controllers get the verified player id from `CurrentPlayer`. A bad token gives `401`.

---

## Endpoints

**Login?** says whether the call needs you to be signed in.

### Health

| Method | Path | Login? | Answer |
|---|---|---|---|
| `GET` | `/health` | No | `{"status":"UP"}` when the database answers, otherwise `503` with `{"status":"DOWN"}` |

### Sign in and out

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `POST` | `/auth/register` | No | `username`, `displayName`, `password` | The player's details and the cookie. `409` if the username is taken |
| `POST` | `/auth/login` | No | `username`, `password` | The player's details and the cookie. `401 Invalid credentials` for a wrong user or password |
| `POST` | `/auth/logout` | No | none | `204`. Ends this session on the server and clears the cookie. Always answers `204`, even when there is nothing to end |

### Account

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `GET` | `/me` | Yes | none | `id`, `username`, `displayName`, `createdAt` |
| `PUT` | `/me` | Yes | `displayName` (up to 50 characters) | The updated profile |
| `PUT` | `/me/password` | Yes | `currentPassword`, `newPassword` (8 to 72 characters) | `204`. Needs a session at least `SESSION_COOLING_OFF_MINUTES` old. Ends **all** sessions and clears the cookie, so sign in again |
| `GET` | `/me/logins` | Yes | none | The latest 10 sign ins, newest first: `ip`, `location` (such as "New York, United States"), `countryCode`, `latitude`, `longitude`, `device`, `at` |

### Sessions

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `GET` | `/me/sessions` | Yes | none | Where the account is signed in, newest first: `id`, `current` (true for you), `device`, `location`, `ip`, `startedAt`, `lastSeenAt`. Plus `olderAllowedAt`: the time from which this session may sign out older ones |
| `DELETE` | `/me/sessions/{id}` | Yes | `{"password": "..."}` only for an older session | `204`. Its token stops working at once and its stream gets a `signed-out` event. `404` for another player's session |
| `DELETE` | `/me/sessions` | Yes | `{"password": "..."}` | `204`. Signs out every other session |

The rules for who may sign out whom are in [Sessions in detail](#sessions-in-detail).

### Live events

| Method | Path | Login? | Answer |
|---|---|---|---|
| `GET` | `/me/events` | Yes | A live stream (server-sent events, `text/event-stream`) that stays open. At most **5** open streams per player, otherwise `429` |

The messages on the stream:

| Event | When | Data |
|---|---|---|
| `ready` | The stream opened | `{}` |
| `login` | Someone else signed in to your account | `ip`, `location`, `countryCode`, `latitude`, `longitude`, `device`, `at` |
| `signed-out` | This session was signed out. The stream then closes | `{}` |

A short comment line (`:ping`) is sent every 25 seconds to keep the connection alive. The stream also ends when its token expires or the password is changed.

### Levels

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `GET` | `/levels` | Yes | none | Every level's settings and your progress: `levelNo`, `state`, `requiredCorrect`, `secondsPerRound`, `startingHearts`, `heartsRemaining`, `correctCount`, `mistakes`, `points`, `totalTimeSec` |
| `POST` | `/levels/{number}/start` | Yes | none | Starts the level, resumes it, or returns the next question. Returns a [game state](#game-state) |
| `POST` | `/levels/{number}/reset` | Yes | none | Restarts an **unfinished** level. Repeating it before anything is played returns the same fresh attempt. A completed level gives `409` |
| `POST` | `/levels/{number}/replay` | Yes | `{"confirmClear": true}` | Plays a **completed** level again, see below |

`state` is one of `LOCKED`, `UNLOCKED`, `IN_PROGRESS`, `COMPLETED`, `RESET`.

**Replay in detail**

- The body must confirm with `"confirmClear": true`, otherwise `400`.
- The finished attempt becomes `RESET`, so its points (and its Fish bonus points) leave your total and the leaderboard. A fresh attempt with full hearts starts, and only what it earns counts.
- Another level in progress, or a level that is not completed, gives `409`.
- Repeating the call before anything is played returns the same fresh attempt.

### Questions

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `POST` | `/game/rounds/{roundId}/ready` | Yes | none | Starts the timer for a prepared question and reveals it. Returns a [game state](#game-state) |
| `POST` | `/game/answer` | Yes | `roundId`, `choice`, `requestId` | `correct`, `heartsLost`, `pointsEarned` and the new `state` |

### Fish bonus

| Method | Path | Login? | Body | Answer |
|---|---|---|---|---|
| `POST` | `/game/bonus/{levelNo}/play` | Yes | none | Prepares the bonus picture. Call `ready` to start its timer |
| `POST` | `/game/bonus/{levelNo}/skip` | Yes | none | Skips a pending bonus. Free |
| `POST` | `/game/bonus/{levelNo}/leave` | Yes | none | Leaves the running bonus on purpose. Costs **2 hearts** |
| `POST` | `/game/bonus/answer` | Yes | `roundId`, `fish`, `chest`, `requestId` | `correct`, `heartsLost`, `pointsEarned` and the new `state`. Zero is a valid count |

### Leaderboard

| Method | Path | Login? | Answer |
|---|---|---|---|
| `GET` | `/leaderboard` | Yes | The overall ranking |
| `GET` | `/leaderboard?level=3` | Yes | The ranking of one level. A level outside 1 to 1000 gives `400` |
| `GET` | `/leaderboard/levels` | Yes | The level numbers that have scores, highest first |

Each entry has `rank`, `playerId`, `displayName`, `points`, `totalTimeSec`, `mistakes` and `levelNo`. In a level ranking `levelNo` is that level. In the overall ranking it is the **highest level the player reached**.

---

## How a question works

### Game state

`start`, `ready` and the answers all return the same shape, so a page just draws what it gets:

```json
{
  "attemptId": 41,
  "levelNo": 1,
  "status": "IN_PROGRESS",
  "heartsRemaining": 5,
  "correctCount": 0,
  "requiredCorrect": 3,
  "mistakes": 0,
  "points": 0,
  "bonusPoints": 0,
  "totalTimeSec": 0,
  "bonusStatus": "NONE",
  "completedAt": null,
  "question": {
    "id": 120,
    "gameType": "WORLD",
    "questionType": "FLAG_TO_COUNTRY",
    "status": "PREPARED",
    "prompt": null,
    "imageUrl": "https://.../de.png",
    "options": [],
    "shownAt": null,
    "deadlineAt": null
  }
}
```

### The steps

1. **A new question is `PREPARED`.** Only `imageUrl` is sent. `prompt` and `options` are empty and there is no timer.
2. **The page preloads the image,** then enables a Ready button.
3. **Ready:** the page calls `/game/rounds/{roundId}/ready`. The server sets `shownAt` and `deadlineAt` and returns the full question. Calling Ready again keeps the same deadline.
4. **Answer:** a correct World answer closes the round. A wrong answer costs one heart and keeps the same round open.
5. **Next:** call `/levels/{number}/start` after a closed round to get the next question.

A prepared round costs no hearts, is returned again on resume, and is released after five minutes without Ready. A pending Fish offer has no question until the player chooses.

### Safe retries: `requestId`

Every answer needs a `requestId`: any unique text up to 64 characters, for example a UUID.

- Make a new one for each click or guess.
- Reuse the same one only to resend a request after a network failure.
- The server saves it with the guess. A repeated `requestId` returns the saved result **without charging a heart or giving points again**, even after the round has closed.

### Time

The page shows `deadlineAt`, but **the server decides whether an answer was in time**. A refresh or reopened page never costs hearts: `start` returns the same running round with the same deadline, and the timer keeps running while the page was away. This is the same for World and Fish rounds.

### Fish bonus costs

A Fish bonus costs **two hearts** only when the player presses Leave, answers wrongly, or returns after the deadline (one loss, settled once). Leaving before Ready costs nothing.

---

## Rules worth knowing

| Topic | Rule |
|---|---|
| **Usernames** | Case-insensitive: `John` and `john` are the same account. The spelling typed at registration is kept |
| **Passwords** | 8 to 72 characters, and at most 72 bytes |
| **Password change** | Every older token, including the one used for the change, returns `401`, so the client signs in again with the new password |
| **Leaderboard order** | More points first, then less total playing time, then fewer mistakes. Players equal on all three share a `rank` (1, 1, 3) and are listed alphabetically |
| **Not counted** | `RESET` attempts |
| **Answers** | Only choices and image addresses appear in responses. Correct answers stay on the server |

---

## Sign in notices and history

Every successful sign in is announced inside the server as a `LoginSucceeded` event. Two listeners react in the background, so a slow location lookup never delays the sign in:

| Listener | What it does |
|---|---|
| History | Saves the sign in in `login_history` (the latest 10 per player are kept) with the country and city of the IP address |
| Notice | Pushes a `login` event to the player's **other** open streams, not the session that just signed in |

**Where the location comes from**

- The IP location service at `GEOIP_API_URL`: `GET {address}/{ip}`, answering JSON.
- Addresses of the local machine or network are never sent out and show as "Local network".
- Answers are kept for a day. Any failure shows "Unknown location".
- The address used is the direct connection address, the same as for rate limits.
- In the `local` environment only, an `X-Demo-IP` header can stand in for it, so you can show a sign in from abroad on one computer.

The live streams are kept in memory, so this works for **one server**.

---

## Sessions in detail

Every sign in and registration creates a row in `player_session`. Its id is the `jti` claim of the token, so a token only works while its session is **active** (not signed out, not expired).

- Every request checks this, and `last_seen_at` is refreshed at most every 5 minutes.
- `login_history` is the record of past sign ins. `player_session` is the live state.
- Signed out or expired rows are deleted after 7 days.

### Who may sign out whom

Signing out is limited, so that someone who only just got into the account cannot throw the owner out of it.

| Action | Needs |
|---|---|
| Sign out **this** session | Nothing extra |
| Sign out a **newer** session ("this was not me") | Nothing extra |
| Sign out an **older** session | The password, and a session at least `SESSION_COOLING_OFF_MINUTES` old |
| Sign out **all others** | The same |
| **Change the password** | The same. It then signs out every session |

When a session is signed out, a `SessionRevoked` event is published. A listener pushes `signed-out` to that session's stream and closes it, so its page goes back to the sign in screen without waiting.

---

## Rate limits

Counted per minute, in memory. They reset when the server restarts.

| Limit | Counted per | Applies to |
|---|---|---|
| 10 | **Client address** | `POST /auth/login` and `POST /auth/register` |
| 120 | **Player** | Everything under `/game` and `/levels` |
| 5 | **Player** | `PUT /me/password` and the sign out calls under `/me/sessions` |

Over the limit the server answers `429` with the code `RATE_LIMITED` and a `Retry-After` header in seconds.

> [!NOTE]
> The client address is the direct connection address. Behind a reverse proxy, the proxy's address is used until forwarded headers are configured.

### What the limits are measured by

| Measured by | How it is found | What that means in practice |
|---|---|---|
| **Client address** | The IP address of the network connection | Not a device, browser or cookie. Two devices on the same Wi-Fi or office network usually share one public address, so they share one limit. A phone on mobile data has its own |
| **Player** | The player id from the verified login | The same player on several devices or tabs shares one limit, and other players never affect it |

Sign in and register use the address, because the player is not known yet. Nothing is counted across all users: every address and every player has its own counter. The `X-Demo-IP` header of the local environment is **not** used for rate limits.

The numbers are `mapandcatch.rate-limit.*` in `application.properties`. Set `mapandcatch.rate-limit.enabled=false` to turn the limits off.

---

## Web addresses allowed (CORS)

The web addresses that may call the API are set with `CORS_ALLOWED_ORIGINS` in `.env`, separated by commas, with no built-in default. Credentials (the cookie) are allowed only for those addresses, and a browser request from any other origin is refused with `403`, which also stops other sites from using the cookie.

For hosting, set it to your web app's address.

---

## Environments

The mode is set with `ENVIRONMENT` in `.env` (`local` or `production`, no default). Both use the real countries API and the real Fish API.

| | `production` | `local` |
|---|---|---|
| **Database** | `map_and_catch` | `map_and_catch_local`, created on first start |
| **Correct answer in the response** | Never | In the `answer` field, once the player pressed Ready |
| **Allowed web addresses** | Any you list | `localhost` addresses only. The server refuses to start otherwise |
| **Demo data** | Never | Yes, see below |
| **Leaderboard** | Real players | Local players. Local play counts like any other, because the database is separate |

The environment is logged when the server starts. Both use the same `PORT`.

### Local demo data

- On a database that does not have it yet, the server creates the player **`demo`** (password `demo1234`) with levels 1 and 2 finished, so you land on level 3.
- Eight more players (same password) have finished between 1 and 5 levels, each with their own pace and mistakes, so the leaderboard looks real and no two scores match.
- `LOCAL_SEED=false` turns this off. Restarts keep any progress made afterwards.
- Data every environment needs, such as the level settings, lives in the Flyway migrations.

### Emptying the local database

Start once with `LOCAL_RESET=true`. The local database is dropped and created again empty, and the demo data comes back. `LOCAL_RESET` is ignored in production and only ever touches a database whose name ends in `_local`. Remove it before the next start.

---

## Data and privacy

- **Correct answers** stay in `game_round.answer_data`.
- **Country question data** is cleared after about two days, inside the provider's three-day retention limit.
- **Outside calls** (countries and Fish) run outside any database transaction, so a slow provider never blocks the player's other requests.
- **If an outside service fails,** no timed round is created and no hearts are removed. If loading fails for a level that was just started, the level stays started and the next `start` call tries again.
- **The countries API key** is required for World questions.

---

## Errors and code layout

Business errors use the common response shown in [Errors](#errors). The code is laid out in the packages `controller`, `dto`, `entity`, `enums`, `repository`, `service`, `client`, `security`, `config` and `exception` under `com.uob.mapandcatch`. See the [README](README.md#project-structure) for what each one does.
