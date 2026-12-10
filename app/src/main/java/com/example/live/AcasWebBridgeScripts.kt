package com.example.live

import com.example.chess.BookMoveEntry
import com.example.chess.HangingPieceMarker
import com.example.chess.LiveMoveFeedback
import com.example.chess.MoveQuality
import com.example.chess.PieceSafetyState
import com.example.chess.formatMaiaBadge
import com.example.chess.predictionArrows
import com.example.chess.EngineEvaluation
import com.example.chess.Square
import com.example.chess.SquareControlStatus
import com.example.net.readUtf8Limited
import com.example.ui.theme.AcasArrowPalettes
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class LiveChessSite(
    val id: String,
    val displayName: String,
    val playUrl: String,
    val botPracticeUrl: String
) {
    CHESS_COM(
        id = "chesscom",
        displayName = "Chess.com",
        playUrl = "https://www.chess.com/play/computer",
        botPracticeUrl = "https://www.chess.com/play/computer"
    ),
    LICHESS(
        id = "lichess",
        displayName = "Lichess.org",
        playUrl = "https://lichess.org/analysis",
        botPracticeUrl = "https://lichess.org/#ai"
    ),
    PYCHESS(
        id = "pychess",
        displayName = "Pychess.org",
        playUrl = "https://www.pychess.org/",
        botPracticeUrl = "https://www.pychess.org/variants"
    ),
    PLAYSTRATEGY(
        id = "playstrategy",
        displayName = "PlayStrategy",
        playUrl = "https://playstrategy.org/",
        botPracticeUrl = "https://playstrategy.org/analysis"
    ),
    CHESSTEMPO(
        id = "chesstempo",
        displayName = "ChessTempo",
        playUrl = "https://chesstempo.com/play-chess-online/",
        botPracticeUrl = "https://chesstempo.com/chess-tactics/"
    ),
    CHESS_ORG(
        id = "chessorg",
        displayName = "Chess.org",
        playUrl = "https://chess.org/",
        botPracticeUrl = "https://chess.org/"
    ),
    PAPERGAMES(
        id = "papergames",
        displayName = "Papergames",
        playUrl = "https://papergames.io/en/chess",
        botPracticeUrl = "https://papergames.io/en/chess"
    ),
    CHESS_NET(
        id = "chessnet",
        displayName = "Chess.net",
        playUrl = "https://www.chess.net/",
        botPracticeUrl = "https://www.chess.net/"
    );

    companion object {
        fun fromId(id: String): LiveChessSite = entries.firstOrNull { it.id == id } ?: CHESS_COM
    }
}

object AcasWebBridgeScripts {

    @Volatile
    private var otaBridgeOverrideScript: String? = null

    private const val MAX_OTA_BRIDGE_BYTES = 2L * 1024 * 1024 // 2 MB

    /**
     * Loads a hot-patched Tier-1 OTA WebView bridge script from app-internal storage.
     * Enforces size bounds and verifies expected bridge/render entry points plus host allowlist guard.
     */
    fun loadOtaBridgeOverride(file: File): Boolean {
        return runCatching {
            if (!file.exists() || !file.isFile || file.length() !in 128L..MAX_OTA_BRIDGE_BYTES) return false
            val text = file.readUtf8Limited(MAX_OTA_BRIDGE_BYTES)
            val hasChannel = text.contains("AcasCommLinkChannel") || text.contains("AcasCommLink")
            if (!text.contains("__ACAS_RENDER__") || !hasChannel || !text.contains("TRUSTED_HOSTS")) {
                return false
            }
            otaBridgeOverrideScript = text
            true
        }.getOrDefault(false)
    }

    fun effectiveInjectionScript(): String = otaBridgeOverrideScript ?: INJECTION_SCRIPT

