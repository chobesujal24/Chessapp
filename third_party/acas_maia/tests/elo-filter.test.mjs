import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ratingSummary,filterDatasetElo} from '../../../app/src/main/assets/maia/tools/doppelmaia/elo-filter.js';
const data={player:'me',gameRatings:{a:1000,b:1100,c:1300},train:{gameIds:['a','c','missing'],samples:[{gameId:'a',gameIndex:0},{gameId:'c',gameIndex:1},{gameId:'missing',gameIndex:2}]},validation:{gameIds:['b'],samples:[{gameId:'b',gameIndex:0}]}};
test('rating filter uses player game ratings, maintains split, reindexes, and excludes unrated',()=>{
    assert.deepEqual(ratingSummary(data),{rated:3,missing:1,minimum:1000,maximum:1300});
    const filtered=filterDatasetElo(data,1050,50); assert.deepEqual(filtered.train.gameIds,['a']); assert.deepEqual(filtered.validation.gameIds,['b']); assert.equal(filtered.playerElo,1050); assert.equal(filtered.train.samples[0].gameIndex,0); assert.equal(data.train.samples.length,3);
});
test('rating ranges with no held-out games fail instead of silently leaking',()=>{
    assert.throws(()=>filterDatasetElo(data,1300,10),/both training and validation/);
    assert.throws(()=>filterDatasetElo(data,0,100),/target Elo/);
});
