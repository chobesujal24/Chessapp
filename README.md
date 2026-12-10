# Chessapp: automatic APK releases

The permanent address for this repository's update manifest is:

```text
https://github.com/chobesujal24/Chessapp/releases/latest/download/manifest.json
```

This address redirects to the latest published GitHub Release. The repository must remain public for an unauthenticated phone to download it. It is also the default update URL in newly built versions of this app. If you rename, transfer, or make the repository private, this address may no longer work; update the app configuration accordingly.

## One-time setup

1. Obtain the **same signing keystore and signing key used for the APK already installed on your phone**. The configured key alias is `upload`. The key must use the `STORE_PASSWORD` and `KEY_PASSWORD` values below. A newly generated key, a debug key, or a different app ID will not upgrade that installation; uninstalling to change signing keys removes local app data. Do not commit the keystore or share its contents or passwords in chat.
2. Encode the keystore locally as a single line. For example, on Linux use `base64 -w 0 path/to/your-keystore.jks`; on macOS use `base64 -i path/to/your-keystore.jks | tr -d '\n'`. Keep the output secret.
3. On GitHub, open **Settings → Secrets and variables → Actions → Secrets**, and add these repository secrets:
   - `KEYSTORE_BASE64`: the complete base64-encoded keystore.
   - `STORE_PASSWORD`: its store password.
   - `KEY_PASSWORD`: the password for the `upload` key.
4. Ensure Actions are enabled and the repository allows GitHub Actions to create releases. The workflow requests `contents: write` for its `GITHUB_TOKEN`.
5. Merge this workflow into `main`. Pushes to `main` build a signed APK and publish a release automatically. Alternatively, after merging, use **Actions → Build and publish APK → Run workflow** on `main`. Feature branch pushes do not publish.

The workflow assigns `versionCode = 1 + GitHub Actions run number` and `versionName = 1.0.<versionCode>`. If the installed APK already has a version code greater than or equal to the first generated code, set the repository Actions **variable** `RELEASE_VERSION_CODE_OFFSET` to at least the installed version code before running the workflow. Keep that offset fixed afterwards; decreasing it can prevent upgrades. The workflow checks that a new code is greater than the code in the latest release's manifest, but cannot inspect the version installed on your phone. A re-run of an already published run will not produce a new version; start a new workflow run instead.

Each release contains `app-release.apk` and `manifest.json`. The manifest is generated from the APK's Gradle output metadata and actual bytes; the changelog uses `release-notes.txt` when present (otherwise it is empty). The APK URL is tied to that release's unique tag. Publication starts as a draft, and the release becomes latest only after both assets are uploaded. If publication fails after creating the draft, inspect or delete the incomplete draft and start a new workflow run. If an existing latest release lacks `manifest.json`, the workflow stops for manual review instead of guessing its version.

### Optional APK download proxy (CDN)

Set the repository Actions **variable** `APK_DOWNLOAD_BASE_URL` (Settings → Secrets and variables → Actions → Variables) to an `https://` URL prefix to route manifest `apkUrl` entries through a proxy or custom CDN — for example a Cloudflare Worker that fetches from GitHub Releases:

```text
https://frosty-poetry-71aa.chobesujal24.workers.dev/releases/download
```

When set, every generated URL (universal and per-ABI) becomes `<APK_DOWNLOAD_BASE_URL>/<tag>/<apk-filename>`, e.g. `https://…workers.dev/releases/download/build-42/app-universal-release.apk`; when unset or empty, the manifest keeps the default `https://github.com/<owner>/<repo>/releases/download/<tag>/<apk-filename>` URLs. GitHub Releases remains the origin the workflow uploads the APKs and manifest to, and the SHA-256 checks in the app are unchanged. The variable must start with `https://`; anything else fails manifest generation.

## Updating the phone

In the currently installed app, open **Settings → Advanced → Custom Update Manifest URL** and paste the permanent URL above. Check for updates and choose **Download & Install**, allowing Android's install permission if requested. After updating, new versions use this URL by default (an existing custom URL may still override it). An in-place upgrade preserves app data when the application ID and signing certificate match and the new version code is higher; keep a backup of important data where possible.

## Chess engines and AI runtimes

