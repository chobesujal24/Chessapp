const EXPECTED = '405bf76c15727dad8728b352c06a8f3c1b80fb2760e8d666b32485c63d75b856';
const open = () => new Promise((resolve, reject) => {
    const req = indexedDB.open('acas-android-maia-base', 1);
    req.onupgradeneeded = () => req.result.createObjectStore('files');
    req.onerror = () => reject(req.error);
    req.onsuccess = () => resolve(req.result);
});
export async function saveBase(file) {
    if (!file || file.size < 40_000_000 || file.size > 60_000_000) throw new Error('Select the original Maia 3 base ONNX file (about 44 MiB).');
    const buffer = await file.arrayBuffer();
    const digest = [...new Uint8Array(await crypto.subtle.digest('SHA-256', buffer))].map(x => x.toString(16).padStart(2,'0')).join('');
    if (digest !== EXPECTED) throw new Error('This is not the supported Maia 3 base model (SHA-256 mismatch).');
    const db = await open();
    try { await new Promise((resolve, reject) => {
        const tx = db.transaction('files','readwrite'); tx.objectStore('files').put(new Blob([buffer]), 'base');
        tx.oncomplete = resolve; tx.onerror = () => reject(tx.error); tx.onabort = () => reject(tx.error || new Error('Storage cancelled'));
    }); } finally { db.close(); }
}
export async function loadBase() {
    const db = await open();
    try {
        const blob = await new Promise((resolve, reject) => {
            const request = db.transaction('files').objectStore('files').get('base');
            request.onsuccess = () => resolve(request.result); request.onerror = () => reject(request.error);
        });
        if (!(blob instanceof Blob)) throw new Error('Import the Maia 3 base model first.');
        return await blob.arrayBuffer();
    } finally { db.close(); }
}

export async function hasBase() {
    const db = await open();
    try { return await new Promise((resolve, reject) => {
        const request = db.transaction('files').objectStore('files').get('base');
        request.onsuccess = () => resolve(request.result instanceof Blob);
        request.onerror = () => reject(request.error);
    }); } finally { db.close(); }
}
