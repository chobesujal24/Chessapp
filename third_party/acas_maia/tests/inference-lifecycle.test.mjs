import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';

const START_FEN = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
const FOOLS_MATE_FEN = 'rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3';

const originalFetch = globalThis.fetch;
globalThis.fetch = async (url, init) => {
    const address = typeof url === 'string' ? url : url.url || url.href;
    if (address.startsWith('file:')) {
        return new Response(await readFile(fileURLToPath(address)), { status: 200 });
    }
    return originalFetch(url, init);
};

const tick = (ms = 10) => new Promise(resolve => setTimeout(resolve, ms));

const statuses = [];
const results = [];
const workers = [];

class FakeWorker {
    constructor(url) {
        this.url = String(url);
        this.terminated = false;
        this.messages = [];
        workers.push(this);
    }
    addEventListener() { /* worker-tree's child-worker listener */ }
    postMessage(msg) {
        this.messages.push(msg);
    }
    terminate() {
        this.terminated = true;
    }
    emit(data) {
        this.onmessage?.({ data });
    }
    crash(message) {
        this.onerror?.({ message });
    }
}

globalThis.Worker = FakeWorker;
globalThis.window = globalThis;
globalThis.document = { baseURI: 'https://appassets.androidplatform.net/maia/tools/doppelmaia/inference.html' };
globalThis.MaiaAndroid = {
    ready() {},
    status(phase, detail) { statuses.push([phase, detail]); },
    result(id, move, confidence, error) { results.push([id, move, confidence, error]); }
};

await import('../../../app/src/main/assets/maia/tools/doppelmaia/inference.js');
const { default: Maia } = await import('../../../app/src/main/assets/maia/app/assets/engines/Maia3/maia.js');

function resetLogs() {
    statuses.length = 0;
    results.length = 0;
}

function answerInference(worker) {
    const pending = worker.messages.splice(0).filter(m => m.type === 'inference');
    for (const msg of pending) {
        const logitsMove = new Float32Array(4352);
        const logitsValue = new Float32Array(3);
        worker.emit({
            type: 'inference-result',
            id: msg.id,
            logitsMove: logitsMove.buffer,
            logitsValue: logitsValue.buffer
        });
    }
    return pending.length;
}

test('predict() awaits an in-flight warmUp() instead of failing with Maia is not ready', async () => {
    window.unloadModel();
    resetLogs();

    const warm = window.warmUp('base');
    const worker = workers.at(-1);
    window.predict(1, 'base', 1500, 1500, START_FEN, [START_FEN]);
    await tick();

    assert.equal(results.length, 0, 'prediction should still wait while loading');
    assert.deepEqual(statuses, [['loading', 'base']]);

    worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await warm, true);
    await tick();
    assert.equal(answerInference(worker), 1);
    await tick();

    assert.equal(results.length, 1);
    assert.equal(results[0][0], 1);
    assert.ok(results[0][1].length >= 4);
    assert.equal(results[0][3], '');
    assert.deepEqual(statuses, [['loading', 'base'], ['ready', 'base']]);
});

test('switching models mid-load does not terminate the new worker or enter cooldown', async () => {
    window.unloadModel();
    resetLogs();

    const firstId = 'maia3-00000000-0000-0000-0000-000000000001';
    const secondId = 'maia3-00000000-0000-0000-0000-000000000002';
    const firstWarm = window.warmUp(firstId);
    const firstWorker = workers.at(-1);
    const secondWarm = window.warmUp(secondId);
    const secondWorker = workers.at(-1);
    await tick();

    assert.equal(firstWorker.terminated, true);
    assert.equal(secondWorker.terminated, false);
    assert.equal(await firstWarm, false);
    assert.equal(window.maiaState().state, 'loading');
    assert.equal(window.maiaState().id, secondId);
    assert.ok(!statuses.some(([phase]) => phase === 'failed'));

    secondWorker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await secondWarm, true);
    assert.equal(window.maiaState().state, 'ready');
});

