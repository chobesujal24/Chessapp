// Optional integration smoke test: genuine upstream Maia 3 + CPU adapter + ONNX export.
// Requires a separately obtained base model and upstream ONNX Runtime distribution.
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { openingSamples } from '../../../app/src/main/assets/maia/tools/doppelmaia/objectives.js';
import { personalityPresets } from '../../../app/src/main/assets/maia/tools/doppelmaia/personality.js';

const model = process.env.MAIA_MODEL_PATH;
if (!model) throw new Error('Set MAIA_MODEL_PATH to the pinned upstream Maia 3 model.');
const modelBytes = await readFile(model);
const actualHash = createHash('sha256').update(modelBytes).digest('hex');
if (actualHash !== '405bf76c15727dad8728b352c06a8f3c1b80fb2760e8d666b32485c63d75b856')
    throw new Error('Unexpected base model SHA-256.');
const originalFetch = globalThis.fetch;
globalThis.fetch = async (url, init) => {
    const address = typeof url === 'string' ? url : url.url || url.href;
    if (address.startsWith('file:')) {
        if (address.endsWith('/model/maia3_simplified.onnx')) return new Response(modelBytes, { status: 200 });
        return new Response(await readFile(fileURLToPath(address)), { status: 200 });
    }
    return originalFetch(url, init);
};
// Minimal read-only IndexedDB stub for exercising the Android worker's base-model loader in Node.
globalThis.indexedDB = { open() {
    const request = {};
    queueMicrotask(() => {
        request.result = { close() {}, transaction() { return { objectStore() { return { get() {
            const result = {};
            queueMicrotask(() => { result.result = new Blob([modelBytes]); result.onsuccess(); });
            return result;
        } }; } }; } };
        request.onsuccess();
    });
    return request;
} };
globalThis.self = globalThis;
let completed = false;
let exportedWeights;
globalThis.postMessage = message => {
    if (message.type === 'error') throw new Error(message.message);
    if (message.type === 'stage') console.log(message.stage);
    if (message.type === 'complete') {
        if (message.report.format !== 'maia3-onnx' || !message.report.exportVerified || message.report.updates < 1 || message.weights.byteLength < 90_000_000)
            throw new Error('Training or export verification did not complete.');
        completed = true;
        exportedWeights = message.weights;
        console.log(`Verified ONNX export: ${message.weights.byteLength} bytes; ${message.report.updates} gradient update(s)`);
    }
};
await import('../../../app/src/main/assets/maia/tools/doppelmaia/maia3-trainer-worker.js');
const samples = openingSamples('1. e4 e5 2. Nf3 Nc6');
// Synthetic duplicated positions are intentional: this checks plumbing only,
// not held-out accuracy, personalization, or any improvement claim.
const goal = process.env.MAIA_GOAL || 'imitate';
const preset = personalityPresets[0];
await self.onmessage({ data: {
    type: 'train', provider: 'wasm', elo: 1500, goal, opening:'1. d4 d5', squares:'d4 e4',
    personality:{ strength:preset.strength, weights:preset.weights }, personalityId:preset.id,
    options: { epochs: 1, learningRate: 0.005, batchSize: 4, featureSize: 64 },
    dataset: { train: { samples: samples.map((s, i) => ({ ...s, gameId: `train${i}` })) },
        validation: { samples: samples.map((s, i) => ({ ...s, gameId: `validation${i}` })) } }
} });
if (!completed) throw new Error('No verified model was produced.');

// Run inference from the exported graph and select a legal move. This uses the
// same token and move mapping modules as the upstream Maia 3 engine.
const { preprocessMaia3, mirrorMove, allPossibleMovesMaia3Reversed } = await import('../../../app/src/main/assets/maia/app/assets/engines/Maia3/tensor.js');
const ort = await import('../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/ort.webgpu.bundle.min.mjs');
ort.env.wasm.numThreads = 1;
ort.env.wasm.wasmPaths = new URL('../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/', import.meta.url).href;
const session = await ort.InferenceSession.create(new Uint8Array(exportedWeights), { executionProviders: ['wasm'] });
try {
    const moveIndex = new Map(Object.entries(allPossibleMovesMaia3Reversed).map(([index, move]) => [move, Number(index)]));
    for (const sample of [samples[0], samples[1]]) {
        const { boardTokens } = preprocessMaia3(sample.fen);
        const feeds = {
            tokens: new ort.Tensor('float32', boardTokens, [1, 64, 12]),
            elo_self: new ort.Tensor('float32', Float32Array.of(1500), [1]),
            elo_oppo: new ort.Tensor('float32', Float32Array.of(1500), [1])
        };
        const result = await session.run(feeds);
        try {
            const logits = result.logits_move.data;
            const black = sample.fen.split(' ')[1] === 'b';
            const ranked = sample.legalMoves.map(move => ({ move, score: logits[moveIndex.get(black ? mirrorMove(move) : move)] }));
            if (!ranked.length || ranked.some(item => !Number.isFinite(item.score))) throw new Error('Missing or non-finite legal logits');
            ranked.sort((a, b) => b.score - a.score);
            if (!sample.legalMoves.includes(ranked[0].move)) throw new Error('Model selected an illegal move');
            console.log(`Exported model legal prediction (${black ? 'black' : 'white'}): ${ranked[0].move}`);
        } finally {
            Object.values(result).forEach(tensor => tensor.dispose());
            Object.values(feeds).forEach(tensor => tensor.dispose());
        }
    }
} finally { await session.release(); }
