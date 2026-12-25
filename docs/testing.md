# Unit tests

Run these commands from the repository root with Java 21 and Node.js 22 LTS (22.22.2 or newer within the 22 release line). The suites use test doubles for external services and run without Docker, a running app, MongoDB, Redis, or Kafka. Gradle installs the locked frontend dependencies when needed.

| Command | Runs |
| --- | --- |
| `./gradlew check` | Both suites |
| `./gradlew test` | Backend tests with JUnit and Mockito |
| `./gradlew :game-service:testWeb` | Frontend tests with Vitest, React Testing Library, and jsdom |

Use `./gradlew :game-service:test --tests '*GameServiceTest'` to run one backend suite. After `npm --prefix web ci`, run `npm --prefix web test -- src/test/Game.test.jsx` for one frontend suite. Gradle writes each backend HTML report to `build/reports/tests/test/index.html` inside its module. Vitest reports results in the terminal.

## Frontend

| Suite | What it checks |
| --- | --- |
| [App](../web/src/test/App.test.jsx) | Restores a session, sends login and registration requests, shows invalid-credential errors, navigates catalog pages and returns to the same page when exiting a game, resumes the saved attempt, or starts a fresh one, clears the catalog on logout, and can retry a failed session request. It also checks that opening a game URL and submitting an answer renders the score and next question. It also checks the multiple-choice and numeric request payloads and whether direct leaderboard navigation and refresh fetch only the requested page. |
| [AdminGames](../web/src/test/AdminGames.test.jsx) | Checks creating a game with mixed question formats, loading it, and saving a question edit with the current revision. |
| [AuthPage](../web/src/test/AuthPage.test.jsx) | Submits typed credentials, prefills a returning guest's username, links between forms, blocks mismatched passwords, and disables submission while a request is in flight. |
| [Artwork](../web/src/test/Artwork.test.jsx) | Keeps the decorative graphic hidden from assistive technologies. |
| [Catalog](../web/src/test/Catalog.test.jsx) | Shows the loading and empty states and pagination controls, displays game information and saved progress, and passes the right game ID to start and attempt ID to resume. It also checks that the play button is disabled during a request. |
| [Leaderboard](../web/src/test/Leaderboard.test.jsx) | Checks ranking order, score display, loading and empty states, refresh, and navigation from an empty page. |
| [QuestionInput](../web/src/test/QuestionInput.test.jsx) | Checks true/false radio controls, multiple selections, and the numeric input. |
| [Game](../web/src/test/Game.test.jsx) | Requires a choice before submission, shows scored feedback and per-question points, and allows the player to advance, view the final score, and replay. |

## Backend

