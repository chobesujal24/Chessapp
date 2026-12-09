import test from 'node:test';
import assert from 'node:assert/strict';
import { FusionStockfish } from '../../../app/src/main/assets/maia/tools/doppelmaia/fusion-stockfish.js';

const fen = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
class FakeWorker {
    messages = [];
    terminated = false;
    postMessage(message) { this.messages.push(message); }
    terminate() { this.terminated = true; }
    emit(message) { this.onmessage({ data: message }); }
}
function setup() {
    const worker = new FakeWorker(), output = [], failures = [];
    const host = new FusionStockfish((id, line) => output.push([id, line]),
        error => failures.push(error), () => worker);
    return { host, worker, output, failures };
}
function request(id) { return { id, fen, go: 'go movetime 500 depth 12', multiPv: 16 }; }
function ready(worker) { worker.emit('uciok'); worker.emit('readyok'); }

test('initializes a full-strength single-thread engine and waits for configuration', () => {
    const { host, worker, output } = setup();
    host.search(request(1));
    assert.deepEqual(worker.messages, ['uci']);
    ready(worker);
    assert.deepEqual(worker.messages.slice(1), [
        'setoption name Threads value 1', 'setoption name Hash value 32',
        'setoption name Move Overhead value 10', 'setoption name UCI_ShowWDL value true', 'setoption name Skill Level value 20',
        'setoption name UCI_LimitStrength value false', 'isready',
        'setoption name MultiPV value 16', 'isready'
    ]);
    worker.emit('readyok');
    assert.deepEqual(worker.messages.slice(-2), [`position fen ${fen}`, 'go movetime 500 depth 12']);
    worker.emit('info depth 1 score cp 12 pv e2e4\nbestmove e2e4');
    assert.deepEqual(output, [[1, 'info depth 1 score cp 12 pv e2e4'], [1, 'bestmove e2e4']]);
    host.close();
    assert.ok(worker.terminated);
});

test('cancels and drains an old search before sending a newer position', () => {
    const { host, worker, output } = setup();
    ready(worker);
    host.search(request(1)); worker.emit('readyok');
    host.search(request(2)); host.search(request(3));
    assert.equal(worker.messages.at(-1), 'stop');
    assert.deepEqual(output, [[1, 'cancelled'], [2, 'cancelled']]);
    worker.emit('info depth 9 score cp 30 pv e2e4');
    assert.equal(worker.messages.filter(line => line.startsWith('position')).length, 1);
    worker.emit('bestmove e2e4');
    assert.deepEqual(worker.messages.slice(-2), ['setoption name MultiPV value 16', 'isready']);
    worker.emit('readyok');
    assert.equal(worker.messages.filter(line => line.startsWith('position')).length, 2);
    worker.emit('info depth 1 score cp 20 pv d2d4');
    worker.emit('bestmove d2d4');
    assert.deepEqual(output, [[1, 'cancelled'], [2, 'cancelled'], [3, 'info depth 1 score cp 20 pv d2d4'], [3, 'bestmove d2d4']]);
    host.close();
});

test('cancellation while configuring never sends its stale go', () => {
    const { host, worker } = setup();
    ready(worker);
    host.search(request(1));
    host.cancel(1);
    host.search(request(2));
    worker.emit('readyok');
    assert.equal(worker.messages.filter(line => line.startsWith('position')).length, 0);
    worker.emit('readyok');
    assert.equal(worker.messages.filter(line => line.startsWith('position')).length, 1);
    host.close();
});

test('rejects injected UCI and reports worker errors', () => {
    const { host, worker, failures } = setup();
    assert.throws(() => host.search({ ...request(1), fen: `${fen}\nquit` }));
    assert.throws(() => host.search({ ...request(1), go: 'go depth 1\nquit' }));
    worker.onerror({ message: 'crashed' });
    assert.deepEqual(failures, ['crashed']);
    assert.ok(worker.terminated);
    assert.throws(() => host.search(request(2)));
});


test('applies upstream hash, move overhead and WDL options per search', () => {
    const { host, worker } = setup();
    ready(worker);
    host.search({ ...request(1), hashMb: 64, moveOverheadMs: 5000, showWdl: false });
    assert.deepEqual(worker.messages.slice(-5), ['setoption name Hash value 64',
        'setoption name Move Overhead value 5000', 'setoption name UCI_ShowWDL value false',
        'setoption name MultiPV value 16', 'isready']);
    assert.throws(() => host.search({ ...request(2), hashMb: 513 }));
    assert.throws(() => host.search({ ...request(2), moveOverheadMs: -1 }));
    host.close();
});