test('unloadModel() mid-load stays idle instead of flipping to failed', async () => {
    window.unloadModel();
    resetLogs();

    const id = 'maia3-00000000-0000-0000-0000-000000000003';
    const warm = window.warmUp(id);
    window.unloadModel();
    assert.equal(await warm, false);
    await tick();

    assert.deepEqual(window.maiaState(), { state: 'idle', id: null, error: '' });
    assert.deepEqual(statuses, [['loading', id], ['idle', '']]);
});

test('post-load worker crash reports failed and retryModel() forces a fresh worker', async () => {
    window.unloadModel();
    resetLogs();

    const id = 'maia3-00000000-0000-0000-0000-000000000004';
    const warm = window.warmUp(id);
    const initialWorker = workers.at(-1);
    initialWorker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await warm, true);

    initialWorker.crash('OOM crash');
    assert.equal(window.maiaState().state, 'failed');
    assert.deepEqual(statuses.at(-1), ['failed', 'OOM crash']);

    const countBeforeRetry = workers.length;
    const retry = window.retryModel(id);
    assert.equal(workers.length, countBeforeRetry + 1);
    const recoveredWorker = workers.at(-1);
    recoveredWorker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await retry, true);

    // Forced retry while already ready also replaces the worker cleanly.
    const forced = window.retryModel(id);
    assert.equal(workers.length, countBeforeRetry + 2);
    assert.equal(recoveredWorker.terminated, true);
    const thirdWorker = workers.at(-1);
    thirdWorker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await forced, true);
});

test('evicted queue entries report Prediction superseded instead of hanging', async () => {
    window.unloadModel();
    resetLogs();

    const id = 'maia3-00000000-0000-0000-0000-000000000005';
    const warm = window.warmUp(id);
    const worker = workers.at(-1);
    worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await warm;

    for (let req = 10; req <= 14; req++) {
        window.predict(req, id, 1500, 1500, START_FEN, [START_FEN]);
    }
    await tick();
    for (let round = 0; round < 6; round++) {
        answerInference(worker);
        await tick();
    }

    const byId = new Map(results.map(r => [r[0], r]));
    assert.deepEqual([...byId.keys()].sort((a, b) => a - b), [10, 11, 12, 13, 14]);
    assert.equal(byId.get(11)[3], 'Prediction superseded.');
    for (const kept of [10, 12, 13, 14]) {
        assert.equal(byId.get(kept)[3], '');
    }
});

test('terminal position and transient inference error do not leave status stuck on failed', async () => {
    window.unloadModel();
    resetLogs();

    const id = 'maia3-00000000-0000-0000-0000-000000000006';
    const warm = window.warmUp(id);
    const worker = workers.at(-1);
    worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await warm;
    resetLogs();

    // Checkmate (0 legal moves) keeps status healthy.
    window.predict(20, id, 1500, 1500, FOOLS_MATE_FEN, [FOOLS_MATE_FEN]);
    await tick();
    answerInference(worker);
    await tick();
    assert.equal(statuses.length, 0);

    // Transient worker inference error surfaces failed, then recovers to ready on next success.
    window.predict(21, id, 1500, 1500, START_FEN, [START_FEN]);
    await tick();
    const errReq = worker.messages.splice(0).find(m => m.type === 'inference');
    worker.emit({ type: 'error', id: errReq.id, message: 'temporary glitch' });
    await tick();
    assert.deepEqual(statuses.at(-1), ['failed', 'temporary glitch']);

    window.predict(22, id, 1500, 1500, START_FEN, [START_FEN]);
    await tick();
    answerInference(worker);
    await tick();
    assert.deepEqual(statuses.at(-1), ['ready', id]);
});