| Suite | What it checks |
| --- | --- |
| [JioGameApplication](../game-service/src/test/java/com/jiogame/JioGameApplicationTest.java) | Passes command-line arguments from the application entry point to Spring Boot. |
| [ApiAuthenticationConfiguration](../game-service/src/test/java/com/jiogame/config/ApiAuthenticationConfigurationTest.java) | Checks that the authentication filter is registered only for API routes. |
| [ApiAuthenticationFilter](../game-service/src/test/java/com/jiogame/filters/ApiAuthenticationFilterTest.java) | Checks thread-local player identity and cleanup after both successful and failed handlers, the JSON response for invalid sessions, and which authentication methods and routes allow anonymous requests. |
| [AdminGameController](../game-service/src/test/java/com/jiogame/controllers/AdminGameControllerTest.java) | Checks that only admin sessions can list, read, create, or update game definitions and their answer keys. |
| [AdminGameService](../game-service/src/test/java/com/jiogame/services/AdminGameServiceTest.java) | Checks game creation and answer validation, pins legacy attempts before edits, rejects stale revisions, and invalidates cached metadata after successful saves. |
| [AuthController](../game-service/src/test/java/com/jiogame/controllers/AuthControllerTest.java) | Maps session, registration, login, and logout requests to their responses. It checks cookie attributes, cookie clearing, and that authentication responses only expose public fields. |
| [AuthService](../game-service/src/test/java/com/jiogame/services/AuthServiceTest.java) | Checks name normalization, validation, password hashing, duplicate handling, legacy account upgrades, login failures, admin provisioning, and session issue, lookup, expiration, and revocation. |
| [GameController](../game-service/src/test/java/com/jiogame/controllers/GameControllerTest.java) | Checks pagination query parameters and all game routes, including that a signed-out player cannot start a game and that public question responses omit the answer key. |
| [QuestionType](../game-service/src/test/java/com/jiogame/db/QuestionTypeTest.java) | Checks scoring for each format, exact choice sets, equivalent decimals, and invalid input. |
| [GameCatalogCache](../game-service/src/test/java/com/jiogame/db/GameCatalogCacheTest.java) | Checks page keys, expiry, and invalidation during an in-flight catalog read. |
| [GameService](../game-service/src/test/java/com/jiogame/services/GameServiceTest.java) | Checks catalog paging, shared metadata with live player progress, ownership, fresh starts and resuming the latest unfinished attempt, answer validation, scoring, pinned game definitions, final completion, and retries. Simulated write races verify that a retry can return the stored score and that scoring writes check the expected question. |
| [LeaderboardEntry](../infra/src/test/java/com/jiogame/db/LeaderboardEntryTest.java) | Checks best-per-game totals, distinct game counts, and finish timestamps across replays. |
| [LeaderboardRedis](../infra/src/test/java/com/jiogame/infra/redis/LeaderboardRedisTest.java) | Checks that Redis members sort by score, distinct games, finish time, and player ID. |
| [LeaderboardService](../game-service/src/test/java/com/jiogame/services/LeaderboardServiceTest.java) | Checks Redis page boundaries, page counts and ranks beyond 100, absolute ranks, pagination validation, and recovery for a missing projection. |
| [LeaderboardEventPublisher](../game-service/src/test/java/com/jiogame/services/LeaderboardEventPublisherTest.java) | Checks immediate dispatch, the Kafka message key and payload, deletion after acknowledgment, and recovery after a rejected or failed send. |
| [LeaderboardEventConsumer](../leaderboard-consumer/src/test/java/com/jiogame/leaderboard/services/LeaderboardEventConsumerTest.java) | Checks one projection write per poll, Redis failure propagation, and rebuild ordering. |
| [LeaderboardController](../game-service/src/test/java/com/jiogame/controllers/LeaderboardControllerTest.java) | Checks that signed-in players can read the full ranking and individual pages. |
| [GameCompletionService](../game-service/src/test/java/com/jiogame/services/GameCompletionServiceTest.java) | Checks that completion saves its ranking and outbox event in one transaction, dispatches only after commit, and skips duplicate submissions. |
| [MongoIndexAnnotations](../game-service/src/test/java/com/jiogame/db/MongoIndexAnnotationsTest.java) | Checks that Spring Data resolves the account, session TTL, active-attempt, completed-attempt, and outbox index definitions. |
| [MongoDocumentCompatibility](../game-service/src/test/java/com/jiogame/db/MongoDocumentCompatibilityTest.java) | Checks that MongoDB documents written before the package move still map to the current records, including embedded questions and answers. |
| [GameSeed](../game-service/src/test/java/com/jiogame/db/GameSeedTest.java) | Checks that all seven JSON files load five usable questions each, that seeding uses insert-only fields, cache invalidation after seeding, and that malformed JSON fails before any writes. |
| [Game](../game-service/src/test/java/com/jiogame/db/GameTest.java) | Checks that the maximum score follows the question count, including an empty game. |
| [ApiErrors](../game-service/src/test/java/com/jiogame/controllers/ApiErrorsTest.java) | Checks that an HTTP error preserves its status and public reason and sets `Cache-Control: no-store`. |

The `Player` and `Attempt` records carry data and are exercised through the authentication and game suites. The React entry point mounts the app, and the App suite renders that component directly. These tests verify application behavior and the MongoDB operations it requests. Browser layout and MongoDB's execution of those operations require separate browser and database checks.
