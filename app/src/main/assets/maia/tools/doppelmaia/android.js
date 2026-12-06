import { saveBase, hasBase } from './base-model.js';
import { workerClient, detectImport, limitTrainingDataset, validationSummary, resultComparisons, overfittingNote } from './files.js';
import { personalityPresets, personalityTraits, loadPersonalityDataset } from './personality.js';
import { trainingRequest, preparationOptions, predictionElos } from './android-options.js';
import { exportBlob } from './android-export.js';
import { unpackWeights, readPolicy } from './weights.js';
import { collectGames, gameFetchOptions } from './game-fetch.js';
import { ratingSummary, filterDatasetElo } from './elo-filter.js';
import { saveDataset, loadDataset, clearDataset } from './saved-data.js';
import { drawChart } from './charts.js';
import { trainingBoard } from './training-board.js';
import { savePersonalModel, saveLegacyModel, listPersonalModels, deletePersonalModel } from '../../app/assets/engines/Maia3/personal-models.js';
const $ = id => document.getElementById(id);
let baseReady = false, busy = false, preparing = false, prepared, savedDataset, baselineDataset, filteredDataset, worker, output, downloadController, fetchController;
let previewVersion = 0, previewTimer, points = [], updates = 0, collectedPgn, trainingActive = false, trainingRun = 0, elapsedTimer, lastBoardUpdate = 0;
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
    $('start').disabled = busy || preparing || (!legacy && !baseReady) || (!personality && !filteredDataset);
    $('stop').disabled = !trainingActive; $('reset-settings').disabled = busy || preparing; $('use').disabled = busy || !output;
    $('export-model').disabled = busy || !output; $('export-report').disabled = busy || !output;
    $('export-data').disabled = busy || preparing || !filteredDataset; $('save-data').disabled = busy || preparing || !baselineDataset; $('restore-data').disabled = busy || preparing; $('clear-data').disabled = busy || preparing; $('use-base').disabled = busy || !baseReady;
    $('fetch-games').disabled = busy || preparing; $('cancel-fetch').disabled = !fetchController; $('export-fetched').disabled = busy || !collectedPgn;
    $('filter-elo').disabled = busy || !baselineDataset || !ratingSummary(baselineDataset).rated || !$('filter-enabled').checked;
    $('filter-range').disabled = $('filter-elo').disabled; $('filter-enabled').disabled = busy || !baselineDataset || !ratingSummary(baselineDataset).rated;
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
function progress(data) {
    $('data-progress').hidden = false; $('data-progress').max = Math.max(1, data.total); $('data-progress').value = data.current;
}
function resetData() {
    clearTimeout(previewTimer); previewVersion++; preparing = false;
    prepared = undefined; savedDataset = baselineDataset = filteredDataset = undefined; output = undefined;
    $('dataset-stats').hidden = true; $('rating-filter').hidden = true; $('data-progress').hidden = true;
}
async function importInputs(inputs, preferredPlayer) {
    const datasets = inputs.filter(x => x.kind === 'dataset');
    if (datasets.length) {
        if (inputs.length !== 1) throw new Error('Import one saved dataset by itself.');
        const result = await request({type:'validate', dataset:datasets[0].dataset}, progress);
        if (!result.dataset.train.samples.length || !result.dataset.validation.samples.length) throw new Error('Saved data needs training and validation positions.');
        savedDataset = result.dataset; prepared = 'dataset';
        $('player').replaceChildren(new Option(savedDataset.player, savedDataset.player));
        $('data-status').textContent = `Checked saved positions for ${savedDataset.player}. Split and skip settings are preserved from the export.`;
    } else {
        const result = await request({type:'parse', files:inputs.map(x => x.file)}, progress);
        if (!result.count || !result.players.length) throw new Error('No valid named standard-chess games were found.');
        $('player').replaceChildren(new Option('Choose a player', ''), ...result.players.map(name => new Option(name, name)));
        const selected = result.players.find(name => name.toLowerCase() === (preferredPlayer || '').toLowerCase());
        $('player').value = selected || result.recommendedPlayer || '';
        const skipped = result.diagnostics.filter(x => x.status === 'rejected').length, duplicates = result.diagnostics.filter(x => x.status === 'duplicate').length;
        $('data-status').textContent = `${result.count.toLocaleString()} unique games · ${skipped} rejected · ${duplicates} duplicates.`;
        prepared = 'games';
    }
    $('data-progress').hidden = true;
}
$('games').onchange = async event => {
    const files = [...event.target.files]; if (!files.length) return;
    resetData(); busy = true; controls();
    try {
        if (files.reduce((n,f) => n + f.size,0) > 100 * 1024 * 1024) throw new Error('Choose at most 100 MiB of files.');
        $('data-status').textContent = 'Reading and checking games…';
        const inputs = []; for (const file of files) inputs.push(detectImport(await file.text(),file.name));
        await importInputs(inputs); status('Games checked. Preparing training and validation sets…');
    } catch(e) { $('data-status').textContent=e.message; status(e.message,true); }
    finally { event.target.value=''; busy=false; controls(); if(prepared) schedulePreview(true); }
};
$('fetch-games').onclick = async () => {
    if (busy || preparing) return;
    let options;
    try { options=gameFetchOptions({site:$('fetch-site').value, username:$('fetch-user').value.trim(), category:$('fetch-category').value, max:number('fetch-max'), since:$('fetch-since').value, until:$('fetch-until').value}); }
    catch(e) { $('fetch-status').textContent=e.message; return; }
    busy=true; fetchController=new AbortController(); controls();
    try {
        const username=options.username;
        $('fetch-status').textContent='Contacting the selected public game service…';
        const result = await collectGames({ ...options, since:$('fetch-since').value, until:$('fetch-until').value }, {
            signal:fetchController.signal, onProgress: p => { $('fetch-status').textContent = `${p.count} collected · ${p.skipped} skipped` + (p.archive ? ` · archive ${p.archive}/${p.archives}` : ''); }
        });
        resetData(); collectedPgn=result.text; fetchController=undefined; controls();
        $('fetch-status').textContent = `${result.count} games collected · ${result.skipped} skipped.${result.partial ? ` Partial collection: ${result.warning}` : ''} Checking moves…`;
        await importInputs([detectImport(result.text,'collected.pgn')], username);
        status(result.partial ? 'Partial collection loaded. Check the data before training.' : 'Games collected. Preparing training and validation sets…');
    } catch(e) { $('fetch-status').textContent=e.name === 'AbortError' ? 'Collection stopped.' : e.message; status($('fetch-status').textContent,true); }
    finally { fetchController=undefined; busy=false; controls(); if(prepared && !filteredDataset) schedulePreview(true); }
};
$('cancel-fetch').onclick = () => fetchController?.abort();
$('export-fetched').onclick = () => { if(collectedPgn) doExport(new Blob([collectedPgn],{type:'application/x-chess-pgn'}),'collected-games.pgn','application/octet-stream'); };
function getPreparationOptions() {
    return preparationOptions({ limit:number('limit'), validationFraction:number('validation'), seed:number('seed'), skipFirstPlies:number('skip'), maxPerGame:number('max-per-game') });
}
function showDataset(data) {
    const games = split => new Set(split.samples.map(sample => sample.gameId)).size;
    $('dataset-stats').hidden = false;
    $('train-games').textContent=games(data.train).toLocaleString(); $('train-positions').textContent=data.train.samples.length.toLocaleString();
    $('validation-games').textContent=games(data.validation).toLocaleString(); $('validation-positions').textContent=data.validation.samples.length.toLocaleString();
}
function applyFilter() {
    filteredDataset = undefined;
    if (!baselineDataset) { controls(); return; }
    const summary = ratingSummary(baselineDataset);
    $('rating-filter').hidden = !summary.rated;
    try {
        filteredDataset = summary.rated && $('filter-enabled').checked
            ? filterDatasetElo(baselineDataset,number('filter-elo'),number('filter-range')) : baselineDataset;
        showDataset(filteredDataset);
        const count = filteredDataset.train.samples.length + filteredDataset.validation.samples.length;
        $('rating-status').textContent = `${summary.minimum}–${summary.maximum} Elo in imported games · ${count.toLocaleString()} selected positions` + (summary.missing && $('filter-enabled').checked ? ` · ${summary.missing} unrated games excluded` : '');
        if(!busy) status('Training data is ready. Choose settings and start.');
    } catch(e) { $('dataset-stats').hidden=true; $('rating-status').textContent=e.message; if(!busy) status(e.message,true); }
    controls();
}
function schedulePreview(resetRating = false) {
    if (!prepared) return;
    const version=++previewVersion; clearTimeout(previewTimer); preparing=true; filteredDataset=undefined; controls();
    previewTimer=setTimeout(async () => {
        try {
            $('data-progress').hidden=false;
            const data = prepared === 'dataset' ? limitTrainingDataset(savedDataset,number('limit')) : (await request({type:'prepare', player:$('player').value, options:getPreparationOptions()}, progress)).dataset;
            if (version !== previewVersion) return;
            if (!data.train.samples.length || !data.validation.samples.length) throw new Error('At least two distinct games with training and validation moves are needed.');
            baselineDataset=data;
            if (resetRating && Number.isFinite(data.playerElo)) {
                $('filter-elo').value=data.playerElo;
                $('elo').value=Math.max(600,Math.min(2600,data.playerElo));
            }
            applyFilter();
        } catch(e) { if(version===previewVersion) { baselineDataset=filteredDataset=undefined; $('dataset-stats').hidden=true; $('rating-status').textContent=e.message; status(e.message,true); } }
        finally { if(version===previewVersion) { preparing=false; $('data-progress').hidden=true; controls(); } }
    }, 250);
}
for (const id of ['player','validation','skip','max-per-game','seed','limit']) $(id).addEventListener('change', () => schedulePreview(id === 'player'));
for (const id of ['filter-enabled','filter-elo','filter-range']) $(id).addEventListener('input', applyFilter);
$('save-data').onclick = async () => { try { await saveDataset(baselineDataset); status('Prepared positions saved locally on this device.'); } catch(e) { status(`Could not save data: ${e.message}`,true); } };
$('restore-data').onclick = async () => {
    busy=true; controls();
    try {
        const data=await loadDataset(); if(!data) throw new Error('No saved training positions found.');
        resetData(); await importInputs([{kind:'dataset',dataset:data}]); status('Saved training positions restored.');
    } catch(e) { status(e.message,true); }
    finally { busy=false; controls(); if(prepared) schedulePreview(true); }
};
$('clear-data').onclick = async () => { if(!confirm('Delete saved training positions from this device? This does not delete saved models.')) return; try { await clearDataset(); status('Saved training positions deleted.'); } catch(e) { status(e.message,true); } };
async function gameDataset() {
    if (!filteredDataset) throw new Error('Prepare games with training and validation positions first.');
    return filteredDataset;
}
function currentTrainingRequest() {
    return trainingRequest({ source:$('source').value, goal:$('goal').value, method:$('method').value, provider:$('provider').value,
        elo:number('elo'), limit:number('limit'), epochs:number('epochs'), learningRate:number('learning-rate'), batchSize:number('batch'),
        patience:number('patience'), featureSize:number('features'), anchor:number('anchor'), seed:number('seed'), useHistory:$('history').checked,
        opening:$('opening').value, squares:$('squares').value, personalityId:$('preset').value,
        personality:{ strength:number('strength'), weights:Object.fromEntries(personalityTraits.map(({id}) => [id, number(`trait-${id}`)])) } });
}
function drawCharts() { drawChart($('loss-chart'), points, 'trainLoss', 'heldOutLoss'); drawChart($('accuracy-chart'), points, 'trainAccuracy', 'validationAccuracy', true); }
function showTrainingBoard(fen, move) {
    if(Date.now() - lastBoardUpdate < 200) return;
    const cells=trainingBoard(fen,move); if(!cells) return;
    lastBoardUpdate=Date.now(); const board=$('training-board'); board.hidden=false;
    board.replaceChildren(...cells.map(cell=>{const tile=document.createElement('span'); tile.textContent=cell.piece; tile.className=(cell.dark?'dark ':'')+(cell.highlight?'mark':''); return tile;}));
}
drawCharts();
$('start').onclick = async () => {
    const run = ++trainingRun; trainingActive=true; busy = true; output = undefined; points=[]; updates=0; const started=Date.now(); clearInterval(elapsedTimer); elapsedTimer=setInterval(() => { $('elapsed').textContent=`Elapsed ${Math.floor((Date.now()-started)/1000)} seconds`; }, 1000); controls(); $('metrics').textContent = ''; $('comparisons').replaceChildren(); $('training-log').textContent=''; $('encoded').textContent='—'; $('examples').textContent='—'; $('updates').textContent='0'; $('epoch').textContent='0'; $('best-epoch').textContent='—'; $('current-position').textContent=''; $('training-board').hidden=true; lastBoardUpdate=0; drawCharts();
    try {
        const legacy = $('network').value === 'legacy';
        if (legacy && $('source').value !== 'games') throw new Error('Original Maia training requires game data.');
        const config = currentTrainingRequest();
        if (legacy) { config.goal = 'imitate'; config.options.method = 'adapter'; config.options.baseAnchor = 0; if (number('limit') > 10000) throw new Error('Original Maia supports up to 10,000 positions per run.'); }
        if (config.provider === 'webgpu' && (!navigator.gpu || !await navigator.gpu.requestAdapter())) throw new Error('WebGPU is not available on this device. Choose CPU adapter.');
        if (run !== trainingRun) return;
        status('Preparing training and validation positions…');
        const data = config.goal === 'personality' ? limitTrainingDataset(await loadPersonalityDataset(), number('limit')) : await gameDataset();
        if (run !== trainingRun) return;
        $('data-status').textContent = `${data.train.gameIds.length} training games · ${data.validation.gameIds.length} validation games · ${data.train.samples.length + data.validation.samples.length} positions`;
        let legacyWeights;
        if (legacy) {
            if (!crossOriginIsolated || typeof SharedArrayBuffer === 'undefined') throw new Error('Original Maia training requires cross-origin isolation and SharedArrayBuffer, unavailable in this WebView.');
            const rating = $('legacy-training-rating').value;
            if (rating === 'custom') { const file = $('legacy-weights').files[0]; if (!file || file.size > 64 * 1024 * 1024) throw new Error('Choose Lc0 weights under 64 MiB.'); legacyWeights = await file.arrayBuffer(); }
            else { const response = await fetch(new URL(`../../app/assets/lc0-nets/maia-${rating}.pb`, import.meta.url)); if (!response.ok) throw new Error('Bundled Maia weights are unavailable.'); legacyWeights = await response.arrayBuffer(); }
        }
        if (run !== trainingRun) return;
        worker = new Worker(new URL(legacy ? './trainer-worker.js' : './maia3-trainer-worker.js', import.meta.url), {type:'module'}); controls();
        const stop = () => { worker?.terminate(); worker = null; trainingActive=false; clearInterval(elapsedTimer); busy = false; controls(); };
        worker.onmessageerror = () => { status('Training worker returned an unreadable message.', true); stop(); };
        worker.onerror = e => { status(e.message || 'Training worker failed.', true); stop(); };
        worker.onmessage = ({data: message}) => {
            if (message.type === 'stage') status(message.stage);
            if (message.type === 'features') { showTrainingBoard(message.fen,message.move); $('progress').max=message.total; $('progress').value=message.processed; $('encoded').textContent=`${message.processed} / ${message.total}`; $('current-position').textContent=message.move ? `Encoding position ${message.processed} · played move ${message.move}` : ''; }
            if (message.type === 'batch') { showTrainingBoard(message.fen,message.move); status(`Training epoch ${message.epoch}…`); updates++; $('progress').max=message.total; $('progress').value=message.processed; $('examples').textContent=`${message.processed} / ${message.total}`; $('updates').textContent=updates; $('epoch').textContent=message.epoch; $('current-position').textContent=message.move ? `Latest move ${message.move}` + (Number.isFinite(message.probability) ? ` · probability ${(message.probability*100).toFixed(1)}%` : '') : ''; }
            if (message.type === 'evaluation') status(`Measuring ${message.epoch ? `epoch ${message.epoch}` : 'the original model baseline'}…`);
            if (message.type === 'log') { $('training-log').textContent += message.line + '\n'; }
            if (message.type === 'epoch') { points.push({...message.point, heldOutLoss:message.point.heldOutLoss ?? message.point.validationLoss}); drawCharts(); $('epoch').textContent=message.point.epoch; const measured=points.filter(p=>Number.isFinite(p.validationLoss)); if(measured.length) $('best-epoch').textContent=measured.reduce((best,p)=>p.validationLoss<best.validationLoss-0.00001 ? p : best).epoch; $('metrics').textContent = `Epoch ${message.point.epoch} · held-out loss ${(message.point.heldOutLoss ?? message.point.validationLoss).toFixed(3)} · ${config.goal === 'personality' ? 'target agreement' : 'move match'} ${(message.point.validationAccuracy*100).toFixed(1)}%`; }
            if (message.type === 'error') { status(message.message, true); stop(); }
            if (message.type === 'complete') {
                if (!message.report?.exportVerified) { status('Export verification failed.', true); stop(); return; }
                output = { bytes:message.weights, report:{ ...message.report, player:data.player, datasetOptions:data.options }, elo:config.elo, legacy };
                const r = output.report, match = Number.isFinite(r.exportedMetrics?.accuracy) ? `${(100*r.exportedMetrics.accuracy).toFixed(1)}%` : 'not measured';
                $('metrics').textContent = `Held-out positions ${r.validationPositions} · ${config.goal === 'personality' ? 'target agreement' : 'move match'} ${match} · best epoch ${r.bestEpoch}. ${config.goal === 'personality' ? 'This is target agreement, not player imitation.' : validationSummary(r)} ${overfittingNote(r.history)}`;
                $('comparisons').replaceChildren(...(config.goal === 'personality' ? [] : resultComparisons(r)).map(item => { const line=document.createElement('p'); const pct=value => value === null ? 'not measured' : `${(100*value).toFixed(1)}%`; line.textContent=`${item.label}: original ${pct(item.original)} → trained ${pct(item.trained)}`; return line; }));
                status(r.improved ? 'Training completed and exported model verified.' : 'No held-out improvement found; the verified export retains the best checkpoint.'); stop();
            }
        };
        worker.postMessage({ ...config, dataset:data, ...(legacy ? {weights:legacyWeights} : {}) }, legacy ? [legacyWeights] : []);
    } catch(e) { if(run === trainingRun) { status(e.message, true); trainingActive=false; clearInterval(elapsedTimer); busy = false; controls(); } }
};
$('stop').onclick = () => { trainingRun++; trainingActive=false; clearInterval(elapsedTimer); worker?.terminate(); worker = null; busy = false; output = undefined; status('Stopped. No incomplete model was saved.'); controls(); };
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
// Only settings are remembered automatically. Games and usernames are not.
const settingIds = ['source','network','method','provider','goal','elo','limit','epochs','learning-rate','batch','patience','features','anchor','skip','validation','max-per-game','seed','history','preset','strength','opening','squares', ...personalityTraits.map(t => `trait-${t.id}`)];
function rememberSettings() {
    try { localStorage.setItem('maia-training-settings-v1', JSON.stringify(Object.fromEntries(settingIds.map(id => [id, $(id).type === 'checkbox' ? $(id).checked : $(id).value])))); } catch (_) { /* Storage can be disabled or full. */ }
}
function restoreSettings() {
    try {
        const data=JSON.parse(localStorage.getItem('maia-training-settings-v1') || '{}');
        for(const id of settingIds) {
            const el=$(id), value=data[id], old=el.value;
            if(el.type === 'checkbox') { if(typeof value === 'boolean') el.checked=value; }
            else if(typeof value === 'string' && value.length <= 2000) { el.value=value; if(!el.checkValidity() || el.tagName === 'SELECT' && el.selectedIndex < 0) el.value=old; }
        }
    } catch (_) { /* Ignore malformed settings. */ }
}
restoreSettings();
for(const id of settingIds) $(id).addEventListener('change', rememberSettings);
$('reset-settings').onclick = () => {
    if(!confirm('Reset training settings? Saved games and models will not be deleted.')) return;
    for(const id of settingIds) { const el=$(id); if(el.type==='checkbox') el.checked=el.defaultChecked; else if(el.tagName==='SELECT') el.selectedIndex=Math.max(0,[...el.options].findIndex(o=>o.defaultSelected)); else el.value=el.defaultValue; }
    $('preset').onchange(); $('elo').value=1500; rememberSettings(); controls(); if(prepared) schedulePreview(true); status('Training settings reset.');
};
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
