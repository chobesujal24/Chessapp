import Maia from '../../app/assets/engines/Maia3/maia.js';
import { LegacyMaia } from './legacy-inference.js';

/**
 * Prediction page kept alive for the whole app session.
 *
 * One model is loaded at a time and stays warm; predictions are serialized through
 * a small queue so a burst of position updates cannot build an unbounded backlog.
 * A failure is remembered per model id instead of being retried on every evaluation
 * tick (the old behaviour re-read a 44 MiB blob and rebuilt the ONNX session after
 * every single failure, which is why Maia looked "broken and dumb").
 */

let model = null;
let loadedId = null;
/** 'idle' | 'loading' | 'ready' | 'failed' */
let state = 'idle';
let failedId = null;
let lastError = '';
let lastFailureAt = 0;
let loadGeneration = 0;

// A permanently broken model gets one automatic retry per minute, or an immediate
// retry when the user explicitly asks for one.
const FAILURE_COOLDOWN_MS = 60_000;
// A worker that never reports back must not leave the spinner (and the caller's
// coroutine) waiting forever.
const LOAD_TIMEOUT_MS = 180_000;

function withTimeout(promise, ms, message) {
    return new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error(message)), ms);
        promise.then(
            value => { clearTimeout(timer); resolve(value); },
            error => { clearTimeout(timer); reject(error); }
        );
    });
}

const isLegacy = id => typeof id === 'string' && id.startsWith('legacy-');

let lastReported = '';
function report(status, detail = '') {
    // The same reason arriving on every tick must not spam the bridge (and, through
    // it, the snackbar). Only transitions are forwarded.
    const key = `${status}:${detail}`;
    if (key === lastReported) return;
    lastReported = key;
    try { MaiaAndroid.status(status, detail); } catch (_) { /* page can outlive the bridge */ }
}

function disposeModel() {
    try { model?.dispose(); } catch (_) { /* already gone */ }
    model = null;
    loadedId = null;
    if (state !== 'failed') state = 'idle';
}

async function load(id, force = false) {
    if (loadedId === id && (state === 'ready' || state === 'loading')) return;
    // A model that failed is not retried on every evaluation tick. The user can
    // force a retry from the trainer screen, otherwise we try once a minute.
    if (failedId === id && !force && Date.now() - lastFailureAt < FAILURE_COOLDOWN_MS) {
        throw new Error(lastError);
    }
    disposeModel();
    state = 'idle';
    const generation = ++loadGeneration;
    loadedId = id;
    state = 'loading';
    lastError = '';
    report('loading', id);
    try {
        model = isLegacy(id)
            ? new LegacyMaia(id)
            : new Maia({ modelId: id, provider: 'wasm', setStatus: () => {}, setProgress: () => {}, setError: () => {} });
        await withTimeout(model.initialization, LOAD_TIMEOUT_MS, 'Maia model load timed out.');
        if (generation !== loadGeneration) throw new DOMException('Maia load superseded', 'AbortError');
        if (!isLegacy(id) && !model.ready) throw new Error('The Maia model could not be loaded.');
        state = 'ready';
        failedId = null;
        lastError = '';
        report('ready', id);
    } catch (e) {
        disposeModel();
        if (generation === loadGeneration) {
            state = 'failed';
            failedId = id;
            lastError = String(e?.message || e);
            lastFailureAt = Date.now();
            report('failed', lastError);
        }
        throw e;
    }
}

/** Loads a model without predicting, so the first arrow is not delayed by setup. */
async function warmUp(id, force = false) {
    if (!id) return false;
    try {
        await load(id, force);
        return state === 'ready';
    } catch (e) {
        report('failed', String(e?.message || e));
        return false;
    }
}

async function predict(request, id, elo, opponentElo, fen, history) {
    try {
        await load(id);
        if (state !== 'ready' || !model) throw new Error(lastError || 'Maia is not ready.');
        const result = isLegacy(id)
            ? await model.predict(fen, history)
            : await model.evaluateMaia3(fen, elo, opponentElo, history);
        const entry = isLegacy(id) ? [result.move, result.confidence] : Object.entries(result.policy)[0];
        if (!entry || !Number.isFinite(entry[1])) throw new Error('Maia did not produce a legal prediction.');
        MaiaAndroid.result(request, entry[0], entry[1], '');
    } catch (e) {
        const message = String(e?.message || e);
        // A failed load is reported once by load(); failures while predicting also
        // invalidate nothing, so the warm model is reused for the next position.
        if (state !== 'failed') report('failed', message);
        MaiaAndroid.result(request, '', 0, message);
    }
}

// Dropped requests never enter the expensive ONNX worker. A running inference
// cannot be interrupted, but cancellation does not build an unbounded queue.
const queue = [];
let running = false;
async function drain() {
    if (running) return;
    running = true;
    try {
        while (queue.length) {
            while (queue.length && queue[0].cancelled) queue.shift();
            const item = queue.shift();
            if (item) await predict(...item.args);
        }
    } finally {
        running = false;
    }
}

window.predict = (...args) => {
    const item = { args, cancelled: false };
    queue.push(item);
    // Keep only the newest three pending positions; older ones are stale anyway.
    while (queue.filter(entry => !entry.cancelled).length > 3) {
        const stale = queue.find(entry => !entry.cancelled);
        if (!stale) break;
        stale.cancelled = true;
    }
    drain();
};
window.cancelPrediction = id => {
    const entry = queue.find(item => item.args[0] === id);
    if (entry) entry.cancelled = true;
};
window.warmUp = (id, force) => warmUp(id, force);
window.retryModel = id => warmUp(id, true);
window.unloadModel = () => {
    disposeModel();
    state = 'idle';
    failedId = null;
    lastError = '';
    report('idle', '');
};
window.maiaState = () => ({ state, id: loadedId, error: lastError });

MaiaAndroid.ready();
