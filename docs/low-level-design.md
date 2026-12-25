# JioGame low-level design

See the [high-level design](high-level-design.md) for deployment boundaries and failure behavior.

## Code layout

| Location | Responsibility |
| --- | --- |
| `web/src` | React hash routes for sign-in, catalog, play, leaderboard, and administration. The API client uses the browser's same-origin session cookie. |
| `game-service/src/main/java/com/jiogame/controllers` | JSON endpoints and HTTP error mapping. |
| `game-service/src/main/java/com/jiogame/filters` | Session authentication and request-scoped player identity. |
| `game-service/src/main/java/com/jiogame/services/interfaces` | Contracts for auth, game play, game completion, admin editing, and leaderboard reads. Callers depend on these interfaces. |
| `game-service/src/main/java/com/jiogame/services` | Spring service implementations, admin bootstrap, and the Kafka outbox publisher. |
| `game-service/src/main/java/com/jiogame/db` | Game-service MongoDB documents, question scoring types, JSON seeding, and the local catalog cache. |
| `infra/src/main` | Shared leaderboard entries, outbox event contract, Redis keys and encoding, and connection defaults. |
| `leaderboard-consumer/src/main` | Kafka listener, Redis projection, retry configuration, and Lua batch script. |

## Authentication and authorization

The API filter checks the `jiogame_session` cookie, resolves the unexpired MongoDB session and its player, and sets `CurrentPlayerContext` on the request thread. It clears the thread-local state in a `finally` block. Login, registration, and session management allow anonymous requests. Attempt reads and writes match both the attempt ID and the authenticated player ID. Admin endpoints require the stored admin flag.

The service stores PBKDF2 password hashes and issues 30-day sessions. Cookies are HttpOnly and SameSite=Lax, and the controller marks them Secure for HTTPS requests. Admin bootstrap reads the configured username and password and refuses to promote an existing regular player with that username. Session responses expose the username and registration and admin flags.

## MongoDB documents and indexes

| Collection | Key data | Indexes besides the primary key |
| --- | --- | --- |
| `players` | Player ID, username, normalized username key, password hash, admin flag, creation time. | Partial unique index on string `usernameKey`, so older guest records can coexist. |
| `player_sessions` | Opaque session token, player ID, expiration time. | TTL index on `expiresAt` with a zero-second expiry offset. |
| `games` | Game ID, title, description, ordered questions and their answer keys, revision. | |
| `attempts` | Attempt ID, owner, game ID, optional active key, saved game snapshot, ordered answers, current index, running score, and timestamps. | Compound index on `playerId, completedAt` and partial unique index on documents with an `activeKey`. |
| `leaderboard_entries` | Player ID, best score per game, aggregate score, latest completion, and version. | |
| `leaderboard_outbox` | Attempt ID as the completion event ID, queued time, and ranking snapshot. A rebuild uses the fixed ID `rebuild`. | Compound index on `queuedAt, _id` for ordered retries. |

Spring Data auto-creates the annotated indexes at game-service startup. The [migration script](../scripts/migrate-active-attempt-index.js) handles databases that still use the legacy active-attempt index name. Built-in JSON files are seeded with insert-only updates keyed by game ID.

## HTTP contracts

Paths below are relative to the server origin.

| Method and path | Behavior |
| --- | --- |
| `POST /api/register`, `POST /api/login` | Accept a username and password, set the session cookie, and return the public session view. |
| `GET /api/session`, `DELETE /api/session` | Read the active identity or revoke the session and clear its cookie. |
| `GET /api/games?page=0&size=4` | Return a title-sorted catalog page with `items`, `page`, `size`, and `hasNext`, plus the caller's unfinished progress. |
| `POST /api/games/{gameId}/attempts` | Resume the newest unfinished attempt or create one. Set `startNew=true` to create a separate attempt. |
| `GET /api/attempts/{attemptId}` | Return the caller's saved answers, total score, and the next public question. |
| `POST /api/attempts/{attemptId}/answers` | Score the current question or return saved progress for an identical retry. |
| `GET /api/admin/games`, `GET /api/admin/games/{id}` | List games or load the full editable definition, including answer keys. |
| `POST /api/admin/games`, `PUT /api/admin/games/{id}` | Create a game or replace its definition using the loaded revision. |
| `GET /api/leaderboard` | Return the legacy array of up to 100 ranked players. |
| `GET /api/leaderboard?page=0&size=10` | Return `items`, `page`, `size`, `hasNext`, and `totalPages` across the full ranking. |

Both paginated APIs use zero-based page indexes. Catalog page sizes are 1–50, and leaderboard page sizes are 1–100. Invalid input returns HTTP 400, missing authentication 401, insufficient admin permissions 403, missing or inaccessible attempts 404, and conflicting progress or revisions 409. The public game API sends the prompt, format, and options for the current question. The admin API serves answer keys.

