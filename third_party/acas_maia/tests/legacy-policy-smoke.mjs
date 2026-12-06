// Run the pinned Lc0 converter in Node, then run the converted original Maia policy.
// This does not replace the Android WebView test.
import { readFile } from 'node:fs/promises';
import createLc0 from '../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/lc0.js';
import { encodePlanes, sampleIndices } from '../../../app/src/main/assets/maia/tools/doppelmaia/encoding.js';
import { Chess } from '../../../app/src/main/assets/maia/app/assets/engines/libraries/chessjs/chess.js';
import * as ort from '../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/ort.webgpu.bundle.min.mjs';
const bytes = await readFile(new URL('../../../app/src/main/assets/maia/app/assets/lc0-nets/maia-1500.pb', import.meta.url));
let moduleInstance;
const model = await new Promise((resolve, reject) => {
    createLc0({arguments:['leela2onnx','--input=/input.pb','--output=/output.onnx','--onnx-data-type=f32'],
        preRun: module => { moduleInstance=module; module.FS.writeFile('/input.pb', bytes); },
        print: () => {}, printErr: () => {}, onAbort: message => reject(new Error(message)),
        onExit: code => { try { if(code !== 0) throw new Error(`converter exited ${code}`); resolve(moduleInstance.FS.readFile('/output.onnx')); } catch(error) { reject(error); } }}).catch(reject);
});
if(!model?.byteLength) throw new Error('No converted network');
ort.env.wasm.numThreads=1; ort.env.wasm.wasmPaths=new URL('../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/', import.meta.url).href;
const session = await ort.InferenceSession.create(model, {executionProviders:['wasm']});
try {
    for(const fen of ['rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1','rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1']) {
        const board=new Chess(fen), moves=board.moves({verbose:true}).map(m=>m.from+m.to+(m.promotion||''));
        const indices=sampleIndices({history:[fen], legalMoves:moves, move:moves[0]}).legal;
        const input=new ort.Tensor('float32',encodePlanes([fen]),[1,112,8,8]);
        const out=await session.run({'/input/planes':input});
        try { const logits=indices.map(i=>out['/output/policy'].data[i]); if(logits.some(x=>!Number.isFinite(x))) throw new Error('Invalid logits'); const move=moves[logits.indexOf(Math.max(...logits))]; if(!moves.includes(move)) throw new Error('Illegal move'); console.log('Original Maia legal prediction:', move); }
        finally { input.dispose(); Object.values(out).forEach(t=>t.dispose()); }
    }
} finally { await session.release(); }
