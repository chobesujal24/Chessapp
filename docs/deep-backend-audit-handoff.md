# Deep backend audit handoff (services, updater, chess core, coach, persistence)

Scope (read): `DownloadService.kt`, `DownloadRuntime.kt`, `AppUpdateManager.kt`, `ApkVariantSelector.kt`,
`SharedHttpClients.kt`, `PersistentUciWsClient.kt`, `PolyglotOpeningBook.kt`, `ChessBoardEngine.kt`,
`BoardTacticalAnalyzer.kt`, `AcasPreferencesStore.kt`, `AcasLocalRepository.kt`, `LocalGgufCoach.kt`,
`GeminiChessCoach.kt`, `CustomLlmEndpointClient.kt`, `StreamingVoiceEngine.kt`, `ModelAssetManager.kt`.
Large files were read with targeted `rg` and bounded line ranges. Files owned by earlier handoffs were not
touched, and `BoardTacticalAnalyzer.kt` was not changed (no overlap with the UI session).

Nothing here has been compiled or run (no JDK 21 / Android SDK on the authoring machine).
Patch: `docs/deep-backend-audit.patch` (checked with `git apply --check` against the original files).
Line numbers refer to the patched files.

---

## Fixed in the patch

### P1-14 - DownloadService foreground ordering (`download/DownloadService.kt`)

1. **Stopping with a stale start id** (`:54`, `:135`). Every completion path called `stopSelf()`. If the app
   called `startForegroundService()` for a second download while the first job was finishing, the finishing
   job could stop the service before the queued `onStartCommand` ran `startForeground()`, which Android 12+
   reports as `ForegroundServiceDidNotStartInTimeException` (the app crashes). The service now records the
   newest `startId` and stops with `stopSelf(lastStartId)` (`stopIfIdle()`), so a pending start always reaches
   `startForeground()`. `onTimeout` (`:142`) still stops unconditionally, as Android 15 requires.
2. **`startForeground()` throwing** (`:61`). On Android 12+ promotion can be refused (background start, or the
   Android 15 dataSync time limit), which crashed the service. It is now caught: a result notification
   explains the problem and the service stops before the deadline.
3. **Blank model id** (`:213`). `downloadJobKey()` is now a pure function; a MODEL request with a blank id is
   rejected instead of running as `model:`.

### P1-13 - Chess960 start positions (`chess/ChessBoardEngine.kt`)

4. `initialPosition(CHESS960)` produced a new random back rank on every call (`:109`). New deterministic
   `chess960StartFen(index)` (`:128`, Scharnagl numbering, 0..959, 518 = standard) and an optional
   `chess960Index` parameter on `initialPosition`. Without an index the behaviour is unchanged (random new
   game), so all existing callers keep working.
   **Follow-up (not in this patch, files outside scope):** call sites that rebuild an existing game must not use
   a random start: `chess/PgnParser.kt:75`, `:160`, `:214` and `chess/GameReviewAnalyzer.kt:131` call
   `initialPosition(variant)`. For Chess960 they should use the game's `FEN`/`SetUp` tag (Chess960 PGNs carry
   one) or fail clearly instead of replaying moves on a random position.

### External UCI WebSocket (`chess/PersistentUciWsClient.kt`)

5. **Every move stalled when the server was down** (P1, `:525`). With an unreachable WS server each
   position waited up to 2.2 s (open) plus 2.2 s (`uciok`) before the local fallback. New `UciWsConnectBackoff`
   (`:710`): after a failed connect the WS is skipped for 1 s, 2 s, 4 s ... up to 30 s; success or a URL change
   resets it.
6. **Final result could be dropped** (P1, `:514`). The final snapshot went through `trySend`, so a full buffer
   silently dropped it and the coordinator re-ran the whole search locally. Final frames now use
   `trySendBlocking`; streaming frames still use `trySend`.
7. **Valid searches discarded as "no result"** (P1, `:676`). `bestmove` used `tracker.snapshot(bestMove)`,
   which returns nothing when a movetime cutoff lands right after a fail-high on a new move. It now uses
   `tracker.finalSnapshot(bestMove)`, the same rule as native Stockfish (`UciPvTracker` itself is unchanged).
   `bestmove (none)` yields no snapshot.

### Persistence and coach

8. **Corrupted preferences file broke settings forever** (P1, `data/AcasPreferencesStore.kt:30`). The DataStore
   had no corruption handler: reads were masked by `.catch` (`:509`), but every `edit()` kept failing, so no
   setting (including `EngineBudget`) could be saved again. Now
   `ReplaceFileCorruptionHandler { emptyPreferences() }` resets to defaults. `EngineBudget` persistence and
   rebase logic is unchanged.
