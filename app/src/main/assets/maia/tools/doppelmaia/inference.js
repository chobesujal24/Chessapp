import Maia from '../../app/assets/engines/Maia3/maia.js';
import { LegacyMaia } from './legacy-inference.js';

/**
 * Prediction page kept alive for the whole app session.
 *
 * One model is loaded at a time and stays warm; predictions are serialized through
 * a small queue so a burst of position updates cannot build an unbounded backlog.
 * A failure is remembered per model id instead of being retried on every evaluation
 * tick (the old behaviour re-read a 44 MiB blob and rebuilt the ONNX session after
 * every single failure).
 */

let model = null;
let loadedId = null;
let loadPromise = null;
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
// Recognised by NeuralMaia.kt so evicted queue entries unblock their waiter
// without surfacing a false "Maia unavailable" banner.
const SUPERSEDED_ERROR = 'Prediction superseded.';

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
const isModelAlive = instance => Boolean(instance && instance.ready && instance.worker);
const isAbortError = err => err?.name === 'AbortError';

let lastReported = '';
function report(status, detail = '') {
    // Only transitions are forwarded so repeated identical states never spam the bridge.
    const key = `${status}:${detail}`;
    if (key === lastReported) return;
    lastReported = key;
    try { MaiaAndroid.status(status, detail); } catch (_) { /* page can outlive the bridge */ }
}

function sendResult(request, move, confidence, error, moves = null, value = null) {
    try {
        if (typeof MaiaAndroid?.resultDetail === 'function') {
            MaiaAndroid.resultDetail(request, JSON.stringify({
                move: move || '',
                confidence: Number.isFinite(confidence) ? confidence : 0,
                error: error || '',
                moves: Array.isArray(moves) ? moves : [],
                value: Number.isFinite(value) ? value : null
            }));
            return;
        }
        MaiaAndroid.result(request, move, confidence, error);
    } catch (_) { /* page can outlive the bridge */ }
}

function disposeInstance(instance) {
    try { instance?.dispose(); } catch (_) { /* already gone */ }
}

function markWorkerFailed(id, message) {
    const previous = model;
    model = null;
    loadedId = null;
    state = 'failed';
    failedId = id;
    lastError = message || 'Maia worker stopped.';
    lastFailureAt = Date.now();
    disposeInstance(previous);
    report('failed', lastError);
}

async function load(id, force = false) {
    if (!force && loadedId === id && state === 'ready' && isModelAlive(model)) {
        report('ready', id);
        return;
    }
    if (!force && loadedId === id && state === 'loading' && loadPromise) {
        await loadPromise;
        return;
    }
    // A model that failed is not retried on every evaluation tick. The user can
    // force a retry, otherwise we try once a minute.
    if (failedId === id && !force && Date.now() - lastFailureAt < FAILURE_COOLDOWN_MS) {
        throw new Error(lastError);
    }

    // Bump generation BEFORE disposing the previous instance so an aborted
    // in-flight load sees it was superseded and cannot tear down the new worker.
    const generation = ++loadGeneration;
    const previous = model;
    model = null;
    loadedId = id;
    state = 'loading';
    lastError = '';
    disposeInstance(previous);
    report('loading', id);

    let instance = null;
    let workerError = '';
    const activeLoad = (async () => {
        try {
            instance = isLegacy(id)
                ? new LegacyMaia(id)
                : new Maia({
                    modelId: id,
                    provider: 'wasm',
                    setStatus: next => {
                        if (next === 'error' && generation === loadGeneration && instance === model && state === 'ready') {
                            markWorkerFailed(id, workerError || 'Maia worker crashed.');
                        }
                    },
                    setProgress: () => {},
                    setError: msg => { workerError = String(msg || ''); }
                });
            model = instance;
            await withTimeout(instance.initialization, LOAD_TIMEOUT_MS, 'Maia model load timed out.');
            if (generation !== loadGeneration) throw new DOMException('Maia load superseded', 'AbortError');
            if (!isModelAlive(instance)) throw new Error('The Maia model could not be loaded.');
            state = 'ready';
            failedId = null;
            lastError = '';
            report('ready', id);
        } catch (e) {
            // Only dispose our own instance; a newer load owns the global `model`.
            disposeInstance(instance);
            if (generation === loadGeneration) {
                model = null;
                loadedId = null;
                state = 'failed';
                failedId = id;
                lastError = String(e?.message || e);
                lastFailureAt = Date.now();
                report('failed', lastError);
            }
            throw e;
        } finally {
            if (generation === loadGeneration && loadPromise === activeLoad) {
                loadPromise = null;
            }
        }
    })();
    activeLoad.catch(() => {});
    loadPromise = activeLoad;
    await activeLoad;
}

