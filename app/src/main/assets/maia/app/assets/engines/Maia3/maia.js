// Policy/value logits travel between the worker and this class as plain typed
// arrays, so the page never needs an ONNX Runtime instance of its own. Importing
// one here pulled a second copy of the runtime into the main thread (and the copy
// shipped without its WASM binary).

import {
	mirrorMove,
	preprocessMaia3,
	allPossibleMovesMaia3Reversed
} from './tensor.js';
import { MaiaModelStorage } from './storage.js';

class Maia {
	constructor(options) {
		this.worker = null;
		this.options = options;
		this.storage = new MaiaModelStorage();
		this.pendingInferences = new Map();
		this.pendingDownload = null;
		this.downloadPromise = null;
		this.nextRequestId = 0;
		this.ready = false;
		this.tokenChannels = undefined;
		this.assumedChannels = undefined;
		this.channelsConfident = false;
		this.initialization = new Promise((resolve, reject) => {
			this.resolveInitialization = resolve;
			this.rejectInitialization = reject;
		});
		// The cache check starts in the constructor, before callers may await it.
		this.initialization.catch(() => {});

		this.initialize(options.model, options.modelVersion, options.modelId, options.provider);
	}

	initialize(modelUrl, modelVersion, modelId, provider) {
		this.worker = new Worker(new URL('./maiaWorker.js', import.meta.url), { type: 'module' });

		this.worker.onmessage = (e) => {
			const msg = e.data;

			switch(msg.type) {
				case 'status':
					if(msg.status === 'ready') {
						// Older runtimes report no metadata; the worker then derives the
						// width from the first inference and re-reports it.
						if(msg.tokenChannels !== undefined && ![12, 96].includes(msg.tokenChannels)) {
							this.fail(new Error('The Maia 3 worker did not report a supported board format.'));
							break;
						}
						this.tokenChannels = msg.tokenChannels;
					}
					this.options.setStatus(msg.status);
					if(msg.status === 'ready') {
						this.ready = true;
						this.resolveInitialization();
						this.options.setProgress(100);
						if(this.pendingDownload) this.pendingDownload.resolve();
						this.pendingDownload = null;
						this.downloadPromise = null;
					} else if(msg.status === 'no-cache') {
						this.resolveInitialization();
					}
					break;

				case 'progress':
					this.options.setProgress(msg.progress);
					break;

				case 'error': {
					if(msg.id !== undefined) {
						const pending = this.pendingInferences.get(msg.id);
						if(pending) {
							pending.reject(new Error(msg.message));
							this.pendingInferences.delete(msg.id);
						}
					}else{
						this.fail(new Error(msg.message));
					}
					break;
				}

				case 'inference-result': {
					const pending = this.pendingInferences.get(msg.id);
					if(pending) {
						pending.resolve({
							logitsMove: new Float32Array(msg.logitsMove),
							logitsValue: new Float32Array(msg.logitsValue)
						});
						this.pendingInferences.delete(msg.id);
					}
					break;
				}
			}
		};

		this.worker.onerror = (err) => {
			console.error('Maia worker error:', err);
			const error = new Error(err.message || 'Worker crashed');
			this.fail(error);
		};
		this.worker.onmessageerror = () => this.fail(new Error('Could not read Maia worker response'));

		this.worker.postMessage({ type: 'init', modelUrl, modelVersion, modelId, provider });
	}

	async downloadModel() {
		await this.initialization;
		if(!this.worker) throw new Error('Worker not initialized');
		if(this.ready) return;
		if(this.downloadPromise) return this.downloadPromise;

		this.options.setProgress(0);

		this.downloadPromise = new Promise((resolve, reject) => {
			this.pendingDownload = { resolve, reject };
			this.worker.postMessage({ type: 'download' });
		});

		return this.downloadPromise;
	}

	fail(error) {
		this.options.setError(error.message);
		this.options.setStatus('error');
		this.dispose(error);
	}

	dispose(error = new DOMException('Maia stopped', 'AbortError')) {
		this.worker?.terminate();
		this.worker = null;
		this.ready = false;
		this.rejectInitialization(error);
		this.pendingDownload?.reject(error);
		this.pendingDownload = null;
		this.downloadPromise = null;
		this.pendingInferences.forEach(pending => pending.reject(error));
		this.pendingInferences.clear();
		this.storage.db?.close();
		this.storage.db = null;
	}

	async getStorageInfo() {
		return await this.storage.getStorageInfo();
	}

	async clearStorage() {
		return await this.storage.clearAllStorage();
	}

	runInference(tokens, eloSelfs, eloOppos, batchSize) {
		if(!this.worker) return Promise.reject(new Error('Worker not initialized'));

		const id = this.nextRequestId++;

		return new Promise((resolve, reject) => {
			this.pendingInferences.set(id, { resolve, reject });

			this.worker.postMessage(
				{
					type: 'inference',
					id,
					tokens: tokens.buffer,
					eloSelfs: eloSelfs.buffer,
					eloOppos: eloOppos.buffer,
					batchSize
				},
				[tokens.buffer, eloSelfs.buffer, eloOppos.buffer]
			);
		});
	}

