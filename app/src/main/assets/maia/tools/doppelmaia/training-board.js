const pieces = {K:'♔',Q:'♕',R:'♖',B:'♗',N:'♘',P:'♙',k:'♚',q:'♛',r:'♜',b:'♝',n:'♞',p:'♟'};
/** FEN is display-only here; the data worker separately validates chess legality. */
export function trainingBoard(fen, move) {
    if(typeof fen !== 'string') return null;
    const ranks=fen.split(' ')[0].split('/'); if(ranks.length!==8) return null;
    const result=[];
    for(let rank=0;rank<8;rank++) {
        const row=[];
        for(const char of ranks[rank]) {
            if(/[1-8]/.test(char)) row.push(...Array(Number(char)).fill(''));
            else if(pieces[char]) row.push(pieces[char]); else return null;
        }
        if(row.length!==8) return null;
        for(let file=0;file<8;file++) {
            const square=String.fromCharCode(97+file)+(8-rank);
            result.push({piece:row[file], dark:(rank+file)%2===1, highlight:typeof move==='string' && (move.slice(0,2)===square || move.slice(2,4)===square)});
        }
    }
    return result;
}
