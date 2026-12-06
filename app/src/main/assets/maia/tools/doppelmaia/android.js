import { saveBase, loadBase } from './base-model.js';
import { workerClient, detectImport } from './files.js';
import { savePersonalModel, listPersonalModels, deletePersonalModel } from '../../app/assets/engines/Maia3/personal-models.js';
const $ = id => document.getElementById(id);
let baseReady = false, busy = false, dataset, prepared, worker, output;
const request = workerClient(new URL('./data-worker.js', import.meta.url));
function status(text, error = false) { $('status').textContent = text; $('status').classList.toggle('error', error); }
function controls() { $('start').disabled = busy || !baseReady || !prepared; $('stop').disabled = !busy || !worker; $('use').disabled = busy || !output; $('use-base').disabled = busy || !baseReady; }
async function checkBase() { try { await loadBase(); baseReady = true; $('base-status').textContent = 'Verified base model is available locally.'; } catch { baseReady = false; $('base-status').textContent = 'Import the base model to start.'; } controls(); }
$('base').onchange = async event => { const file = event.target.files[0]; if (!file) return; busy = true; controls(); try { $('base-status').textContent = 'Checking and saving base model…'; await saveBase(file); await checkBase(); } catch (e) { $('base-status').textContent = e.message; } finally { busy = false; controls(); } };
$('use-base').onclick = () => {
    const elo = Number($('base-elo').value);
    if (!baseReady || !Number.isInteger(elo) || elo < 600 || elo > 2600) { status('Choose an Elo from 600 to 2600.', true); return; }
    MaiaAndroid.useModel('base', elo);
    $('selected').textContent = `Original Maia 3 selected · Elo ${elo}.`;
    status('Original neural Maia selected. Open Board or Live to see the prediction.');
};
$('games').onchange = async event => {
    prepared = undefined; output = undefined; controls();
    const files = [...event.target.files]; if (!files.length) return;
    busy = true; controls();
    try {
        if (files.reduce((n, f) => n + f.size, 0) > 100 * 1024 * 1024) throw new Error('Choose at most 100 MB of games.');
        $('data-status').textContent = 'Reading and checking games…';
        const sources = [];
        for (const file of files) { const input = detectImport(await file.text(), file.name); if (input.kind !== 'games') throw new Error('Choose game files, not saved datasets.'); sources.push(input.file); }
        const result = await request({ type:'parse', files:sources });
        if (!result.count || !result.players.length) throw new Error('No valid named standard-chess games were found.');
        $('player').replaceChildren(new Option('Choose a player', ''), ...result.players.map(name => new Option(name, name)));
        $('player').value = result.recommendedPlayer || '';
        const skipped = result.diagnostics.filter(x => x.status === 'rejected').length, duplicates = result.diagnostics.filter(x => x.status === 'duplicate').length;
        $('data-status').textContent = `${result.count} unique games; ${skipped} rejected; ${duplicates} duplicates.`;
        prepared = true; status('Select the player and start training.');
    } catch (e) { $('data-status').textContent = e.message; status(e.message, true); }
    finally { busy = false; controls(); }
};
$('start').onclick = async () => {
    busy = true; output = undefined; controls(); $('metrics').textContent = '';
    try {
        const player = $('player').value, limit = Number($('limit').value), elo = Number($('elo').value), epochs = Number($('epochs').value), method = $('method').value, provider = $('provider').value;
        if (!player) throw new Error('Select your player.');
        if (!Number.isInteger(limit) || limit < 2 || limit > 10000 || !Number.isInteger(elo) || elo < 600 || elo > 2600 || !Number.isInteger(epochs) || epochs < 1 || epochs > 100) throw new Error('Check position, Elo and epoch limits.');
        if (method === 'full' && provider !== 'webgpu') throw new Error('Full Maia 3 training requires WebGPU.');
        if (provider === 'webgpu' && (!navigator.gpu || !await navigator.gpu.requestAdapter())) throw new Error('WebGPU is not available on this device. Choose CPU adapter.');
        status('Preparing game-separated training and validation positions…');
        const result = await request({ type:'prepare', player, options:{ maxPositions:limit, validationFraction:0.2, seed:42, skipFirstPlies:0, maxPerGame:200 } });
        dataset = result.dataset;
        if (!dataset.train.samples.length || !dataset.validation.samples.length) throw new Error('At least two distinct games with training and validation moves are needed.');
        $('data-status').textContent = `${dataset.train.gameIds.length} training games · ${dataset.validation.gameIds.length} validation games · ${dataset.train.samples.length + dataset.validation.samples.length} positions`;
        worker = new Worker(new URL('./maia3-trainer-worker.js', import.meta.url), {type:'module'}); controls();
        worker.onmessageerror = () => { status('Training worker returned an unreadable message.', true); worker?.terminate(); worker = null; busy = false; controls(); };
        worker.onerror = e => { status(e.message || 'Training worker failed.', true); worker?.terminate(); worker = null; busy = false; controls(); };
        worker.onmessage = ({data}) => {
            if (data.type === 'stage') status(data.stage);
            if (data.type === 'features') { $('progress').max=data.total; $('progress').value=data.processed; }
            if (data.type === 'epoch') $('metrics').textContent = `Epoch ${data.point.epoch} · held-out loss ${data.point.heldOutLoss.toFixed(3)} · move match ${(data.point.validationAccuracy*100).toFixed(1)}%`;
            if (data.type === 'error') { status(data.message, true); worker?.terminate(); worker = null; busy = false; controls(); }
            if (data.type === 'complete') { if (!data.report?.exportVerified) { status('Export verification failed.', true); worker?.terminate(); worker = null; busy = false; controls(); return; } output = {bytes:data.weights, report:data.report, elo}; const r=data.report; $('metrics').textContent = `Held-out positions ${r.validationPositions} · base move match ${(100*r.baselineAccuracy).toFixed(1)}% · exported move match ${(100*r.exportedMetrics.accuracy).toFixed(1)}% · best epoch ${r.bestEpoch}`; status(data.report.improved ? 'Training completed and exported model verified.' : 'No held-out improvement found; the verified export retains the best checkpoint.'); worker?.terminate(); worker = null; busy = false; controls(); }
        };
        worker.postMessage({type:'train', provider, elo, goal:'imitate', dataset, options:{ method, epochs, learningRate:method === 'full' ? 0.0001 : 0.005, batchSize:method === 'full' ? 4 : 32, patience:method === 'full' ? 2 : 8, baseAnchor:0.5, useHistory:method === 'full' && $('history').checked }});
    } catch(e) { status(e.message, true); busy = false; controls(); }
};
$('stop').onclick = () => { worker?.terminate(); worker = null; busy = false; output = undefined; status('Stopped. No incomplete model was saved.'); controls(); };
$('use').onclick = async () => { if (!output) return; busy=true; controls(); try { const file = new File([output.bytes], 'personal-maia3.onnx', {type:'application/octet-stream'}); const r = output.report; const id = await savePersonalModel(file, output.elo, { method:r.method, baselineAccuracy:r.baselineAccuracy, accuracy:r.exportedMetrics.accuracy, validationPositions:r.validationPositions, bestEpoch:r.bestEpoch }); MaiaAndroid.useModel(id, output.elo); await refreshModels(); status('Saved and selected. Open Board or Live to see the Maia prediction.'); output = undefined; } catch(e) { status(e.message, true); } finally { busy=false; controls(); } };
$('method').onchange = () => { if ($('method').value === 'full') $('provider').value='webgpu'; };
checkBase(); controls();