    /**
     * Lightweight, non-invasive ad-hider & portrait mobile board-fit CSS injected on page load.
     * On Chess.com portrait viewports, overrides height-clamped inline board widths so the primary
     * interactive board fills the full browser width (matching a normal mobile browser) while
     * preserving native WebWorkers, Canvas, WebGL, ServiceWorkers, mini-board thumbnails, and drag math.
     */
    val RENDERER_STABILITY_SHIM: String = """
        (function() {
          try {
            const host = (location.hostname || '').toLowerCase();
            const isChessCom = host === 'chess.com' || host.endsWith('.chess.com');
            const isLichess = host === 'lichess.org' || host.endsWith('.lichess.org');
            // A page without a mobile viewport otherwise renders in WebView's ~980px
            // desktop viewport; the portrait board CSS below would never match.
            if (isChessCom || isLichess) {
              let viewport = document.querySelector('meta[name="viewport"]');
              if (!viewport) {
                viewport = document.createElement('meta');
                viewport.name = 'viewport';
                (document.head || document.documentElement).appendChild(viewport);
              }
              if (!/(?:^|,)\s*width\s*=\s*device-width\s*(?:,|$)/i.test(viewport.content || '')) {
                viewport.content = 'width=device-width, initial-scale=1';
              }
            }
            if (isChessCom) {
              if (!window.__ACAS_UPDATE_BOARD_FIT__) {
                let bodyClassObserver = null;
                let syncRaf = 0;
                const ensureBodyObserver = () => {
                  if (bodyClassObserver || !document.body || typeof MutationObserver !== 'function') return;
                  bodyClassObserver = new MutationObserver(() => scheduleBoardFit());
                  bodyClassObserver.observe(document.body, { attributes: true, attributeFilter: ['class'] });
                };
                const updateBoardFit = () => {
                  const root = document.documentElement;
                  if (!root) return;
                  ensureBodyObserver();
                  const innerW = window.innerWidth || 0;
                  const clientW = root.clientWidth || innerW;
                  // Before the mobile viewport settles, root.clientWidth can reflect the
                  // body's default margins; using it leaves the board permanently undersized.
                  const width = Math.floor(innerW > 0 ? innerW : clientW);
                  const height = Math.floor(window.innerHeight || root.clientHeight || 0);
                  const fit = width > 0 && width <= 760 && height > width;
                  root.classList.toggle('acas-portrait-board-fit', fit);
                  if (fit) {
                    const body = document.body;
                    const cls = body && body.classList ? body.classList : null;
                    const rootFontPx = (window.getComputedStyle && parseFloat(window.getComputedStyle(root).fontSize)) || 10;
                    const hasVisibleEval = !!(cls && cls.contains('with-visible-evaluation'));
                    const hasPieces = !!(cls && cls.contains('with-pieces'));
                    const hasOutsideCoords = !!(cls && cls.contains('outside-coords') && !hasPieces && !cls.contains('real-3d'));
                    let sideInset = 0;
                    if (hasVisibleEval) {
                      const evalEl = document.querySelector('#board-layout-evaluation, .board-layout-evaluation');
                      const evalInner = evalEl && evalEl.firstElementChild ? evalEl.firstElementChild : evalEl;
                      const evalRect = evalInner ? evalInner.getBoundingClientRect() : null;
                      const evalW = evalRect && evalRect.width > 4 ? Math.min(48, evalRect.width) : (2 * rootFontPx);
                      sideInset += evalW + rootFontPx;
                    }
                    if (hasPieces) {
                      const piecesEl = document.querySelector('#board-layout-pieces, .board-layout-pieces');
                      const piecesRect = piecesEl ? piecesEl.getBoundingClientRect() : null;
                      const piecesW = piecesRect && piecesRect.width > 4 ? Math.min(72, piecesRect.width) : Math.round(width / 11);
                      sideInset += piecesW;
                    }
                    if (hasOutsideCoords && !hasVisibleEval) {
                      sideInset += 2 * rootFontPx;
                    }
                    const availWidth = Math.max(0, Math.floor(width - sideInset));
                    const boardSize = Math.max(0, Math.min(availWidth, height - 104));
                    root.style.setProperty('--acas-viewport-width', width + 'px');
                    root.style.setProperty('--acas-board-size', boardSize + 'px');
                  } else {
                    root.style.removeProperty('--acas-viewport-width');
                    root.style.removeProperty('--acas-board-size');
                  }
                  if (typeof window.__ACAS_SYNC_OVERLAY__ === 'function') {
                    window.__ACAS_SYNC_OVERLAY__();
                  }
                };
                const scheduleBoardFit = () => {
                  if (syncRaf) return;
                  if (typeof window.requestAnimationFrame === 'function') {
                    syncRaf = window.requestAnimationFrame(() => {
                      syncRaf = 0;
                      updateBoardFit();
                    });
                  } else {
                    updateBoardFit();
                  }
                };
                window.__ACAS_BOARD_FIT__ = true;
                window.__ACAS_UPDATE_BOARD_FIT__ = updateBoardFit;
                window.addEventListener('resize', scheduleBoardFit, { passive: true });
                if (window.visualViewport) {
                  window.visualViewport.addEventListener('resize', scheduleBoardFit, { passive: true });
                }
                if (document.readyState === 'loading') {
                  document.addEventListener('DOMContentLoaded', updateBoardFit, { once: true });
                }
              }
              window.__ACAS_UPDATE_BOARD_FIT__();
            }
            if (isLichess) {
              if (!window.__ACAS_UPDATE_LICHESS_FIT__) {
                let lichessRaf = 0;
                const syncLichessChessground = () => {
                  const root = document.documentElement;
                  const isTransp = !!(root && root.classList && root.classList.contains('transp'));
                  const wraps = document.querySelectorAll(
                    '.main-board .cg-wrap, .analyse__board .cg-wrap, .round__app__board .cg-wrap, .puzzle__board .cg-wrap'
                  );
                  let needsResizeEvent = false;
                  for (let i = 0; i < wraps.length; i++) {
                    const wrap = wraps[i];
                    const wr = wrap.getBoundingClientRect ? wrap.getBoundingClientRect() : null;
                    const container = wrap.querySelector('cg-container');
                    if (container && wr && wr.width > 80) {
                      const cr = container.getBoundingClientRect ? container.getBoundingClientRect() : null;
                      const badStyle = container.style && (container.style.width === '0px' || container.style.height === '0px');
                      const badRect = !cr || !isFinite(cr.width) || !isFinite(cr.height) || cr.width < 40 || cr.height < 40;
                      if (badStyle || badRect) {
                        if (container.style) {
                          container.style.removeProperty('width');
                          container.style.removeProperty('height');
                        }
                        needsResizeEvent = true;
                      }
                    }
                    const cgBoard = wrap.querySelector('cg-board');
                    if (cgBoard && wrap.classList && typeof window.getComputedStyle === 'function') {
                      const in2d = !!(wrap.closest && wrap.closest('.is2d'));
                      if (in2d && !isTransp) {
                        const beforeStyle = window.getComputedStyle(cgBoard, '::before');
                        const bgImg = beforeStyle ? beforeStyle.backgroundImage : '';
                        wrap.classList.toggle('acas-lichess-fallback-board', !bgImg || bgImg === 'none');
                      } else {
                        wrap.classList.remove('acas-lichess-fallback-board');
                      }
                    }
                  }
                  if (needsResizeEvent) {
                    try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                    try { if (document.body) document.body.dispatchEvent(new Event('chessground.resize')); } catch (e) {}
                  }
                };
                const updateLichessFit = () => {
                  const root = document.documentElement;
                  if (!root) return;
                  const innerW = window.innerWidth || 0;
                  const clientW = root.clientWidth || innerW;
                  // Before the mobile viewport settles, root.clientWidth can reflect the
                  // body's default margins; using it leaves the board permanently undersized.
                  const width = Math.floor(innerW > 0 ? innerW : clientW);
                  const height = Math.floor(window.innerHeight || root.clientHeight || 0);
                  // Lichess mq-is-col1 requires (orientation: portrait); when app chrome / HUD / IME
                  // makes innerHeight <= innerWidth or < 440px on narrow phones, Lichess falls into
                  // col2 (calc(100vw - 270px) -> 90-120px wide) or shrinks ---main-max-width toward 0.
                  const fit = width > 0 && width <= 800 && height > 0 && (height <= width || height < 440);
                  root.classList.toggle('acas-lichess-board-fit', fit);
                  if (fit) {
                    const boardSize = Math.max(
                      200,
                      Math.min(width, height > 280 ? Math.max(height - 56, Math.min(width, 320)) : width)
                    );
                    root.style.setProperty('--acas-lichess-viewport-width', width + 'px');
                    root.style.setProperty('--acas-lichess-board-size', boardSize + 'px');
                  } else {
                    root.style.removeProperty('--acas-lichess-viewport-width');
                    root.style.removeProperty('--acas-lichess-board-size');
                  }
                  syncLichessChessground();
                  if (typeof window.__ACAS_SYNC_OVERLAY__ === 'function') {
                    window.__ACAS_SYNC_OVERLAY__();
                  }
                };
                const scheduleLichessFit = () => {
                  if (lichessRaf) return;
                  if (typeof window.requestAnimationFrame === 'function') {
                    lichessRaf = window.requestAnimationFrame(() => {
                      lichessRaf = 0;
                      updateLichessFit();
                    });
                  } else {
                    updateLichessFit();
                  }
                };
                window.__ACAS_LICHESS_FIT__ = true;
                window.__ACAS_UPDATE_LICHESS_FIT__ = updateLichessFit;
                window.addEventListener('resize', scheduleLichessFit, { passive: true });
                if (window.visualViewport) {
                  window.visualViewport.addEventListener('resize', scheduleLichessFit, { passive: true });
                }
                if (document.readyState === 'loading') {
                  document.addEventListener('DOMContentLoaded', () => {
                    updateLichessFit();
                    setTimeout(syncLichessChessground, 350);
                    setTimeout(syncLichessChessground, 1200);
                  }, { once: true });
                } else {
                  setTimeout(syncLichessChessground, 350);
                  setTimeout(syncLichessChessground, 1200);
                }
              }
              window.__ACAS_UPDATE_LICHESS_FIT__();
            }
            if (!document.getElementById('acas-lite-css')) {
              const st = document.createElement('style');
              st.id = 'acas-lite-css';
              const cspNonce = document.body && document.body.getAttribute ? document.body.getAttribute('data-nonce') : null;
              if (cspNonce) st.setAttribute('nonce', cspNonce);
              let css = 'iframe[src*="doubleclick"], iframe[src*="googlesyndication"], [class*="sidebar-ad"], .ad-banner-container { display: none !important; }';
              if (isChessCom) {
                css += `
                    html.acas-portrait-board-fit, html.acas-portrait-board-fit body {
                      width: var(--acas-viewport-width) !important;
                      max-width: var(--acas-viewport-width) !important;
                      overflow-x: hidden !important;
                      overflow-y: auto !important;
                      box-sizing: border-box !important;
                    }
                    /* Sync --boardContainerWidth with --boardWidth on body as well as board containers.
                       Chess.com's @chesscom/chessboard-layout CSS computes:
                         .board-layout-evaluation > * { margin-right: calc(var(--gutterLeftOfBoard) + var(--boardWidth) - var(--boardContainerWidth)); }
                       Overriding --boardWidth without overriding --boardContainerWidth causes the empty
                       [evaluation] min-content grid track to grow by (viewport - 26.4rem) and push the
                       board halfway off the right edge of portrait phones. */
                    html.acas-portrait-board-fit body {
                      --boardContainerWidth: var(--acas-board-size) !important;
                      --boardWidth: var(--acas-board-size) !important;
                      --boardHeight: var(--acas-board-size) !important;
                      --boardMinWidth: var(--acas-board-size) !important;
                      --boardMaxWidth: var(--acas-viewport-width) !important;
                      --modifiedBoardWidth: var(--acas-board-size) !important;
                      --boardSize: var(--acas-board-size) !important;
                      --boardLayoutChessboardLeftMargin: auto !important;
                      --boardLayoutChessboardRightMargin: auto !important;
                      --boardLayoutChessboardBoardMargin: 0 auto !important;
                      --bodyBoardGutterX: 0px !important;
                      --verticalNavWidth: 0px !important;
                      --gutterBoardToNav: 0px !important;
                      padding-left: 0 !important;
                      padding-right: 0 !important;
                      margin-left: 0 !important;
                      margin-right: 0 !important;
                    }
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation) {
                      --evalWidth: 0px !important;
                      --evalAndGutter: 0px !important;
                    }
                    html.acas-portrait-board-fit .board-layout-main,
                    html.acas-portrait-board-fit #board-layout-main {
                      width: var(--acas-viewport-width) !important;
                      max-width: var(--acas-viewport-width) !important;
                      min-width: 0 !important;
                      margin-left: 0 !important;
                      margin-right: 0 !important;
                      padding-left: 0 !important;
                      padding-right: 0 !important;
                      box-sizing: border-box !important;
                      --boardContainerWidth: var(--acas-board-size) !important;
                      --boardWidth: var(--acas-board-size) !important;
                      --boardHeight: var(--acas-board-size) !important;
                      --boardMinWidth: var(--acas-board-size) !important;
                      --boardMaxWidth: var(--acas-viewport-width) !important;
                      --modifiedBoardWidth: var(--acas-board-size) !important;
                      --boardSize: var(--acas-board-size) !important;
                    }
                    html.acas-portrait-board-fit .board-layout-chessboard,
                    html.acas-portrait-board-fit #board-layout-chessboard {
                      display: grid !important;
                      grid-template-columns: [evaluation] auto [pieces] auto [board] var(--acas-board-size) [board-controls] 0px !important;
                      justify-content: center !important;
                      width: var(--acas-viewport-width) !important;
                      height: var(--acas-board-size) !important;
                      max-width: var(--acas-viewport-width) !important;
                      max-height: var(--acas-board-size) !important;
                      min-width: 0 !important;
                      margin-left: 0 !important;
                      margin-right: 0 !important;
                      padding: 0 !important;
                      box-sizing: border-box !important;
                      --boardContainerWidth: var(--acas-board-size) !important;
                      --boardWidth: var(--acas-board-size) !important;
                      --boardHeight: var(--acas-board-size) !important;
                      --modifiedBoardWidth: var(--acas-board-size) !important;
                      --boardSize: var(--acas-board-size) !important;
                    }
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation):not(.with-pieces) .board-layout-chessboard,
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation):not(.with-pieces) #board-layout-chessboard {
                      grid-template-columns: [evaluation] 0px [pieces] 0px [board] var(--acas-board-size) [board-controls] 0px !important;
                    }
                    html.acas-portrait-board-fit body.outside-coords:not(.with-pieces):not(.real-3d):not(.with-visible-evaluation) .board-layout-chessboard,
                    html.acas-portrait-board-fit body.outside-coords:not(.with-pieces):not(.real-3d):not(.with-visible-evaluation) #board-layout-chessboard {
                      padding-left: var(--coordinatesGutter, 2rem) !important;
                    }
                    html.acas-portrait-board-fit .board-layout-evaluation > *,
                    html.acas-portrait-board-fit #board-layout-evaluation > * {
                      margin-left: 0 !important;
                      margin-right: var(--gutterLeftOfBoard, 0px) !important;
                    }
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation) .board-layout-evaluation,
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation) #board-layout-evaluation {
                      width: 0 !important;
                      min-width: 0 !important;
                      margin: 0 !important;
                      padding: 0 !important;
                      overflow: hidden !important;
                    }
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation) .board-layout-evaluation > *,
                    html.acas-portrait-board-fit body:not(.with-visible-evaluation) #board-layout-evaluation > * {
                      margin: 0 !important;
                    }
                    html.acas-portrait-board-fit .board-layout-pieces,
                    html.acas-portrait-board-fit #board-layout-pieces {
                      margin-left: 0 !important;
                    }
                    html.acas-portrait-board-fit body:not(.with-pieces) .board-layout-pieces,
                    html.acas-portrait-board-fit body:not(.with-pieces) #board-layout-pieces {
                      width: 0 !important;
                      min-width: 0 !important;
                      margin: 0 !important;
                      padding: 0 !important;
                      overflow: hidden !important;
                    }
                    html.acas-portrait-board-fit .board-layout-chessboard > .board,
                    html.acas-portrait-board-fit #board-layout-chessboard > .board,
                    html.acas-portrait-board-fit .board-layout-chessboard wc-chess-board,
                    html.acas-portrait-board-fit .board-layout-chessboard chess-board,
                    html.acas-portrait-board-fit #board-layout-chessboard wc-chess-board,
                    html.acas-portrait-board-fit #board-layout-chessboard chess-board,
                    html.acas-portrait-board-fit #board-play-computer,
                    html.acas-portrait-board-fit #board-single,
                    html.acas-portrait-board-fit #board-vs-personalities,
                    html.acas-portrait-board-fit #board-analysis-board {
                      grid-column: board !important;
                      grid-row: 1 !important;
                      justify-self: center !important;
                      left: auto !important;
                      right: auto !important;
                      width: var(--acas-board-size) !important;
                      height: var(--acas-board-size) !important;
                      max-width: var(--acas-viewport-width) !important;
                      max-height: var(--acas-board-size) !important;
                      min-width: 0 !important;
                      aspect-ratio: 1 / 1 !important;
                      margin: 0 auto !important;
                    }
                    html.acas-portrait-board-fit .board-layout-player,
                    html.acas-portrait-board-fit #board-layout-player-top,
                    html.acas-portrait-board-fit #board-layout-player-bottom {
                      width: var(--acas-viewport-width) !important;
                      max-width: var(--acas-viewport-width) !important;
                      min-width: 0 !important;
                      margin-left: 0 !important;
                      margin-right: 0 !important;
                      padding-left: 8px !important;
                      padding-right: 8px !important;
                      box-sizing: border-box !important;
                    }
                    html.acas-portrait-board-fit .board-layout-sidebar,
                    html.acas-portrait-board-fit #board-layout-sidebar {
                      width: var(--acas-viewport-width) !important;
                      max-width: var(--acas-viewport-width) !important;
                      margin-left: 0 !important;
                      margin-right: 0 !important;
                    }
                `;
              }
              if (isLichess) {
                css += `
                    html.acas-lichess-board-fit, html.acas-lichess-board-fit body {
                      width: var(--acas-lichess-viewport-width) !important;
                      max-width: var(--acas-lichess-viewport-width) !important;
                      overflow-x: hidden !important;
                      overflow-y: auto !important;
                    }
                    html.acas-lichess-board-fit #main-wrap {
                      ---main-max-width: var(--acas-lichess-board-size) !important;
                      grid-template-columns: 0px 1fr minmax(0, var(--acas-lichess-board-size)) 1fr 0px !important;
                      width: var(--acas-lichess-viewport-width) !important;
                      max-width: var(--acas-lichess-viewport-width) !important;
                    }
                    html.acas-lichess-board-fit main.analyse,
                    html.acas-lichess-board-fit main.round,
                    html.acas-lichess-board-fit main.puzzle,
                    html.acas-lichess-board-fit main.study,
                    html.acas-lichess-board-fit main.board-editor,
                    html.acas-lichess-board-fit .round__app {
                      grid-template-columns: var(--acas-lichess-board-size) !important;
                      width: var(--acas-lichess-board-size) !important;
                      max-width: 100% !important;
                    }
                    html.acas-lichess-board-fit main.analyse {
                      grid-template-areas: 'board' 'controls' 'kb-move' 'tools' 'side' 'under' !important;
                      grid-template-rows: auto !important;
                    }
                    html.acas-lichess-board-fit main.round {
                      grid-template-areas: 'board' 'side' 'under' !important;
                      grid-template-rows: auto !important;
                    }
                    html.acas-lichess-board-fit .round__app {
                      grid-template-rows: auto 30px 20px auto auto 20px 30px auto auto auto auto 0 !important;
                      grid-template-areas: 'pocket-top' 'user-top' 'mat-top' 'board' 'expi-bot' 'mat-bot' 'user-bot' 'pocket-bot' 'controls' 'moves' 'voice' 'kb-move' !important;
                    }
                    html.acas-lichess-board-fit .round__app .rclock-top {
                      grid-area: 2 / 1 / 4 / 2 !important;
                    }
                    html.acas-lichess-board-fit .round__app .rclock-bottom {
                      grid-area: 6 / 1 / 8 / 2 !important;
                    }
                    html.acas-lichess-board-fit main.puzzle {
                      grid-template-areas: 'board' 'controls' 'tools' 'side' 'under' !important;
                      grid-template-rows: auto !important;
                    }
                    html.acas-lichess-board-fit .main-board {
                      width: var(--acas-lichess-board-size) !important;
                      height: var(--acas-lichess-board-size) !important;
                      min-width: var(--acas-lichess-board-size) !important;
                      min-height: var(--acas-lichess-board-size) !important;
                      padding-bottom: 0 !important;
                      aspect-ratio: 1 / 1 !important;
                      position: relative !important;
                      display: block !important;
                    }
                    html.acas-lichess-board-fit .main-board > .cg-wrap {
                      position: relative !important;
                      width: 100% !important;
                      height: 100% !important;
                      min-height: var(--acas-lichess-board-size) !important;
                      display: block !important;
                    }
                    .is2d .main-board > .cg-wrap.acas-lichess-fallback-board {
                      background-color: #b58863 !important;
                      background-image: repeating-conic-gradient(#f0d9b5 0% 25%, #b58863 0% 50%) !important;
                      background-size: 25% 25% !important;
                    }
                `;
              }
              st.textContent = css;
              (document.head || document.documentElement).appendChild(st);
            }
          } catch (e) {}
        })();
    """.trimIndent()

