import test from 'node:test';
import assert from 'node:assert/strict';
import { trainingRequest, preparationOptions, predictionElos } from '../../../app/src/main/assets/maia/tools/doppelmaia/android-options.js';
import { personalityPresets, personalityTraits } from '../../../app/src/main/assets/maia/tools/doppelmaia/personality.js';
const basic = { source:'games', goal:'imitate', method:'adapter', provider:'wasm', elo:1500, limit:1000, epochs:10, learningRate:0.005, batchSize:32, patience:8, featureSize:512, anchor:0.5, seed:42, useHistory:false };
test('training requests preserve settings and keep validation boundaries', () => {
    const result = trainingRequest(basic);
    assert.equal(result.goal, 'imitate'); assert.equal(result.options.baseAnchor, 0.5); assert.equal(result.options.featureSize, 512);
    assert.deepEqual(preparationOptions({limit:1000, validationFraction:.3, seed:10, skipFirstPlies:4, maxPerGame:100}), {maxPositions:1000, validationFraction:.3, seed:10, skipFirstPlies:4, maxPerGame:100});
    for (const override of [{limit:10001}, {elo:599}, {batchSize:33}, {learningRate:0}, {seed:-1}, {anchor:1.1}]) assert.throws(() => trainingRequest({...basic, ...override}));
    assert.throws(() => preparationOptions({limit:100, validationFraction:0, seed:42, skipFirstPlies:0, maxPerGame:2}));
    assert.throws(() => trainingRequest({...basic, method:'full'}), /WebGPU/);
    assert.equal(trainingRequest({...basic, method:'full', provider:'webgpu', learningRate:.00001, useHistory:true}).options.useHistory, true);
});
test('opening and shape objectives validate moves and do not use imitation anchor', () => {
    const opening = trainingRequest({...basic, goal:'opening', opening:'1. e4 e5 2. Nf3 Nc6'});
    assert.equal(opening.options.baseAnchor, 0); assert.equal(opening.opening, '1. e4 e5 2. Nf3 Nc6');
    assert.throws(() => trainingRequest({...basic, goal:'opening', opening:'1. e5 e5'}));
    assert.equal(trainingRequest({...basic, goal:'shape', squares:'d4 e4'}).options.baseAnchor, 0);
    assert.throws(() => trainingRequest({...basic, goal:'shape', squares:'d1 d1'}));
});
test('all curated personalities expose every editable trait', () => {
    assert.equal(personalityPresets.length, 18); assert.equal(personalityTraits.length, 20);
    for (const preset of personalityPresets) {
        const result = trainingRequest({...basic, source:'personality', personalityId:preset.id, personality:{strength:preset.strength, weights:preset.weights}});
        assert.equal(result.goal, 'personality'); assert.equal(result.options.baseAnchor, 0); assert.equal(Object.keys(result.personality.weights).length, 20);
    }
    const p=personalityPresets[0];
    assert.throws(() => trainingRequest({...basic, source:'personality', personality:{strength:4, weights:p.weights}}));
    assert.throws(() => trainingRequest({...basic, goal:'personality'}));
});
test('prediction Elo controls are independently validated', () => {
    assert.deepEqual(predictionElos(600,2600),[600,2600]);
    assert.throws(() => predictionElos(1500,2601)); assert.throws(() => predictionElos(NaN,1500));
});
