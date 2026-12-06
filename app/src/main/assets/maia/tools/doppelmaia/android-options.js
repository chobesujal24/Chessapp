import { openingSamples, shapeSquares } from './objectives.js';
import { validatePersonality } from './personality.js';

// Validated before starting a worker; the worker independently validates too.
export function trainingRequest(input) {
    const { source, goal: requestedGoal, method, provider, elo, limit, epochs, learningRate, batchSize, patience, featureSize, anchor, seed, useHistory } = input;
    if (!['games', 'personality'].includes(source) || !['adapter', 'full'].includes(method) || !['wasm', 'webgpu'].includes(provider)) throw new Error('Choose a supported source, method and compute provider.');
    if (method === 'full' && provider !== 'webgpu') throw new Error('Full Maia 3 training requires WebGPU.');
    const goal = source === 'personality' ? 'personality' : requestedGoal;
    if (!(source === 'personality' ? goal === 'personality' : ['imitate', 'opening', 'shape'].includes(goal))) throw new Error('Invalid training goal.');
    const maxPositions = method === 'adapter' ? 10000 : 50000;
    if (!Number.isInteger(limit) || limit < 2 || limit > maxPositions || !Number.isInteger(elo) || elo < 600 || elo > 2600 || !Number.isInteger(epochs) || epochs < 1 || epochs > 100) throw new Error(`Choose Elo 600–2600, epochs 1–100, and 2–${maxPositions} positions.`);
    if (!Number.isFinite(learningRate) || learningRate <= 0 || learningRate > (method === 'full' ? 0.001 : 0.1) || !Number.isInteger(batchSize) || batchSize < 1 || batchSize > 32 || !Number.isInteger(patience) || patience < 1 || patience > 100 || !Number.isInteger(seed) || seed < 0 || seed > 0xffffffff || ![64, 512].includes(featureSize)) throw new Error('Check learning rate, batch size, patience, seed and feature size.');
    if (goal === 'imitate' && (!Number.isFinite(anchor) || anchor < 0 || anchor > 1)) throw new Error('Invalid base preference balance.');
    if (goal === 'opening') openingSamples(input.opening);
    if (goal === 'shape') shapeSquares(input.squares);
    const personality = goal === 'personality' ? validatePersonality(input.personality) : undefined;
    return { type: 'train', provider, elo, goal, opening: input.opening, squares: input.squares, personality, personalityId: input.personalityId,
        options: { method, epochs, learningRate, batchSize, patience, baseAnchor: goal === 'imitate' ? anchor : 0, featureSize, seed, useHistory: method === 'full' && !!useHistory } };
}
export function preparationOptions(input) {
    const { limit, validationFraction, seed, skipFirstPlies, maxPerGame } = input;
    if (!Number.isInteger(limit) || limit < 2 || limit > 50000 || ![0.2, 0.3].includes(validationFraction) || !Number.isInteger(seed) || seed < 0 || seed > 0xffffffff || !Number.isInteger(skipFirstPlies) || skipFirstPlies < 0 || skipFirstPlies > 100 || !Number.isInteger(maxPerGame) || maxPerGame < 1 || maxPerGame > 1000) throw new Error('Check data preparation limits.');
    return { maxPositions: limit, validationFraction, seed, skipFirstPlies, maxPerGame };
}
export function predictionElos(self, opponent) {
    if (!Number.isInteger(self) || self < 600 || self > 2600 || !Number.isInteger(opponent) || opponent < 600 || opponent > 2600) throw new Error('Choose both prediction ratings from 600 to 2600.');
    return [self, opponent];
}