    val INJECTION_SCRIPT: String = """
        (function() {
          const TRUSTED_HOSTS = [
            'lichess.org',
            'chess.com',
            'pychess.org',
            'playstrategy.org',
            'chesstempo.com',
            'chess.org',
            'papergames.io',
            'chess.net'
          ];
          const pageProto = (location.protocol || '').toLowerCase();
          const pageHost = (location.hostname || '').toLowerCase().replace(/\.$/, '');
          if (pageProto !== 'https:' || !TRUSTED_HOSTS.some(d => pageHost === d || pageHost.endsWith('.' + d))) {
            return;
          }
          if (window.__ACAS_BRIDGE_INSTALLED__) {
            if (window.__ACAS_SCAN_NOW__) window.__ACAS_SCAN_NOW__();
            return;
          }
          window.__ACAS_BRIDGE_INSTALLED__ = true;

          let lastFenSent = '';
          let lastBoardPart = '';
          let lastGrid = null;
          let lastOrientation = 'w';
          let lastHoverSquare = '';
          let lastRectKey = '';
          let activeBoardEl = null;
          let boardObserver = null;
          let boardResizeObserver = null;
          let pendingBoardPart = '';
          let lastFinishedSignature = '';
          let recordedSanMoves = [];
          let observedGameKey = '';
          let lockedGameKey = '';
          let lockedPlayerColor = '';
          let lastReportedPlayerColor = '';
          let castlingGameKey = '';
          let lostCastling = 0;

          function queryRoot(el) {
            return (el && el.shadowRoot) ? el.shadowRoot : el;
          }

          // SVG elements expose className as SVGAnimatedString instead of a plain string.
          function getClassName(el) {
            if (!el) return '';
            if (typeof el.className === 'string') return el.className;
            if (el.className && typeof el.className.baseVal === 'string') return el.className.baseVal;
            return (el.getAttribute && el.getAttribute('class')) || '';
          }

          function currentGameKey() {
            const host = (location.hostname || '').toLowerCase().replace(/\.$/, '');
            let path = (location.pathname || '/').toLowerCase().replace(/\/+$/, '') || '/';
            if (host === 'lichess.org' || host.endsWith('.lichess.org') ||
                host === 'playstrategy.org' || host.endsWith('.playstrategy.org') ||
                host === 'pychess.org' || host.endsWith('.pychess.org')) {
              if (path.endsWith('/white') && path.length > 6) path = path.slice(0, -6);
              else if (path.endsWith('/black') && path.length > 6) path = path.slice(0, -6);
            }
            return host + ':' + path;
          }

          function postBridge(type, payload, legacyCall) {
            try {
              const ch = window.AcasCommLinkChannel;
              if (ch && typeof ch.postMessage === 'function') {
                ch.postMessage(JSON.stringify(Object.assign({ type: type }, payload)));
                return;
              }
              if (window.AcasCommLink && typeof legacyCall === 'function') {
                legacyCall(window.AcasCommLink);
              }
            } catch (e) {}
          }

          function isHiddenElement(el) {
            if (!el) return false;
            if (el.hidden === true) return true;
            const inline = el.style;
            if (inline) {
              if (inline.display === 'none' || inline.visibility === 'hidden') return true;
              if (inline.opacity !== '' && parseFloat(inline.opacity) < 0.2) return true;
            }
            if (!window.getComputedStyle) return false;
            const style = window.getComputedStyle(el);
            return !!(style && (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) < 0.2));
          }

          function findBoardElement() {
            const selectors = [
              'wc-chess-board',
              'chess-board',
              '.board-layout-chessboard wc-chess-board',
              '.board-layout-chessboard chess-board',
              '#board-play-computer',
              '#board-single',
              '.main-board cg-board',
              '.analyse__board cg-board',
              '.round__app__board cg-board',
              '.puzzle__board cg-board',
              'cg-board',
              '.cg-board',
              '.cg-wrap cg-board',
              '.cg-wrap .cg-board',
              '.cm-chessboard',
              '.ct-board-squares',
              '.ct-board',
              '[class*="chessground"] cg-board',
              '[class*="chessground"] .cg-board',
              '.game-board cg-board'
            ];
            for (const sel of selectors) {
              const list = document.querySelectorAll(sel);
              let best = null;
              let bestWidth = 120;
              for (let i = 0; i < list.length; i++) {
                const candidate = list[i];
                const w = candidate.getBoundingClientRect().width;
                if (w > bestWidth) {
                  bestWidth = w;
                  best = candidate;
                }
              }
              if (best) return best;
            }
            // Targeted Shadow DOM check only on known board container hosts (never querySelectorAll('*'))
            const containerHosts = document.querySelectorAll('.board-layout-chessboard, .board-layout-main, main, [id^="board-"]');
            for (let i = 0; i < containerHosts.length; i++) {
              const sr = containerHosts[i].shadowRoot;
              if (!sr) continue;
              for (const sel of selectors) {
                const el = sr.querySelector(sel);
                if (el && el.getBoundingClientRect().width > 120) return el;
              }
            }
            // Self-carrying piece+square SVG boards (e.g. cm-chessboard / PaperGames endgames with < 64 nodes)
            const samplePieceSq = document.querySelector('[data-piece][data-square]');
            if (samplePieceSq) {
              let node = samplePieceSq.parentElement;
              for (let depth = 0; depth < 5 && node; depth++) {
                if (node.querySelectorAll('[data-piece][data-square]').length >= 2 && node.getBoundingClientRect().width > 120) {
                  return node;
                }
                node = node.parentElement;
              }
            }
            // Cautious fallback for chessboard.js / react-chessboard ([data-square="e4"])
            const sampleSq = document.querySelector('[data-square="e4"]');
            if (sampleSq) {
              let node = sampleSq.parentElement;
              for (let depth = 0; depth < 4 && node; depth++) {
                if (node.querySelectorAll('[data-square]').length >= 64 && node.getBoundingClientRect().width > 120) {
                  return node;
                }
                node = node.parentElement;
              }
            }
            return null;
          }

          function detectOrientation(boardEl) {
            if (!boardEl) return 'w';
            const root = queryRoot(boardEl);
            if (boardEl.classList.contains('flipped') || boardEl.classList.contains('ct-board-flipped')) return 'b';
            const cgWrap = boardEl.closest ? boardEl.closest('.cg-wrap, .ct-board-container') : null;
            if (cgWrap) {
              if (cgWrap.classList.contains('orientation-black') ||
                  cgWrap.classList.contains('orientation-p2') ||
                  cgWrap.classList.contains('ct-flipped')) return 'b';
              if (cgWrap.classList.contains('orientation-white') ||
                  cgWrap.classList.contains('orientation-p1')) return 'w';
            }
            // PaperGames / cm-chessboard coordinate marker (upstream acas.user.js parity)
            const cmCoords = root.querySelector('.coordinates');
            if (cmCoords && cmCoords.childNodes && cmCoords.childNodes.length > 0) {
              const firstCm = (cmCoords.childNodes[0].textContent || '').trim().toLowerCase();
              if (firstCm === 'h' || firstCm === '1') return 'b';
              if (firstCm === 'a' || firstCm === '8') return 'w';
            }
            // Chess.org / Chess.net Chessground files coordinate class fallback (upstream acas.user.js parity)
            const filesCoord = root.querySelector('coords.files') || document.querySelector('coords.files');
            if (filesCoord && filesCoord.classList && filesCoord.classList.contains('black')) return 'b';
            const a1Sq = root.querySelector('[data-square="a1"]');
            const a8Sq = root.querySelector('[data-square="a8"]');
            if (a1Sq && a8Sq) {
              const r1 = a1Sq.getBoundingClientRect();
              const r8 = a8Sq.getBoundingClientRect();
              if (r1.width > 0 && r8.width > 0 && Math.abs(r1.top - r8.top) > 10) {
                return r1.top < r8.top ? 'b' : 'w';
              }
            }
            const coords = root.querySelectorAll('.coordinate-light, .coordinate-dark, coords.ranks coord');
            if (coords.length > 0) {
              const firstTxt = (coords[0].textContent || '').trim();
              if (firstTxt === '1') return 'b';
              if (firstTxt === '8') return 'w';
            }
            return 'w';
          }

          // Decouples true player color from visual board orientation (e.g. Lichess flip via 'f').
          // Works even when coordinate labels are hidden in site preferences.
          function detectPlayerColor(boardEl, orientation) {
            const host = (location.hostname || '').toLowerCase();
            const gameKey = currentGameKey();
            if (gameKey !== lockedGameKey) {
              lockedGameKey = gameKey;
              lockedPlayerColor = '';
            }
            // Lichess / PlayStrategy / Pychess logged-in round tag
            if (host.includes('lichess') || host.includes('playstrategy') || host.includes('pychess')) {
              const userTag = document.querySelector('#user_tag');
              const myName = userTag ? (userTag.textContent || '').trim().toLowerCase() : '';
              if (myName) {
                const whiteUser = document.querySelector('.ruser-white .user-link, .game__meta__players .player.color-icon.white .user-link');
                const blackUser = document.querySelector('.ruser-black .user-link, .game__meta__players .player.color-icon.black .user-link');
                if (whiteUser && (whiteUser.textContent || '').toLowerCase().includes(myName)) {
                  lockedPlayerColor = 'w';
                  return 'w';
                }
                if (blackUser && (blackUser.textContent || '').toLowerCase().includes(myName)) {
                  lockedPlayerColor = 'b';
                  return 'b';
                }
              }
              // Lichess URL suffix /black explicitly identifies Black's side even after flipping
              if (location.pathname.endsWith('/black')) {
                lockedPlayerColor = 'b';
                return 'b';
              }
              if (location.pathname.endsWith('/white')) {
                lockedPlayerColor = 'w';
                return 'w';
              }
              // In active rounds, lock initial orientation so pressing 'f' doesn't reassign player color
              const isRound = !!document.querySelector('.round__app');
              if (isRound) {
                if (!lockedPlayerColor) lockedPlayerColor = orientation;
                return lockedPlayerColor;
              }
            }
            return orientation;
          }

          function parsePieceToken(raw) {
            if (!raw) return null;
            const trimmed = String(raw).trim();
            const codeMatch = trimmed.match(/^([wb])([pnbrqk])$/i);
            if (codeMatch) {
              const isW = codeMatch[1].toLowerCase() === 'w';
              const role = codeMatch[2].toLowerCase();
              return isW ? role.toUpperCase() : role;
            }
            const lower = trimmed.toLowerCase();
            const isW = lower.includes('white') || /\b(?:ct-piece-|ct-|piece-)?w[pnbrqk]\b/.test(lower);
            const isB = lower.includes('black') || /\b(?:ct-piece-|ct-|piece-)?b[pnbrqk]\b/.test(lower);
            if (isW === isB) return null;
            const roleMap = { queen: 'q', rook: 'r', bishop: 'b', knight: 'n', pawn: 'p', king: 'k' };
            for (const k in roleMap) {
              if (lower.includes(k)) return isW ? roleMap[k].toUpperCase() : roleMap[k];
            }
            const shortM = lower.match(/\b(?:ct-piece-|ct-|piece-)?([wb])([pnbrqk])\b/);
            if (shortM) return shortM[1] === 'w' ? shortM[2].toUpperCase() : shortM[2];
            return null;
          }

          function parseChessTempoBoard(boardEl, orientation) {
            if (!boardEl || (!boardEl.classList.contains('ct-board-squares') && !boardEl.classList.contains('ct-board'))) {
              return null;
            }
            const rect = boardEl.getBoundingClientRect();
            if (rect.width < 80 || rect.height < 80) return null;
            const sqW = rect.width / 8;
            const sqH = rect.height / 8;
            const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
            const pieces = boardEl.querySelectorAll('.ct-piece, [data-piece], img[class*="piece"]');
            let count = 0, hasWK = false, hasBK = false, sawAnim = false;
            pieces.forEach(p => {
              const cls = getClassName(p).toLowerCase();
              if (cls.includes('dragging') || cls.includes('ghost') || cls.includes('captured') || cls.includes('ct-promotion')) return;
              if (cls.includes('anim')) { sawAnim = true; return; }
              if (isHiddenElement(p)) return;
              const ch = parsePieceToken(p.getAttribute ? p.getAttribute('data-piece') : '') ||
                parsePieceToken(cls) ||
                parsePieceToken(p.getAttribute ? p.getAttribute('alt') : '');
              if (!ch) return;
              const pr = p.getBoundingClientRect();
              if (pr.width < 2 || pr.height < 2) return;
              const col = Math.floor(((pr.left + pr.width / 2) - rect.left) / sqW);
              const row = Math.floor(((pr.top + pr.height / 2) - rect.top) / sqH);
              if (col < 0 || col > 7 || row < 0 || row > 7) return;
              const file = orientation === 'w' ? col : 7 - col;
              const rank = orientation === 'w' ? 7 - row : row;
              grid[rank][file] = ch;
              if (ch === 'K') hasWK = true;
              if (ch === 'k') hasBK = true;
              count++;
            });
            if (sawAnim) {
              clearTimeout(window.__ACAS_ANIM_RETRY__);
              window.__ACAS_ANIM_RETRY__ = setTimeout(scanBoard, 80);
              return null;
            }
            return (count >= 2 && hasWK && hasBK) ? grid : null;
          }

          function parseDataSquareBoard(boardEl) {
            if (!boardEl) return null;
            const root = queryRoot(boardEl);
            // Primary: self-carrying [data-piece][data-square] elements (cm-chessboard / PaperGames, upstream acas.user.js parity).
            // Works for any piece count >= 2 including late endgames.
            const directPieces = root.querySelectorAll('[data-piece][data-square]');
            if (directPieces.length >= 2) {
              const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
              let count = 0, hasWK = false, hasBK = false;
              directPieces.forEach(pieceEl => {
                const sq = (pieceEl.getAttribute ? (pieceEl.getAttribute('data-square') || '') : '').trim().toLowerCase();
                if (!/^[a-h][1-8]$/.test(sq)) return;
                const pCls = getClassName(pieceEl).toLowerCase();
                if (pCls.includes('dragging') || pCls.includes('ghost')) return;
                if (isHiddenElement(pieceEl)) return;
                const ch = parsePieceToken(pieceEl.getAttribute ? pieceEl.getAttribute('data-piece') : '');
                if (!ch) return;
                const file = sq.charCodeAt(0) - 97;
                const rank = parseInt(sq[1], 10) - 1;
                grid[rank][file] = ch;
                if (ch === 'K') hasWK = true;
                if (ch === 'k') hasBK = true;
                count++;
              });
              if (count >= 2 && hasWK && hasBK) return grid;
            }
            // Fallback: container [data-square] squares wrapping child piece elements (chessboard.js / react-chessboard).
            const squares = root.querySelectorAll('[data-square]');
            if (squares.length < 32) return null;
            const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
            let count = 0, hasWK = false, hasBK = false;
            squares.forEach(sqEl => {
              const sq = (sqEl.getAttribute('data-square') || '').trim().toLowerCase();
              if (!/^[a-h][1-8]$/.test(sq)) return;
              const pieceEl = (sqEl.hasAttribute && sqEl.hasAttribute('data-piece'))
                ? sqEl
                : sqEl.querySelector('[data-piece], img, svg[class*="piece"], [class*="piece"]');
              if (!pieceEl) return;
              const pCls = getClassName(pieceEl).toLowerCase();
              if (pCls.includes('dragging') || pCls.includes('ghost')) return;
              if (isHiddenElement(pieceEl)) return;
              const ch = parsePieceToken(pieceEl.getAttribute ? pieceEl.getAttribute('data-piece') : '') ||
                parsePieceToken(pCls) ||
                parsePieceToken(pieceEl.getAttribute ? pieceEl.getAttribute('alt') : '');
              if (!ch) return;
              const file = sq.charCodeAt(0) - 97;
              const rank = parseInt(sq[1], 10) - 1;
              grid[rank][file] = ch;
              if (ch === 'K') hasWK = true;
              if (ch === 'k') hasBK = true;
              count++;
            });
            return (count >= 2 && hasWK && hasBK) ? grid : null;
          }

          function parseChessComBoard(boardEl) {
            const root = queryRoot(boardEl);
            const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
            const pieces = root.querySelectorAll('.piece');
            let count = 0;
            let hasWK = false, hasBK = false;
            pieces.forEach(p => {
              const cls = getClassName(p);
              if (cls.includes('dragging') || cls.includes('ghost')) return;
              if (isHiddenElement(p)) return;
              const pieceMatch = cls.match(/\b([wb])([pnbrqk])\b/);
              const sqMatch = cls.match(/square-(\d)(\d)/);
              if (pieceMatch && sqMatch) {
                const color = pieceMatch[1];
                const type = pieceMatch[2];
                const file = parseInt(sqMatch[1], 10) - 1;
                const rank = parseInt(sqMatch[2], 10) - 1;
                if (file >= 0 && file < 8 && rank >= 0 && rank < 8) {
                  const sym = color === 'w' ? type.toUpperCase() : type.toLowerCase();
                  grid[rank][file] = sym;
                  if (sym === 'K') hasWK = true;
                  if (sym === 'k') hasBK = true;
                  count++;
                }
              }
            });
            return (count >= 2 && hasWK && hasBK) ? grid : null;
          }

          function parseChessgroundBoard(boardEl, orientation) {
            const root = queryRoot(boardEl);
            const rect = boardEl.getBoundingClientRect();
            if (rect.width < 80 || rect.height < 80) return null;
            const sqW = rect.width / 8;
            const sqH = rect.height / 8;
            const grid = Array.from({ length: 8 }, () => Array(8).fill(null));
            const pieces = root.querySelectorAll('piece');
            const roleMap = { pawn: 'p', knight: 'n', bishop: 'b', rook: 'r', queen: 'q', king: 'k' };
            let count = 0;
            let hasWK = false, hasBK = false;
            let sawAnim = false;
            pieces.forEach(p => {
              const cls = p.classList;
              if (cls.contains('ghost') || cls.contains('dragging')) return;
              if (cls.contains('anim')) { sawAnim = true; return; }
              if (isHiddenElement(p)) return;
              // Standard Chessground (Lichess / Chess.org / Chess.net) uses white/black + full role word;
              // ChessgroundX (PlayStrategy / Pychess, upstream acas.user.js parity) uses single-letter
              // `[pnbrqk]-piece` classes and optionally `ally` / `enemy` relative to board orientation.
              let sym = null;
              for (const k in roleMap) {
                if (cls.contains(k)) { sym = roleMap[k]; break; }
              }
              let isCgx = false;
              if (!sym) {
                const rawCls = getClassName(p).split(/\s+/);
                for (let ci = 0; ci < rawCls.length; ci++) {
                  const m = rawCls[ci].match(/^([pnbrqk])-piece$/i);
                  if (m) { sym = m[1].toLowerCase(); isCgx = true; break; }
                }
              }
              if (!sym) return;
              let isWhite;
              if (cls.contains('white')) isWhite = true;
              else if (cls.contains('black')) isWhite = false;
              else if (isCgx && cls.contains('ally')) isWhite = (orientation === 'w');
              else if (isCgx && (cls.contains('enemy') || cls.contains('opponent'))) isWhite = (orientation !== 'w');
              else if (isCgx) isWhite = (orientation !== 'w');
              else return;
              const pr = p.getBoundingClientRect();
              const cx = (pr.left + pr.width / 2) - rect.left;
              const cy = (pr.top + pr.height / 2) - rect.top;
              const col = Math.floor(cx / sqW);
              const row = Math.floor(cy / sqH);
              if (col < 0 || col > 7 || row < 0 || row > 7) return;
              const file = orientation === 'w' ? col : 7 - col;
              const rank = orientation === 'w' ? 7 - row : row;
              const ch = isWhite ? sym.toUpperCase() : sym.toLowerCase();
              grid[rank][file] = ch;
              if (ch === 'K') hasWK = true;
              if (ch === 'k') hasBK = true;
              count++;
            });
            if (sawAnim) {
              clearTimeout(window.__ACAS_ANIM_RETRY__);
              window.__ACAS_ANIM_RETRY__ = setTimeout(scanBoard, 80);
              return null;
            }
            return (count >= 2 && hasWK && hasBK) ? grid : null;
          }

          function deriveCastlingRights(grid, boardPart) {
            const gk = currentGameKey();
            if (gk !== castlingGameKey || boardPart === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR') {
              castlingGameKey = gk;
              lostCastling = 0;
            }
            if (grid[0][4] !== 'K') lostCastling |= 3;
            if (grid[0][7] !== 'R') lostCastling |= 1;
            if (grid[0][0] !== 'R') lostCastling |= 2;
            if (grid[7][4] !== 'k') lostCastling |= 12;
            if (grid[7][7] !== 'r') lostCastling |= 4;
            if (grid[7][0] !== 'r') lostCastling |= 8;
            let rights = '';
            if ((lostCastling & 1) === 0 && grid[0][4] === 'K' && grid[0][7] === 'R') rights += 'K';
            if ((lostCastling & 2) === 0 && grid[0][4] === 'K' && grid[0][0] === 'R') rights += 'Q';
            if ((lostCastling & 4) === 0 && grid[7][4] === 'k' && grid[7][7] === 'r') rights += 'k';
            if ((lostCastling & 8) === 0 && grid[7][4] === 'k' && grid[7][0] === 'r') rights += 'q';
            return rights || '-';
          }

          function gridToBoardPart(grid) {
            let fenRows = [];
            for (let r = 7; r >= 0; r--) {
              let empty = 0;
              let rowStr = '';
              for (let f = 0; f < 8; f++) {
                const cell = grid[r][f];
                if (!cell) {
                  empty++;
                } else {
                  if (empty > 0) { rowStr += empty; empty = 0; }
                  rowStr += cell;
                }
              }
              if (empty > 0) rowStr += empty;
              fenRows.push(rowStr);
            }
            return fenRows.join('/');
          }

          function detectSideFromHighlights(boardEl, grid, orientation) {
            const root = queryRoot(boardEl);
            // Tier 1A: Chess.com last-move highlight squares (ignore user right-click red/blue/green annotations)
            const ccHighlights = root.querySelectorAll('.highlight');
            let whiteHighlightCount = 0;
            let blackHighlightCount = 0;
            for (const hl of ccHighlights) {
              const hlCls = getClassName(hl).toLowerCase();
              if (hlCls.includes('check') || hlCls.includes('hint') || hlCls.includes('premove')) continue;
              const st = window.getComputedStyle(hl);
              const bg = (st && st.backgroundColor) ? st.backgroundColor : '';
              // Ignore user-drawn custom red/blue annotations and check indicators
              if (bg.includes('235, 97, 80') || bg.includes('82, 176, 220') || bg.includes('224, 40, 40') || bg.includes('239, 68, 68')) continue;
              const m = hlCls.match(/square-(\d)(\d)/);
              if (!m) continue;
              const f = parseInt(m[1], 10) - 1;
              const r = parseInt(m[2], 10) - 1;
              if (f >= 0 && f < 8 && r >= 0 && r < 8 && grid[r][f]) {
                const ch = grid[r][f];
                if (ch === ch.toUpperCase()) whiteHighlightCount++;
                else blackHighlightCount++;
              }
            }
            if (whiteHighlightCount > 0 && blackHighlightCount === 0) return 'b';
            if (blackHighlightCount > 0 && whiteHighlightCount === 0) return 'w';

            // Tier 1B: Lichess / PlayStrategy / Pychess Chessground & ChessTempo last-move highlights
            const cgHighlights = root.querySelectorAll('square.last-move, .ct-to-square, .ct-last-move, [data-square].last-move');
            if (cgHighlights.length > 0) {
              const rect = boardEl.getBoundingClientRect();
              const sqW = rect.width / 8;
              const sqH = rect.height / 8;
              for (const hl of cgHighlights) {
                const ds = hl.getAttribute ? (hl.getAttribute('data-square') || '').toLowerCase() : '';
                if (/^[a-h][1-8]$/.test(ds)) {
                  const df = ds.charCodeAt(0) - 97;
                  const dr = parseInt(ds[1], 10) - 1;
                  const dch = grid[dr][df];
                  if (dch) return (dch === dch.toUpperCase()) ? 'b' : 'w';
                }
                const hr = hl.getBoundingClientRect();
                const col = Math.floor(((hr.left + hr.width / 2) - rect.left) / sqW);
                const row = Math.floor(((hr.top + hr.height / 2) - rect.top) / sqH);
                if (col >= 0 && col < 8 && row >= 0 && row < 8) {
                  const file = orientation === 'w' ? col : 7 - col;
                  const rank = orientation === 'w' ? 7 - row : row;
                  const ch = grid[rank][file];
                  if (ch) return (ch === ch.toUpperCase()) ? 'b' : 'w';
                }
              }
            }
            return null;
          }

          function detectSideFromDiff(prevG, newG) {
            if (!prevG || !newG) return null;
            let whiteMoved = false;
            let blackMoved = false;
            for (let r = 0; r < 8; r++) {
              for (let f = 0; f < 8; f++) {
                const a = prevG[r][f];
                const b = newG[r][f];
                if (a !== b && b) {
                  if (b === b.toUpperCase()) whiteMoved = true;
                  else blackMoved = true;
                }
              }
            }
            if (whiteMoved && !blackMoved) return 'b';
            if (blackMoved && !whiteMoved) return 'w';
            return null;
          }

          function guessSideToMove(boardEl, grid, prevFen, newBoardPart, orientation) {
            if (newBoardPart === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR') return 'w';

            const fromHl = detectSideFromHighlights(boardEl, grid, orientation);
            if (fromHl) return fromHl;

            if (lastGrid && lastBoardPart !== newBoardPart) {
              const fromDiff = detectSideFromDiff(lastGrid, grid);
              if (fromDiff) return fromDiff;
            }

            const activeClock = document.querySelector('.clock-player-turn, .rclock-turn, .rclock.running, .ct-clock-active');
            if (activeClock) {
              const cls = getClassName(activeClock).toLowerCase();
              if (cls.includes('clock-white') || cls.includes('rclock-white') || cls.includes('ct-clock-white')) return 'w';
              if (cls.includes('clock-black') || cls.includes('rclock-black') || cls.includes('ct-clock-black')) return 'b';
            }

            const moveNodes = document.querySelectorAll(
              'wc-simple-move-list .main-line-ply, vertical-move-list .node, .move-list .node, r7lV aux8, DV2X aux8, l4x kwdb, .tview2 move, .ct-move-list .ct-move'
            );
            if (moveNodes.length > 0) {
              return (moveNodes.length % 2 === 0) ? 'w' : 'b';
            }

            if (prevFen && prevFen.split(' ')[0] === newBoardPart) {
              return prevFen.split(' ')[1] || 'w';
            }
            return orientation;
          }

          function ensureSvgOverlay(boardEl) {
            let svg = document.getElementById('acas-universal-board-drawer');
            if (!svg) {
              svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
              svg.setAttribute('id', 'acas-universal-board-drawer');
              svg.setAttribute('viewBox', '0 0 800 800');
              svg.style.position = 'fixed';
              svg.style.pointerEvents = 'none';
              svg.style.zIndex = '2147483640';
              svg.style.overflow = 'visible';
              svg.style.transition = 'opacity 140ms ease-out';
              if (document.body) document.body.appendChild(svg);
            }
            if (boardEl) {
              const r = boardEl.getBoundingClientRect();
              const rectKey = Math.round(r.left) + ',' + Math.round(r.top) + ',' + Math.round(r.width) + ',' + Math.round(r.height);
              if (rectKey !== lastRectKey) {
                lastRectKey = rectKey;
                svg.style.left = r.left + 'px';
                svg.style.top = r.top + 'px';
                svg.style.width = r.width + 'px';
                svg.style.height = r.height + 'px';
                svg.style.display = r.width > 80 ? 'block' : 'none';
              }
            } else if (lastRectKey !== 'hidden') {
              lastRectKey = 'hidden';
              svg.style.display = 'none';
            }
            return svg;
          }

          function sqToCenter(alg, orientation) {
            if (!alg || alg.length < 2) return null;
            const file = alg.charCodeAt(0) - 97;
            const rank = parseInt(alg[1], 10) - 1;
            if (file < 0 || file > 7 || rank < 0 || rank > 7) return null;
            const col = orientation === 'w' ? file : 7 - file;
            const row = orientation === 'w' ? 7 - rank : rank;
            return { x: col * 100 + 50, y: row * 100 + 50, col, row, file, rank };
          }

          function buildAcasStraightArrowPath(a, b, shaftWidth, rawHeadLen, headHalfW) {
            const dx = b.x - a.x;
            const dy = b.y - a.y;
            const len = Math.hypot(dx, dy);
            if (len < 16) return null;
            const ux = dx / len;
            const uy = dy / len;
            const px = -uy;
            const py = ux;

            const startOff = Math.min(22, len * 0.20);
            const tipOff = Math.min(10, len * 0.12);
            const usable = Math.max(12, len - startOff - tipOff);
            const headLen = Math.min(rawHeadLen, usable * 0.58);

            const sx = a.x + ux * startOff;
            const sy = a.y + uy * startOff;
            const tx = b.x - ux * tipOff;
            const ty = b.y - uy * tipOff;
            const bx = tx - ux * headLen;
            const by = ty - uy * headLen;
            const r = shaftWidth / 2;

            return 'M ' + (sx + px * r).toFixed(1) + ' ' + (sy + py * r).toFixed(1) +
              ' A ' + r.toFixed(1) + ' ' + r.toFixed(1) + ' 0 1 1 ' + (sx - px * r).toFixed(1) + ' ' + (sy - py * r).toFixed(1) +
              ' L ' + (bx - px * r).toFixed(1) + ' ' + (by - py * r).toFixed(1) +
              ' L ' + (bx - px * headHalfW).toFixed(1) + ' ' + (by - py * headHalfW).toFixed(1) +
              ' L ' + tx.toFixed(1) + ' ' + ty.toFixed(1) +
              ' L ' + (bx + px * headHalfW).toFixed(1) + ' ' + (by + py * headHalfW).toFixed(1) +
              ' L ' + (bx + px * r).toFixed(1) + ' ' + (by + py * r).toFixed(1) + ' Z';
          }

          window.__ACAS_RENDER__ = function(payloadJson) {
            try {
              const data = typeof payloadJson === 'string' ? JSON.parse(payloadJson) : payloadJson;
              // Guard against stale async evals arriving after board moved on
              if (data.expectedFen && lastFenSent && data.expectedFen.split(' ')[0] !== lastFenSent.split(' ')[0]) {
                return;
              }
              const boardEl = (activeBoardEl && document.contains(activeBoardEl)) ? activeBoardEl : findBoardElement();
              const svg = ensureSvgOverlay(boardEl);
              if (!svg) return;
              while (svg.firstChild) svg.removeChild(svg.firstChild);
              if (!boardEl || data.ghostMode) return;

              const orient = data.orientation || lastOrientation || 'w';
              const ns = 'http://www.w3.org/2000/svg';
              const frag = document.createDocumentFragment();
              const defs = document.createElementNS(ns, 'defs');
              let hasDefs = false;

              if (Array.isArray(data.heatmap)) {
                data.heatmap.forEach(cell => {
                  const pt = sqToCenter(cell.sq, orient);
                  if (!pt) return;
                  const rect = document.createElementNS(ns, 'rect');
                  rect.setAttribute('x', pt.col * 100 + 6);
                  rect.setAttribute('y', pt.row * 100 + 6);
                  rect.setAttribute('width', '88');
                  rect.setAttribute('height', '88');
                  rect.setAttribute('rx', '12');
                  rect.setAttribute('fill', cell.color);
                  frag.appendChild(rect);
                });
              }

              if (Array.isArray(data.bookArrows)) {
                data.bookArrows.forEach(ba => {
                  const a = sqToCenter(ba.from, orient);
                  const b = sqToCenter(ba.to, orient);
                  if (!a || !b) return;
                  if (data.onlySuggestPiece) {
                    const ring = document.createElementNS(ns, 'circle');
                    ring.setAttribute('cx', a.x.toFixed(1));
                    ring.setAttribute('cy', a.y.toFixed(1));
                    ring.setAttribute('r', '42');
                    ring.setAttribute('fill', 'none');
                    ring.setAttribute('stroke', ba.color || 'rgba(255,255,255,0.88)');
                    ring.setAttribute('stroke-width', '6');
                    ring.setAttribute('stroke-dasharray', '10 6');
                    frag.appendChild(ring);
                    return;
                  }
                  const d = buildAcasStraightArrowPath(a, b, ba.width || 16, 36, 26);
                  if (!d) return;
                  const path = document.createElementNS(ns, 'path');
                  path.setAttribute('d', d);
                  path.setAttribute('fill', ba.color || 'rgba(255,255,255,0.88)');
                  path.setAttribute('stroke', 'rgba(15,23,42,0.72)');
                  path.setAttribute('stroke-width', '2.5');
                  path.setAttribute('stroke-linejoin', 'round');
                  frag.appendChild(path);
                  if (data.showBadges && ba.badge) {
                    const pill = document.createElementNS(ns, 'rect');
                    const lbl = String(ba.badge);
                    const pw = Math.max(30, lbl.length * 9 + 12);
                    const px = Math.min(796 - pw / 2, Math.max(4 + pw / 2, b.x - 24));
                    const py = Math.min(784, Math.max(16, b.y + 26));
                    pill.setAttribute('x', (px - pw / 2).toFixed(1));
                    pill.setAttribute('y', (py - 11).toFixed(1));
                    pill.setAttribute('width', pw);
                    pill.setAttribute('height', '22');
                    pill.setAttribute('rx', '11');
                    pill.setAttribute('fill', 'rgba(255,255,255,0.95)');
                    pill.setAttribute('stroke', 'rgba(15,23,42,0.75)');
                    pill.setAttribute('stroke-width', '1.8');
                    frag.appendChild(pill);
                    const bt = document.createElementNS(ns, 'text');
                    bt.setAttribute('x', px.toFixed(1));
                    bt.setAttribute('y', (py + 4).toFixed(1));
                    bt.setAttribute('text-anchor', 'middle');
                    bt.setAttribute('font-size', '12');
                    bt.setAttribute('font-weight', '800');
                    bt.setAttribute('fill', '#0F172A');
                    bt.textContent = lbl;
                    frag.appendChild(bt);
                  }
                });
              }

              const badgeCountBySquare = {};
              const arrowParent = frag;
              if (Array.isArray(data.arrows)) {
                data.arrows.forEach((arr, idx) => {
                  const frag = document.createElementNS(ns, 'g');
                  if (arr.hoverFrom) {
                    frag.setAttribute('data-acas-hover-from', arr.hoverFrom);
                    frag.style.display = arr.hoverFrom === lastHoverSquare ? '' : 'none';
                  }
                  arrowParent.appendChild(frag);
                  const a = sqToCenter(arr.from, orient);
                  const b = sqToCenter(arr.to, orient);
                  if (!a || !b) return;

                  if (data.onlySuggestPiece) {
                    const ring = document.createElementNS(ns, 'rect');
                    ring.setAttribute('x', a.col * 100 + 5);
                    ring.setAttribute('y', a.row * 100 + 5);
                    ring.setAttribute('width', '90');
                    ring.setAttribute('height', '90');
                    ring.setAttribute('rx', '16');
                    ring.setAttribute('fill', arr.tailColor || arr.color);
                    ring.setAttribute('fill-opacity', '0.26');
                    ring.setAttribute('stroke', arr.color);
                    ring.setAttribute('stroke-width', '7');
                    frag.appendChild(ring);
                    return;
                  }

                  if (data.renderAsSquare || data.arrowStyle === 'colored_squares') {
                    const rFrom = document.createElementNS(ns, 'rect');
                    rFrom.setAttribute('x', a.col * 100 + 3);
                    rFrom.setAttribute('y', a.row * 100 + 3);
                    rFrom.setAttribute('width', '94');
                    rFrom.setAttribute('height', '94');
                    rFrom.setAttribute('rx', '10');
                    rFrom.setAttribute('fill', arr.tailColor || arr.color);
                    rFrom.setAttribute('fill-opacity', '0.38');
                    rFrom.setAttribute('stroke', arr.color);
                    rFrom.setAttribute('stroke-width', '4');
                    frag.appendChild(rFrom);

                    const rTo = document.createElementNS(ns, 'rect');
                    rTo.setAttribute('x', b.col * 100 + 3);
                    rTo.setAttribute('y', b.row * 100 + 3);
                    rTo.setAttribute('width', '94');
                    rTo.setAttribute('height', '94');
                    rTo.setAttribute('rx', '10');
                    rTo.setAttribute('fill', arr.color);
                    rTo.setAttribute('fill-opacity', '0.50');
                    rTo.setAttribute('stroke', arr.color);
                    rTo.setAttribute('stroke-width', '6');
                    frag.appendChild(rTo);
                  } else {
                    const df = Math.abs(a.file - b.file);
                    const dr = Math.abs(a.rank - b.rank);
                    const isKnight = (df === 1 && dr === 2) || (df === 2 && dr === 1);
                    const w = arr.width || 20;
                    const headLen = Math.max(28, w * 1.95);
                    const headHalfW = w * 1.12;
                    const needsGrad = !arr.dashed && data.arrowStyle !== 'minimal_outline';
                    let gradRef = arr.color;

                    if (needsGrad) {
                      const gradId = 'acas-g-' + idx;
                      const lg = document.createElementNS(ns, 'linearGradient');
                      lg.setAttribute('id', gradId);
                      lg.setAttribute('gradientUnits', 'userSpaceOnUse');
                      lg.setAttribute('x1', a.x);
                      lg.setAttribute('y1', a.y);
                      lg.setAttribute('x2', b.x);
                      lg.setAttribute('y2', b.y);
                      const s1 = document.createElementNS(ns, 'stop');
                      s1.setAttribute('offset', '0%');
                      s1.setAttribute('stop-color', (data.arrowStyle === 'acas_gradient' && arr.tailColor) ? arr.tailColor : arr.color);
                      const s2 = document.createElementNS(ns, 'stop');
                      s2.setAttribute('offset', '100%');
                      s2.setAttribute('stop-color', arr.color);
                      lg.appendChild(s1);
                      lg.appendChild(s2);
                      defs.appendChild(lg);
                      hasDefs = true;
                      gradRef = 'url(#' + gradId + ')';
                    }

                    if (isKnight && data.curvedKnight) {
                      const horizFirst = Math.abs(b.x - a.x) > Math.abs(b.y - a.y);
                      const elbowX = horizFirst ? b.x : a.x;
                      const elbowY = horizFirst ? a.y : b.y;
                      const l1dx = elbowX - a.x, l1dy = elbowY - a.y;
                      const l1Len = Math.hypot(l1dx, l1dy) || 1;
                      const u1x = l1dx / l1Len, u1y = l1dy / l1Len;
                      const l2dx = b.x - elbowX, l2dy = b.y - elbowY;
                      const l2Len = Math.hypot(l2dx, l2dy) || 1;
                      const u2x = l2dx / l2Len, u2y = l2dy / l2Len;

                      const sx = a.x + u1x * 22, sy = a.y + u1y * 22;
                      const tipX = b.x - u2x * 10, tipY = b.y - u2y * 10;
                      const clampedHead = Math.min(headLen, Math.max(22, l2Len * 0.55));
                      const neckX = tipX - u2x * (clampedHead * 0.94), neckY = tipY - u2y * (clampedHead * 0.94);
                      const cr = 24;
                      const preX = elbowX - u1x * cr, preY = elbowY - u1y * cr;
                      const postX = elbowX + u2x * cr, postY = elbowY + u2y * cr;

                      const pEl = document.createElementNS(ns, 'path');
                      pEl.setAttribute('d',
                        'M ' + sx.toFixed(1) + ' ' + sy.toFixed(1) +
                        ' L ' + preX.toFixed(1) + ' ' + preY.toFixed(1) +
                        ' Q ' + elbowX.toFixed(1) + ' ' + elbowY.toFixed(1) + ' ' + postX.toFixed(1) + ' ' + postY.toFixed(1) +
                        ' L ' + neckX.toFixed(1) + ' ' + neckY.toFixed(1)
                      );
                      pEl.setAttribute('fill', 'none');
                      pEl.setAttribute('stroke', gradRef);
                      pEl.setAttribute('stroke-width', data.arrowStyle === 'minimal_outline' ? '6' : w);
                      pEl.setAttribute('stroke-linecap', 'round');
                      pEl.setAttribute('stroke-linejoin', 'round');
                      if (arr.dashed) pEl.setAttribute('stroke-dasharray', '14 10');
                      frag.appendChild(pEl);

                      const px = -u2y, py = u2x;
                      const baseX = tipX - u2x * clampedHead, baseY = tipY - u2y * clampedHead;
                      const poly = document.createElementNS(ns, 'polygon');
                      poly.setAttribute('points',
                        tipX.toFixed(1) + ',' + tipY.toFixed(1) + ' ' +
                        (baseX + px * headHalfW).toFixed(1) + ',' + (baseY + py * headHalfW).toFixed(1) + ' ' +
                        (baseX - px * headHalfW).toFixed(1) + ',' + (baseY - py * headHalfW).toFixed(1)
                      );
                      if (data.arrowStyle === 'minimal_outline') {
                        poly.setAttribute('fill', 'rgba(18,17,15,0.28)');
                        poly.setAttribute('stroke', arr.color);
                        poly.setAttribute('stroke-width', '4.5');
                        poly.setAttribute('stroke-linejoin', 'round');
                      } else {
                        poly.setAttribute('fill', arr.color);
                      }
                      frag.appendChild(poly);
                    } else if (arr.dashed) {
                      const dx = b.x - a.x, dy = b.y - a.y;
                      const dLen = Math.hypot(dx, dy) || 1;
                      const ux = dx / dLen, uy = dy / dLen;
                      const px = -uy, py = ux;
                      const clampedHead = Math.min(headLen, Math.max(20, dLen * 0.45));
                      const sx = a.x + ux * 20, sy = a.y + uy * 20;
                      const tipX = b.x - ux * 10, tipY = b.y - uy * 10;
                      const baseX = tipX - ux * clampedHead, baseY = tipY - uy * clampedHead;

                      const line = document.createElementNS(ns, 'line');
                      line.setAttribute('x1', sx.toFixed(1));
                      line.setAttribute('y1', sy.toFixed(1));
                      line.setAttribute('x2', baseX.toFixed(1));
                      line.setAttribute('y2', baseY.toFixed(1));
                      line.setAttribute('stroke', arr.color);
                      line.setAttribute('stroke-width', w);
                      line.setAttribute('stroke-linecap', 'round');
                      line.setAttribute('stroke-dasharray', '14 10');
                      frag.appendChild(line);

                      const poly = document.createElementNS(ns, 'polygon');
                      poly.setAttribute('points',
                        tipX.toFixed(1) + ',' + tipY.toFixed(1) + ' ' +
                        (baseX + px * headHalfW).toFixed(1) + ',' + (baseY + py * headHalfW).toFixed(1) + ' ' +
                        (baseX - px * headHalfW).toFixed(1) + ',' + (baseY - py * headHalfW).toFixed(1)
                      );
                      poly.setAttribute('fill', arr.color);
                      frag.appendChild(poly);
                    } else {
                      const d = buildAcasStraightArrowPath(a, b, w, headLen, headHalfW);
                      if (!d) return;
                      const path = document.createElementNS(ns, 'path');
                      path.setAttribute('d', d);
                      if (data.arrowStyle === 'minimal_outline') {
                        path.setAttribute('fill', 'rgba(18,17,15,0.22)');
                        path.setAttribute('stroke', arr.color);
                        path.setAttribute('stroke-width', '4.5');
                        path.setAttribute('stroke-linejoin', 'round');
                      } else {
                        path.setAttribute('fill', gradRef);
                        path.setAttribute('stroke', 'rgba(255,255,255,0.24)');
                        path.setAttribute('stroke-width', '1.6');
                        path.setAttribute('stroke-linejoin', 'round');
                      }
                      frag.appendChild(path);
                    }
                  }

                  if (data.showBadges && arr.badge) {
                    const sqKey = arr.to;
                    const stackIdx = badgeCountBySquare[sqKey] || 0;
                    badgeCountBySquare[sqKey] = stackIdx + 1;

                    const label = String(arr.badge);
                    const pillW = Math.max(28, label.length * 10 + 14);
                    const pillH = 24;
                    const offsetX = stackIdx === 0 ? 26 : -26;
                    const offsetY = stackIdx === 0 ? -28 : (stackIdx === 1 ? 28 : 0);
                    const cx = Math.min(796 - pillW / 2, Math.max(4 + pillW / 2, b.x + offsetX));
                    const cy = Math.min(796 - pillH / 2, Math.max(4 + pillH / 2, b.y + offsetY));
                    const rect = document.createElementNS(ns, 'rect');
                    rect.setAttribute('x', (cx - pillW / 2).toFixed(1));
                    rect.setAttribute('y', (cy - pillH / 2).toFixed(1));
                    rect.setAttribute('width', pillW);
                    rect.setAttribute('height', pillH);
                    rect.setAttribute('rx', '12');
                    rect.setAttribute('fill', 'rgba(24,22,20,0.92)');
                    rect.setAttribute('stroke', arr.color);
                    rect.setAttribute('stroke-width', '2.2');
                    frag.appendChild(rect);
                    const t = document.createElementNS(ns, 'text');
                    t.setAttribute('x', cx.toFixed(1));
                    t.setAttribute('y', (cy + 5).toFixed(1));
                    t.setAttribute('text-anchor', 'middle');
                    t.setAttribute('font-size', label.length > 2 ? '13' : '15');
                    t.setAttribute('font-weight', '700');
                    t.setAttribute('fill', '#F8F8F6');
                    t.textContent = label;
                    frag.appendChild(t);
                  }
                });
              }

              if (Array.isArray(data.hangingMarkers)) {
                data.hangingMarkers.forEach(hm => {
                  const pt = sqToCenter(hm.sq, orient);
                  if (!pt) return;
                  const cx = pt.col * 100 + 18;
                  const cy = pt.row * 100 + 18;
                  const c = document.createElementNS(ns, 'circle');
                  c.setAttribute('cx', cx);
                  c.setAttribute('cy', cy);
                  c.setAttribute('r', '14');
                  c.setAttribute('fill', hm.color || '#EF4444');
                  c.setAttribute('stroke', '#FFFFFF');
                  c.setAttribute('stroke-width', '2.5');
                  frag.appendChild(c);
                  const txt = document.createElementNS(ns, 'text');
                  txt.setAttribute('x', cx);
                  txt.setAttribute('y', cy + 5);
                  txt.setAttribute('text-anchor', 'middle');
                  txt.setAttribute('font-size', '16');
                  txt.setAttribute('font-weight', '900');
                  txt.setAttribute('fill', '#FFFFFF');
                  txt.textContent = hm.label || '!';
                  frag.appendChild(txt);
                });
              }

              if (data.moveFeedback && data.moveFeedback.sq) {
                const pt = sqToCenter(data.moveFeedback.sq, orient);
                if (pt) {
                  const cx = pt.col * 100 + 82;
                  const cy = pt.row * 100 + 18;
                  const c = document.createElementNS(ns, 'circle');
                  c.setAttribute('cx', cx);
                  c.setAttribute('cy', cy);
                  c.setAttribute('r', '16');
                  c.setAttribute('fill', data.moveFeedback.color || '#22C55E');
                  c.setAttribute('stroke', '#FFFFFF');
                  c.setAttribute('stroke-width', '2.6');
                  frag.appendChild(c);
                  const txt = document.createElementNS(ns, 'text');
                  txt.setAttribute('x', cx);
                  txt.setAttribute('y', cy + 5);
                  txt.setAttribute('text-anchor', 'middle');
                  txt.setAttribute('font-size', '14');
                  txt.setAttribute('font-weight', '900');
                  txt.setAttribute('fill', '#FFFFFF');
                  txt.textContent = data.moveFeedback.symbol || '✓';
                  frag.appendChild(txt);
                }
              }

              if (hasDefs) svg.appendChild(defs);
              svg.appendChild(frag);
            } catch (e) {}
          };

          function attachBoardObserver(boardEl) {
            if (!boardEl || (boardEl === activeBoardEl && boardObserver)) return;
            if (boardObserver) {
              boardObserver.disconnect();
              boardObserver = null;
            }
            if (boardResizeObserver) {
              boardResizeObserver.disconnect();
              boardResizeObserver = null;
            }
            activeBoardEl = boardEl;
            // A new DOM board must report its FEN even when it matches the previous one.
            lastFenSent = '';
            lastReportedPlayerColor = '';
            const target = queryRoot(boardEl);
            boardObserver = new MutationObserver((mutations) => {
              let hasExternal = false;
              for (let i = 0; i < mutations.length; i++) {
                const rawTarget = mutations[i].target;
                const elTarget = (rawTarget && rawTarget.nodeType === 1) ? rawTarget : (rawTarget && rawTarget.parentElement);
                const insideOverlay = !!(elTarget && (elTarget.id === 'acas-universal-board-drawer' ||
                  (typeof elTarget.closest === 'function' && elTarget.closest('#acas-universal-board-drawer'))));
                if (!insideOverlay) {
                  hasExternal = true;
                  break;
                }
              }
              if (hasExternal) scheduleScan();
            });
            boardObserver.observe(target, {
              childList: true,
              subtree: true,
              attributes: true,
              attributeFilter: ['class', 'style', 'data-piece', 'data-square', 'transform']
            });
            if (typeof ResizeObserver !== 'undefined') {
              boardResizeObserver = new ResizeObserver(() => {
                if (activeBoardEl) ensureSvgOverlay(activeBoardEl);
              });
              boardResizeObserver.observe(boardEl);
            }
          }

          function onDocumentBoardChanges(mutations) {
            // The board's own observer cannot see removal of the board or its ancestors.
            if (activeBoardEl) {
              if (!document.contains(activeBoardEl)) scheduleScan();
              return;
            }
            // While waiting for a board, ignore unrelated page/clock and overlay churn.
            // The periodic scan remains a fallback for shadow DOM and unusual sites.
            const candidates = 'wc-chess-board, chess-board, cg-board, .cg-board, .cm-chessboard, .ct-board-squares, .ct-board, [id^="board-"], [data-piece][data-square], [data-square="e4"]';
            for (const mutation of mutations) {
              for (const node of mutation.addedNodes) {
                if (node.nodeType !== 1) continue;
                if ((node.matches && node.matches(candidates)) ||
                    (node.querySelector && node.querySelector(candidates))) {
                  scheduleScan();
                  return;
                }
              }
            }
          }

          function scheduleScan() {
            // Coalesce bursts without restarting the timer on every animation mutation.
            // A trailing-only debounce can starve the scan while a clock or animation updates.
            if (window.__ACAS_DEBOUNCE__) return;
            window.__ACAS_DEBOUNCE__ = setTimeout(() => {
              window.__ACAS_DEBOUNCE__ = null;
              scanBoard();
            }, 16);
          }

          function deriveEnPassantSquare(prevG, newG, prevBoardPart, newBoardPart, prevFen) {
            if (prevBoardPart && prevBoardPart === newBoardPart && prevFen) {
              const parts = prevFen.split(' ');
              if (parts.length >= 4 && parts[3] && parts[3] !== '-') return parts[3];
              return '-';
            }
            if (!prevG || !newG) return '-';
            let diffs = 0;
            let epCandidate = '-';
            for (let r = 0; r < 8; r++) {
              for (let f = 0; f < 8; f++) {
                if (prevG[r][f] !== newG[r][f]) diffs++;
              }
            }
            if (diffs !== 2) return '-';
            for (let f = 0; f < 8; f++) {
              const fileChar = String.fromCharCode(97 + f);
              if (prevG[1][f] === 'P' && !newG[1][f] && !prevG[3][f] && newG[3][f] === 'P' && !newG[2][f]) {
                epCandidate = fileChar + '3';
                break;
              }
              if (prevG[6][f] === 'p' && !newG[6][f] && !prevG[4][f] && newG[4][f] === 'p' && !newG[5][f]) {
                epCandidate = fileChar + '6';
                break;
              }
            }
            return epCandidate;
          }

          function syncObservedGame() {
            const gameKey = currentGameKey();
            if (gameKey === observedGameKey) return;
            observedGameKey = gameKey;
            // Positions and moves from a previous SPA game are not evidence about this one.
            // In particular they must not determine its side to move, en passant or result.
            lastFenSent = '';
            lastBoardPart = '';
            lastGrid = null;
            pendingBoardPart = '';
            lastReportedPlayerColor = '';
            recordedSanMoves = [];
            lastFinishedSignature = '';
            clearTimeout(window.__ACAS_SETTLE__);
            window.__ACAS_SETTLE__ = null;
          }

          function scanBoard() {
            syncObservedGame();
            const activeVisible = activeBoardEl && document.contains(activeBoardEl) &&
              activeBoardEl.getBoundingClientRect().width > 80;
            const boardEl = activeVisible ? activeBoardEl : findBoardElement();
            if (!boardEl) {
              activeBoardEl = null;
              lastFenSent = '';
              lastReportedPlayerColor = '';
              pendingBoardPart = '';
              ensureSvgOverlay(null);
              postBridge('boardStatus', { detected: false, host: location.hostname || '', orientation: '' },
                l => l.onBoardStatus(false, location.hostname || '', ''));
              return;
            }

            attachBoardObserver(boardEl);
            ensureSvgOverlay(boardEl);
            const orientation = detectOrientation(boardEl);
            const playerColor = detectPlayerColor(boardEl, orientation);
            if (playerColor !== lastReportedPlayerColor) {
              lastReportedPlayerColor = playerColor;
              postBridge('playerColor', { color: playerColor },
                l => { if (typeof l.onPlayerColor === 'function') l.onPlayerColor(playerColor); });
            }
            const grid = parseChessComBoard(boardEl) ||
              parseChessTempoBoard(boardEl, orientation) ||
              parseChessgroundBoard(boardEl, orientation) ||
              parseDataSquareBoard(boardEl);
            if (!grid) {
              postBridge('boardStatus', { detected: true, host: location.hostname || '', orientation: orientation },
                l => l.onBoardStatus(true, location.hostname || '', orientation));
              return;
            }

            const boardPart = gridToBoardPart(grid);
            if (boardPart !== lastBoardPart && boardPart !== pendingBoardPart) {
              pendingBoardPart = boardPart;
              clearTimeout(window.__ACAS_SETTLE__);
              window.__ACAS_SETTLE__ = setTimeout(scanBoard, 25);
              return;
            }
            pendingBoardPart = '';

            const castling = deriveCastlingRights(grid, boardPart);
            const stm = guessSideToMove(boardEl, grid, lastFenSent, boardPart, orientation);
            const rawEpSq = deriveEnPassantSquare(lastGrid, grid, lastBoardPart, boardPart, lastFenSent);
            const epSq = rawEpSq !== '-' && ((stm === 'w' && rawEpSq[1] === '6') || (stm === 'b' && rawEpSq[1] === '3'))
              ? rawEpSq
              : '-';
            const fullFen = boardPart + ' ' + stm + ' ' + castling + ' ' + epSq + ' 0 1';

            const boardChanged = boardPart !== lastBoardPart;
            if (fullFen !== lastFenSent || orientation !== lastOrientation) {
              lastFenSent = fullFen;
              lastBoardPart = boardPart;
              lastGrid = grid;
              lastOrientation = orientation;
              // Never wipe recorded moves simply because the user flipped board orientation
              if (boardChanged && boardPart === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR') {
                lastFinishedSignature = '';
                recordedSanMoves = [];
              }
              postBridge('boardState', { fen: fullFen, orientation: orientation, host: location.hostname || 'live' },
                l => l.onBoardState(fullFen, orientation, location.hostname || 'live'));
            }

            checkPassiveGameFinished(boardPart);
          }

          function extractLiveSanMoves() {
            const out = [];
            const nodes = document.querySelectorAll(
              'wc-simple-move-list .main-line-ply, vertical-move-list .node, .move-list .node, r7lV aux8, DV2X aux8, l4x kwdb, .tview2 move, .ct-move-list .ct-move'
            );
            for (let i = 0; i < nodes.length; i++) {
              const raw = (nodes[i].textContent || '').trim();
              if (!raw) continue;
              // Extract SAN token, handle figurine icon prefixes on Chess.com
              let piecePrefix = '';
              const fig = nodes[i].querySelector('[data-figurine]');
              if (fig) {
                piecePrefix = fig.getAttribute('data-figurine') || '';
              }
              const cleaned = raw.replace(/^\d+\.+\s*/, '').replace(/\s+/g, '');
              if (!cleaned || cleaned === '1-0' || cleaned === '0-1' || cleaned === '1/2-1/2') continue;
              const token = (piecePrefix && !/^[KQRBN]/.test(cleaned) && !/^O-O/.test(cleaned))
                ? (piecePrefix + cleaned)
                : cleaned;
              out.push(token);
            }
            return out;
          }

          function checkPassiveGameFinished(boardPart) {
            try {
              const moves = extractLiveSanMoves();
              if (moves.length > recordedSanMoves.length) {
                recordedSanMoves = moves;
              }
              if (moves.length <= 2 && boardPart === 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR') {
                lastFinishedSignature = '';
                return;
              }

              let detectedResult = '';
              let reasonText = '';
              const ccModal = document.querySelector(
                '.game-over-modal-content, .game-over-header-component, .board-modal-container-container .header-title-component'
              );
              if (ccModal && ccModal.offsetParent !== null) {
                const txt = (ccModal.textContent || '').replace(/\s+/g, ' ').trim();
                if (/white\s+won|1\s*-\s*0/i.test(txt)) detectedResult = '1-0';
                else if (/black\s+won|0\s*-\s*1/i.test(txt)) detectedResult = '0-1';
                else if (/draw|stalemate|1\/2/i.test(txt)) detectedResult = '1/2-1/2';
                else if (/won|checkmate|resign|time/i.test(txt)) detectedResult = 'Game Over';
                reasonText = txt.slice(0, 80);
              }

              if (!detectedResult) {
                const resNode = document.querySelector('.result-wrap .result, .move-list .result, wc-simple-move-list .result-row');
                if (resNode) {
                  const rt = (resNode.textContent || '').trim();
                  if (/\b1-0\b/.test(rt)) detectedResult = '1-0';
                  else if (/\b0-1\b/.test(rt)) detectedResult = '0-1';
                  else if (/1\/2/.test(rt)) detectedResult = '1/2-1/2';
                }
              }

              if (!detectedResult) return;
              const bestMoves = moves.length >= recordedSanMoves.length ? moves : recordedSanMoves;
              if (bestMoves.length < 2) return;

              const sig = detectedResult + '|' + bestMoves.length + '|' + bestMoves.slice(-2).join(',');
              if (sig === lastFinishedSignature) return;
              lastFinishedSignature = sig;

              const names = Array.from(
                document.querySelectorAll('.user-username-component, .player-component .user-tagline-username, .ruser a')
              ).map(el => (el.textContent || '').trim()).filter(Boolean);

              const payload = JSON.stringify({
                result: detectedResult,
                reason: reasonText,
                site: location.hostname || 'chess.com',
                url: location.href || '',
                white: names.length >= 2 ? names[names.length - 1] : 'White',
                black: names.length >= 1 ? names[0] : 'Black',
                moves: bestMoves
              });
              postBridge('gameFinished', { payload: payload },
                l => { if (l.onGameFinished) l.onGameFinished(payload); });
            } catch (e) {}
          }

          let overlaySyncRaf = 0;
          function scheduleOverlaySync() {
            if (!activeBoardEl || overlaySyncRaf) return;
            const raf = window.requestAnimationFrame;
            if (typeof raf === 'function') {
              overlaySyncRaf = raf(() => {
                overlaySyncRaf = 0;
                if (activeBoardEl) ensureSvgOverlay(activeBoardEl);
              });
            } else {
              ensureSvgOverlay(activeBoardEl);
            }
          }

          // An explicit native rescan follows navigation/reconnection. Re-emit even if
          // the new game happens to show the same position as the previous page.
          window.__ACAS_SCAN_NOW__ = () => { lastFenSent = ''; scanBoard(); };
          window.__ACAS_SYNC_OVERLAY__ = scheduleOverlaySync;
          if (document.documentElement && typeof MutationObserver === 'function') {
            const documentBoardObserver = new MutationObserver(onDocumentBoardChanges);
            documentBoardObserver.observe(document.documentElement, { childList: true, subtree: true });
          }
          function setFutureHover(square) {
            if (square === lastHoverSquare) return;
            lastHoverSquare = square;
            const svg = document.getElementById('acas-universal-board-drawer');
            if (svg) svg.querySelectorAll('[data-acas-hover-from]').forEach(group => {
              group.style.display = group.getAttribute('data-acas-hover-from') === square ? '' : 'none';
            });
          }
          document.addEventListener('pointermove', event => {
            const board = activeBoardEl;
            if (!board || !document.contains(board) || event.pointerType === 'touch') { setFutureHover(''); return; }
            const rect = board.getBoundingClientRect();
            if (!rect.width || !rect.height) { setFutureHover(''); return; }
            const x = (event.clientX - rect.left) / rect.width, y = (event.clientY - rect.top) / rect.height;
            if (x < 0 || x >= 1 || y < 0 || y >= 1) { setFutureHover(''); return; }
            const col = Math.floor(x * 8), row = Math.floor(y * 8), white = (lastOrientation || 'w') === 'w';
            setFutureHover(String.fromCharCode(97 + (white ? col : 7 - col)) + (white ? 8 - row : row + 1));
          }, { capture: true, passive: true });
          document.addEventListener('pointerleave', () => setFutureHover(''), { capture: true, passive: true });
          // Capture the pressed board square before the site starts a drag. Never intercept the event.
          document.addEventListener('pointerdown', event => {
            const board = activeBoardEl;
            if (!board || !document.contains(board) || !lastFenSent) return;
            const rect = board.getBoundingClientRect();
            if (!rect.width || !rect.height) return;
            const x = (event.clientX - rect.left) / rect.width;
            const y = (event.clientY - rect.top) / rect.height;
            if (x < 0 || x >= 1 || y < 0 || y >= 1) return;
            const col = Math.floor(x * 8), row = Math.floor(y * 8);
            const white = (lastOrientation || 'w') === 'w';
            const square = String.fromCharCode(97 + (white ? col : 7 - col)) + (white ? 8 - row : row + 1);
            postBridge('boardPress', { square: square, fen: lastFenSent },
              l => { if (l.onBoardPress) l.onBoardPress(square, lastFenSent); });
          }, { capture: true, passive: true });
          // Capturing scroll listener catches scrolling inside nested containers too (rAF-throttled)
          document.addEventListener('scroll', scheduleOverlaySync, { passive: true, capture: true });
          window.addEventListener('resize', scheduleOverlaySync, { passive: true });
          if (window.visualViewport) {
            window.visualViewport.addEventListener('resize', scheduleOverlaySync, { passive: true });
          }
          if (window.__ACAS_INTERVAL__) clearInterval(window.__ACAS_INTERVAL__);
          window.__ACAS_INTERVAL__ = setInterval(() => {
            if (!document.hidden) scanBoard();
          }, 1800);
          setTimeout(scanBoard, 450);
        })();
    """.trimIndent()

