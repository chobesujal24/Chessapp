import {test} from 'node:test';
import assert from 'node:assert/strict';
import {trainingBoard} from '../../../app/src/main/assets/maia/tools/doppelmaia/training-board.js';
test('renders FEN and highlights move endpoints, rejecting malformed boards',()=>{
    const board=trainingBoard('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1','e2e4');
    assert.equal(board.length,64); assert.equal(board[0].piece,'♜'); assert.equal(board[60].piece,'♔');
    assert.equal(board.filter(c=>c.highlight).length,2); assert.equal(board.filter(c=>c.dark).length,32);
    assert.equal(trainingBoard('99/8/8/8/8/8/8/8 w - - 0 1','e2e4'),null);
});
