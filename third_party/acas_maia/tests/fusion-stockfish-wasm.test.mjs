import test from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { FusionStockfish } from '../../../app/src/main/assets/maia/tools/doppelmaia/fusion-stockfish.js';

// Exercise the exact shipped JS/WASM under Node; Android WebView still needs device testing.
class NodeStockfishWorker {
    constructor() {
        const engine = fileURLToPath(new URL('../../../app/src/main/assets/maia/app/assets/engines/stockfish-18-lite-single/stockfish-18-lite-single.js', import.meta.url));
        this.child = spawn(process.execPath, [engine], { stdio: ['pipe', 'pipe', 'pipe'] });
        this.buffer = '';
        this.child.stdout.setEncoding('utf8');
        this.child.stdout.on('data', text => {
            this.buffer += text;
            const lines = this.buffer.split(/\r?\n/);
            this.buffer = lines.pop();
            for (const line of lines) this.onmessage?.({ data: line });
        });
        this.child.on('error', error => this.onerror?.({ message: error.message }));
    }
    postMessage(message) { this.child.stdin.write(`${message}\n`); }
    terminate() { this.child.kill(); }
}

test('shipped Stockfish 18 WASM produces a legal scored candidate frame', { timeout: 30000 }, async () => {
    const messages = [];
    let resolve, reject;
    const finished = new Promise((yes, no) => { resolve = yes; reject = no; });
    const host = new FusionStockfish((id, line) => {
        messages.push([id, line]);
        if (line.startsWith('bestmove ')) resolve();
    }, reject, () => new NodeStockfishWorker());
    try {
        host.search({ id: 7,
            fen: 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
            go: 'go movetime 1000 depth 2', multiPv: 16 });
        await finished;
        assert.ok(messages.some(([id, line]) => id === 7 && /\bmultipv 16\b/.test(line) && /\bscore cp\b/.test(line)),
            'the real engine must report candidate rank 16');
        assert.match(messages.at(-1)[1], /^bestmove [a-h][1-8][a-h][1-8]/);
    } finally {
        host.close();
    }
});
