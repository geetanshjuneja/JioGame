# JioGame high-level design

JioGame is a browser game platform. Players register, start or resume games, answer one question at a time, and see their running score. Administrators can create and edit games. The leaderboard ranks players by the sum of their best completed scores per game.

## Architecture

```mermaid
flowchart LR
    Browser["Browser · React"] -->|"UI and JSON API"| Game["Game service · Spring Boot"]
    Game -->|"Accounts, games, attempts, totals, outbox"| Mongo[("MongoDB")]
    Game -->|"Versioned ranking events"| Kafka["Kafka"]
    Kafka -->|"Batch consumer group"| Worker["Leaderboard consumer · Spring Boot"]
    Worker -->|"Read rankings for rebuilds"| Mongo
    Worker -->|"Apply batches"| Redis[("Redis")]
    Game -->|"Read rank ranges"| Redis
    Game --- Cache["Guava catalog cache"]
```

| Component | Responsibility |
| --- | --- |
| `game-service` | Serves the React app and API from one origin. Owns authentication, the catalog, scoring, admin editing, and Kafka publication. |
| `leaderboard-consumer` | Runs as a separate process without an HTTP port. Consumes Kafka events, updates Redis, and rebuilds rankings from MongoDB when requested. |
| `infra` | Shared Gradle library containing ranking and event documents, the Redis ranking format, and connection defaults. |
| MongoDB | Stores accounts, sessions, game definitions, attempts, and durable leaderboard state. Game completion needs a replica set for its multi-document transaction. |
| Redis | Holds the ordered leaderboard for page reads. MongoDB holds the data needed to rebuild it. |
| Kafka | Carries completed-game ranking snapshots and rebuild requests from the game service to the consumer. |
| Guava | Caches game catalog pages inside each game-service instance. Player progress is read separately from MongoDB. |

## Main flows

1. **Sign in and play.** The game service authenticates a session cookie on API requests. Players browse the catalog, open an attempt, and submit answers for server-side scoring. Each new attempt saves a copy of the game definition so later edits do not change its questions.
2. **Complete a game.** One MongoDB transaction records the final answer, updates the player's best scores, and inserts a leaderboard event into the outbox. After the commit, the game service queues a Kafka send. The browser can show the final score as soon as the MongoDB transaction completes.
3. **Read the leaderboard.** The consumer applies Kafka batches to Redis. The game service reads the requested part of the sorted set and resolves player names from MongoDB. Paginated requests cover all ranked players, and requests without pagination parameters return the first 100.
4. **Edit a game.** The admin API checks the signed-in account's role and rejects saves based on an older revision. A successful save clears catalog pages in the handling instance. Existing attempts keep their saved definition, and new attempts read the latest version from MongoDB.

## Consistency and recovery

| Situation | Behavior |
| --- | --- |
| A final answer is retried | The conditional attempt update prevents double scoring. An identical accepted answer returns saved progress. |
| Kafka is unavailable | Game completion can succeed while MongoDB is available. The outbox retains the event and the publisher retries it. |
| The consumer is stopped | Kafka keeps published events for the consumer to process after it resumes from its committed offsets. Rankings can lag behind game results. |
| Redis is unavailable or its leaderboard is being initialized | The leaderboard returns HTTP 503 when the projection cannot be read. Failed consumer batches retry before offsets advance. A rebuild request reloads ranking snapshots from MongoDB. |
| An admin edits a game on another game-service instance | A previously cached catalog page can remain stale for up to 30 seconds. New attempts still load the game from MongoDB. |

Leaderboard delivery can produce duplicate or out-of-order events. Each update includes the player's full ranking and a version. Redis uses that version to keep the newest ranking.

## Deployment

The Gradle build produces two executable JARs and one shared library. Docker Compose starts the local MongoDB replica set, Redis, and Kafka. The game service and consumer run separately and share their connection settings. The checked-in Compose topology uses a single MongoDB replica-set member and a single Kafka broker for local development.

GitHub Actions runs the backend and frontend tests on every branch push. Local startup, configuration, and index migration instructions are in the [README](../README.md). For storage details, endpoint contracts, and write ordering, see the [low-level design](low-level-design.md).