The optional **Lichess cloud evaluation (cached)** profile uses the public endpoint `https://lichess.org/api/cloud-eval` for standard chess. Turn it on in AI Lab to send positions to Lichess. It returns previously cached evaluations only; a cache miss, unsupported variant, or connection failure falls back to the app's local search. It is disabled by default and is not the A.C.A.S server. Lichess asks clients to use this API for a few positions rather than bulk lookups: https://github.com/lichess-org/api/blob/master/doc/specs/tags/analysis/api-cloud-eval.yaml

The separate external WebSocket profile expects a **raw UCI-over-WebSocket** service and has no default address. The upstream Psyyke/A.C.A.S desktop server is a different JSON-based protocol, listens on its own device's loopback interface, and cannot be substituted merely by entering its website or port. Connecting this app to that server would require a compatible adapter and a reachable deployment. For a raw service, enter its actual `wss://` address; `127.0.0.1` refers to the Android phone itself. Upstream server: https://github.com/Psyyke/A.C.A.S/tree/main/appServer

The app includes an experimental on-device GGUF coach (llama.cpp b11960, CPU on arm64-v8a and x86_64) and Sherpa-ONNX neural voice. Download or import a compatible GGUF model in AI Lab and select **On-device GGUF** in advanced settings. Choose a complete Sherpa voice archive from the catalog and select **On-device neural voice**; the archive is checksum-verified when downloaded and extracted to app cache on first use. Other model formats are stored but not run. If model inference fails the rule-based coach is used; if neural synthesis fails Android system TTS is used. A user has reported successful on-device GGUF inference; broader device/model testing and neural voice validation are still required.

### Same-phone LLM and voice options

The optional custom coach endpoint accepts an OpenAI-compatible base URL ending in `/v1`, a model ID and an optional bearer key. Local inference does not require an endpoint.