	async evaluateMaia3(board, eloSelf, eloOppo, history) {
		// The worker reports the board width from the ONNX metadata. If a runtime ever
		// fails to expose metadata, fall back to trying both widths once instead of
		// declaring the model unusable.
		const width = this.tokenChannels ?? this.assumedChannels ?? 12;
		try {
			const result = await this.evaluateAt(board, eloSelf, eloOppo, history, width);
			if(this.tokenChannels === undefined) {
				this.assumedChannels = width;
				this.channelsConfident = true;
			}
			return result;
		} catch (e) {
			if(this.tokenChannels || this.channelsConfident) throw e;
			const message = String(e?.message || e);
			if(!/do not match|board format|shape|tokens|dimension/i.test(message)) throw e;
			const other = width === 96 ? 12 : 96;
			const result = await this.evaluateAt(board, eloSelf, eloOppo, history, other);
			this.assumedChannels = other;
			this.channelsConfident = true;
			return result;
		}
	}

	async evaluateAt(board, eloSelf, eloOppo, history, width) {
		const { boardTokens, legalMoves } = preprocessMaia3(board,
			width === 96 ? history ?? [board] : undefined);

		const { logitsMove, logitsValue } = await this.runInference(
			boardTokens,
			Float32Array.from([eloSelf]),
			Float32Array.from([eloOppo]),
			1
		);

		return processOutputsMaia3(board, logitsMove, logitsValue, legalMoves);
	}

	async batchEvaluateMaia3(boards, eloSelfs, eloOppos, histories) {
		const batchSize = boards.length;
		if(histories !== undefined && (!Array.isArray(histories) || histories.length !== batchSize))
			throw new Error('Maia 3 batch histories must match the analyzed boards.');
		if(batchSize === 0) return { result: [], time: 0 };
		const boardInputs = [];
		const legalMovesArr = [];

		for(let i = 0; i < batchSize; i++) {
			const { boardTokens, legalMoves } = preprocessMaia3(boards[i],
				(this.tokenChannels ?? (histories !== undefined ? 96 : 12)) === 96
					? histories?.[i] ?? [boards[i]] : undefined);
			boardInputs.push(boardTokens);
			legalMovesArr.push(legalMoves);
		}

		// Board width is known from metadata, or from what preprocessMaia3 just produced.
		const width = this.tokenChannels ?? boardInputs[0].length / 64;
		const combinedTokens = new Float32Array(batchSize * 64 * width);
		for(let i = 0; i < batchSize; i++)
			combinedTokens.set(boardInputs[i], i * 64 * width);

		const start = performance.now();

		const { logitsMove, logitsValue } = await this.runInference(
			combinedTokens,
			Float32Array.from(eloSelfs),
			Float32Array.from(eloOppos),
			batchSize
		);

		const end = performance.now();

		const results = [];
		const moveLogitsPerItem = 4352;
		const valueLogitsPerItem = 3;

		for(let i = 0; i < batchSize; i++) {
			const moveStart = i * moveLogitsPerItem;
			const policyLogits = logitsMove.slice(moveStart, moveStart + moveLogitsPerItem);

			const valueStart = i * valueLogitsPerItem;
			const valueLogitsSlice = logitsValue.slice(valueStart, valueStart + valueLogitsPerItem);

			const { policy, value } = processOutputsMaia3(
				boards[i],
				policyLogits,
				valueLogitsSlice,
				legalMovesArr[i]
			);

			results.push({ policy, value });
		}

		return { result: results, time: end - start };
	}
}

function processOutputsMaia3(fen, logits_move, logits_value, legalMoves) {
	const logits = logits_move?.data ?? logits_move;
	const wdl = logits_value?.data ?? logits_value;

	const maxWdl = Math.max(wdl[0], wdl[1], wdl[2]);
	const expL = Math.exp(wdl[0] - maxWdl);
	const expD = Math.exp(wdl[1] - maxWdl);
	const expW = Math.exp(wdl[2] - maxWdl);
	const sumExp = expL + expD + expW;

	let winProb = (expW + 0.5 * expD) / sumExp;

	let black_flag = false;
	if(fen.split(' ')[1] === 'b') {
		black_flag = true;
		winProb = 1 - winProb;
	}

	winProb = Math.round(winProb * 10000) / 10000;

	const legalMoveIndices = Array.from(legalMoves)
		.map((value, index) => (value > 0 ? index : -1))
		.filter(index => index !== -1);

	const legalMovesMirrored = [];
	for(const moveIndex of legalMoveIndices) {
		let move = allPossibleMovesMaia3Reversed[moveIndex];
		if(black_flag) move = mirrorMove(move);
		legalMovesMirrored.push(move);
	}

	const legalLogits = legalMoveIndices.map(idx => logits[idx]);
	const maxLogit = Math.max(...legalLogits);
	const expLogits = legalLogits.map(logit => Math.exp(logit - maxLogit));
	const sumExpMoves = expLogits.reduce((a, b) => a + b, 0);
	const probs = expLogits.map(expLogit => expLogit / sumExpMoves);

	const moveProbs = {};
	for(let i = 0; i < legalMoveIndices.length; i++)
		moveProbs[legalMovesMirrored[i]] = probs[i];

	const sortedMoveProbs = Object.keys(moveProbs)
		.sort((a, b) => moveProbs[b] - moveProbs[a])
		.reduce((acc, key) => {
			acc[key] = moveProbs[key];
			return acc;
		}, {});

	return { policy: sortedMoveProbs, value: winProb };
}

export default Maia;