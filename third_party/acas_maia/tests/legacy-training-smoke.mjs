// Optional Node integration smoke for the Android-packaged legacy training worker.
// This bridges its converter Worker to the exact same vendored Lc0 WASM in Node;
// it does not validate browser worker isolation or measure real-world accuracy.
import { readFile } from 'node:fs/promises';
import createLc0 from '../../../app/src/main/assets/maia/app/assets/engines/lc0/dist/lc0.js';
import { openingSamples } from '../../../app/src/main/assets/maia/tools/doppelmaia/objectives.js';
class Converter {
    postMessage(data) {
        let moduleInstance;
        createLc0({arguments:['leela2onnx','--input=/input.pb','--output=/output.onnx','--onnx-data-type=f32'],
            preRun:module => { moduleInstance=module; module.FS.writeFile('/input.pb',new Uint8Array(data.weights)); },
            print:()=>{}, printErr:()=>{}, onAbort:message=>this.onmessage({data:{type:'error',message}}),
            onExit:code=>{ globalThis.Worker=Converter; try { if(code!==0) throw new Error(`converter exit ${code}`); const out=moduleInstance.FS.readFile('/output.onnx'); const buffer=out.buffer.slice(out.byteOffset,out.byteOffset+out.byteLength); this.onmessage({data:{type:'converted',output:buffer}}); } catch(e) { this.onmessage({data:{type:'error',message:e.message}}); } }
        }).catch(e=>this.onmessage({data:{type:'error',message:e.message}}));
    }
    terminate() { globalThis.Worker=Converter; }
}
globalThis.Worker=Converter; globalThis.self=globalThis;
let complete, fail;
globalThis.postMessage = message => { if(message.type==='stage') { console.log(message.stage); globalThis.Worker=Converter; } if(message.type==='error') fail=message.message; if(message.type==='complete') complete=message; };
await import('../../../app/src/main/assets/maia/tools/doppelmaia/trainer-worker.js');
const samples=openingSamples('1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. d3 Bc5 5. O-O O-O 6. c3 d6');
const sample = (i,id) => ({...samples[i], gameId:id, repetitions:Array(samples[i].history.length).fill(0)});
const weights=await readFile(new URL('../../../app/src/main/assets/maia/app/assets/lc0-nets/maia-1500.pb',import.meta.url));
await self.onmessage({data:{type:'train', provider:'wasm', weights:weights.buffer.slice(weights.byteOffset,weights.byteOffset+weights.byteLength), dataset:{train:{samples:[sample(8,'game-train')]}, validation:{samples:[sample(9,'game-validation')]}}, options:{epochs:1,learningRate:.005,batchSize:1,patience:1,seed:7}}});
if(fail) throw new Error(fail);
if(!complete?.report?.exportVerified || !complete.weights?.byteLength) throw new Error('No verified original Maia model was produced.');
console.log(`Verified Lc0 export: ${complete.weights.byteLength} bytes; best epoch ${complete.report.bestEpoch}`);