test('Maia falls back from 12 to 96 channels when metadata is omitted and handles empty batch', async () => {
    const maia = new Maia({
        modelId: 'base',
        provider: 'wasm',
        setStatus: () => {},
        setProgress: () => {},
        setError: () => {}
    });
    const worker = workers.at(-1);
    worker.emit({ type: 'status', status: 'ready', tokenChannels: undefined });
    await maia.initialization;

    const empty = await maia.batchEvaluateMaia3([], [], []);
    assert.deepEqual(empty, { result: [], time: 0 });

    const seenWidths = [];
    worker.postMessage = msg => {
        if (msg.type !== 'inference') return;
        const width = msg.tokens.byteLength / (64 * 4);
        seenWidths.push(width);
        queueMicrotask(() => {
            if (width !== 96) {
                worker.emit({ type: 'error', id: msg.id, message: 'Unexpected input shape for tokens' });
                return;
            }
            worker.emit({ type: 'status', status: 'ready', tokenChannels: 96 });
            worker.emit({
                type: 'inference-result',
                id: msg.id,
                logitsMove: new Float32Array(4352).buffer,
                logitsValue: new Float32Array(3).buffer
            });
        });
    };

    const output = await maia.evaluateMaia3(START_FEN, 1500, 1500, [START_FEN]);
    assert.deepEqual(seenWidths, [12, 96]);
    assert.equal(maia.tokenChannels, 96);
    assert.ok(Object.keys(output.policy).length > 0);
    maia.dispose();
});

test('maiaWorker latches tokenChannels only after session.run() succeeds', async () => {
    const source = await readFile(
        new URL('../../../app/src/main/assets/maia/app/assets/engines/Maia3/maiaWorker.js', import.meta.url),
        'utf8'
    );
    const runIdx = source.indexOf('result = await session.run(feeds);');
    const latchIdx = source.indexOf('if(tokenChannels !== width)');
    assert.ok(runIdx > 0 && latchIdx > 0, 'expected session.run and tokenChannels latch in maiaWorker.js');
    assert.ok(latchIdx > runIdx, 'tokenChannels must not be latched before session.run() succeeds');
});

test('inference.js sends the full legal Maia 3 policy and White win probability via resultDetail', async () => {
    window.unloadModel();
    resetLogs();
    const detailed = [];
    globalThis.MaiaAndroid.resultDetail = (id, json) => detailed.push({ id, payload: JSON.parse(json) });
    try {
        const id = 'maia3-00000000-0000-0000-0000-000000000007';
        const warm = window.warmUp(id);
        const worker = workers.at(-1);
        worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
        await warm;

        window.predict(30, id, 1500, 1500, START_FEN, [START_FEN]);
        await tick();
        const req = worker.messages.splice(0).find(m => m.type === 'inference');
        const logitsValue = new Float32Array([-1.0, 0.0, 2.0]); // Favors White win (wdl = [L, D, W])
        worker.emit({
            type: 'inference-result',
            id: req.id,
            logitsMove: new Float32Array(4352).buffer,
            logitsValue: logitsValue.buffer
        });
        await tick();

        assert.equal(detailed.length, 1);
        assert.equal(detailed[0].id, 30);
        const { payload } = detailed[0];
        assert.equal(payload.error, '');
        assert.equal(payload.moves.length, 20);
        assert.equal(new Set(payload.moves.map(item => item.move)).size, 20);
        assert.equal(payload.move, payload.moves[0].move);
        assert.ok(payload.value > 0.8 && payload.value <= 1.0, `expected high White winProb, got ${payload.value}`);
    } finally {
        delete globalThis.MaiaAndroid.resultDetail;
    }
});

