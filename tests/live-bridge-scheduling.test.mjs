import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

test('board mutation bursts coalesce without starving scans', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function scheduleScan\(\) \{([\s\S]*?)\n          \}/)?.[1];
  assert.ok(body, 'scheduleScan must be present in the shipped injection script');
  let calls = 0;
  let nextId = 1;
  const timers = new Map();
  const context = { window: {}, scanBoard: () => { calls++; }, setTimeout: (callback, delay) => {
    const id = nextId++;
    timers.set(id, { callback, delay });
    return id;
  } };
  const schedule = vm.runInNewContext(`(function scheduleScan() {${body}\n})`, context);
  schedule();
  for (let i = 0; i < 20; i++) schedule();
  assert.equal(timers.size, 1, 'repeated mutations must not defer the first scan');
  const [id, timer] = [...timers][0];
  assert.equal(timer.delay, 16);
  timers.delete(id);
  timer.callback();
  assert.equal(calls, 1);
  schedule();
  assert.equal(timers.size, 1, 'a later burst must schedule another scan');
});

test('board changes retain a short settling pass for transient animation frames', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  assert.match(kotlin, /boardPart !== lastBoardPart && boardPart !== pendingBoardPart/);
  assert.match(kotlin, /window\.__ACAS_SETTLE__ = setTimeout\(scanBoard, 25\)/);
});

test('losing the board clears the FEN deduplication key so reconnection is reported', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function scanBoard\(\) \{([\s\S]*?)\n          \}\n\n          function extractLiveSanMoves/)?.[1];
  assert.ok(body, 'scanBoard must be present in the shipped injection script');
  const context = {
    activeBoardEl: null, lastFenSent: 'old fen', lastReportedPlayerColor: 'w', pendingBoardPart: 'pending',
    document: {}, syncObservedGame: () => {}, findBoardElement: () => null, ensureSvgOverlay: () => {},
    postBridge: () => {}, location: { hostname: 'www.chess.com' },
  };
  vm.runInNewContext(`(function scanBoard() {${body}\n})()`, context);
  assert.equal(context.lastFenSent, '');
  assert.equal(context.pendingBoardPart, '');
  assert.equal(context.lastReportedPlayerColor, '');
});

test('an explicit rescan re-emits an unchanged board after navigation', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const assignment = kotlin.match(/window\.__ACAS_SCAN_NOW__ = \(\) => \{[^\n]+\};/)?.[0];
  assert.ok(assignment, 'explicit rescan handler must be present');
  let scans = 0;
  const context = { window: {}, lastFenSent: 'same fen', scanBoard: () => { scans++; } };
  vm.runInNewContext(assignment, context);
  context.window.__ACAS_SCAN_NOW__();
  assert.equal(context.lastFenSent, '');
  assert.equal(scans, 1);
});

test('SPA game change clears previous position and result history, but same-game rescans retain it', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function syncObservedGame\(\) \{([\s\S]*?)\n          \}/)?.[1];
  assert.ok(body, 'syncObservedGame must be present in the shipped injection script');
  let gameKey = 'site:game/old';
  const cancelled = [];
  const context = {
    currentGameKey: () => gameKey, observedGameKey: gameKey,
    lastFenSent: 'old fen', lastBoardPart: 'old position', lastGrid: [['P']],
    pendingBoardPart: 'pending', lastReportedPlayerColor: 'w',
    recordedSanMoves: ['e4', 'e5'], lastFinishedSignature: 'old result',
    window: { __ACAS_SETTLE__: 17 }, clearTimeout: id => cancelled.push(id),
  };
  const sync = vm.runInNewContext(`(function syncObservedGame() {${body}\n})`, context);
  sync();
  assert.equal(context.lastBoardPart, 'old position');
  assert.deepEqual(context.recordedSanMoves, ['e4', 'e5']);
  gameKey = 'site:game/new';
  sync();
  assert.equal(context.observedGameKey, gameKey);
  for (const key of ['lastFenSent', 'lastBoardPart', 'pendingBoardPart', 'lastReportedPlayerColor', 'lastFinishedSignature']) assert.equal(context[key], '');
  assert.equal(context.lastGrid, null);
  assert.equal(context.recordedSanMoves.length, 0);
  assert.deepEqual(cancelled, [17]);
  assert.equal(context.window.__ACAS_SETTLE__, null);
});

test('document changes detect board removal and insertion without scanning unrelated churn', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function onDocumentBoardChanges\(mutations\) \{([\s\S]*?)\n          \}/)?.[1];
  assert.ok(body);
  let scans = 0;
  let connected = true;
  const board = {};
  const context = { activeBoardEl: board, document: { contains: () => connected }, scheduleScan: () => scans++ };
  const changed = vm.runInNewContext(`(function(mutations) {${body}\n})`, context);
  changed([{ addedNodes: [] }]);
  assert.equal(scans, 0);
  connected = false;
  changed([{ addedNodes: [] }]);
  assert.equal(scans, 1, 'removing an ancestor must schedule a scan');
  context.activeBoardEl = null;
  changed([{ addedNodes: [{ nodeType: 1, matches: () => false, querySelector: () => null }] }]);
  assert.equal(scans, 1, 'unrelated page changes must not scan');
  changed([{ addedNodes: [{ nodeType: 1, matches: () => false, querySelector: () => ({}) }] }]);
  assert.equal(scans, 2, 'inserting a container with a board must schedule a scan');
});

test('board presses report oriented squares without intercepting site input', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/document\.addEventListener\('pointerdown', event => \{([\s\S]*?)\n          \}, \{ capture: true, passive: true \}\);/)?.[1];
  assert.ok(body);
  const emitted = [];
  const board = { getBoundingClientRect: () => ({left: 10, top: 20, width: 800, height: 800}) };
  const context = {activeBoardEl: board, document: {contains: () => true}, lastFenSent: 'fen', lastOrientation: 'w', postBridge: (...args) => emitted.push(args)};
  const press = vm.runInNewContext(`(event => {${body}\n})`, context);
  press({clientX: 11, clientY: 21});
  assert.equal(emitted[0][1].square, 'a8');
  context.lastOrientation = 'b';
  press({clientX: 11, clientY: 21});
  assert.equal(emitted[1][1].square, 'h1');
  press({clientX: 810, clientY: 21});
  assert.equal(emitted.length, 2);
});

test('future hover reveals only lines for the pointed source square', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function setFutureHover\(square\) \{([\s\S]*?)\n          \}/)?.[1];
  assert.ok(body);
  const groups = ['e2', 'd2'].map(s => ({style: {}, getAttribute: () => s}));
  const context = {lastHoverSquare: '', document: {getElementById: () => ({querySelectorAll: () => groups})}};
  const hover = vm.runInNewContext(`(function(square) {${body}\n})`, context);
  hover('e2');
  assert.equal(groups[0].style.display, '');
  assert.equal(groups[1].style.display, 'none');
  hover('');
  assert.equal(groups[0].style.display, 'none');
});