/** Loads a model without predicting, so the first arrow is not delayed by setup. */
async function warmUp(id, force = false) {
    if (!id) return false;
    try {
        await load(id, force);
        return loadedId === id && state === 'ready' && isModelAlive(model);
    } catch (e) {
        if (!isAbortError(e) && state !== 'failed') report('failed', String(e?.message || e));
        return false;
    }
}

// Fusion requires a genuine policy. Its recovery budget survives position changes
// so a broken model cannot spin forever. Explicit retry/unload starts a new budget.
let fusionRecoveryId = null;
let fusionFailures = 0;
let fusionRecoveryError = null;
async function fusionInference(item, id, elo, opponentElo, fen, history) {
    if (fusionRecoveryId !== id) {
        fusionRecoveryId = id;
        fusionFailures = 0;
        fusionRecoveryError = null;
    }
    if (fusionFailures >= 3) throw fusionRecoveryError || new Error('Maia recovery budget exhausted');
    let lastError;
    for (let attempt = 0; attempt < 3; attempt++) {
        if (item.cancelled) return null;
        let active = null;
        try {
            await withTimeout(load(id, attempt > 0), 45_000, 'Maia 3 loading timed out');
            if (item.cancelled) return null;
            active = model;
            if (loadedId !== id || state !== 'ready' || !isModelAlive(active)) throw new Error('Maia is not ready.');
            item.inferenceStarted = true;
            item.instance = active;
            const result = await withTimeout(active.evaluateMaia3(fen, elo, opponentElo, history),
                10_000, 'Maia 3 inference timed out');
            const values = Object.values(result?.policy || {});
            if (!values.length || values.some(p => !Number.isFinite(p) || p < 0) ||
                values.reduce((sum, p) => sum + p, 0) <= 0) throw new Error('Maia returned an invalid move policy');
            return result;
        } catch (error) {
            if (item.cancelled) return null;
            if (isAbortError(error)) throw error;
            lastError = error;
            fusionRecoveryError = error;
            fusionFailures++;
            // Do not tear down a newer model selected while this request was running.
            if ((active && model === active) || (!active && loadedId === id && state === 'loading')) {
                ++loadGeneration;
                const stale = model;
                model = null;
                loadedId = null;
                loadPromise = null;
                state = 'idle';
                disposeInstance(stale);
            }
            item.inferenceStarted = false;
            if (fusionFailures >= 3) break;
            if (attempt < 2) await new Promise(resolve => setTimeout(resolve, 250 * (attempt + 1)));
        }
    }
    throw lastError || new Error('Maia recovery exhausted');
}