test('LegacyMaia forwards ranked top moves and White win probability', async () => {
    const { LegacyMaia } = await import('../../../app/src/main/assets/maia/tools/doppelmaia/legacy-inference.js');
    const legacy = new LegacyMaia('legacy-base-1500');
    const worker = workers.at(-1);
    worker.emit({ type: 'ready' });
    await legacy.initialization;

    const pending = legacy.predict(START_FEN, [START_FEN]);
    await tick();
    const req = worker.messages.find(m => m.type === 'predict');
    worker.emit({
        type: 'result',
        id: req.request,
        move: 'e2e4',
        confidence: 0.45,
        moves: [
            { move: 'e2e4', confidence: 0.45 },
            { move: 'd2d4', confidence: 0.30 },
            { move: 'g1f3', confidence: 0.12 }
        ],
        value: 0.54
    });
    const out = await pending;
    assert.equal(out.move, 'e2e4');
    assert.equal(out.confidence, 0.45);
    assert.equal(out.moves.length, 3);
    assert.equal(out.value, 0.54);
    legacy.dispose();
});



test('cancelling in-flight inference restarts the worker for the next position', async () => {
    window.unloadModel();
    resetLogs();
    const warm = window.warmUp('base');
    const first = workers.at(-1);
    first.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await warm;
    window.predict(501, 'base', 1500, 1500, START_FEN, [START_FEN]);
    await tick();
    assert.ok(first.messages.some(m => m.type === 'inference'));
    window.cancelPrediction(501);
    window.predict(502, 'base', 1500, 1500, START_FEN, [START_FEN]);
    await tick();
    const next = workers.at(-1);
    assert.equal(first.terminated, true);
    assert.notEqual(first, next);
    assert.ok(!statuses.some(([phase]) => phase === 'failed'));
    next.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await tick();
    assert.equal(answerInference(next), 1);
    await tick();
    assert.ok(results.some(([id, , , error]) => id === 502 && !error));
    assert.ok(!results.some(([id]) => id === 501));
});


test('Fusion retries a failed inference with a fresh worker and real policy', async () => {
    window.unloadModel();
    resetLogs();
    const warm = window.warmUp('base');
    const first = workers.at(-1);
    first.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await warm;
    window.predict(601, 'base', 2600, 1500, START_FEN, [START_FEN], true);
    await tick();
    const failed = first.messages.splice(0).find(m => m.type === 'inference');
    first.emit({ type: 'error', id: failed.id, message: 'temporary inference failure' });
    await tick(320);
    const next = workers.at(-1);
    assert.notEqual(first, next);
    assert.equal(first.terminated, true);
    next.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await tick();
    assert.equal(answerInference(next), 1);
    await tick();
    assert.ok(results.some(([id, move, , error]) => id === 601 && move && !error));
});

test('Fusion reports failure after three unsuccessful worker generations', async () => {
    window.unloadModel();
    resetLogs();
    const warm = window.warmUp('base');
    let worker = workers.at(-1);
    worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    await warm;
    window.predict(602, 'base', 2600, 1500, START_FEN, [START_FEN], true);
    for (let attempt = 0; attempt < 3; attempt++) {
        await tick();
        const request = worker.messages.splice(0).find(m => m.type === 'inference');
        assert.ok(request);
        worker.emit({ type: 'error', id: request.id, message: 'broken inference' });
        if (attempt < 2) {
            await tick(attempt === 0 ? 320 : 570);
            const next = workers.at(-1);
            assert.notEqual(worker, next);
            worker = next;
            worker.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
        }
    }
    await tick();
    assert.ok(results.some(([id, move, , error]) => id === 602 && !move && error === 'broken inference'));
    const count = workers.length;
    window.predict(603, 'base', 2600, 1500, START_FEN, [START_FEN], true);
    await tick();
    assert.equal(workers.length, count, 'exhausted recovery does not spin on new positions');
    assert.ok(results.some(([id, move, , error]) => id === 603 && !move && error));
    const retry = window.retryModel('base');
    const restarted = workers.at(-1);
    assert.equal(workers.length, count + 1);
    restarted.emit({ type: 'status', status: 'ready', tokenChannels: 12 });
    assert.equal(await retry, true);
});
