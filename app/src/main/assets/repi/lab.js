"use strict";
// Research-only numerical models. No networking, storage, execution or account inputs.
(function(){
const MAX=1e12;
function n(x,min=0,max=MAX){if((typeof x!=="number"&&typeof x!=="string")||String(x).trim()==="")throw Error("参数缺失");const v=Number(x);if(!Number.isFinite(v)||v<min||v>max)throw Error("参数超出范围");return v}
function valuation(price,eps,low,mid,high){
 price=n(price,1e-8);eps=n(eps,1e-8);const multiples=[low,mid,high].map(v=>n(v,0.01,1000));
 if(multiples[0]>multiples[1]||multiples[1]>multiples[2])throw Error("P/E 必须由低到高排列");
 return multiples.map((multiple,i)=>({label:["悲观","基准","乐观"][i],multiple,value:eps*multiple,change:(eps*multiple/price-1)*100}));
}
function risk(p){
 const capital=n(p.capital,1e-8),cash=n(p.cash,0,capital),reserve=n(p.reserve,0,cash),riskPct=n(p.risk,0,100)/100;
 const entry=n(p.entry,1e-8),stop=n(p.stop,1e-8),target=n(p.target,1e-8),fee=n(p.fee,0,10)/100,slip=n(p.slip,0,10)/100;
 if(!(stop<entry&&entry<target))throw Error("多头情景须满足 止损 < 入场 < 退出");
 const unitCost=entry*(1+slip)*(1+fee),stopNet=stop*(1-slip)*(1-fee),targetNet=target*(1-slip)*(1-fee);
 const unitLoss=unitCost-stopNet,unitProfit=targetNet-unitCost;
 const quantity=Math.min((cash-reserve)/unitCost,capital*riskPct/unitLoss);
 return {quantity,notional:quantity*unitCost,loss:quantity*unitLoss,profit:quantity*unitProfit,ratio:unitProfit>0?unitProfit/unitLoss:null,unitProfit,unitLoss,cashAfter:cash-quantity*unitCost,limiting:(cash-reserve)/unitCost<=capital*riskPct/unitLoss?"现金储备":"风险预算"};
}
function emaSeq(a,k){let out=Array(a.length).fill(null);if(a.length<k)return out;let v=a.slice(0,k).reduce((s,x)=>s+x,0)/k;out[k-1]=v;for(let i=k;i<a.length;i++){v+=(a[i]-v)*2/(k+1);out[i]=v}return out}
function backtest(raw,options){
 const fast=n(options.fast,2,200),slow=n(options.slow,3,250),fee=n(options.fee,0,10)/100,slip=n(options.slip,0,10)/100;
 if(!Number.isInteger(fast)||!Number.isInteger(slow)||fast>=slow)throw Error("EMA周期须为整数，且快线小于慢线");
 if(!Array.isArray(raw)||raw.length<slow+5||raw.length>10000)throw Error("K线不足（至少慢线周期+5根）或超过10000根");
 let last=-Infinity,interval=null;
 const bars=raw.map(b=>{const time=Date.parse(b.end),open=n(b.open,1e-8),close=n(b.close,1e-8),high=n(b.high,1e-8),low=n(b.low,1e-8);
 if(typeof b.end!=="string"||!/(Z|[+-]\d{2}:\d{2})$/.test(b.end)||!Number.isFinite(time)||time<=last||high<Math.max(open,close)||low>Math.min(open,close))throw Error("K线时间或OHLC无效");if(Number.isFinite(last)){const step=time-last;if(interval!==null&&interval!==step)throw Error("K线间隔不连续，当前版本不能跨交易时段回测");interval=step}last=time;return{time,open,close}});
 const fs=emaSeq(bars.map(b=>b.close),fast),ss=emaSeq(bars.map(b=>b.close),slow);
 const start=slow+1;let cash=1000,q=0,entryCost=0,peak=1000,maxDD=0,fees=0;const trades=[],curve=[];
 const buyCost=p=>p*(1+slip)*(1+fee),sellNet=p=>p*(1-slip)*(1-fee);
 function sell(p,i,reason){const proceeds=q*sellNet(p);fees+=q*p*(1-slip)*fee;trades.push({entryCost,proceeds,pnl:proceeds-entryCost,exit:bars[i].time,reason});cash=proceeds;q=0}
 const bq=1000/buyCost(bars[start].open);
 for(let i=start;i<bars.length;i++){
   // Signal at i-2 close; one complete bar of delay; execution at i open.
   const j=i-2, bullish=fs[j]>ss[j],bearish=fs[j]<ss[j];
   if(i<bars.length-1&&q===0&&bullish){entryCost=cash;q=cash/buyCost(bars[i].open);fees+=q*bars[i].open*(1+slip)*fee;cash=0}
   else if(q>0&&bearish)sell(bars[i].open,i,"EMA_STATE_EXIT");
   if(i===bars.length-1&&q>0)sell(bars[i].close,i,"END_MARK_LIQUIDATION");
   const equity=cash+q*sellNet(bars[i].close);peak=Math.max(peak,equity);maxDD=Math.max(maxDD,(peak-equity)/peak*100);
   curve.push({time:bars[i].time,equity,baseline:bq*sellNet(bars[i].close)});
 }
 const end=curve.at(-1),wins=trades.filter(t=>t.pnl>0).length;
 return {returnPct:(end.equity/1000-1)*100,baselinePct:(end.baseline/1000-1)*100,maxDD,trades:trades.length,winRate:trades.length?wins/trades.length*100:null,fees,curve,records:trades,execution:"DISABLED"};
}
const api={valuation,risk,backtest};if(typeof module!=="undefined"&&module.exports)module.exports=api;
if(typeof document==="undefined")return;
const $lab=id=>document.getElementById(id),value=id=>$lab(id).value;
const node=(tag,t,cls)=>{const e=document.createElement(tag);e.textContent=String(t??"—");if(cls)e.className=cls;return e};
const f=x=>x===null||!Number.isFinite(x)?"—":x.toFixed(2);
function line(label,val,sub=""){const e=node("div","","row"),a=node("div",""),b=node("div","","num");a.append(node("b",label),node("small",sub));b.append(node("strong",val));e.append(a,b);return e}
function run(id,fn){try{const box=$lab(id);box.replaceChildren();fn(box)}catch(e){$lab(id).replaceChildren(node("p",e.message,"error"))}}
function renderVal(){run("vresult",box=>{for(const x of valuation(...["vprice","veps","vlow","vmid","vhigh"].map(value)))box.append(line(x.label+"情景",f(x.value),"P/E "+x.multiple+" · 相对参考价 "+f(x.change)+"%"))})}
function renderRisk(){run("rresult",box=>{const p={};for(const k of ["capital","cash","reserve","risk","entry","stop","target","fee","slip"])p[k]=value("r"+k);const r=risk(p);box.append(line("模型数量上限",r.quantity.toFixed(6),r.limiting+"约束"),line("含费资金占用",f(r.notional)+" USDT"),line("计划亏损",f(r.loss)+" USDT","非最大实际亏损"),line("目标情景净收益",f(r.profit)+" USDT"),line("净盈亏比",r.ratio===null?"不成立":f(r.ratio)+" : 1"),line("剩余现金",f(r.cashAfter)+" USDT"));if(r.unitProfit<=0)box.append(node("p","该目标价在假定成本下无正净收益。","error"))})}
for(const id of ["vprice","veps","vlow","vmid","vhigh"])$lab(id).addEventListener("input",renderVal);
for(const id of ["capital","cash","reserve","risk","entry","stop","target","fee","slip"])$lab("r"+id).addEventListener("input",renderRisk);
function synthetic(){return Array.from({length:240},(_,i)=>{const c=100+i*.025+Math.sin(i/9)*6+Math.sin(i/31)*7,o=c+Math.cos(i)*.3;return{end:new Date(Date.UTC(2026,0,1)+i*900000).toISOString(),open:o,close:c,high:Math.max(o,c)+.2,low:Math.min(o,c)-.2,volume:100}})}
function symbols(){const sel=$lab("bsymbol");sel.replaceChildren();const names=value("bsource")==="demo"?["DEMO-LONG"]:(typeof current!=="undefined"&&current?current.market.ranked.map(r=>r.symbol):[]);for(const s of names){const o=node("option",s);o.value=s;sel.append(o)}$lab("bresult").replaceChildren(node("p","尚未运行；参数变化后请重新运行。","muted"))}
function equityChart(curve){
 const ns="http://www.w3.org/2000/svg",S=(tag,attrs)=>{const e=document.createElementNS(ns,tag);for(const [k,v] of Object.entries(attrs))e.setAttribute(k,String(v));return e};
 const root=S("svg",{viewBox:"0 0 340 155",role:"img","aria-label":"策略及买入持有资金曲线"}),ys=curve.flatMap(x=>[x.equity,x.baseline]),lo=Math.min(1000,...ys),hi=Math.max(1001,...ys),y=v=>132-(v-lo)/(hi-lo)*112;
 for(let i=0;i<=4;i++){const v=lo+(hi-lo)*i/4,yy=y(v);root.append(S("line",{x1:8,x2:278,y1:yy,y2:yy,stroke:"var(--line)"}));const t=S("text",{x:282,y:yy+3,"font-size":10,fill:"var(--muted)"});t.textContent=v.toFixed(0);root.append(t)}
 for(const [key,color] of [["equity","var(--green)"],["baseline","var(--neutral)"]])root.append(S("polyline",{points:curve.map((x,i)=>(8+i*270/Math.max(1,curve.length-1))+","+y(x[key])).join(" "),fill:"none",stroke:color,"stroke-width":2}));
 const figure=node("figure","","chartframe");figure.append(root,node("figcaption","绿：EMA策略　灰：同区间买入持有（均含假设成本）"));return figure;
}
$lab("bsource").addEventListener("change",symbols);
for(const id of ["bsymbol","bfast","bslow","bfee","bslip"])$lab(id).addEventListener("input",()=>{$lab("bresult").replaceChildren(node("p","参数已变化，请重新运行。","muted"))});
for(const id of ["demo","clear","file"])$lab(id).addEventListener(id==="file"?"change":"click",()=>{if(value("bsource")==="report"){ $lab("bsource").value="demo";symbols() }});
$lab("brun").addEventListener("click",()=>run("bresult",box=>{
 const isDemo=value("bsource")==="demo";let bars;
 if(isDemo)bars=synthetic();else{const m=typeof current!=="undefined"&&current?current.market:null,r=m?.ranked.find(r=>r.symbol===value("bsymbol")),c=r&&validChart(r,m);if(!c)throw Error("当前报告缺少有效K线");bars=c.candles}
 const r=backtest(bars,{fast:value("bfast"),slow:value("bslow"),fee:value("bfee"),slip:value("bslip")});
 box.append(node("p",isDemo?"合成数据结果 · 不证明真实市场有效性":"当前报告片段 · 非样本外验证","muted"),line("策略收益率",f(r.returnPct)+"%"),line("买入持有基准",f(r.baselinePct)+"%"),line("收盘估算最大回撤",f(r.maxDD)+"%"),line("完成交易次数",r.trades),line("样本内胜率",r.winRate===null?"无成交":f(r.winRate)+"%"),line("估算交易手续费",f(r.fees)+" USDT","未将滑点计入此手续费数字"),equityChart(r.curve));
}));
renderVal();renderRisk();symbols();
})();
