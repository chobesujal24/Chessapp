import Maia from '../../app/assets/engines/Maia3/maia.js';
let model, currentId;
async function predict(request, id, elo, fen, history) {
    try {
        if (currentId !== id) {
            model?.dispose(); currentId = null;
            model = new Maia({ modelId:id, provider:'wasm', setStatus:()=>{}, setProgress:()=>{}, setError:()=>{} });
            await model.initialization;
            if (!model.ready) throw new Error('Personal model could not be loaded.');
            currentId = id;
        }
        const result = await model.evaluateMaia3(fen, elo, elo, history);
        const entry = Object.entries(result.policy)[0];
        if (!entry || !Number.isFinite(entry[1])) throw new Error('Maia did not produce a legal prediction.');
        MaiaAndroid.result(request, entry[0], entry[1], '');
    } catch (e) { currentId = null; model?.dispose(); model = null; MaiaAndroid.result(request, '', 0, String(e.message || e)); }
}
let queue = Promise.resolve();
window.predict = (...args) => { queue = queue.then(() => predict(...args)); };
MaiaAndroid.ready();
