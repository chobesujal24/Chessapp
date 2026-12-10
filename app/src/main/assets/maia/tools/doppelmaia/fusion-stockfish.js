/*
 * Serialized host for the upstream Stockfish 18 Lite Single WebAssembly worker.
 * Stockfish.js: GPL-3.0, https://github.com/nmrugg/stockfish.js/tree/v18.0.0
 * Worker and source provenance are documented in THIRD_PARTY_NOTICES.md.
 *
 * UCI does not tag responses with request IDs. A stopped search therefore must
 * drain its bestmove before the next position/go is sent. This host deliberately
 * keeps one active and one latest queued request; stale info cannot be relabelled
 * as belonging to a newer position.
 */
export class FusionStockfish {
    constructor(onLine, onFailure, createWorker = () => new Worker(new URL(
        '../../app/assets/engines/stockfish-18-lite-single/stockfish-18-lite-single.js', import.meta.url
    ))) {
        this.onLine = onLine;
        this.onFailure = onFailure;
        this.state = 'uci';
        this.current = null;
        this.queued = null;
        this.options = { hashMb: 32, moveOverheadMs: 10, showWdl: true };
        this.worker = createWorker();
        this.worker.onmessage = event => this.receive(event.data);
        this.worker.onerror = event => this.fail(event.message || 'Stockfish 18 worker failed.');
        this.worker.onmessageerror = () => this.fail('Stockfish 18 worker returned an unreadable message.');
        this.worker.postMessage('uci');
    }

    search(request) {
        request = { hashMb: 32, moveOverheadMs: 10, showWdl: true, ...request };
        if (this.state === 'closed') throw new Error('Stockfish 18 worker is closed.');
        if (!request || !Number.isSafeInteger(request.id) || request.id < 1 ||
            typeof request.fen !== 'string' || /[\r\n]/.test(request.fen) ||
            !/^go (?:[a-z0-9 ]+)$/.test(request.go) ||
            !Number.isInteger(request.multiPv) || request.multiPv < 1 || request.multiPv > 256 ||
            !Number.isInteger(request.hashMb) || request.hashMb < 1 || request.hashMb > 512 ||
            !Number.isInteger(request.moveOverheadMs) || request.moveOverheadMs < 0 || request.moveOverheadMs > 5000 ||
            typeof request.showWdl !== 'boolean') {
            throw new Error('Invalid Stockfish search request.');
        }
        if (this.queued) this.onLine(this.queued.id, 'cancelled');
        this.queued = { ...request, cancelled: false };
        if (this.current && !this.current.cancelled) {
            this.current.cancelled = true;
            this.onLine(this.current.id, 'cancelled');
            if (this.state === 'searching') this.worker.postMessage('stop');
        }
        this.startQueued();
    }

    cancel(id) {
        if (this.queued?.id === id) this.queued = null;
        if (this.current?.id === id && !this.current.cancelled) {
            this.current.cancelled = true;
            if (this.state === 'searching') this.worker.postMessage('stop');
        }
    }

    startQueued() {
        if (this.state !== 'idle' || !this.queued) return;
        this.current = this.queued;
        this.queued = null;
        this.state = 'configuring';
        for (const [key, name] of [['hashMb', 'Hash'], ['moveOverheadMs', 'Move Overhead'], ['showWdl', 'UCI_ShowWDL']]) {
            if (this.options[key] !== this.current[key]) {
                this.worker.postMessage(`setoption name ${name} value ${this.current[key]}`);
                this.options[key] = this.current[key];
            }
        }
        this.worker.postMessage(`setoption name MultiPV value ${this.current.multiPv}`);
        this.worker.postMessage('isready');
    }

    receive(data) {
        if (this.state === 'closed' || typeof data !== 'string') return;
        for (const line of data.split(/\r?\n/)) {
            if (!line) continue;
            if (this.state === 'uci' && line === 'uciok') {
                this.worker.postMessage('setoption name Threads value 1');
                this.worker.postMessage('setoption name Hash value 32');
                this.worker.postMessage('setoption name Move Overhead value 10');
                this.worker.postMessage('setoption name UCI_ShowWDL value true');
                this.worker.postMessage('setoption name Skill Level value 20');
                this.worker.postMessage('setoption name UCI_LimitStrength value false');
                this.state = 'initializing';
                this.worker.postMessage('isready');
            } else if (this.state === 'initializing' && line === 'readyok') {
                this.state = 'idle';
                this.startQueued();
            } else if (this.state === 'configuring' && line === 'readyok') {
                if (!this.current || this.current.cancelled) {
                    this.current = null;
                    this.state = 'idle';
                    this.startQueued();
                } else {
                    this.worker.postMessage(`position fen ${this.current.fen}`);
                    this.state = 'searching';
                    this.worker.postMessage(this.current.go);
                }
            } else if (this.state === 'searching' && this.current) {
                const current = this.current;
                if (!current.cancelled && (line.startsWith('info ') || line.startsWith('bestmove '))) {
                    this.onLine(current.id, line);
                }
                if (line.startsWith('bestmove ')) {
                    this.current = null;
                    this.state = 'idle';
                    this.startQueued();
                }
            }
        }
    }

    fail(message) {
        if (this.state === 'closed') return;
        this.close();
        this.onFailure(message);
    }

    close() {
        if (this.state === 'closed') return;
        this.state = 'closed';
        this.current = null;
        this.queued = null;
        this.worker.terminate();
    }
}
