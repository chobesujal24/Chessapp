/**
 * Maia3 Web Worker - runs ONNX inference off the main thread.
 *
 * Messages FROM main thread:
 *   { type: 'init', modelUrl, modelVersion }
 *   { type: 'download' }
 *   { type: 'inference', id, tokens, eloSelfs, eloOppos, batchSize }
 *
 * Messages TO main thread:
 *   { type: 'status', status }
 *   { type: 'progress', progress }
 *   { type: 'error', message, id? }
 *   { type: 'inference-result', id, logitsMove, logitsValue }
 */

import { getPersonalModel } from './personal-models.js';
import { float32Maia3 } from './float32.js';
import { loadBase } from '../../../../tools/doppelmaia/base-model.js';
// The only ONNX Runtime bundle shipped with its matching WASM binary. The smaller
// wasm bundle intentionally excluded the emscripten runtime, so importing it here
// made every Maia model fail with "failed to load wasm" before any inference ran.
// Loaded lazily so the worker starts instantly and the ~28 MB runtime is only
// fetched when a model is actually selected.
let ort = null;
let provider = 'wasm';
const ORT_MODULE = '../lc0/dist/ort.webgpu.bundle.min.mjs';

async function loadOrt() {
	if(ort) return ort;
	const module = await import(ORT_MODULE);
	module.env.wasm.numThreads = 1;
	module.env.wasm.wasmPaths = new URL('../lc0/dist/', import.meta.url).href;
	ort = module;
	return ort;
}

const DB_NAME = 'MaiaModels';
const STORE_NAME = 'models';
const MODEL_KEY = 'maia-rapid-model';

function isCompatibleModelCache(data, expectedUrl, expectedVersion) {
	return data.url === expectedUrl && data.version === expectedVersion;
}

function openDB() {
	return new Promise((resolve, reject) => {
		const request = indexedDB.open(DB_NAME, 1);
		request.onerror = () => reject(request.error);
		request.onsuccess = () => resolve(request.result);
		request.onupgradeneeded = (event) => {
			const db = event.target.result;
			if(!db.objectStoreNames.contains(STORE_NAME))
				db.createObjectStore(STORE_NAME, { keyPath: 'id' });
		};
	});
}

async function getCachedModel(modelUrl, modelVersion) {
	const db = await openDB();
	try {
		const tx = db.transaction([STORE_NAME], 'readonly');
		const store = tx.objectStore(STORE_NAME);

		const data = await new Promise((resolve, reject) => {
			const req = store.get(MODEL_KEY);
			req.onsuccess = () => resolve(req.result || null);
			req.onerror = () => reject(req.error);
		});

		if(!data) return null;

		if(!isCompatibleModelCache(data, modelUrl, modelVersion)) {
			const rwTx = db.transaction([STORE_NAME], 'readwrite');
			rwTx.objectStore(STORE_NAME).delete(MODEL_KEY);
			return null;
		}

		return await data.data.arrayBuffer();
	} finally {
		db.close();
	}
}

async function storeModel(modelUrl, modelVersion, buffer) {
	const db = await openDB();
	try {
		const tx = db.transaction([STORE_NAME], 'readwrite');
		const store = tx.objectStore(STORE_NAME);

		await new Promise((resolve, reject) => {
			store.put({
				id: MODEL_KEY,
				url: modelUrl,
				version: modelVersion,
				data: new Blob([buffer]),
				timestamp: Date.now(),
				size: buffer.byteLength
			});
			tx.oncomplete = () => resolve();
			tx.onabort = () => reject(tx.error || new Error('Maia model cache transaction aborted'));
			tx.onerror = () => reject(tx.error || new Error('Could not cache Maia model'));
		});
	} finally {
		db.close();
	}
}

let session = null;
let modelUrl = null;
let modelVersion = null;
let tokenChannels;

// ONNX Runtime exposes metadata as an array in current releases and as a name-keyed
// record in older ones; support both instead of assuming `.find` exists.
function inputByName(runtime, name) {
	const meta = runtime?.inputMetadata;
	if(!meta) return undefined;
	if(Array.isArray(meta)) return meta.find(item => item?.name === name);
	return meta[name];
}

async function initSession(buffer, bundled = true) {
	const runtime = await loadOrt();
	// Preserve the bundled weights, but avoid half-precision GPU accumulation.
	if(provider === 'webgpu' && bundled) buffer = float32Maia3(new Uint8Array(buffer));
	const created = await runtime.InferenceSession.create(buffer, {
		executionProviders: [provider]
	});
	try {
		const input = inputByName(created, 'tokens');
		// Metadata is authoritative when present; when a runtime omits it, infer the
		// board width from the first successful inference instead of refusing the model.
		let detectedChannels;
		if(input) {
			if(!input.isTensor || input.type !== 'float32' || input.shape?.length !== 3 || input.shape[1] !== 64
				|| ![12, 96].includes(input.shape?.[2]))
				throw new Error('The ONNX file needs supported Maia 3 board inputs, Elo inputs and policy and value outputs.');
			detectedChannels = input.shape[2];
		} else {
			detectedChannels = undefined;
		}
		if(!created.inputNames.includes('tokens') || !created.inputNames.includes('elo_self') || !created.inputNames.includes('elo_oppo')
			|| !created.outputNames.includes('logits_move') || !created.outputNames.includes('logits_value'))
			throw new Error('The ONNX file needs supported Maia 3 board inputs, Elo inputs and policy and value outputs.');
		if(session && typeof session.release === 'function') {
			try { await session.release(); } catch(_) { /* previous session already closed */ }
		}
		session = created;
		tokenChannels = detectedChannels;
	} catch(err) {
		if(typeof created.release === 'function') {
			try { await created.release(); } catch(_) { /* ignore release failure */ }
		}
		throw err;
	}
}

