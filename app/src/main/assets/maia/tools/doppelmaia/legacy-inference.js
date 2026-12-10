// Original Maia is converted by the vendored Lc0 WASM and run as a single-node policy.
import { createWorkerTree } from '../../app/assets/engines/lc0/worker-tree.js';

export class LegacyMaia {
    constructor(id) {
        // Own the converter and its pthread workers on the page instead of relying
        // on deeply nested native workers, which fail on some Android WebViews.
        this.worker = createWorkerTree(new URL('./legacy-inference-worker.js', import.meta.url), {type:'module'});
        this.pending = new Map(); this.next = 0; this.ready = false;
        this.initialization = new Promise((resolve, reject) => { this.resolveInit=resolve; this.rejectInit=reject; });
        this.initialization.catch(() => {});
        this.worker.onmessage = ({data}) => {
            if(data.type === 'ready') { this.ready = true; this.resolveInit(); }
            if(data.type === 'error') {
                const error = new Error(data.message);
                if(data.id === undefined) { this.ready = false; this.rejectInit(error); }
                else { const waiter = this.pending.get(data.id); if(waiter) { this.pending.delete(data.id); waiter.reject(error); } }
            }
            if(data.type === 'result') { const waiter = this.pending.get(data.id); if(waiter) { this.pending.delete(data.id); waiter.resolve({move:data.move, confidence:data.confidence, moves:data.moves, value:data.value}); } }
        };
        this.worker.onerror = event => this.fail(new Error(event.message || 'Original Maia worker failed.'));
        this.worker.onmessageerror = () => this.fail(new Error('Original Maia worker returned an unreadable message.'));
        this.worker.postMessage({type:'init', id});
    }
    fail(error) { this.ready = false; this.worker?.terminate(); this.worker = null; this.rejectInit(error); for(const waiter of this.pending.values()) waiter.reject(error); this.pending.clear(); }
    async predict(fen, history) {
        await this.initialization;
        if(!this.worker) throw new Error('Original Maia worker is not initialized.');
        const id=++this.next;
        return new Promise((resolve, reject) => { this.pending.set(id,{resolve,reject}); this.worker.postMessage({type:'predict',request:id,fen,history}); });
    }
    dispose() { this.fail(new DOMException('Maia stopped','AbortError')); }
}