    fun buildRenderJsCall(
        evaluation: EngineEvaluation?,
        expectedFen: String?,
        orientationWhite: Boolean,
        ghostMode: Boolean,
        showHeatmap: Boolean,
        showMaiaArrow: Boolean,
        showPremoveArrow: Boolean = true,
        showOpponentMoveGuess: Boolean = true,
        futureMoveCount: Int = 0,
        futureMovesOnHover: Boolean = false,
        renderMoveAsSquare: Boolean = false,
        onlySuggestPiece: Boolean = false,
        showArrowEvalLabels: Boolean = true,
        arrowPaletteId: String,
        arrowStyleId: String = "acas_gradient",
        arrowOpacity: Float = 0.90f,
        arrowThicknessScale: Float = 1.0f,
        maxPvArrows: Int = 2,
        curvedKnightArrows: Boolean = true,
        showArrowRankBadges: Boolean = true,
        bookMoves: List<BookMoveEntry> = emptyList(),
        bookArrowOpacity: Float = 0.88f,
        hangingMarkers: List<HangingPieceMarker> = emptyList(),
        liveMoveFeedback: LiveMoveFeedback? = null
    ): String {
        val palette = AcasArrowPalettes.firstOrNull { it.id == arrowPaletteId } ?: AcasArrowPalettes.first()
        val root = JSONObject()
        val isFreshEval = evaluation != null && (expectedFen == null || evaluation.fen == expectedFen)
        root.put("ghostMode", ghostMode)
        root.put("orientation", if (orientationWhite) "w" else "b")
        root.put("arrowStyle", arrowStyleId)
        root.put("renderAsSquare", renderMoveAsSquare)
        root.put("onlySuggestPiece", onlySuggestPiece)
        root.put("curvedKnight", curvedKnightArrows)
        root.put("showBadges", showArrowRankBadges || showArrowEvalLabels)
        if (!expectedFen.isNullOrBlank()) {
            root.put("expectedFen", expectedFen)
        }

        val arrowsArr = JSONArray()
        if (!ghostMode && isFreshEval && evaluation != null) {
            val pvList = evaluation.pvLines.take(maxPvArrows.coerceIn(1, 3))
            pvList.asReversed().forEach { pv ->
                val idx = (pv.rank - 1).coerceAtLeast(0)
                val uci = pv.movesUci.firstOrNull() ?: return@forEach
                if (uci.length >= 4 && uci[1] != '@') {
                    val baseCol = when (idx) {
                        0 -> palette.pv1
                        1 -> palette.pv2
                        else -> palette.pv3
                    }
                    val scaledAlpha = (baseCol.alpha * arrowOpacity).coerceIn(0.32f, 1.0f)
                    val tailAlpha = (scaledAlpha * 0.62f).coerceIn(0.22f, 0.90f)
                    val baseW = when (idx) { 0 -> 21f; 1 -> 15.5f; else -> 12f } * arrowThicknessScale
                    val obj = JSONObject()
                    obj.put("from", uci.substring(0, 2))
                    obj.put("to", uci.substring(2, 4))
                    obj.put("color", colorToRgbaCss(baseCol.copy(alpha = scaledAlpha)))
                    obj.put("tailColor", colorToRgbaCss(baseCol.copy(alpha = tailAlpha)))
                    obj.put("width", baseW.toInt().coerceIn(10, 30))
                    obj.put("dashed", false)
                    val badge = when {
                        showArrowEvalLabels && (idx == 0 || pv.policyProbability != null) -> pv.formattedScore
                        showArrowRankBadges && pvList.size > 1 -> "${pv.rank}"
                        else -> ""
                    }
                    obj.put("badge", badge)
                    arrowsArr.put(obj)
                }
            }

            // Future arrows are the already-computed PV continuation, not extra searches.
            // Label each ply because these moves refer to later board positions.
            if (!onlySuggestPiece) {
                pvList.forEach { pv ->
                    val parent = pv.movesUci.firstOrNull()?.takeIf { it.length >= 4 } ?: return@forEach
                    val base = when (pv.rank) { 1 -> palette.pv1; 2 -> palette.pv2; else -> palette.pv3 }
                    pv.movesUci.drop(1).take(futureMoveCount.coerceIn(0, 2)).forEachIndexed { index, uci ->
                        if (uci.matches(Regex("[a-h][1-8][a-h][1-8][qrbn]?"))) {
                            val col = base.copy(alpha = (base.alpha * arrowOpacity * 0.65f).coerceIn(0.22f, 0.8f))
                            val obj = JSONObject()
                            obj.put("from", uci.substring(0, 2))
                            obj.put("to", uci.substring(2, 4))
                            obj.put("color", colorToRgbaCss(col))
                            obj.put("tailColor", colorToRgbaCss(col.copy(alpha = col.alpha * 0.65f)))
                            obj.put("width", (11f * arrowThicknessScale).toInt().coerceIn(8, 20))
                            obj.put("dashed", true)
                            obj.put("badge", "${index + 2}")
                            if (futureMovesOnHover) obj.put("hoverFrom", parent.substring(0, 2))
                            arrowsArr.put(obj)
                        }
                    }
                }
            }
            val predictions = predictionArrows(evaluation, showOpponentMoveGuess && (futureMoveCount == 0 || pvList.isEmpty()), showMaiaArrow)
            val oppUci = predictions.opponent
            if (!oppUci.isNullOrBlank() && oppUci.length >= 4 && oppUci[1] != '@') {
                val col = palette.maiaPrediction.copy(alpha = (palette.maiaPrediction.alpha * arrowOpacity).coerceIn(0.32f, 0.94f))
                val obj = JSONObject()
                obj.put("from", oppUci.substring(0, 2))
                obj.put("to", oppUci.substring(2, 4))
                obj.put("color", colorToRgbaCss(col))
                obj.put("tailColor", colorToRgbaCss(col.copy(alpha = col.alpha * 0.65f)))
                obj.put("width", (13f * arrowThicknessScale).toInt().coerceIn(8, 22))
                obj.put("dashed", true)
                obj.put("badge", if (showArrowRankBadges) "OPP" else "")
                arrowsArr.put(obj)
            }

            val humanUci = predictions.humanStyle
            if (!humanUci.isNullOrBlank() && humanUci.length >= 4 && humanUci[1] != '@') {
                val col = palette.humanPrediction.copy(alpha = (palette.humanPrediction.alpha * arrowOpacity).coerceIn(0.32f, 0.94f))
                val obj = JSONObject()
                obj.put("from", humanUci.substring(0, 2))
                obj.put("to", humanUci.substring(2, 4))
                obj.put("color", colorToRgbaCss(col))
                obj.put("tailColor", colorToRgbaCss(col.copy(alpha = col.alpha * 0.65f)))
                obj.put("width", (13f * arrowThicknessScale).toInt().coerceIn(8, 22))
                obj.put("dashed", true)
                obj.put("badge", if (showArrowRankBadges || showArrowEvalLabels) formatMaiaBadge(evaluation.maiaConfidence) else "")
                arrowsArr.put(obj)
            }

            val pmUci = evaluation.premoveUci
            if (showPremoveArrow && !pmUci.isNullOrBlank() && pmUci.length >= 4 && pmUci[1] != '@') {
                val col = palette.premove.copy(alpha = (palette.premove.alpha * arrowOpacity).coerceIn(0.38f, 0.98f))
                val obj = JSONObject()
                obj.put("from", pmUci.substring(0, 2))
                obj.put("to", pmUci.substring(2, 4))
                obj.put("color", colorToRgbaCss(col))
                obj.put("tailColor", colorToRgbaCss(col.copy(alpha = col.alpha * 0.62f)))
                obj.put("width", (15f * arrowThicknessScale).toInt().coerceIn(9, 24))
                obj.put("dashed", false)
                obj.put("badge", if (showArrowRankBadges || showArrowEvalLabels) "PM" else "")
                arrowsArr.put(obj)
            }
        }
        root.put("arrows", arrowsArr)

        val heatArr = JSONArray()
        if (!ghostMode && showHeatmap && isFreshEval && evaluation != null) {
            evaluation.squareControl.forEach { (sqIdx, status) ->
                val cssColor = when (status) {
                    SquareControlStatus.SAFE -> "rgba(129,182,76,0.22)"
                    SquareControlStatus.CONTESTED -> "rgba(214,168,92,0.22)"
                    SquareControlStatus.ENEMY_CONTROLLED -> "rgba(217,83,79,0.24)"
                    SquareControlStatus.NEUTRAL -> null
                }
                if (cssColor != null) {
                    val obj = JSONObject()
                    obj.put("sq", Square.fromIndex(sqIdx).algebraic)
                    obj.put("color", cssColor)
                    heatArr.put(obj)
                }
            }
        }
        root.put("heatmap", heatArr)

        val bookArr = JSONArray()
        if (!ghostMode && bookMoves.isNotEmpty()) {
            val clampedBookAlpha = bookArrowOpacity.coerceIn(0.25f, 1.0f)
            bookMoves.take(3).asReversed().forEachIndexed { revIdx, bm ->
                if (bm.uci.length >= 4 && bm.uci[1] != '@') {
                    val isTop = revIdx == (bookMoves.take(3).size - 1)
                    val a = String.format(Locale.US, "%.2f", if (isTop) clampedBookAlpha else clampedBookAlpha * 0.72f)
                    val obj = JSONObject()
                    obj.put("from", bm.uci.substring(0, 2))
                    obj.put("to", bm.uci.substring(2, 4))
                    obj.put("color", "rgba(255,255,255,$a)")
                    obj.put("width", if (isTop) 18 else 13)
                    obj.put("badge", bm.badgeText)
                    bookArr.put(obj)
                }
            }
        }
        root.put("bookArrows", bookArr)

        val hangArr = JSONArray()
        if (!ghostMode && hangingMarkers.isNotEmpty()) {
            hangingMarkers.forEach { hm ->
                val obj = JSONObject()
                obj.put("sq", hm.square.algebraic)
                obj.put("label", hm.label)
                obj.put(
                    "color",
                    when (hm.state) {
                        PieceSafetyState.HANGING_FRIENDLY -> "#EF4444"
                        PieceSafetyState.HANGING_ENEMY -> "#F59E0B"
                        PieceSafetyState.WINNING_CAPTURE -> "#10B981"
                    }
                )
                hangArr.put(obj)
            }
        }
        root.put("hangingMarkers", hangArr)

        if (!ghostMode && liveMoveFeedback != null) {
            val fb = JSONObject()
            fb.put("sq", liveMoveFeedback.targetSquare.algebraic)
            val (sym, col) = when (liveMoveFeedback.quality) {
                MoveQuality.BRILLIANT -> "!!" to "#1BADA6"
                MoveQuality.GREAT -> "!" to "#5C8BB0"
                MoveQuality.BEST -> "★" to "#81B64C"
                MoveQuality.EXCELLENT -> "✓" to "#96BC4B"
                MoveQuality.GOOD -> "○" to "#96AF8B"
                MoveQuality.BOOK -> "B" to "#A88865"
                MoveQuality.INACCURACY -> "?!" to "#F7C631"
                MoveQuality.MISTAKE -> "?" to "#E58F2A"
                MoveQuality.MISS -> "×" to "#FF7769"
                MoveQuality.BLUNDER -> "??" to "#CA3431"
            }
            fb.put("symbol", sym)
            fb.put("color", col)
            root.put("moveFeedback", fb)
        }

        val escaped = JSONObject.quote(root.toString())
        return "if(window.__ACAS_RENDER__){window.__ACAS_RENDER__($escaped);}"
    }

    private fun colorToRgbaCss(c: androidx.compose.ui.graphics.Color): String {
        val r = (c.red * 255).toInt().coerceIn(0, 255)
        val g = (c.green * 255).toInt().coerceIn(0, 255)
        val b = (c.blue * 255).toInt().coerceIn(0, 255)
        val a = String.format(Locale.US, "%.2f", c.alpha)
        return "rgba($r,$g,$b,$a)"
    }
}
