// Saved games are opt-in. This stores only checked, prepared positions, not raw files.
function open() {
    return new Promise((resolve, reject) => {
        const req = indexedDB.open('acas-android-maia-training-data', 1);
        req.onupgradeneeded = () => req.result.createObjectStore('datasets');
        req.onerror = () => reject(req.error);
        req.onsuccess = () => resolve(req.result);
    });
}
async function transact(mode, action) {
    const db = await open();
    try {
        return await new Promise((resolve, reject) => {
            const tx = db.transaction('datasets', mode), req = action(tx.objectStore('datasets'));
            let result;
            req.onsuccess = () => { result = req.result; };
            tx.oncomplete = () => resolve(result);
            tx.onerror = () => reject(tx.error || req.error || new Error('Saved data unavailable.'));
            tx.onabort = () => reject(tx.error || new Error('Storage cancelled.'));
        });
    } finally { db.close(); }
}
export const saveDataset = data => transact('readwrite', store => store.put(data, 'latest'));
export const loadDataset = () => transact('readonly', store => store.get('latest'));
export const clearDataset = () => transact('readwrite', store => store.delete('latest'));
