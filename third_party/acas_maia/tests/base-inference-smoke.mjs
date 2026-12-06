// Optional real-model integration check for the Android worker's original-model path.
// Run: MAIA_MODEL_PATH=.cache/maia3.onnx node third_party/acas_maia/tests/base-inference-smoke.mjs
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
const bytes = await readFile(process.env.MAIA_MODEL_PATH || '');
if (createHash('sha256').update(bytes).digest('hex') !== '405bf76c15727dad8728b352c06a8f3c1b80fb2760e8d666b32485c63d75b856') throw new Error('Unexpected base model');
const originalFetch = globalThis.fetch;
globalThis.fetch = async (url, init) => {
    const address = typeof url === 'string' ? url : url.url || url.href;
    if (address.startsWith('file:')) return new Response(await readFile(fileURLToPath(address)), { status: 200 });
    return originalFetch(url, init);
};
globalThis.indexedDB = { open() {
    const request = {};
    queueMicrotask(() => {
        request.result = { close() {}, transaction() { return { objectStore() { return { get() {
            const result = {};
            queueMicrotask(() => { result.result = new Blob([bytes]); result.onsuccess(); });
            return result;
        } }; } }; } };
        request.onsuccess();
    });
    return request;
} };
globalThis.self = globalThis;
const messages = [];
globalThis.postMessage = message => messages.push(message);
await import('../../../app/src/main/assets/maia/app/assets/engines/Maia3/maiaWorker.js');
await self.onmessage({ data: {type: 'init', modelId: 'base', provider: 'wasm'} });
if (messages.some(x => x.type === 'error')) throw new Error(messages.find(x => x.type === 'error').message);
if (!messages.some(x => x.status === 'ready' && x.tokenChannels === 12)) throw new Error('Base model was not initialized');
const { preprocessMaia3, allPossibleMovesMaia3Reversed, mirrorMove } = await import('../../../app/src/main/assets/maia/app/assets/engines/Maia3/tensor.js');
for (const fen of ['rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1', 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1']) {
    const { boardTokens, legalMoves } = preprocessMaia3(fen);
    await self.onmessage({ data: {type: 'inference', id: 7, tokens: boardTokens.buffer, eloSelfs: Float32Array.of(1500).buffer, eloOppos: Float32Array.of(1500).buffer, batchSize: 1} });
    const error = messages.find(x => x.type === 'error');
    if (error) throw new Error(error.message);
    const result = messages.filter(x => x.type === 'inference-result').at(-1);
    const logits = new Float32Array(result.logitsMove);
    const ranked = [...legalMoves].map((legal, i) => legal ? i : -1).filter(i => i >= 0);
    if (!ranked.length || ranked.some(i => !Number.isFinite(logits[i]))) throw new Error('Invalid legal-move logits');
    ranked.sort((a, b) => logits[b] - logits[a]);
    const move = allPossibleMovesMaia3Reversed[ranked[0]];
    console.log('Original Maia prediction:', fen.split(' ')[1] === 'b' ? mirrorMove(move) : move);
}
