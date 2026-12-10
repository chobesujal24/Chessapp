import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { MessageChannel } from 'node:worker_threads';

const root = 'app/src/main/assets/maia/';

test('legacy converter tree is page-owned and cleans up its children', async () => {
  const source = await readFile(`${root}app/assets/engines/lc0/worker-tree.js`, 'utf8');
  const legacy = await readFile(`${root}tools/doppelmaia/legacy-inference.js`, 'utf8');
  const worker = await readFile(`${root}tools/doppelmaia/legacy-inference-worker.js`, 'utf8');
  assert.match(legacy, /createWorkerTree\(new URL\('\.\/legacy-inference-worker\.js'/);
  assert.match(worker, /installWorkerProxy\(\)/);
  const created = [];
  class FakeWorker {
    constructor(url, options) { this.url = url; this.options = options; this.listeners = []; this.stopped = false; created.push(this); }
    addEventListener(type, fn) { if (type === 'message') this.listeners.push(fn); }
    terminate() { this.stopped = true; }
    postMessage() {}
    receive(data) { for (const fn of this.listeners) fn({ data, stopImmediatePropagation() {} }); }
  }
  const oldWorker = globalThis.Worker, oldDocument = globalThis.document;
  globalThis.Worker = FakeWorker; globalThis.document = {baseURI: 'https://example.test/maia/tools/doppelmaia/inference.html'};
  try {
    const module = await import(`data:text/javascript;base64,${Buffer.from(source).toString('base64')}`);
    const rootWorker = module.createWorkerTree(new URL('https://example.test/maia/tools/doppelmaia/legacy-inference-worker.js'), {type:'module'});
    assert.equal(new URL(rootWorker.url).searchParams.get('workerTree'), '1');
    const channel = new MessageChannel();
    rootWorker.receive({ type: 'lc0-create-worker', url: 'https://example.test/maia/app/assets/engines/lc0/converter-worker.js?workerTree=1', options: {type:'module'}, port: channel.port2 });
    assert.equal(created.length, 2);
    assert.equal(new URL(created[1].url).searchParams.get('workerTree'), '1');
    rootWorker.terminate();
    assert.ok(created.every(w => w.stopped));
    channel.port1.close();
  } finally { globalThis.Worker = oldWorker; globalThis.document = oldDocument; }
});