9. **Custom LLM URL validation** (P1, `coach/CustomLlmEndpointClient.kt:273`, used at `:63` and `:191`). Any
   `http://` host was accepted, but `network_security_config.xml` only allows cleartext to loopback, so LAN
   URLs failed later with a confusing platform error, and URLs with embedded credentials were accepted. The API
   key would also have been sent in cleartext if the policy were relaxed. New `customLlmBaseUrlProblem()`
   accepts HTTPS anywhere and `http://` only for `127.0.0.1`, `localhost`, `10.0.2.2`, with a clear message.

Tests added (plain JUnit): `Chess960StartTest`, `UciWsConnectBackoffTest`, `CustomLlmUrlValidationTest`,
`DownloadJobKeyTest`.

---

## Open findings (not changed)

### P1

10. **PGN / Game Review Chess960 replay** - see item 4 follow-up (`PgnParser.kt:75`, `:160`, `:214`,
    `GameReviewAnalyzer.kt:131`).
11. **Local GGUF errors outside `Exception`** - `coach/LocalGgufCoach.kt:79-85` catches `Exception` and
    `LinkageError` only. Any other `Error` (for example `OutOfMemoryError` while decoding a large answer)
    escapes on the `local-gguf` executor thread, which crashes the app, and the coroutine is never resumed.
    Catch `Throwable` there, resume with an exception, and rethrow only fatal VM errors after resuming.

### P2

12. **No call timeout on the shared HTTP client** - `net/SharedHttpClients.kt:22-23` sets connect/read
    timeouts only; a server that trickles bytes can keep a manifest or coach call alive indefinitely. Add
    `callTimeout` on per-purpose clients (not on the download client).
13. **`currentCoroutineContext()[Job]!!`** - `update/AppUpdateManager.kt:408`, `:472`;
    `coach/ModelAssetManager.kt:260`, `:437`. Safe today (always inside `scope.launch`), but
    `currentCoroutineContext().isActive` expresses the same without `!!`.
14. **APK variant fallback** - `update/AppUpdateManager.kt:599` falls back to the universal top-level
    `apkUrl` when no ABI variant matches; correct, but nothing logs that a variant manifest was ignored.
    `ApkVariantSelector` itself is correct (HTTPS, 64-hex SHA-256, positive size, device ABI order) and
    already tested.
15. **`countAttackers` allocations** - `chess/ChessBoardEngine.kt:617`, `:625` allocate `listOf`/`arrayOf`
    per call; `findHangingPieces` calls it up to 128 times per position (on `Dispatchers.Default`). Hoist
    the delta tables to constants. No crash paths and no `!!` found in `ChessBoardEngine.kt` or
    `BoardTacticalAnalyzer.kt` (P1-12 audit result: clean).
16. **TTS readiness flag** - `coach/StreamingVoiceEngine.kt:33`/`:59` writes `isReady` from the TTS init
    callback without `@Volatile`; mark it volatile.
17. **APK rename fallback** - `update/AppUpdateManager.kt:451-454` falls back to
    `copyTo` when rename fails, leaving a partially copied APK if the copy throws; delete `apkFile` on
    failure.

### Checked and fine

- `DownloadRuntime` is a correct process-wide singleton (double-checked locking, application context).
- APK download: HTTPS-only (including after redirects), size cap during streaming, SHA-256 verified before
  the atomic rename, `.part` cleaned on failure and cancellation, `CancellationException` rethrown.
- `readUtf8Limited` bounds response and file reads; responses are closed with `use`.
- `PolyglotOpeningBook`: 32 MB cap, 16-byte alignment check, EPD line/position/move caps, all parsing in
  `Result`.
- `GeminiChessCoach` and `CustomLlmEndpointClient` rethrow `CancellationException` before broad catches;
  `executeRequest` cancels the OkHttp call on coroutine cancellation.
- `ModelAssetManager` downloads: HTTPS-only, size cap, optional SHA-256, `.part` + rename.

---

## Verification

```bash
./gradlew --no-daemon :app:testDebugUnitTest --tests "com.example.chess.Chess960StartTest" --tests "com.example.chess.UciWsConnectBackoffTest" --tests "com.example.coach.CustomLlmUrlValidationTest" --tests "com.example.download.DownloadJobKeyTest" --tests "com.example.download.DownloadStateTest" --tests "com.example.update.ApkVariantSelectorTest"
./gradlew --no-daemon --max-workers=2 -Dorg.gradle.jvmargs="-Xmx3g -Dfile.encoding=UTF-8" -Dorg.gradle.parallel=false :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
```

Manual device checks:
- Start a model download, and while it finishes start a second one: no crash, both complete.
- External WS engine pointed at a stopped server: positions fall back to local analysis without a 2-4 s delay
  each time; restarting the server reconnects within 30 s (or immediately after editing the URL).
- Custom LLM with `http://192.168.x.x` shows the new validation message; `http://127.0.0.1` and HTTPS work.
- New Chess960 game still gets a random start; the same index always gives the same position.
