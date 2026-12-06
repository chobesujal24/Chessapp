import test from 'node:test';
import assert from 'node:assert/strict';
globalThis.window = {};
const written = [];
let pick = true, finishCount = 0, failWrite = false;
globalThis.MaiaAndroid = {
    beginExport(id) { queueMicrotask(() => window.maiaExportReady(id, pick)); return true; },
    writeExport(id, data) { if(failWrite) return 'Storage full'; written.push(Buffer.from(data, 'base64')); return ''; },
    finishExport() { finishCount++; return ''; }
};
const {exportBlob} = await import('../../../app/src/main/assets/maia/tools/doppelmaia/android-export.js');
test('writes large exports in bounded chunks and preserves bytes', async () => {
    const data = Buffer.alloc(430000); for(let i=0;i<data.length;i++) data[i] = i % 251;
    assert.equal(await exportBlob(new Blob([data]), 'model.onnx', 'application/octet-stream'), true);
    assert.equal(written.length, 3); assert.deepEqual(Buffer.concat(written), data); assert.equal(finishCount, 1);
});
test('cancellation does not write and storage errors close the stream', async () => {
    pick = false; assert.equal(await exportBlob(new Blob(['abc']), 'data.json', 'application/json'), false);
    assert.equal(finishCount, 1); pick = true; failWrite = true;
    await assert.rejects(exportBlob(new Blob(['abc']), 'data.json', 'application/json'), /Storage full.*incomplete/);
    assert.equal(finishCount, 2); failWrite = false;
});
test('rejects empty exports before opening the picker', async () => {
    await assert.rejects(exportBlob(new Blob([]), 'data.json', 'application/json'), /128 MiB/);
});