self.onmessage = async (e) => {
	const msg = e.data;

	try {
		switch(msg.type) {
			case 'init': {
				modelUrl = msg.modelUrl;
				modelVersion = msg.modelVersion;
				postMessage({ type: 'status', status: 'loading' });
				if(!['wasm', 'webgpu'].includes(msg.provider || 'wasm')) throw new Error('Invalid Maia 3 inference provider.');
				provider = msg.provider || 'wasm';
				if(msg.modelId) {
					const buffer = msg.modelId === 'base' ? await loadBase() : await (await getPersonalModel(msg.modelId)).file.arrayBuffer();
					await initSession(buffer, false);
					if(!session.inputNames.includes('tokens') || !session.outputNames.includes('logits_move')
						|| !session.outputNames.includes('logits_value')) throw new Error('The uploaded ONNX file is not a compatible Maia 3 network.');
					postMessage({ type: 'status', status: 'ready', tokenChannels });
					break;
				}

				const buffer = await getCachedModel(modelUrl, modelVersion);

				if(buffer) {
					await initSession(buffer);
					postMessage({ type: 'status', status: 'ready', tokenChannels });
				}else{
					postMessage({ type: 'status', status: 'no-cache' });
				}
				break;
			}

			case 'download': {
				postMessage({ type: 'status', status: 'downloading' });
				postMessage({ type: 'progress', progress: 0 });

				const response = await fetch(modelUrl);
				if(!response.ok) throw new Error('Failed to fetch model');

				let buffer;

				if(response.body && typeof response.body.getReader === 'function') {
					const reader = response.body.getReader();
					const contentLength = +(response.headers.get('Content-Length') || 0);
					const chunks = [];
					let receivedLength = 0;
					let lastReportedProgress = 0;

					while(true) {
						const { done, value } = await reader.read();
						if(done) break;

						chunks.push(value);
						receivedLength += value.length;

						if(contentLength > 0) {
							const currentProgress = Math.floor((receivedLength / contentLength) * 100);
							if(currentProgress >= lastReportedProgress + 10) {
								postMessage({ type: 'progress', progress: currentProgress });
								lastReportedProgress = currentProgress;
							}
						}
					}

					buffer = new Uint8Array(receivedLength);
					let position = 0;

					for(const chunk of chunks) {
						buffer.set(chunk, position);
						position += chunk.length;
					}
					chunks.length = 0;
				}else{
					buffer = new Uint8Array(await response.arrayBuffer());
				}

				await storeModel(modelUrl, modelVersion, buffer.buffer);
				await initSession(buffer.buffer);

				postMessage({ type: 'progress', progress: 100 });
				postMessage({ type: 'status', status: 'ready', tokenChannels });
				break;
			}

			case 'inference': {
				if(!session) {
					postMessage({
						type: 'error',
						message: 'Model not initialized',
						id: msg.id
					});
					return;
				}

				const { id, tokens, eloSelfs, eloOppos, batchSize } = msg;
				// If metadata was unavailable, derive the width from the buffer itself.
				const bytesPerBoard = batchSize > 0 ? tokens.byteLength / batchSize : 0;
				const width = tokenChannels ?? (bytesPerBoard === 64 * 96 * 4 ? 96 : bytesPerBoard === 64 * 12 * 4 ? 12 : 0);
				if(!Number.isInteger(batchSize) || batchSize < 1 || ![12, 96].includes(width)
					|| tokens.byteLength !== batchSize * 64 * width * 4
					|| eloSelfs.byteLength !== batchSize * 4 || eloOppos.byteLength !== batchSize * 4)
					throw new Error('Maia 3 inference inputs do not match the loaded model.');

				const runtime = await loadOrt();
				const feeds = {
					tokens: new runtime.Tensor('float32', new Float32Array(tokens), [batchSize, 64, width]),
					elo_self: new runtime.Tensor('float32', new Float32Array(eloSelfs), [batchSize]),
					elo_oppo: new runtime.Tensor('float32', new Float32Array(eloOppos), [batchSize])
				};

				let result;
				try {
					result = await session.run(feeds);
					// Only latch and publish the inferred width after session.run succeeds,
					// so a 12<->96 fallback retry is never blocked by an unverified guess.
					if(tokenChannels !== width) {
						tokenChannels = width;
						postMessage({ type: 'status', status: 'ready', tokenChannels });
					}

					const logitsMove = new Float32Array(result.logits_move.data);
					const logitsValue = new Float32Array(result.logits_value.data);

					postMessage(
						{
							type: 'inference-result',
							id,
							logitsMove: logitsMove.buffer,
							logitsValue: logitsValue.buffer
						},
						[logitsMove.buffer, logitsValue.buffer]
					);
				} finally {
					Object.values(feeds).forEach(tensor => tensor.dispose());
					if(result) Object.values(result).forEach(tensor => tensor.dispose());
				}
				break;
			}
		}
	} catch(err) {
		postMessage({
			type: 'error',
			message: err.message || 'Unknown worker error',
			id: msg.id
		});
	}
};