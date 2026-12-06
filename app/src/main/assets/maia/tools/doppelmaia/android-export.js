// Android's document picker supplies the destination; chunks avoid a model-sized base64 allocation.
let nextId = 0;
const pending = new Map();
window.maiaExportReady = (id, selected) => { const done = pending.get(id); if (done) { pending.delete(id); done(selected); } };
export async function exportBlob(blob, name, mime) {
    if (!(blob instanceof Blob) || !blob.size || blob.size > 128 * 1024 * 1024) throw new Error('Export must be between 1 byte and 128 MiB.');
    const id = ++nextId;
    const selected = await new Promise((resolve, reject) => {
        pending.set(id, resolve);
        if (!MaiaAndroid.beginExport(id, name, mime)) { pending.delete(id); reject(new Error('Another export is active.')); }
    });
    if (!selected) return false;
    let failure;
    try {
        for (let offset = 0; offset < blob.size; offset += 192 * 1024) {
            const bytes = new Uint8Array(await blob.slice(offset, offset + 192 * 1024).arrayBuffer());
            let binary = '';
            for (let i = 0; i < bytes.length; i += 8192) binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
            const error = MaiaAndroid.writeExport(id, btoa(binary));
            if (error) throw new Error(error);
        }
    } catch (e) { failure = e; }
    const error = MaiaAndroid.finishExport(id);
    if (failure) throw new Error(`${failure.message} The selected file may be incomplete.`);
    if (error) throw new Error(`${error} The selected file may be incomplete.`);
    return true;
}
