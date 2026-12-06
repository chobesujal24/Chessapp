// Draw only measured values. The two axes are independently scaled and do not
// claim that gaps between sparse epoch observations represent extra samples.
export function drawChart(canvas, points, trainKey, validationKey, percent = false) {
    const ctx = canvas.getContext('2d'), w = canvas.width, h = canvas.height;
    ctx.clearRect(0,0,w,h);
    const rows = points.filter(p => Number.isFinite(p[trainKey]) && Number.isFinite(p[validationKey]));
    ctx.font='18px sans-serif'; ctx.fillStyle='#aeb8c6';
    if (!rows.length) { ctx.fillText('Measurements appear after the baseline evaluation.', 16, h/2); return; }
    const values=rows.flatMap(p=>[p[trainKey],p[validationKey]]), low=percent ? 0 : Math.min(...values)*0.95, high=percent ? 1 : Math.max(...values)*1.05;
    const span=Math.max(high-low,0.001), maxEpoch=Math.max(1,...rows.map(p=>p.epoch));
    ctx.strokeStyle='#39424f'; ctx.beginPath(); ctx.moveTo(48,12); ctx.lineTo(48,h-28); ctx.lineTo(w-12,h-28); ctx.stroke();
    ctx.fillText(percent ? `${Math.round(high*100)}%` : high.toFixed(2), 2, 22);
    ctx.fillText(percent ? `${Math.round(low*100)}%` : low.toFixed(2), 2, h-28);
    for (const [key,color] of [[trainKey,'#70abf7'],[validationKey,'#e4b95c']]) {
        ctx.strokeStyle=color; ctx.lineWidth=3; ctx.beginPath();
        rows.forEach((p,i)=>{const x=48+(w-65)*p.epoch/maxEpoch, y=12+(h-40)*(high-p[key])/span; if(i)ctx.lineTo(x,y);else ctx.moveTo(x,y);});
        ctx.stroke();
        rows.forEach(p=>{ctx.beginPath(); ctx.arc(48+(w-65)*p.epoch/maxEpoch,12+(h-40)*(high-p[key])/span,4,0,2*Math.PI); ctx.fillStyle=color;ctx.fill();});
    }
}
