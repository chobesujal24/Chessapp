import assert from 'node:assert/strict';
import test from 'node:test';
import { adapterForward, cpuAdapterStep, emptyAdapter } from '../tools/doppelmaia/adapter-learning.js';
import { adapterSize, moveCount, halfToFloat } from '../tools/doppelmaia/maia3-model.js';
import { openingSamples, shapeSquares, shapeRewards, objectiveTargets } from '../tools/doppelmaia/objectives.js';

test('upstream Maia 3 CPU adapter performs gradient descent on policy loss', () => {
    const policy = emptyAdapter();
    const sample = { features: new Float32Array(adapterSize).fill(0.25), legal: [1, 200],
        base: [0.2, -0.5], target: 1, targets: [0, 1] };
    assert.deepEqual(adapterForward(policy, sample).logits, sample.base);
    const index = 2 * moveCount + 200, h = 0.001;
    policy.matrix[index] = h;
    const plus = adapterForward(policy, sample).loss;
    policy.matrix[index] = -h;
    const minus = adapterForward(policy, sample).loss;
    policy.matrix[index] = 0;
    const initial = adapterForward(policy, sample).loss;
    cpuAdapterStep(policy, [sample], 0.01);
    assert.ok(Math.abs(-policy.matrix[index] / 0.01 - (plus - minus) / (2 * h)) < 1e-6);
    assert.ok(adapterForward(policy, sample).loss < initial);
    assert.equal(policy.bias[0], 0);
    assert.equal(halfToFloat(0x3c00), 1);
});

test('upstream opening and board-shape objectives remain legal and mover-relative', () => {
    const line = openingSamples('1. e4 e5 2. Nf3 Nc6');
    assert.deepEqual(line.map(sample => sample.move), ['e2e4', 'e7e5', 'g1f3', 'b8c6']);
    assert.throws(() => openingSamples('1. e4 e9'), /Invalid opening/);
    assert.throws(() => shapeSquares('e4 e4'), /distinct/);
    const white = shapeRewards(line[0], ['e4']), black = shapeRewards(line[1], ['e4']);
    assert.equal(white[line[0].legalMoves.indexOf('e2e4')], 1);
    assert.equal(black[line[1].legalMoves.indexOf('e7e5')], 1);
    const targets = objectiveTargets([0, 0], 0, [0, 1]);
    assert.ok(targets[1] > 0.74);
    assert.ok(Math.abs(targets.reduce((a, b) => a + b) - 1) < 1e-12);
});
