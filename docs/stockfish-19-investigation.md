# Stockfish 19 integration

The app builds the modified native Stockfish 19 Full and Lite sources vendored
under `third_party/stockfish19`, replacing the Stockfish 18 dependency. The Full
network is fetched and verified during the build; Lite has a much smaller P_hm
network. See the third-party notices and source README for provenance and GPL
terms. Search limits still include a move-time budget even when depth is uncapped.

Android ABI packaging, JNI startup, resource consumption, stop/restart races,
Chess960 and lifecycle behavior require real-device validation; a successful
compiler or host test is not a substitute. If initialization fails, the app may
fall back to Kotlin search; inspect the source displayed with the evaluation.