## Game attempts and editing

1. An explicit **Start new** inserts a new attempt and copies the current game definition into it. The start-or-resume path queries for the newest unfinished attempt and uses the unique `playerId:gameId` active key for a conditional upsert when no attempt exists.
2. An answer must include the current question ID and one answer field. `QuestionType` selects the scoring logic. Correct answers earn 10 points and incorrect answers earn 0.
3. The service advances progress with a MongoDB condition on owner, attempt ID, and expected question index. It rereads saved progress if another write wins. An identical answer returns the accepted result, and a different answer for the same step returns a conflict.
4. The final step clears the active key and sets `completedAt` in the same transaction as the player's leaderboard update and outbox insert.
5. A game edit pins the old definition to any legacy attempts without a snapshot, then updates the game by ID and expected revision. A successful update increments the revision and invalidates the instance's catalog cache.

| Question type | Payload field and scoring |
| --- | --- |
| `TRUE_FALSE`, `SINGLE_CORRECT` | `selectedOption` is a zero-based index. It must equal the correct index. |
| `MULTI_CORRECT` | `selectedOptions` is an array of distinct zero-based indexes. Its set must equal the full correct set. |
| `EQUALITY_MATCH` | `value` is a decimal written as a string. Numeric equality uses `BigDecimal`, so equivalent decimal representations score the same. |

Catalog reads cache up to 256 pages of shared game metadata by offset and page size for 30 seconds. The service queries live attempt progress for only the games in the requested page. Invalidation replaces the local cache instance after startup seeding and successful admin writes so a read already in progress cannot refill the new cache with stale data.

## Leaderboard write path

```mermaid
sequenceDiagram
    participant B as Browser
    participant G as Game service
    participant M as MongoDB
    participant K as Kafka
    participant C as Leaderboard consumer
    participant R as Redis
    B->>G: Submit final answer
    G->>M: Commit attempt, ranking, and outbox event
    M-->>G: Commit succeeds
    G-->>B: Completed attempt and score
    G->>K: Send ranking snapshot from publisher executor
    K-->>G: Broker acknowledges
    G->>M: Remove acknowledged outbox event
    K->>C: Deliver batch
    C->>R: Apply ranking updates with Lua
    R-->>C: Batch applied
    C->>K: Commit offsets after listener succeeds
```

For each completion, the durable ranking keeps the maximum score for that game, adds the change in that best score to the total, records the latest finish time, and increments the player's version. Distinct games completed count once each, including a game completed with zero points. Concurrent first-time ranking creation and transient transaction errors are retried by the completion service or MongoDB driver.

The publisher sends a completion event keyed by player ID. Its JSON contains `id`, `queuedAt`, and `ranking`, where the snapshot includes `playerId`, `totalScore`, `gamesCompleted`, `lastCompletedAt`, and `version`. It starts the send after the MongoDB commit and deletes the outbox entry only after broker acknowledgment. A scheduled sweep retries up to 100 pending entries in queued order every five seconds by default.

The default topic is `jiogame.leaderboard.publish.v1`. The worker uses consumer group `jiogame-leaderboard-v1`, processes up to 100 records per poll, and commits offsets in batch mode after processing succeeds. On startup, the game service backfills missing durable player rankings and queues a rebuild. It also checks for missing Redis readiness while running. On a rebuild event, the worker streams MongoDB rankings in groups of 100 and marks Redis ready after applying the rebuild and any updates in the same poll.

## Redis ranking and page reads

| Key | Type and purpose |
| --- | --- |
| `jiogame:{leaderboard}:ranks` | Sorted set. Every member has a Redis score of 0, so member text controls order. |
| `jiogame:{leaderboard}:published` | Hash keyed by player ID. Stores the latest fixed-width version and member. |
| `jiogame:{leaderboard}:kafka-ready` | Flag set after a successful rebuild. |

Each member encodes inverted total score, inverted distinct-game count, and inverted last-finish time using fixed-width decimal strings, followed by player ID. Lexicographic order gives the leaderboard's descending score, game-count, and finish-time order, then ascending player ID as the final tie-break. The Lua script atomically replaces the previous member when an incoming version is newer. For an equal or older version, it retains the published member.

The read path checks readiness, uses `ZCARD` to compute page count, and uses `ZRANGE` to fetch only the requested rank range. Redis positions determine the global rank. A single MongoDB query resolves usernames for the page, and the response preserves Redis order. The legacy endpoint reads only the first 100 positions. Paginated calls can reach every position in the sorted set.

See [unit tests](testing.md) for test coverage of interfaces, scoring, cache invalidation, data compatibility, and Kafka publication.