async function refreshModels() {
    const models = await listPersonalModels();
    $('models').replaceChildren(new Option('Choose a model', ''), ...models.map((model, i) => new Option(`Model ${i + 1} · Elo ${model.elo}`, model.id)));
    $('models').value = MaiaAndroid.selectedModel();
    $('selected').textContent = MaiaAndroid.selectedModel() === 'base' ? 'Original Maia 3 is selected.' : $('models').value ? 'A trained neural model is selected.' : 'Neural predictions are disabled.';
    $('models').onchange = () => { const m = models.find(x => x.id === $('models').value), r = m?.summary; $('selected').textContent = r ? `${r.method} · ${r.validationPositions} held-out positions · base ${(100*r.baselineAccuracy).toFixed(1)}% → model ${(100*r.accuracy).toFixed(1)}% move match. Press Use to activate.` : 'Press Use selected model to activate it.'; };
    $('select').onclick = () => { const model = models.find(m => m.id === $('models').value); if (model) { MaiaAndroid.useModel(model.id, model.elo); $('selected').textContent = 'Neural model selected.'; } };
}
$('disable').onclick = () => { MaiaAndroid.clearModel(); $('models').value=''; $('selected').textContent = 'Neural predictions disabled. If enabled, the separate heuristic predictor may be used.'; };
refreshModels().catch(e => status(e.message, true));

$('delete').onclick = async () => {
    const id = $('models').value;
    if (!id || !confirm('Delete the chosen trained model? This cannot be undone.')) return;
    try { await deletePersonalModel(id); if (MaiaAndroid.selectedModel() === id) MaiaAndroid.clearModel(); await refreshModels(); }
    catch(e) { status(e.message, true); }
};
