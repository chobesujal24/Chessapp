import { getPersonalModel } from '../../app/assets/engines/Maia3/personal-models.js';
import { unpackWeights, readPolicy } from './weights.js';
import { encodePlanes, sampleIndices } from './encoding.js';
import { Chess } from '../../app/assets/engines/libraries/chessjs/chess.js';
import { installWorkerProxy } from '../../app/assets/engines/lc0/worker-tree.js';
installWorkerProxy();
let session, ort;
async function convert(bytes) {
    const converter = new Worker(new URL('../../app/assets/engines/lc0/converter-worker.js', import.meta.url), {type:'module'});
    try {
        return await new Promise((resolve, reject) => {
            const timer = setTimeout(() => reject(new Error('Lc0 conversion timed out.')), 120000);
            converter.onerror = event => { clearTimeout(timer); reject(new Error(event.message || 'Lc0 converter failed.')); };
            converter.onmessageerror = () => { clearTimeout(timer); reject(new Error('Lc0 converter returned an unreadable message.')); };
            converter.onmessage = ({data}) => {
                if(data.type === 'error') { clearTimeout(timer); reject(new Error(data.message)); }
                if(data.type === 'converted') { clearTimeout(timer); resolve(new Uint8Array(data.output)); }
            };
            const copy = bytes.slice().buffer;
            converter.postMessage({type:'convert', weights:copy, dataType:'f32'}, [copy]);
        });
    } finally { converter.terminate(); }
}
const key = fen => fen.split(' ').slice(0, 4).join(' ');
self.onmessage = async ({data}) => {
    try {
        if(data.type === 'init') {
            if(!self.crossOriginIsolated || typeof SharedArrayBuffer === 'undefined') throw new Error('Original Maia requires a WebView with cross-origin isolation and SharedArrayBuffer.');
            const bundled = /^legacy-base-(1[1-9]00|2200)$/.exec(data.id);
            const buffer = bundled ? await (async () => { const response = await fetch(new URL(`../../app/assets/lc0-nets/maia-${bundled[1]}.pb`, import.meta.url)); if (!response.ok) throw new Error('Bundled Maia weights are unavailable.'); return response.arrayBuffer(); })() : await (await getPersonalModel(data.id)).file.arrayBuffer();
            const bytes = await unpackWeights(buffer);
            readPolicy(bytes); // Reject networks whose policy or input format is unsupported.
            const onnx = await convert(bytes);
            ort = await import('../../app/assets/engines/lc0/dist/ort.webgpu.bundle.min.mjs');
            ort.env.wasm.numThreads = 1;
            ort.env.wasm.wasmPaths = new URL('../../app/assets/engines/lc0/dist/', import.meta.url).href;
            session = await ort.InferenceSession.create(onnx, {executionProviders:['wasm']});
            if(!session.inputNames.includes('/input/planes') || !session.outputNames.includes('/output/policy')) throw new Error('Unsupported converted Maia network.');
            postMessage({type:'ready'});
        } else if(data.type === 'predict') {
            if(!session || !Array.isArray(data.history) || data.history[0] !== data.fen) throw new Error('Original Maia is not initialized or its position history is invalid.');
            const board = new Chess(data.fen);
            const moves = board.moves({verbose:true}).map(m => m.from + m.to + (m.promotion || ''));
            if(!moves.length) throw new Error('No legal move is available.');
            const indices = sampleIndices({history:data.history, legalMoves:moves, move:moves[0]}).legal;
            const repetitions = data.history.map((fen, i) => Number(data.history.slice(i + 1).some(previous => key(previous) === key(fen))));
            const input = new ort.Tensor('float32', encodePlanes(data.history, repetitions), [1,112,8,8]);
            let output;
            try {
                output = await session.run({'/input/planes':input});
                const logits = indices.map(index => output['/output/policy'].data[index]);
                if(logits.some(value => !Number.isFinite(value))) throw new Error('Original Maia returned invalid policy logits.');
                const max = Math.max(...logits), exp = logits.map(value => Math.exp(value-max)), sum = exp.reduce((a,b) => a+b, 0);
                const ranked = moves
                    .map((move, i) => ({ move, confidence: exp[i] / sum }))
                    .sort((a, b) => b.confidence - a.confidence);
                let winProbWhite = null;
                const wdl = output['/output/wdl']?.data;
                const scalarVal = output['/output/value']?.data;
                if (wdl && wdl.length >= 3 && Number.isFinite(wdl[0]) && Number.isFinite(wdl[1]) && Number.isFinite(wdl[2])) {
                    const rawSum = wdl[0] + wdl[1] + wdl[2];
                    let w = wdl[0], d = wdl[1];
                    if (w < 0 || d < 0 || wdl[2] < 0 || Math.abs(rawSum - 1) > 0.05) {
                        const mw = Math.max(wdl[0], wdl[1], wdl[2]);
                        const ew = Math.exp(wdl[0] - mw), ed = Math.exp(wdl[1] - mw), el = Math.exp(wdl[2] - mw);
                        const es = ew + ed + el;
                        w = ew / es; d = ed / es;
                    } else if (rawSum > 0) {
                        w /= rawSum; d /= rawSum;
                    }
                    let wp = w + 0.5 * d;
                    if (data.fen.split(' ')[1] === 'b') wp = 1 - wp;
                    winProbWhite = Math.round(Math.min(1, Math.max(0, wp)) * 10000) / 10000;
                } else if (scalarVal && scalarVal.length >= 1 && Number.isFinite(scalarVal[0])) {
                    let wp = (scalarVal[0] + 1) / 2;
                    if (data.fen.split(' ')[1] === 'b') wp = 1 - wp;
                    winProbWhite = Math.round(Math.min(1, Math.max(0, wp)) * 10000) / 10000;
                }
                postMessage({
                    type: 'result',
                    id: data.request,
                    move: ranked[0].move,
                    confidence: ranked[0].confidence,
                    moves: ranked.slice(0, 256),
                    value: winProbWhite
                });
            } finally { input.dispose(); if(output) Object.values(output).forEach(tensor => tensor.dispose()); }
        }
    } catch(error) { postMessage({type:'error', id:data.type === 'predict' ? data.request : undefined, message:error.message || String(error)}); }
};