One option is [PocketPal AI](https://github.com/a-ghorbani/pocketpal-ai/blob/v1.25.1/docs/local-api-server.md): install a release with its local API feature, load a compatible model, enable Local API Server in PocketPal settings, and keep PocketPal running. On the same phone, its default base URL is `http://127.0.0.1:8080/v1` (use the port shown by PocketPal), not a remote server address. In AI Lab's custom LLM settings enter that base URL, the served model ID (available at `/v1/models`) and the key if one was set, then test and enable the endpoint. PocketPal's store build gates the server behind Plus; check the [release](https://github.com/a-ghorbani/pocketpal-ai/releases) and its current terms. Network cleartext is allowed by this app for loopback only, not arbitrary LAN HTTP. OS background restrictions or an unloaded model can interrupt service. This has not been verified on a device here.

The optional Android system Text-to-Speech fallback can also use an independently installed system engine such as [SherpaTTS](https://github.com/woheller69/ttsengine). The embedded neural runtime instead requires a complete Sherpa archive containing the model, tokens and espeak data; a lone ONNX file is insufficient. Neural pitch selection is not supported. Check model licenses and the third-party notices before distribution.


### Local debug signing

Debug builds (`:app:assembleDebug`, `:app:assembleDebugAndroidTest`) automatically generate the
development-only `debug.keystore` on first use via the `ensureDebugKeystore` Gradle task; an existing
key is never overwritten. To create it ahead of time, run `bash scripts/create_debug_keystore.sh`, or
use `keytool` directly:

```sh
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" \
  -keyalg RSA -keysize 2048 -validity 10000
```

This key is ignored by Git and cannot upgrade an installation signed with a different key.

### Building the native runtimes

The Android build requires NDK 29.0.13113456 and CMake 3.22.1. CMake fetches the pinned llama.cpp source archive and checks SHA-256; Gradle fetches the official Sherpa-ONNX 1.12.18 Android AAR and checks SHA-256. First builds therefore need internet access. GGUF inference is CPU-only, supports arm64-v8a and x86_64, returns a whole response rather than token streaming, and uses threads, context size, temperature, top-p and token limit; other hardware/sampling controls are not wired to this backend. 32-bit devices keep the rest of the app and the rule-based fallback. These changes require a full Android build, model-load, synthesis, cancellation and 16-KB-page device test before release.

### Voice troubleshooting and customization

In **AI Lab → Advanced → Voice & TTS Studio**, install/select a complete Kokoro or Piper `.tar.bz2` pack and use **Test Voice Sample**. The first test may take time while the archive is extracted and the model loads; the status reports preparation, synthesis, playback, or an error. Neural audio uses Android's media volume. **Test Android voice separately** helps distinguish a pack/runtime problem from system playback; check media volume, Bluetooth routing, and Android text-to-speech settings if both are silent. If neural speech fails, the app tries Android TTS and labels that fallback; Android TTS may itself need an installed voice. Kokoro's English v0.19 pack provides 11 synthetic speakers, selectable globally or by fictional coach; Piper Lessac supplies one. They are synthesized voices, not recordings or impersonations of real coaches. Neural pitch adjustment is not available.

The quick dark-mode toggle selects Matte Midnight (the existing `deep_tide` theme ID); Midnight Graphite remains available in the theme gallery, and the board gallery includes additional independently created themes. See `docs/acas-feature-audit.md` for a scoped comparison with upstream A.C.A.S.; the app does not claim full parity. These voice and UI changes still require testing on physical Android devices.

### APK download size

Release CI publishes a universal APK and processor-specific APKs (arm64-v8a, armeabi-v7a, x86_64, and x86). Each contains the same app and supported local runtimes, but only the native libraries for that processor. Newer in-app updaters choose a compatible APK automatically and verify its SHA-256; older installed versions still download the universal APK for their first update. On the GitHub release page, choose the APK matching your device, or the universal APK if unsure. The Stockfish 19 Full NNUE network and smaller Lite network are included; coach and neural voice models remain separate downloads. CPU-specific APKs do not add functionality that was unavailable on that processor in the universal build. CI reports the actual APK size breakdown for each release.

### Asking the on-device coach

Install or import a GGUF model in AI Lab, then send a coach message. In Hybrid Auto, chat tries the selected installed GGUF first and loads it on demand; it reuses the loaded context for later messages when possible. The chat displays loading/thinking status and labels the source of each response. If the local model is unavailable, Hybrid Auto can send the question and position context to the configured cloud coach before using the rule-based fallback. Choose **On-device GGUF** in Advanced settings to avoid cloud chat. An enabled custom API remains the priority in Hybrid Auto. No model download starts automatically. Tactical alerts have their own existing backend order.

### Learn a heuristic style from your games

In Tools → DoppelMaia → Heuristic profiles, choose or paste a standard-chess PGN (up to 2 MB and 200 games). Enter the player name exactly as it appears in the PGN and select Auto, or select a color for unnamed game exports. The app processes the games locally, rejects illegal/unsupported games, removes duplicate move sequences, and requires at least two distinct games and 20 selected-player moves. The report shows selected-player captures and checks relative to positions where those moves were possible, plus castling, skipped and duplicate counts. Apply the smoothed capture/check preferences to the profile editor, review the other settings, then save and activate it. Enable the Human-style predictor in Engines and the Human prediction overlay on the board to use it.

This is a small statistical fit to the existing handcrafted predictor, **not Maia neural-network training or a trained Maia model**; it does not export Maia/Lc0 weights, estimate playing strength, validate prediction accuracy, or reproduce the full A.C.A.S. trainer. Samples are biased by the positions played, and these controls may not reproduce a player's choices. PGNs are processed on-device and are not uploaded by this feature. Only the resulting profile values are saved; the imported PGN is not stored by the learner. Use assistance only in settings permitted by the chess service's fair-play rules.

### Neural Maia and DoppelMaia

The on-device trainer is embedded directly in Tools → DoppelMaia. Switch to Heuristic profiles for the separate style editor; switching away from the trainer or leaving Tools stops an active run, so save a finished model before navigating away.
The guided screen can fetch **public completed** games directly from Chess.com or Lichess after you enter a username and explicitly tap Fetch; no password or account connection is required. Fetching sends the username and your IP address to that service. Choose a time control, optional date range and up to 5,000 games. Requests are restricted to the two fixed public APIs; rate limits, private/missing games and service availability may prevent collection. Stop can preserve games already received, and the collected PGN can be exported. Network collection has a 32 MiB per-response limit; local imports have a 100 MiB total limit. Data is replayed and checked locally, with duplicates and unsupported games rejected.

The preview shows training/validation game and position counts before training. When per-game player ratings are available, target Elo and range filter whole games, excluding unrated games; the independent validation split is preserved. Widen the range if either split has no positions. Prepared positions can be explicitly saved, restored, cleared or exported. Training settings are remembered locally; the username and original game files are not automatically saved. Progress shows encoding, epochs, updates, and training/validation curves; comparisons are move prediction, not Elo or game strength. Use **Save and use trained model** after a verified export, then enable the Human prediction overlay.

Maia 3's original [ONNX model](https://github.com/Psyyke/A.C.A.S/blob/95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764/app/assets/engines/Maia3/model/maia3_simplified.onnx) can be downloaded explicitly in the screen or imported manually; the 43.6 MiB download contacts GitHub and verifies SHA-256 `405bf76c15727dad8728b352c06a8f3c1b80fb2760e8d666b32485c63d75b856` before storing it. Original Maia/Lc0 networks for 1100–1900 and 2200 are packaged; Maia 2200 is by CallOn84. They are single-node human-move policy models, not a promise of playing strength. Original Maia and custom Lc0 weights require a recent Android System WebView supporting the cross-origin-isolated allowlist and SharedArrayBuffer. Older WebViews report that these models are unavailable. For supported WebViews the app allowlists only its locally served Maia origin in a dedicated profile; this relaxes WebView isolation for that trusted origin. Switching profiles after a WebView update can make previously stored models appear missing; export them first and re-import if necessary. Maia 3 accepts separate moving-player and opponent Elo inputs; original Maia instead uses its selected rating network. Select whether to predict the side to move or the reply to the leading move.

For Maia 3, train on your own games, a preferred opening, pawn-square goals, or one of 18 curated personality presets with 20 editable trait weights. Full-transformer training requires WebGPU; the adapter can use CPU or WebGPU. Import PGN, supported site JSON or checked reusable data; choose validation split, seed, epochs and other training controls. Export prepared data, models and reports using Android's file picker, or import a compatible model. For original Maia, the game-based trainer fine-tunes the last policy convolution and exports Lc0 weights; it requires positions with eight history frames. Models and games are otherwise local. Held-out move matching is not a playing-strength rating. Training can consume substantial memory and time; keep the screen open.

This remains an **experimental, incomplete upstream port**. Maia 2, other upstream engine settings, original Maia custom goals beyond imitation, and some upstream data and report controls are not implemented. Android x86_64 emulator tests passed for Maia 3 base inference and a small CPU-adapter training run, including saving and using the trained model for a legal prediction. Original Maia inference and training, full-transformer WebGPU training, real game-service connections, and physical ARM/lifecycle behavior still need compatible-device validation. The separate style-profile editor is heuristic, not neural training.

### Review and overlay limitations

Game Review supports Standard and Chess960 games. Its presets are time budgets,
not guarantees of search depth. Fusion uses available local Stockfish candidates;
a cloud, external or Kotlin fallback is not blended. The visual editor currently
creates Standard positions. Lichess review sync fetches the latest 25 completed
games; use PGN import for older games. Offline Maia requires a selected compatible
model and supported runtime.

Opening-book imports accept Standard Polyglot `.bin` and annotated `.epd` files
up to 32 MiB; EPD is limited to 100,000 positions and 400,000 moves. EPD ordering
is not a statistical win rate or move probability.
Hanging-piece markers are geometric heuristics, not proof of a winning capture.
Moves on Demand applies to Studio; live board selection is not yet wired. Additional
live sites and player-color detection are experimental and may stop working when a
site changes its board markup. Coach move hiding redacts known notation in answers
and suppresses automatic spoken commentary, but cannot guarantee that a model will
never describe a move in words. Other board and engine panels are separate from
that chat setting. Use assistance only where service rules permit it.

### Board evaluation, arrows, and sound

In ordinary arrow mode, AI Lab's enabled sources supply analysis in this order: raw UCI WebSocket,
Lichess cloud cache, local Stockfish, then local Kotlin search. Fusion α is a separate
standard-chess engine using a selected Maia 3 policy and the bundled Stockfish 18 Lite
Single WASM worker. Select Fusion α in AI Lab and install or select a Maia 3 model in
Neural Maia. Fusion never substitutes a Stockfish-only move when Maia is unavailable;
when no mixed candidate passes its filters it ranks plausible Maia moves with the
configured personality and personal variation instead. Its settings include the upstream
Elo, quality gate, candidate, sampling, wait and worker options. Original Maia models
are not compatible with Fusion α. The evaluation
bar separately uses full-strength Stockfish 19 Full, one line and no depth cap,
with a 2-second search budget. Game Review and its variation/retry analysis use
Stockfish 19 Full independently of AI Lab, with Quick (0.15 s), Fast (0.4 s), Balanced (1.5 s),
Thorough (5 s), and Deep (15 s) per-position budgets and two requested lines.
Actual completed depths depend on the device and position; the budget is not a
guarantee of a particular or maximum depth. Quick is faster but shallower and may
miss tactics or misclassify moves; use a longer preset for critical positions.
Review runs locally, so its speed and classifications will not match Chess.com’s
server-based review. Great labels based on the gap need
both lines to complete at a comparable depth. Review reports an error rather than
silently treating a Kotlin fallback as Stockfish. The bar is unavailable for
variants other than standard chess and Chess960 or if Full fails. AI Lab's
selected source supplies arrow analysis; Studio and Live coach hints and Studio
move labels use the independent profile (local fallback for unsupported variants).
The separate neural or heuristic human prediction is not Stockfish.
Use assistance only where the chess service's fair-play rules permit it.

AI Lab includes native **Stockfish 19 Full** and **Stockfish 19 Lite**. Enabling one disables the other; existing local Stockfish settings migrate to Full. Lite uses the smaller P_hm neural network and is weaker. Both support standard chess and Chess960; other variants use the configured external engine or Kotlin fallback. The Full network is downloaded and checksum-verified when building the app, packaged in the APK, and copied to private storage on first use. This requires about 100 MB of additional free storage and substantial memory. If native initialization fails, analysis falls back to local Kotlin search; check the displayed engine source.

The AI Lab **Strong analysis preset** requests depth 30, one principal variation,
full strength and up to 15 seconds per position on local Stockfish. This is a
limit, not a promised depth or response time; deep analysis is slower and uses
more battery. Disable higher-priority external/cloud profiles to use it. Move
quality is a local heuristic, not Chess.com's classification; badges remain
hidden when comparable searches are unavailable or interrupted.

Board themes and synthesized sound packs are app-created alternatives, not
licensed Chess.com artwork or audio. Club Green uses a familiar flat green
palette but is not a 1:1 copy of textured boards or piece assets.

AI Lab's **No depth cap** setting removes the UCI depth limit for local Stockfish
and external UCI engines; the configured move-time budget still stops the search.
The Kotlin fallback has its own maximum depth of 16 and a 6-second time budget;
cloud-cache depth is determined by the cached result, not the slider. Completed
MultiPV lines are kept at the same depth and bounded scores are not shown as
exact evaluations. Search progress may appear before the final best move.

### Background downloads

Model, voice-pack, APK, and quick-update downloads started in the app use a data-sync foreground service. You can leave the app while they run; the download notification shows progress (when the server supplies a length) and can cancel all active transfers. Individual cancellation remains available in the app. On Android 13 and later, allow notifications to see download progress and results in the notification drawer; denying permission does not itself stop the transfer. APKs are still checksum-verified and installation requires your confirmation. Catalog assets with a published checksum are verified; custom URLs and catalog entries without a checksum are not authenticated.

Transfers are not resumed after the app process is killed, force-stopped, or restarted; retry them in the app. Android may limit or stop foreground data-sync work (including the Android 15 time budget), and very large transfers can therefore fail to finish in the background. No automatic retry is currently provided. Reopen the update screen to install a verified APK while the app process is still running.

### Other notifications

When notifications are allowed, the app can alert you once per newly discovered app/quick-update version, and can show the result of a game review or Chess.com sync that finishes while the app is in the background. Tap the alert to open the relevant screen. These review and sync jobs are not background services: they run only while the app process and their screen's ViewModel remain alive, so alerts are not guaranteed after the process is stopped. No periodic update checking or game-result monitoring is scheduled. Details are deliberately omitted from lock-screen alerts. Android notification channels let you separately control downloads, update availability, and review/sync results. On Android 13+, if you declined notification permission, re-enable it in Android's app notification settings.
