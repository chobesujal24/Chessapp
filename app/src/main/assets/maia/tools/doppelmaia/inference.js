import Maia from '../../app/assets/engines/Maia3/maia.js';
import { LegacyMaia } from './legacy-inference.js';
let model, currentId;
async function predict(request, id, elo, opponentElo, fen, history) {
    try {
        if (currentId !== id) {
            model?.dispose(); currentId = null;
            model = id.startsWith('legacy-') ? new LegacyMaia(id) : new Maia({ modelId:id, provider:'wasm', setStatus:()=>{}, setProgress:()=>{}, setError:()=>{} });
            await model.initialization;
            if (!id.startsWith('legacy-') && !model.ready) throw new Error('Personal model could not be loaded.');
            currentId = id;
        }
        const result = id.startsWith('legacy-') ? await model.predict(fen, history) : await model.evaluateMaia3(fen, elo, opponentElo, history);
        const entry = id.startsWith('legacy-') ? [result.move, result.confidence] : Object.entries(result.policy)[0];
        if (!entry || !Number.isFinite(entry[1])) throw new Error('Maia did not produce a legal prediction.');
        MaiaAndroid.result(request, entry[0], entry[1], '');
    } catch (e) { currentId = null; model?.dispose(); model = null; MaiaAndroid.result(request, '', 0, String(e.message || e)); }
}
// Dropped requests never enter the expensive ONNX worker. A running inference
// cannot be interrupted, but cancellation does not build an unbounded queue.
const queue = [];
let running = false;
async function drain() {
    if (running) return;
    running = true;
    try { while (queue.length) await predict(...queue.shift()); }
    finally { running = false; }
}
window.predict = (...args) => { queue.push(args); drain(); };
window.cancelPrediction = id => { const index = queue.findIndex(args => args[0] === id); if (index >= 0) queue.splice(index, 1); };
MaiaAndroid.ready();
