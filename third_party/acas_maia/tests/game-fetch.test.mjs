import {test} from 'node:test';
import assert from 'node:assert/strict';
import {collectGames, gameFetchOptions} from '../../../app/src/main/assets/maia/tools/doppelmaia/game-fetch.js';
const pgn = n => `[Event "Game ${n}"]\n[White "player"]\n[Black "other"]\n\n1. e4 e5 1-0`;
const response = data => ({ok:true,status:200,text:async()=>typeof data === 'string' ? data : JSON.stringify(data)});
test('validates public collection options without accepting URLs or invalid dates', () => {
    for (const username of ['https://example.com', '../foo', 'a b', '']) assert.throws(()=>gameFetchOptions({site:'lichess', username, max:20}));
    assert.throws(()=>gameFetchOptions({site:'lichess',username:'abc',max:5001}));
    assert.throws(()=>gameFetchOptions({site:'lichess',username:'abc',max:2,since:'2025-02-30'}));
    assert.throws(()=>gameFetchOptions({site:'chesscom',username:'abc',max:2,category:'classical'}));
});
test('Lichess collection filters variants and preserves public PGN', async () => {
    const lines=[{id:'1',variant:'standard',status:'mate',speed:'rapid',pgn:pgn(1)},{id:'2',variant:'atomic',status:'mate',speed:'rapid',pgn:pgn(2)}];
    const result=await collectGames({site:'lichess',username:'player',max:10,category:'rapid'}, {fetcher:async url => { assert.ok(url.startsWith('/maia/games.download?')); return response(lines.map(JSON.stringify).join('\n')); }});
    assert.equal(result.count,1); assert.equal(result.skipped,1); assert.match(result.text,/Game 1/); assert.equal(result.partial,false);
});
test('Chess.com constructs its own proxy routes, filters and caps games', async () => {
    const requests=[];
    const fetcher=async url => {requests.push(url); const q=new URL(url,'https://local.test').searchParams;
        if(q.get('path')==='archives') return response({archives:['https://api.chess.com/pub/player/player/games/2025/01','https://api.chess.com/pub/player/player/games/2025/02']});
        return response({games:[{url:'game-1',pgn:pgn(1),rules:'chess',time_class:'rapid',end_time:1738368000},{url:'game-2',pgn:pgn(2),rules:'chess',time_class:'blitz',end_time:1738368001}]}); };
    const result=await collectGames({site:'chesscom',username:'player',max:1,category:'rapid'}, {fetcher});
    assert.equal(result.count,1); assert.equal(requests.length,2); assert.equal(new URL(requests[1],'https://local.test').searchParams.get('month'),'02');
});
test('rejects hostile archive links and keeps partial games on later failure', async () => {
    await assert.rejects(collectGames({site:'chesscom',username:'player',max:10},{fetcher:async()=>response({archives:['https://evil.example/pub/player/player/games/2025/01']})}),/Unexpected archive/);
    let calls=0;
    const result=await collectGames({site:'chesscom',username:'player',max:10},{fetcher:async()=>{
        if(++calls===1) return response({archives:['https://api.chess.com/pub/player/player/games/2025/01','https://api.chess.com/pub/player/player/games/2025/02']});
        if(calls===2) return response({games:[{url:'g1',pgn:pgn(1),rules:'chess',time_class:'rapid',end_time:1738368000}]});
        return {ok:false,status:429}; }});
    assert.equal(result.count,1); assert.equal(result.partial,true); assert.match(result.warning,/rate limiting/);
});
test('Lichess streaming keeps completed games when stopped', async () => {
    const controller=new AbortController();
    const record=JSON.stringify({id:'one',variant:'standard',status:'mate',speed:'blitz',pgn:pgn(1)})+'\n';
    let reads=0;
    const body=new ReadableStream({pull(ctrl) { if(reads++ === 0) ctrl.enqueue(new TextEncoder().encode(record)); else { controller.abort(); ctrl.error(new DOMException('Aborted','AbortError')); } }});
    const result=await collectGames({site:'lichess',username:'player',max:10}, {signal:controller.signal,fetcher:async()=>({ok:true,status:200,body})});
    assert.equal(result.count,1); assert.equal(result.partial,true); assert.match(result.warning,/stopped/);
});
