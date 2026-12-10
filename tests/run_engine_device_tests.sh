#!/usr/bin/env bash
# Keep diagnostics and the Gradle exit code in one shell: the emulator action
# runs each line of its script input as a separate command.
set +e
./gradlew --no-daemon --max-workers=2 -Dorg.gradle.jvmargs="-Xmx3g -Dfile.encoding=UTF-8" :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.chess.StockfishDeviceTest,com.example.chess.FusionStockfishDeviceTest,com.example.maia.MaiaDeviceTest,com.example.maia.MaiaTrainerDeviceTest,com.example.maia.MaiaTrainerHostDeviceTest,com.example.maia.MaiaTrainingDeviceTest,com.example.ui.DoppelMaiaEmbeddingTest,com.example.coach.LocalGgufCoachInstrumentedTest,com.example.ui.StudioActionButtonTest,com.example.ui.FusionAlphaEngineCardTest,com.example.ui.BoardThemeGalleryTest,com.example.ui.QueuedPremoveControlTest,com.example.live.LiveBoardViewportTest,com.example.live.LiveBoardReconnectTest,com.example.chess.GameReviewDeviceTest,com.example.ui.AppNavigationSmokeTest
result=$?
if [ "$result" -eq 0 ]; then python3 tests/check_stockfish_instrumentation.py; result=$?; fi
python3 tests/report_device_test_failures.py
exit "$result"
