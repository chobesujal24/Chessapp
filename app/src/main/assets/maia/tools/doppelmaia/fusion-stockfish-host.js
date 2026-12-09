import { FusionStockfish } from './fusion-stockfish.js';
let engine = null;
window.fusionSearch = request => {
    try {
        if (!engine) engine = new FusionStockfish(
            (id, line) => FusionStockfishAndroid.line(id, line),
            message => { engine = null; FusionStockfishAndroid.failure(message); }
        );
        engine.search(request);
    } catch (error) {
        FusionStockfishAndroid.failure(String(error?.message || error));
    }
};
window.fusionCancel = id => engine?.cancel(id);
window.fusionClose = () => { engine?.close(); engine = null; };
FusionStockfishAndroid.ready();