async function predict(item, request, id, elo, opponentElo, fen, history, fusion = false) {
    let active = null;
    try {
        let result;
        if (fusion && !isLegacy(id)) {
            result = await fusionInference(item, id, elo, opponentElo, fen, history);
            if (!result || item.cancelled) return;
        } else {
            await load(id);
            if (item.cancelled) return;
            active = model;
            if (loadedId !== id || state !== 'ready' || !isModelAlive(active)) {
                throw new Error(lastError || 'Maia is not ready.');
            }
            item.inferenceStarted = true;
            item.instance = active;
            result = isLegacy(id)
                ? await active.predict(fen, history)
                : await active.evaluateMaia3(fen, elo, opponentElo, history);
        }
        if (item.cancelled) return;
        const policyEntries = isLegacy(id) ? null : Object.entries(result.policy);
        if (policyEntries && policyEntries.length === 0) {
            // Terminal position (checkmate/stalemate) — keep model status healthy.
            sendResult(request, '', 0, 'Maia did not produce a legal prediction.');
            return;
        }
        const entry = isLegacy(id) ? [result.move, result.confidence] : policyEntries[0];
        if (!entry || !Number.isFinite(entry[1])) throw new Error('Maia did not produce a legal prediction.');
        const topMoves = isLegacy(id)
            ? (Array.isArray(result.moves) && result.moves.length
                ? result.moves.slice(0, 256)
                    .filter(item => item && typeof item.move === 'string' && Number.isFinite(item.confidence))
                    .map(item => ({ move: item.move, confidence: Math.min(1, Math.max(0, item.confidence)) }))
                : [{ move: entry[0], confidence: Math.min(1, Math.max(0, entry[1])) }])
            : policyEntries.slice(0, 256)
                .filter(([, prob]) => Number.isFinite(prob))
                .map(([move, prob]) => ({ move, confidence: Math.min(1, Math.max(0, prob)) }));
        const winProbWhite = typeof result.value === 'number' && Number.isFinite(result.value)
            ? Math.min(1, Math.max(0, result.value))
            : null;
        report('ready', id);
        sendResult(request, entry[0], entry[1], '', topMoves, winProbWhite);
    } catch (e) {
        if (item.cancelled) return;
        if (isAbortError(e)) {
            sendResult(request, '', 0, SUPERSEDED_ERROR);
            return;
        }
        const message = String(e?.message || e);
        if (active && active === model && !isModelAlive(active) && state === 'ready') {
            markWorkerFailed(id, message);
        } else if (state !== 'failed' && message !== 'No legal move is available.') {
            report('failed', message);
        }
        sendResult(request, '', 0, message);
    }
}

// Running inference is interrupted by terminating its worker on explicit cancellation.
// A replacement worker is loaded on demand, without treating cancellation as failure.
const queue = [];
let running = false;
let activeItem = null;
async function drain() {
    if (running) return;
    running = true;
    try {
        while (queue.length) {
            while (queue.length && queue[0].cancelled) queue.shift();
            const item = queue.shift();
            if (item) {
                activeItem = item;
                try { await predict(item, ...item.args); }
                finally { if (activeItem === item) activeItem = null; }
            }
        }
    } finally {
        running = false;
    }
}

window.predict = (...args) => {
    const item = { args, cancelled: false };
    queue.push(item);
    // Keep only the newest three pending positions; resolve evicted requests so
    // Kotlin waiters never stall until the 120+ s timeout.
    while (queue.filter(entry => !entry.cancelled).length > 3) {
        const stale = queue.find(entry => !entry.cancelled);
        if (!stale) break;
        stale.cancelled = true;
        sendResult(stale.args[0], '', 0, SUPERSEDED_ERROR);
    }
    drain();
};
window.cancelPrediction = id => {
    const entry = queue.find(item => item.args[0] === id);
    if (entry) entry.cancelled = true;
    if (activeItem?.args[0] === id && !activeItem.cancelled) {
        activeItem.cancelled = true;
        if (activeItem.inferenceStarted && model === activeItem.instance) {
            ++loadGeneration;
            const previous = model;
            model = null;
            loadedId = null;
            loadPromise = null;
            state = 'idle';
            failedId = null;
            lastError = '';
            disposeInstance(previous);
            report('idle', '');
        }
    }
};
function resetFusionRecovery() {
    fusionRecoveryId = null;
    fusionFailures = 0;
    fusionRecoveryError = null;
}
window.warmUp = (id, force) => {
    if (force) resetFusionRecovery();
    return warmUp(id, force);
};
window.retryModel = id => {
    resetFusionRecovery();
    return warmUp(id, true);
};
window.unloadModel = () => {
    resetFusionRecovery();
    // Bump generation first so any in-flight load treats termination as an abort,
    // not as a model failure with a 60 s cooldown.
    loadGeneration++;
    loadPromise = null;
    while (queue.length) {
        const stale = queue.shift();
        if (!stale.cancelled) {
            stale.cancelled = true;
            sendResult(stale.args[0], '', 0, SUPERSEDED_ERROR);
        }
    }
    const previous = model;
    model = null;
    loadedId = null;
    state = 'idle';
    failedId = null;
    lastError = '';
    disposeInstance(previous);
    report('idle', '');
};
window.maiaState = () => ({ state, id: loadedId, error: lastError });

MaiaAndroid.ready();
