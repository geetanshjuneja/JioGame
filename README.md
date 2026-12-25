# JioGame

A browser game platform. The catalog contains seven five-question games with running scores and saved progress.

## Design

- [High-level design](docs/high-level-design.md) covers architecture, deployments, and failure recovery.
- [Low-level design](docs/low-level-design.md) covers service contracts, MongoDB, scoring, and the Kafka-to-Redis flow.

## Run locally

Install Java 21, Node.js 22.12 or newer, and Docker with Compose. Start MongoDB, Redis, and Kafka.

```sh
docker compose up -d --wait
```

Run each application in its own terminal.

```sh
./gradlew :game-service:bootRun
```

```sh
./gradlew :leaderboard-consumer:bootRun
```

Open [http://localhost:8080](http://localhost:8080). The game service serves React and the API, seeds missing built-in games, saves scores in MongoDB, and publishes leaderboard events to Kafka. The consumer runs without an HTTP port and applies Kafka batches to Redis. Game completion can continue while the consumer is offline.

| Gradle module | Output |
| --- | --- |
| `game-service` | Executable JAR in `game-service/build/libs` |
| `leaderboard-consumer` | Executable JAR in `leaderboard-consumer/build/libs` |
| `infra` | Shared library for MongoDB leaderboard documents, Kafka event payloads, Redis keys and ranking format, and connection defaults |

Run `./gradlew build` to build both applications, or build them individually with `./gradlew :game-service:bootJar` and `./gradlew :leaderboard-consumer:bootJar`. Both processes use the same `MONGODB_URI`, `REDIS_URL`, `KAFKA_BOOTSTRAP_SERVERS`, and `LEADERBOARD_KAFKA_TOPIC` values. The game service declares the Kafka topic. The consumer uses `LEADERBOARD_KAFKA_GROUP` to resume from its committed offsets.

Spring Data creates the document indexes at game service startup with `spring.data.mongodb.auto-index-creation=true`.

### Upgrade an existing MongoDB database

If the database has the old `one_active_attempt_per_player_and_quiz` index, stop all JioGame instances and other writers before starting the new version. Run the migration against the application's MongoDB database, then restart JioGame. For local Compose:

```sh
docker compose exec -T mongo mongosh jiogame --quiet --file /dev/stdin < scripts/migrate-active-attempt-index.js
```

The migration recreates the partial unique index as `one_active_attempt_per_player_and_game`. The app creates it on startup for fresh databases.

## Game definitions

Each built-in game has a JSON file in `game-service/src/main/resources/games`. The game service reads these files at startup and inserts any game ID missing from MongoDB. Add a new file with a unique ID to add a game. Existing game definitions and saved attempts are preserved. Keep answer keys in these server-side files.

## Game administration

Set `JIOGAME_ADMIN_USERNAME` and `JIOGAME_ADMIN_PASSWORD` in the game service environment for the first startup. Use a unique username and a password of 12–128 characters. The service creates the admin account in MongoDB if that username is available. Once the account exists, the bootstrap settings can be removed. Sign in through the regular login form and open **Admin** to create games and edit their questions, answer formats, options, and answer keys.

The admin API uses the same session cookie as the game API.

| Request | Purpose |
| --- | --- |
| `GET /api/admin/games` | List game IDs and titles |
| `GET /api/admin/games/{id}` | Load a game definition and its answer keys |
| `POST /api/admin/games` | Create a game from `title`, `description`, and ordered `questions` |
| `PUT /api/admin/games/{id}` | Update the game and its ordered questions. Include the loaded `revision`, including `null` for an unedited built-in game. |

New games appear in the catalog as soon as they are saved. New attempts use the latest saved game definition, and existing attempts keep the questions they started with. The admin API rejects a save based on an older revision with HTTP 409.

## Quick Trivia

- Register with a username and a password of 12–128 characters, or log in with an existing account. Usernames are case-insensitive for sign-in and retain their original casing on screen.
- Open Quick Trivia from the catalog. If this browser still has a session from the username-only version, register in that browser to keep its saved game progress.
- Answer each question once. Correct answers earn 10 points. The game shows the score for each question and the running total.
- Choose **Exit game** to return to the same catalog page. **Resume game** opens the most recently started unfinished attempt for that game.
- Choose **Start new** to begin at question one with a score of zero. Earlier attempts keep their saved answers. A signed-in session lasts 30 days, and saved progress is available after signing back in.
- After all five questions, view the result or replay.

Spring Boot validates answers and stores progress in MongoDB. The browser receives only the current question and options, plus previously earned scores. Repeating an accepted submission returns saved progress without scoring the answer again.

## Catalog API

`GET /api/games?page=0&size=4` returns the signed-in player's game catalog. `page` is zero-based and defaults to 0. `size` defaults to 4 and accepts 1 through 50. Games sort by title, with their ID breaking ties. The response includes `items`, `page`, `size`, and `hasNext`. A page beyond the end returns an empty `items` list with `hasNext: false`. Each game includes `ongoingAttemptId` when an unfinished attempt is available.

`POST /api/games/{gameId}/attempts?startNew=true` creates a fresh attempt. Without that flag the endpoint resumes the newest unfinished attempt or creates one if needed. `GET /api/attempts/{attemptId}` loads a saved attempt.

The game service caches up to 256 catalog pages in Guava for 30 seconds. Startup seeding and successful admin saves clear the local cache, because a title change can move games between pages. Each game-service instance has its own cache. An edit made on another instance becomes visible after the cached page expires. Player progress and the game definition used to start an attempt are read from MongoDB.

## Question formats

**Mixed Math** includes all four formats. Every correct answer earns 10 points. A multiple-correct question requires the full set of correct choices for credit. Numeric equality accepts equivalent integers and decimals, such as `2.5` and `2.50`.

The attempt API returns the current question's `type`, prompt, and options. Submit the question ID and one of these fields to `POST /api/attempts/{attemptId}/answers`:

| Question type | Answer field |
| --- | --- |
| `TRUE_FALSE` | `selectedOption`, a zero-based choice index |
| `SINGLE_CORRECT` | `selectedOption`, a zero-based choice index |
| `MULTI_CORRECT` | `selectedOptions`, an array of distinct zero-based choice indices |
| `EQUALITY_MATCH` | `value`, an integer or decimal written as a string |

## Leaderboard

The **Leaderboard** tab shows all ranked players, 10 at a time. Use the page picker to jump straight to any available page. Signed-in players can call `GET /api/leaderboard?page=0&size=10` to get `items`, `page`, `size`, `hasNext`, and `totalPages`. Page numbers start at 0. The default size is 10, with a range of 1 to 100. Each row includes its overall `rank`, `username`, `score`, `gamesCompleted`, and `lastCompletedAt`. Requests without pagination parameters still return the full top-100 array.

Each player's score is the sum of their best completed score in each game. Ties go first to the player who completed more distinct games, then to the player who finished a game most recently. Player ID provides a stable order when those fields match. A replay can update the last finish time even when it earns fewer points.

MongoDB commits the game result, ranking, and publication event together. After the commit, the game service immediately queues a background send to the `jiogame.leaderboard.publish.v1` topic. The Kafka producer batches individual sends internally. The game service removes outbox events after Kafka acknowledges them. The Kafka consumer polls up to 100 records and applies their ranking updates together in one Redis operation. A completed score can take a short time to appear on the leaderboard.

An outbox retry runs every five seconds by default to pick up unsent or unacknowledged events. Set `jiogame.leaderboard.retry-delay` in milliseconds to change that interval. If Redis is unavailable, the consumer retries the failed batch before committing its Kafka offsets. Versioned updates let Redis accept retries without changing the ranking twice or applying an older score. The app also sends a rebuild event on startup or when Redis loses the ranking. Set `LEADERBOARD_KAFKA_TOPIC` and `LEADERBOARD_KAFKA_GROUP` to override the topic and consumer group.

## Tests

GitHub Actions runs the backend and frontend unit tests on every branch push. Run `./gradlew check` to run the same suites locally. See [Unit tests](docs/testing.md) for individual commands and what each suite checks.
