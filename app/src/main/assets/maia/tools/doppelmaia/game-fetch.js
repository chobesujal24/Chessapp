// Public game collection. The Android host permits only the two fixed API
// endpoints and independently validates every parameter; no credentials used.
const userPattern = /^[A-Za-z0-9_-]{1,64}$/;
const categories = new Set(['all', 'bullet', 'blitz', 'rapid', 'classical']);
export function gameFetchOptions(input) {
    const { site, username, category = 'all' } = input;
    const max = Number(input.max);
    if (!['lichess', 'chesscom'].includes(site) || !userPattern.test(username) || !categories.has(category) ||
        !Number.isInteger(max) || max < 1 || max > 5000) throw new Error('Choose a site, username and 1–5,000 games.');
    if (site === 'chesscom' && category === 'classical') throw new Error('Chess.com has no classical category.');
    const date = (value, end) => {
        if (!value) return undefined;
        const time = Date.parse(value + 'T00:00:00Z');
        if (!Number.isFinite(time) || new Date(time).toISOString().slice(0, 10) !== value) throw new Error('Choose valid dates.');
        return time + (end ? 86399999 : 0);
    };
    const since = date(input.since, false), until = date(input.until, true);
    if (since !== undefined && until !== undefined && since > until) throw new Error('From date must be before through date.');
    return { site, username, category, max, since, until };
}
function proxy(options, path, extra = {}) {
    const query = new URLSearchParams({site: options.site, user: options.username, path, ...extra});
    return `/maia/games.download?${query}`;
}
async function fetchResponse(url, signal, fetcher) {
    const response = await fetcher(url, {signal, credentials:'omit', cache:'no-store'});
    if (!response.ok) throw new Error(response.status === 429 ? 'The service is rate limiting requests. Please try later.' : response.status === 404 ? 'Player or archive not found.' : `Game service returned HTTP ${response.status}.`);
    return response;
}
async function fetchText(url, signal, fetcher) {
    const response = await fetchResponse(url, signal, fetcher);
    const text = await response.text();
    if (text.length > 32 * 1024 * 1024) throw new Error('A response exceeded 32 MiB. Choose fewer games or a smaller date range.');
    return text;
}
async function* fetchLines(url, signal, fetcher) {
    const response = await fetchResponse(url, signal, fetcher);
    if (!response.body) {
        const text = await response.text();
        if (text.length > 32 * 1024 * 1024) throw new Error('Game response is too large.');
        yield* text.split(/\r?\n/); return;
    }
    const reader = response.body.getReader(), decoder = new TextDecoder('utf-8', {fatal:true});
    let pending='', bytes=0, complete=false;
    try {
        while(true) {
            if(signal?.aborted) throw new DOMException('Cancelled','AbortError');
            const {done,value}=await reader.read();
            if(done) { pending += decoder.decode(); complete=true; break; }
            bytes += value.byteLength; if(bytes > 32 * 1024 * 1024) throw new Error('Game response is too large.');
            pending += decoder.decode(value,{stream:true});
            let end; while((end=pending.indexOf('\n')) >= 0) { yield pending.slice(0,end).replace(/\r$/,''); pending=pending.slice(end+1); }
            if(pending.length > 2 * 1024 * 1024) throw new Error('A streamed game is unexpectedly large.');
        }
        if(pending.trim()) yield pending;
    } finally { if(!complete) await reader.cancel().catch(()=>{}); reader.releaseLock(); }
}
export async function collectGames(input, {signal, onProgress = () => {}, fetcher = fetch} = {}) {
    const options = gameFetchOptions(input), games = [], seen = new Set();
    let bytes = 0, skipped = 0;
    const add = (id, pgn) => {
        if (typeof id !== 'string' || !id || typeof pgn !== 'string' || !pgn.trim().startsWith('[') || !/\]\s*(?:\{[^}]*\}\s*)*\d+\./.test(pgn)) { skipped++; return; }
        if (seen.has(id)) { skipped++; return; }
        const text = pgn.trim() + '\n\n';
        bytes += new TextEncoder().encode(text).length;
        if (bytes > 100 * 1024 * 1024) throw new Error('The collected games exceed the 100 MiB import limit.');
        seen.add(id); games.push(text);
        if (games.length % 10 === 0 || games.length === 1) onProgress({count:games.length, skipped});
    };
    try {
        if (options.site === 'lichess') {
            const extra = {max: String(options.max), category:options.category};
            if (options.since !== undefined) extra.since = String(options.since);
            if (options.until !== undefined) extra.until = String(options.until);
            for await (const line of fetchLines(proxy(options, 'games', extra), signal, fetcher)) {
                if (!line.trim()) continue;
                const game = JSON.parse(line);
                if (game.error) throw new Error('Lichess could not export these games.');
                if (game.variant !== 'standard' || ['created','started'].includes(game.status) || options.category !== 'all' && game.speed !== options.category) { skipped++; continue; }
                add(game.id, game.pgn);
                if (games.length >= options.max) break;
            }
        } else {
            const listing = JSON.parse(await fetchText(proxy(options, 'archives'), signal, fetcher));
            if (!Array.isArray(listing.archives) || listing.archives.length > 1000) throw new Error('Invalid Chess.com archive list.');
            const months = listing.archives.map(address => {
                const url = new URL(address), match = /^\/pub\/player\/([A-Za-z0-9_-]{1,64})\/games\/(\d{4})\/(0[1-9]|1[0-2])$/.exec(url.pathname);
                if (url.origin !== 'https://api.chess.com' || url.search || url.hash || !match || match[1].toLowerCase() !== options.username.toLowerCase()) throw new Error('Unexpected archive address.');
                return {year:Number(match[2]), month:Number(match[3])};
            }).filter(({year, month}) => (options.since === undefined || Date.UTC(year,month,1) > options.since) && (options.until === undefined || Date.UTC(year,month-1,1) <= options.until)).sort((a,b) => b.year-a.year || b.month-a.month);
            for (const [index, month] of months.entries()) {
                if (signal?.aborted) throw new DOMException('Cancelled','AbortError');
                onProgress({count:games.length, skipped, archive:index + 1, archives:months.length});
                const data = JSON.parse(await fetchText(proxy(options, 'month', {year:String(month.year), month:String(month.month).padStart(2,'0')}), signal, fetcher));
                if (!Array.isArray(data.games)) throw new Error('Invalid Chess.com game archive.');
                for (const game of data.games.sort((a,b) => b.end_time-a.end_time)) {
                    const time = game.end_time * 1000;
                    if (!Number.isFinite(time) || game.rules !== 'chess' || options.category !== 'all' && game.time_class !== options.category || options.since !== undefined && time < options.since || options.until !== undefined && time > options.until) { skipped++; continue; }
                    add(game.url, game.pgn);
                    if (games.length >= options.max) break;
                }
                if (games.length >= options.max) break;
            }
        }
    } catch (error) {
        if (!games.length) throw error;
        return {text:games.join(''), count:games.length, skipped, partial:true, warning:error.name === 'AbortError' ? 'Collection stopped early.' : error.message};
    }
    if (!games.length) throw new Error('No public completed standard games matched. Try a wider date range or another category.');
    return {text:games.join(''), count:games.length, skipped, partial:false};
}
