import { saveBase, hasBase } from './base-model.js';
import { workerClient, detectImport, limitTrainingDataset, validationSummary, overfittingNote } from './files.js';
import { personalityPresets, personalityTraits, loadPersonalityDataset } from './personality.js';
import { trainingRequest, preparationOptions, predictionElos } from './android-options.js';
import { exportBlob } from './android-export.js';
import { unpackWeights, readPolicy } from './weights.js';
import { savePersonalModel, saveLegacyModel, listPersonalModels, deletePersonalModel } from '../../app/assets/engines/Maia3/personal-models.js';
const $ = id => document.getElementById(id);
let baseReady = false, busy = false, prepared, savedDataset, worker, output, downloadController;
const request = workerClient(new URL('./data-worker.js', import.meta.url));
const number = id => Number($(id).value);
const elos = () => predictionElos(number('prediction-elo'), number('opponent-elo'));
function status(text, error = false) { $('status').textContent = text; $('status').classList.toggle('error', error); }
function controls() {
    const legacy = $('network').value === 'legacy';
    const personality = $('source').value === 'personality';
    document.querySelectorAll('input, select').forEach(element => { element.disabled = busy; });
    $('game-source').hidden = personality; $('personality-source').hidden = !personality; $('game-goals').hidden = personality || legacy;
    $('legacy-network').hidden = !legacy; $('legacy-weights').hidden = $('legacy-training-rating').value !== 'custom'; $('maia3-method').hidden = legacy;
    $('opening-field').hidden = $('goal').value !== 'opening'; $('shape-field').hidden = $('goal').value !== 'shape'; $('anchor-field').hidden = $('goal').value !== 'imitate';
    $('start').disabled = busy || (!legacy && !baseReady) || (!personality && !prepared);
    $('stop').disabled = !busy || !worker; $('use').disabled = busy || !output;
    $('export-model').disabled = busy || !output; $('export-report').disabled = busy || !output;
    $('export-data').disabled = busy || !prepared; $('use-base').disabled = busy || !baseReady;
    $('download-base').disabled = busy; $('cancel-download').disabled = !downloadController; $('use-legacy').disabled = busy;
    for (const id of ['select', 'disable', 'delete']) $(id).disabled = busy;
}
async function checkBase() { baseReady = await hasBase(); $('base-status').textContent = baseReady ? 'Verified base model is available locally.' : 'Import the base model to start.'; controls(); }
$('download-base').onclick = async () => {
    if (busy) return;
    busy = true; downloadController = new AbortController(); controls();
    try {
        $('base-status').textContent = 'Downloading from GitHub…';
        const response = await fetch('/maia/base-model.download', { signal:downloadController.signal });
        if (!response.ok || !response.body) throw new Error('Download failed. Check your connection or import the model manually.');
        const reader = response.body.getReader(), chunks = []; let received = 0;
        while (true) {
            const {done, value} = await reader.read(); if (done) break;
            received += value.byteLength; if (received > 45683686) { await reader.cancel(); throw new Error('Unexpected model size.'); }
            chunks.push(value); $('base-status').textContent = `Downloading: ${(received / 1048576).toFixed(1)} / 43.6 MiB`;
        }
        if (received !== 45683686) throw new Error('Incomplete model download.');
        downloadController = undefined; controls();
        $('base-status').textContent = 'Verifying and saving model…';
        await saveBase(new Blob(chunks, {type:'application/octet-stream'})); await checkBase();
    } catch(e) { $('base-status').textContent = e.name === 'AbortError' ? 'Download cancelled.' : e.message; }
    finally { downloadController = undefined; busy = false; controls(); }
};
$('cancel-download').onclick = () => downloadController?.abort();
$('base').onchange = async event => { const file = event.target.files[0]; if (!file) return; busy = true; controls(); try { $('base-status').textContent = 'Checking and saving base model…'; await saveBase(file); await checkBase(); } catch (e) { $('base-status').textContent = e.message; } finally { busy = false; controls(); } };
$('prediction-elo').value = MaiaAndroid.selfElo(); $('opponent-elo').value = MaiaAndroid.opponentElo(); $('prediction-target').value = MaiaAndroid.predictionTarget();
$('use-base').onclick = () => { try { const [self, opponent] = elos(); if (!baseReady) throw new Error('Import the base model first.'); MaiaAndroid.useModel('base', self, opponent, $('prediction-target').value); $('selected').textContent = `Original Maia 3 selected · Elo ${self} vs ${opponent}.`; status('Original neural Maia selected. Open Board or Live to see the prediction.'); } catch(e) { status(e.message, true); } };
$('use-legacy').onclick = () => { try { const [self, opponent] = elos(); MaiaAndroid.useModel(`legacy-base-${$('legacy-rating').value}`, self, opponent, $('prediction-target').value); $('selected').textContent = `Original Maia ${$('legacy-rating').value} selected.`; status('Original Maia selected.'); } catch(e) { status(e.message, true); } };
$('import-model').onchange = async event => {
    const file = event.target.files[0]; if (!file) return;
    busy = true; controls();
    try { const [self, opponent] = elos(); const legacy = /\.pb(?:\.gz)?$/i.test(file.name); if (legacy) readPolicy(await unpackWeights(await file.arrayBuffer())); const id = legacy ? await saveLegacyModel(file, self) : await savePersonalModel(file, self); MaiaAndroid.useModel(id, self, opponent, $('prediction-target').value); await refreshModels(); status('Imported and selected. The model format is checked when inference starts.'); }
    catch(e) { status(e.message, true); } finally { event.target.value = ''; busy = false; controls(); }
};
$('games').onchange = async event => {
    prepared = undefined; savedDataset = undefined; output = undefined; controls();
    const files = [...event.target.files]; if (!files.length) return;
    busy = true; controls();
    try {
        if (files.reduce((n, f) => n + f.size, 0) > 100 * 1024 * 1024) throw new Error('Choose at most 100 MiB of games or saved data.');
        $('data-status').textContent = 'Reading and checking files…';
        const inputs = []; for (const file of files) inputs.push(detectImport(await file.text(), file.name));
        const datasets = inputs.filter(x => x.kind === 'dataset');
        if (datasets.length) {
            if (inputs.length !== 1) throw new Error('Import one saved dataset by itself.');
            const result = await request({ type:'validate', dataset:datasets[0].dataset });
            if (!result.dataset.train.samples.length || !result.dataset.validation.samples.length) throw new Error('Saved data needs training and validation positions.');
            savedDataset = result.dataset; prepared = 'dataset';
            $('player').replaceChildren(new Option(savedDataset.player, savedDataset.player));
            $('data-status').textContent = `Checked saved data for ${savedDataset.player}: ${savedDataset.train.samples.length} training and ${savedDataset.validation.samples.length} validation positions.`;
        } else {
            const result = await request({ type:'parse', files:inputs.map(x => x.file) });
            if (!result.count || !result.players.length) throw new Error('No valid named standard-chess games were found.');
            $('player').replaceChildren(new Option('Choose a player', ''), ...result.players.map(name => new Option(name, name)));
            $('player').value = result.recommendedPlayer || '';
            const skipped = result.diagnostics.filter(x => x.status === 'rejected').length, duplicates = result.diagnostics.filter(x => x.status === 'duplicate').length;
            $('data-status').textContent = `${result.count} unique games; ${skipped} rejected; ${duplicates} duplicates.`;
            prepared = 'games';
        }
        status('Choose training settings and start.');
    } catch (e) { $('data-status').textContent = e.message; status(e.message, true); }
    finally { busy = false; controls(); }
};
function getPreparationOptions() {
    return preparationOptions({ limit:number('limit'), validationFraction:number('validation'), seed:number('seed'), skipFirstPlies:number('skip'), maxPerGame:number('max-per-game') });
}
async function gameDataset() {
    const limit = number('limit');
    if (prepared === 'dataset') return limitTrainingDataset(savedDataset, limit);
    if (prepared !== 'games' || !$('player').value) throw new Error('Import games and select your player.');
    const result = await request({ type:'prepare', player:$('player').value, options:getPreparationOptions() });
    if (!result.dataset.train.samples.length || !result.dataset.validation.samples.length) throw new Error('At least two distinct games with training and validation moves are needed.');
    return result.dataset;
}
function currentTrainingRequest() {
    return trainingRequest({ source:$('source').value, goal:$('goal').value, method:$('method').value, provider:$('provider').value,
        elo:number('elo'), limit:number('limit'), epochs:number('epochs'), learningRate:number('learning-rate'), batchSize:number('batch'),
        patience:number('patience'), featureSize:number('features'), anchor:number('anchor'), seed:number('seed'), useHistory:$('history').checked,
        opening:$('opening').value, squares:$('squares').value, personalityId:$('preset').value,
        personality:{ strength:number('strength'), weights:Object.fromEntries(personalityTraits.map(({id}) => [id, number(`trait-${id}`)])) } });
}
$('start').onclick = async () => {
    busy = true; output = undefined; controls(); $('metrics').textContent = '';
    try {
        const legacy = $('network').value === 'legacy';
        if (legacy && $('source').value !== 'games') throw new Error('Original Maia training requires game data.');
        const config = currentTrainingRequest();
        if (legacy) { config.goal = 'imitate'; config.options.method = 'adapter'; config.options.baseAnchor = 0; if (number('limit') > 10000) throw new Error('Original Maia supports up to 10,000 positions per run.'); }
        if (config.provider === 'webgpu' && (!navigator.gpu || !await navigator.gpu.requestAdapter())) throw new Error('WebGPU is not available on this device. Choose CPU adapter.');
        status('Preparing training and validation positions…');
        const data = config.goal === 'personality' ? limitTrainingDataset(await loadPersonalityDataset(), number('limit')) : await gameDataset();
        $('data-status').textContent = `${data.train.gameIds.length} training games · ${data.validation.gameIds.length} validation games · ${data.train.samples.length + data.validation.samples.length} positions`;
        let legacyWeights;
        if (legacy) {
            if (!crossOriginIsolated || typeof SharedArrayBuffer === 'undefined') throw new Error('Original Maia training requires cross-origin isolation and SharedArrayBuffer, unavailable in this WebView.');
            const rating = $('legacy-training-rating').value;
            if (rating === 'custom') { const file = $('legacy-weights').files[0]; if (!file || file.size > 64 * 1024 * 1024) throw new Error('Choose Lc0 weights under 64 MiB.'); legacyWeights = await file.arrayBuffer(); }
            else { const response = await fetch(new URL(`../../app/assets/lc0-nets/maia-${rating}.pb`, import.meta.url)); if (!response.ok) throw new Error('Bundled Maia weights are unavailable.'); legacyWeights = await response.arrayBuffer(); }
        }
        worker = new Worker(new URL(legacy ? './trainer-worker.js' : './maia3-trainer-worker.js', import.meta.url), {type:'module'}); controls();
        const stop = () => { worker?.terminate(); worker = null; busy = false; controls(); };
        worker.onmessageerror = () => { status('Training worker returned an unreadable message.', true); stop(); };
        worker.onerror = e => { status(e.message || 'Training worker failed.', true); stop(); };
        worker.onmessage = ({data: message}) => {
            if (message.type === 'stage') status(message.stage);
            if (message.type === 'features') { $('progress').max=message.total; $('progress').value=message.processed; }
            if (message.type === 'epoch') $('metrics').textContent = `Epoch ${message.point.epoch} · held-out loss ${(message.point.heldOutLoss ?? message.point.validationLoss).toFixed(3)} · ${config.goal === 'personality' ? 'target agreement' : 'move match'} ${(message.point.validationAccuracy*100).toFixed(1)}%`;
            if (message.type === 'error') { status(message.message, true); stop(); }
            if (message.type === 'complete') {
                if (!message.report?.exportVerified) { status('Export verification failed.', true); stop(); return; }
                output = { bytes:message.weights, report:{ ...message.report, player:data.player, datasetOptions:data.options }, elo:config.elo, legacy };
                const r = output.report, match = Number.isFinite(r.exportedMetrics?.accuracy) ? `${(100*r.exportedMetrics.accuracy).toFixed(1)}%` : 'not measured';
                $('metrics').textContent = `Held-out positions ${r.validationPositions} · ${config.goal === 'personality' ? 'target agreement' : 'move match'} ${match} · best epoch ${r.bestEpoch}. ${config.goal === 'personality' ? 'This is target agreement, not player imitation.' : validationSummary(r)} ${overfittingNote(r.history)}`;
                status(r.improved ? 'Training completed and exported model verified.' : 'No held-out improvement found; the verified export retains the best checkpoint.'); stop();
            }
        };
        worker.postMessage({ ...config, dataset:data, ...(legacy ? {weights:legacyWeights} : {}) }, legacy ? [legacyWeights] : []);
    } catch(e) { status(e.message, true); busy = false; controls(); }
};
$('stop').onclick = () => { worker?.terminate(); worker = null; busy = false; output = undefined; status('Stopped. No incomplete model was saved.'); controls(); };
$('use').onclick = async () => { if (!output) return; busy=true; controls(); try { const [self, opponent] = elos(); const file = new File([output.bytes], output.legacy ? 'personal-maia.pb.gz' : 'personal-maia3.onnx', {type:'application/octet-stream'}); const r=output.report; const summary = { method:r.method, baselineAccuracy:r.baselineAccuracy, accuracy:r.exportedMetrics?.accuracy, validationPositions:r.validationPositions, bestEpoch:r.bestEpoch }; const id = output.legacy ? await saveLegacyModel(file, output.elo, summary) : await savePersonalModel(file, output.elo, summary); MaiaAndroid.useModel(id, self, opponent, $('prediction-target').value); await refreshModels(); status('Saved and selected. Open Board or Live to see the Maia prediction.'); } catch(e) { status(e.message, true); } finally { busy=false; controls(); } };
async function doExport(blob, name, mime) { busy=true; controls(); try { status(await exportBlob(blob, name, mime) ? 'Export saved to the selected location.' : 'Export cancelled.'); } catch(e) { status(e.message, true); } finally { busy=false; controls(); } }
$('export-model').onclick = () => { if (output) doExport(new Blob([output.bytes]), output.legacy ? 'maia-personal.pb.gz' : 'maia3-personal.onnx', 'application/octet-stream'); };
$('export-report').onclick = () => { if (output) doExport(new Blob([JSON.stringify(output.report, null, 2)], {type:'application/json'}), 'maia3-report.json', 'application/json'); };
$('export-data').onclick = async () => { busy=true; controls(); try { status('Preparing data…'); const data = await gameDataset(); await doExport(new Blob([JSON.stringify(data)], {type:'application/json'}), 'maia3-training-data.json', 'application/json'); } catch(e) { status(e.message, true); } finally { busy=false; controls(); } };
$('method').onchange = () => { const full=$('method').value === 'full'; if (full) $('provider').value='webgpu'; $('learning-rate').value=full ? '0.00001' : '0.005'; $('batch').value=full ? '4' : '32'; $('patience').value=full ? '2' : '8'; controls(); };
$('source').onchange = () => { if ($('source').value === 'personality') $('network').value='maia3'; controls(); }; $('goal').onchange = controls;
$('network').onchange = () => { if ($('network').value === 'legacy') { $('source').value='games'; $('method').value='adapter'; $('goal').value='imitate'; $('provider').value='wasm'; $('learning-rate').value='0.005'; $('batch').value='32'; $('patience').value='8'; } controls(); };
$('legacy-training-rating').onchange = controls;
$('preset').replaceChildren(...personalityPresets.map(preset => new Option(preset.name, preset.id)));
$('traits').replaceChildren(...personalityTraits.map(trait => { const label=document.createElement('label'); label.textContent=trait.label; const input=document.createElement('input'); input.type='number'; input.id=`trait-${trait.id}`; input.min=trait.min; input.max=trait.max; input.step=trait.step; label.append(input); return label; }));
$('preset').onchange = () => { const preset=personalityPresets.find(item => item.id === $('preset').value); if (!preset) return; $('elo').value=preset.elo; $('strength').value=preset.strength; for (const trait of personalityTraits) $(`trait-${trait.id}`).value=preset.weights[trait.id]; };
$('preset').onchange(); $('elo').value = 1500;
async function refreshModels() {
    const models = await listPersonalModels();
    $('models').replaceChildren(new Option('Choose a model', ''), ...models.map((model, i) => new Option(`${model.name || `Model ${i + 1}`} · training Elo ${model.elo}`, model.id)));
    $('models').value = MaiaAndroid.selectedModel();
    $('selected').textContent = MaiaAndroid.selectedModel() === 'base' ? 'Original Maia 3 is selected.' : MaiaAndroid.selectedModel().startsWith('legacy-base-') ? `Original Maia ${MaiaAndroid.selectedModel().slice(12)} is selected.` : $('models').value ? 'A saved neural model is selected.' : 'Neural predictions are disabled.';
    $('models').onchange = () => { const m = models.find(x => x.id === $('models').value), r = m?.summary; $('selected').textContent = r ? `${r.method || 'Maia 3'} · ${r.validationPositions ?? 'unknown'} held-out positions · best epoch ${r.bestEpoch ?? 'unknown'}. Press Use to activate.` : 'Press Use selected model to activate it.'; };
    $('select').onclick = () => { try { const model = models.find(m => m.id === $('models').value); if (!model) throw new Error('Choose a saved model.'); const [self, opponent] = elos(); MaiaAndroid.useModel(model.id, self, opponent, $('prediction-target').value); $('selected').textContent = 'Neural model selected.'; } catch(e) { status(e.message, true); } };
}
$('disable').onclick = () => { MaiaAndroid.clearModel(); $('models').value=''; $('selected').textContent = 'Neural predictions disabled. If enabled, the separate heuristic predictor may be used.'; };
$('delete').onclick = async () => { const id = $('models').value; if (!id || !confirm('Delete the chosen model? This cannot be undone.')) return; try { await deletePersonalModel(id); if (MaiaAndroid.selectedModel() === id) MaiaAndroid.clearModel(); await refreshModels(); } catch(e) { status(e.message, true); } };
checkBase().catch(e => status(e.message, true)); refreshModels().catch(e => status(e.message, true)); controls();
