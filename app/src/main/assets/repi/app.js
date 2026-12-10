"use strict";
const $=id=>document.getElementById(id);
let current=null;
const demo={execution:"DISABLED",market:{mode:"SYNTHETIC",source:"虚构样例 · 仅用于体验",as_of:"2026-01-01T10:00:00+00:00",collection_status:"NOT_LIVE",market:{score:"74.20",regime:"UPTREND",breadth_pct:"75",coverage_pct:"100",sector_return_5bar_pct:{AI:"2.13",Cloud:"0.38",Consumer:"-1.20"}},ranked:[{symbol:"DEMO-A",sector:"AI",score:"86.4",features:{return_5bar_pct:"2.5",atr14_pct:"0.6"},veto:[]},{symbol:"DEMO-B",sector:"AI",score:"81.2",features:{return_5bar_pct:"1.76",atr14_pct:"1.1"},veto:["EVENT_UNRESOLVED_OR_UNKNOWN"]},{symbol:"DEMO-C",sector:"Cloud",score:"65.3",features:{return_5bar_pct:"0.38",atr14_pct:"0.8"},veto:[]},{symbol:"DEMO-D",sector:"Consumer",score:"40.2",features:{return_5bar_pct:"-1.2",atr14_pct:"1.4"},veto:[]}],observation_pool:["DEMO-A"]},sec:{status:"NOT_REQUESTED",filings:[]},changes:[{symbol:"DEMO-A",score_delta:"3.2"},{symbol:"DEMO-B",score_delta:"2.7",new_veto:["EVENT_UNRESOLVED_OR_UNKNOWN"]}]};
const fmt=x=>x===null||x===undefined||x===""||!Number.isFinite(Number(x))?"—":Number(x).toFixed(2);
const txt=(tag,value,cls)=>{const e=document.createElement(tag);e.textContent=String(value??"—");if(cls)e.className=cls;return e};
const empty=(id,msg)=>$(id).replaceChildren(txt("p",msg,"muted"));
const map={UPTREND:"上涨阶段",DOWNTREND:"下跌阶段",MIXED:"震荡 / 分化",UNKNOWN:"未知"};
function row(left,sub,right,cls=""){let el=txt("div","","row"),a=txt("div",""),b=txt("div","","num "+cls);a.append(txt("b",left),txt("small",sub));b.append(txt("strong",right));el.append(a,b);return el}
function validate(o){if(!o||typeof o!=="object"||Array.isArray(o))throw Error("报告必须是 JSON 对象");let m=o.market?.market?o.market:o.market&&Array.isArray(o.ranked)?o:null;if(!m&&o.sec&&o.execution==="DISABLED"&&o.market?.collection_status==="NOT_REQUESTED")m={...o.market,mode:"SEC_ONLY",market:{},ranked:[],observation_pool:[]};if(!m||!["SYNTHETIC","HISTORICAL","PUBLIC_SNAPSHOT","SEC_ONLY"].includes(m.mode)||!m.market||!Array.isArray(m.ranked)||!Array.isArray(m.observation_pool)||m.ranked.length>500||m.observation_pool.length>500)throw Error("不支持的 REPI 报告格式");if((o.execution??m.execution)!=="DISABLED")throw Error("仅接受交易禁用的研究报告");for(const r of m.ranked){if(!r||typeof r.symbol!=="string"||!Array.isArray(r.veto)||r.veto.some(v=>typeof v!=="string"))throw Error("候选行格式错误")}return {market:m,sec:o.sec??{status:"NOT_REQUESTED",filings:[]},changes:Array.isArray(o.changes)?o.changes.slice(0,500):[]}}
function ranked(){if(!current)return;const f=$("filter").value;let rows=current.market.ranked.filter(r=>f==="all"||(f==="blocked"?r.veto.length>0:r.veto.length===0));$("ranked").replaceChildren();if(!rows.length)return empty("ranked","没有符合条件的标的");for(const r of rows){let el=row(r.symbol,(r.sector??"未分类")+" · 5周期 "+fmt(r.features?.return_5bar_pct)+"% · ATR "+fmt(r.features?.atr14_pct)+"%",fmt(r.score),r.veto.length?"negative":"positive");el.firstChild.append(txt("div",r.veto.join(" / ")||"无已记录否决（非交易授权）","details"));$("ranked").append(el)}}
function display(o){current=validate(o);const m=current.market,k=m.market; $("source").textContent=m.mode+" / "+(m.source??"本地报告");$("asof").textContent=m.as_of??"时间未知";$("score").textContent=fmt(k.score);$("regime").textContent=map[k.regime]??"未知";$("coverage").textContent=k.coverage_pct==null?"—":fmt(k.coverage_pct)+"%";$("count").textContent=m.observation_pool.length+" 只";$("notice").textContent=m.mode==="SYNTHETIC"?"演示数据，不代表真实行情或模型验证结果。":"本地导入的历史报告，未联网复核。真实交易关闭。";$("poollabel").textContent="候选 "+m.observation_pool.length; $("pool").replaceChildren();for(const s of m.observation_pool)$("pool").append(txt("span",s+"  ","positive"));if(!m.observation_pool.length)empty("pool","观察池为空，不强制生成候选");ranked();$("sectors").replaceChildren();for(const [s,v] of Object.entries(k.sector_return_5bar_pct??{}).slice(0,500))$("sectors").append(row(s,"5周期样本平均收益",fmt(v)+"%",Number(v)<0?"negative":"positive"));if(!$("sectors").children.length)empty("sectors","无有效行业数据");$("changes").replaceChildren();for(const c of current.changes){$("changes").append(row(c.symbol??"未知",Array.isArray(c.new_veto)?c.new_veto.join(" / ")||"评分变动":"评分变动",fmt(c.score_delta??c.score_change)))}if(!$("changes").children.length)empty("changes","暂无可比较记录");$("diagnostics").replaceChildren(txt("p","行情："+(m.collection_status??"未记录")+" · SEC："+(current.sec.status??"未知")));for(const [s,v] of Object.entries(m.collection_errors??{}).slice(0,500))$("diagnostics").append(txt("p",s+"： "+v,"negative"));for(const f of (Array.isArray(current.sec.filings)?current.sec.filings:[]).slice(0,30)){const line=txt("p",(f.form??"")+" · "+(f.accepted_at??""));try{const u=new URL(f.url);if(u.protocol==="https:"&&u.hostname==="www.sec.gov"&&u.pathname.startsWith("/Archives/edgar/data/")){const a=txt("a"," 查看SEC原文");a.href=u.href;a.target="_blank";a.rel="noopener noreferrer";line.append(a)}}catch{}$("diagnostics").append(line)} renderResearch();renderMatrix(m);}
$("demo").onclick=()=>display(demo);$("filter").onchange=ranked;$("clear").onclick=()=>{current=null;$("file").value="";$("source").textContent="未导入报告";$("asof").textContent="";for(const id of ["score","regime","coverage","count","poollabel"])$(id).textContent="—";$("symbol").replaceChildren();for(const id of ["pool","ranked","sectors","changes","diagnostics","marketadvice","symboladvice","pricechart","levels","factors","scenarios","correlationmatrix"])empty(id,"暂无数据");$("notice").textContent="已清除当前报告。"};$("file").onchange=async()=>{const f=$("file").files[0];if(!f)return;try{if(f.size>10*1024*1024)throw Error("报告超过10MB");display(JSON.parse(await f.text()))}catch(e){$("notice").textContent="导入失败："+e.message+"；原报告未自动替换。"}finally{$("file").value=""}};

const labels={INSUFFICIENT_HISTORY:"历史数据不足",STALE_BAR:"行情过期",MISSING_RISK_OBSERVATION:"风险观察缺失",STALE_OR_UNSOURCED_OBSERVATION:"风险数据过期或无来源",EVENT_UNRESOLVED_OR_UNKNOWN:"重大事件未解除或未知",WIDE_OR_UNKNOWN_SPREAD:"点差过宽或未知",TRADABILITY_UNKNOWN_OR_BLOCKED:"交易资格未确认",MISSING_VOLUME_BASELINE:"缺少成交量基准",HIGH_VOLATILITY:"波动过高",MARKET_COVERAGE_LOW:"市场覆盖不足",MARKET_DOWNTREND:"整体市场下行",PUBLIC_RESEARCH_ONLY:"公开行情仅研究"};
const num=v=>typeof v==="number"||typeof v==="string"&&v.trim()!==""?Number(v):NaN;
const finite=v=>Number.isFinite(num(v));
function verdict(id,title,description){const d=txt("div","","verdict");d.append(txt("b",title),txt("p",description));$(id).replaceChildren(d);return d}

function renderMatrix(m){
 const root=$("correlationmatrix");root.replaceChildren();
 const symbols=[...new Set(m.ranked.map(r=>r.symbol))].slice(0,24);
 if(symbols.length<2||!Array.isArray(m.correlations)||!m.correlations.length){empty("correlationmatrix","当前报告无同期收益相关性矩阵。");return}
 const pairs=new Map();
 for(const p of m.correlations){if(!p||typeof p.a!=="string"||typeof p.b!=="string")continue;
  const v=p.pearson==null?NaN:Number(p.pearson),n=p.matched_returns;
  if(p.status==="DESCRIPTIVE_ONLY"&&Number.isInteger(n)&&n>=20&&Number.isFinite(v)&&Math.abs(v)<=1){
   pairs.set(JSON.stringify([p.a,p.b]),{v,n});pairs.set(JSON.stringify([p.b,p.a]),{v,n});
  }
 }
 const wrap=txt("div","","matrix-wrap"),table=txt("table","","matrix"),head=txt("tr","");
 head.append(txt("th","标的"));for(const s of symbols)head.append(txt("th",s));table.append(head);
 for(const a of symbols){const tr=txt("tr","");tr.append(txt("th",a));for(const b of symbols){
 const p=pairs.get(JSON.stringify([a,b]));const cell=txt("td",a===b?"—":p?p.v.toFixed(2):"—",p?(p.v<0?"negative":"positive"):"missing");
 if(p)cell.setAttribute("title","匹配收益区间 "+p.n);tr.append(cell)}table.append(tr)}
 wrap.append(table);root.append(wrap);
}

function renderResearch(){
 if(!current)return;
 const m=current.market,k=m.market,coverage=num(k.coverage_pct);
 let title="等待可靠数据",detail="市场数据不足，优先补齐行情和风险信息，不作方向判断。";
 if(Number.isFinite(coverage)&&coverage>=80&&m.collection_status!=="BLOCKED"){
 if(k.regime==="UPTREND"){title="偏强 · 观察趋势延续";detail="检验上涨广度是否持续，关注前期高点与回撤后的结构；不以高评分直接推导买入。"}
 else if(k.regime==="DOWNTREND"){title="偏弱 · 优先风险复核";detail="检查是否持续出现更低高点与低点；反弹不能自动解除下行风险，也不代表应当做空。"}
 else if(k.regime==="MIXED"){title="分化 · 等待结构确认";detail="对比行业强弱与区间边界，避免把短周期涨跌当作趋势反转。"}
 }
 if(m.mode==="SYNTHETIC")title="演示 / "+title;
 verdict("marketadvice",title,detail+" 当前评分为未校准研究规则，不是胜率。");
 const select=$("symbol");select.replaceChildren();
 for(const r of m.ranked){const opt=txt("option",r.symbol);opt.value=r.symbol;select.append(opt)}
 if(!m.ranked.length){for(const id of ["symboladvice","pricechart","levels","factors","scenarios"])empty(id,"暂无可分析标的");return}
 renderSymbol();
}
function validChart(r,m){
 const c=r.chart;
 if(!c||!Array.isArray(c.candles)||c.candles.length<2||c.candles.length>40)return null;
 const cutoff=Date.parse(m.as_of);if(!Number.isFinite(cutoff))return null;
 let last=-Infinity;
 for(const b of c.candles){if(!b||!["open","high","low","close","volume"].every(k=>finite(b[k])))return null;
 const t=Date.parse(b.end),o=num(b.open),h=num(b.high),l=num(b.low),cl=num(b.close);
 if(!Number.isFinite(t)||t<=last||t>cutoff||l<=0||h<Math.max(o,cl)||l>Math.min(o,cl)||num(b.volume)<0)return null;last=t}
 const prior=c.candles.slice(-21,-1);
 return {candles:c.candles,low:Math.min(...prior.map(b=>num(b.low))),high:Math.max(...prior.map(b=>num(b.high))),periods:prior.length};
}
const svgNS="http://www.w3.org/2000/svg";
function svg(tag,attrs={},text){const e=document.createElementNS(svgNS,tag);for(const [k,v] of Object.entries(attrs))e.setAttribute(k,String(v));if(text!==undefined)e.textContent=text;return e}
function drawPrice(c){
 const rows=c.candles,W=340,H=230,left=12,right=64,top=20,bottom=158,voltop=178,volbottom=207;
 const min=Math.min(...rows.map(b=>num(b.low))),max=Math.max(...rows.map(b=>num(b.high))),pad=Math.max((max-min)*.08,max*.001),lo=min-pad,hi=max+pad;
 const y=v=>bottom-(v-lo)/(hi-lo)*(bottom-top),x=i=>left+(i+.5)*(W-left-right)/rows.length;
 const root=svg("svg",{viewBox:"0 0 340 230",role:"img","aria-label":"已完成K线与前期区间及成交量"});
 for(let i=0;i<=4;i++){const v=lo+(hi-lo)*i/4,yy=y(v);root.append(svg("line",{x1:left,y1:yy,x2:W-right,y2:yy,stroke:"var(--line)"}),svg("text",{x:W-right+4,y:yy+3,fill:"var(--muted)","font-size":10},fmt(v)))}
 for(const [v,color] of [[c.high,"var(--high)"],[c.low,"var(--low)"]])root.append(svg("line",{x1:left,y1:y(v),x2:W-right,y2:y(v),stroke:color,"stroke-dasharray":"4 3","stroke-width":1.3}));
 const vmax=Math.max(1,...rows.map(b=>num(b.volume))),w=Math.max(2,(W-left-right)/rows.length*.58);
 rows.forEach((b,i)=>{const xx=x(i),o=num(b.open),cl=num(b.close),h=num(b.high),l=num(b.low),color=cl>=o?"var(--green)":"var(--red)";root.append(svg("line",{x1:xx,y1:y(h),x2:xx,y2:y(l),stroke:color,"stroke-width":1}),svg("rect",{x:xx-w/2,y:Math.min(y(o),y(cl)),width:w,height:Math.max(1,Math.abs(y(o)-y(cl))),fill:color}),svg("rect",{x:xx-w/2,y:volbottom-(volbottom-voltop)*num(b.volume)/vmax,width:w,height:(volbottom-voltop)*num(b.volume)/vmax,fill:color,opacity:.65}))});
 root.append(svg("text",{x:left,y:174,fill:"var(--muted)","font-size":10},"成交量"),svg("text",{x:left,y:222,fill:"var(--muted)","font-size":9},"较早"),svg("text",{x:W-right,y:222,fill:"var(--muted)","font-size":9,"text-anchor":"end"},"最新已收盘"));
 return root;
}
function scenarioDiagram(){
 const root=svg("svg",{viewBox:"0 0 340 168",role:"img","aria-label":"三种条件情景的结构示意，不是预测"});
 root.append(svg("rect",{x:12,y:58,width:215,height:55,fill:"var(--track)",rx:5}),svg("line",{x1:12,y1:58,x2:227,y2:58,stroke:"var(--high)","stroke-dasharray":"4 3"}),svg("line",{x1:12,y1:113,x2:227,y2:113,stroke:"var(--low)","stroke-dasharray":"4 3"}),svg("text",{x:16,y:51,fill:"var(--high)","font-size":10},"前期高点"),svg("text",{x:16,y:126,fill:"var(--low)","font-size":10},"前期低点"));
 const paths=[["M24 99 L48 77 L71 95 L96 76","var(--muted)"],["M96 76 L126 46 L150 61 L177 30 L208 18","var(--green)"],["M96 76 L127 99 L155 65 L181 101 L210 82","var(--muted)"],["M96 76 L126 100 L149 123 L176 110 L208 150","var(--red)"]];
 for(const [d,color] of paths)root.append(svg("path",{d,fill:"none",stroke:color,"stroke-width":2.6,"stroke-linecap":"round","stroke-linejoin":"round","stroke-dasharray":color==="var(--muted)"&&d.startsWith("M24")?"none":"5 4"}));
 for(const [y,caption,color] of [[20,"向上确认","var(--green)"],[85,"区间延续","var(--muted)"],[151,"向下失效","var(--red)"]])root.append(svg("text",{x:234,y,fill:color,"font-size":12},caption));
 const fig=txt("figure","","chartframe");fig.append(root,txt("figcaption","抽象结构示意，不按实际价格比例绘制，不代表未来路径、概率或目标价。"));return fig
}
function renderSymbol(){
 if(!current)return;const m=current.market,r=m.ranked.find(a=>a.symbol===$("symbol").value);if(!r)return;
 for(const id of ["pricechart","levels","factors","scenarios"])$(id).replaceChildren();
 const blocked=r.veto.length>0||m.collection_status==="BLOCKED"||m.market.regime==="UNKNOWN"||m.mode==="PUBLIC_SNAPSHOT"||m.market.regime==="DOWNTREND"||!finite(m.market.coverage_pct)||num(m.market.coverage_pct)<80;
 const score=num(r.score),c=validChart(r,m),f=r.features??{};
 const title=blocked?"风险否决 · 先核验":!Number.isFinite(score)?"数据不足":score>=70?"观察条件较强":score<40?"结构偏弱":"继续观察";
 const desc=blocked?"先核对下列风险，评分不能覆盖否决。": "评分只描述历史结构；检验后续已收盘K线，不产生真实买卖指令。";
 const v=verdict("symboladvice",r.symbol+" · "+title,desc);
 if(r.instrument?.product==="US_EQUITY")v.append(txt("p","原股 USD · 最新已完成K线收盘 "+fmt(r.instrument.last_completed_close)+" · "+(r.instrument.last_completed_end??"时间未知")+" · 非逐笔实时成交价"));
 if(r.veto.length)v.append(txt("p",r.veto.map(x=>labels[x]??x).join("；"),"reason"));
 if(c){const wrap=txt("figure","","chartframe");wrap.append(drawPrice(c),txt("figcaption",m.mode==="SYNTHETIC"?"虚构样例K线，仅示范如何读图。":"报告时点之前的已收盘K线，非实时预测。"));$("pricechart").append(wrap);$("pricechart").append(txt("div","绿：上涨K线　红：下跌K线　虚线：前期区间边界","chartlegend"));
 const grid=txt("div","","levelgrid");for(const [label,val] of [["前期区间低点",c.low],["最新收盘",c.candles.at(-1).close],["前期区间高点",c.high]]){const a=txt("article","");a.append(txt("small",label),txt("b",fmt(val)));grid.append(a)}$("levels").append(txt("h3","关键观察价位"),grid,txt("p","取最新K线之前 "+c.periods+" 根的最高/最低值，不是保证有效的支撑、阻力或止损价。","muted"));
 const scenarios=[["向上确认","若后续K线收盘价高于 "+fmt(c.high)+"，检查成交量和回踩是否守住区间；不能仅凭瞬间上穿确认。"],["区间延续","若仍在 "+fmt(c.low)+" — "+fmt(c.high)+" 内，继续核对区间震荡及动量变化。"],["向下失效","若后续收盘跌破 "+fmt(c.low)+"，重新评估原有偏强假设；跌破并非自动做空信号。"]];
 $("scenarios").append(txt("h3","三种条件情景（不是预测路径）"),scenarioDiagram());for(const [a,b] of scenarios){const el=txt("div","","scenario");el.append(txt("b",a),txt("p",b));$("scenarios").append(el)}
 }else{empty("pricechart","本报告没有可验证K线，不能绘制真实价格图或推算价位。请使用新版分析引擎重新生成报告。");empty("scenarios","缺少价格结构，暂停价位情景分析。")}
 const factors=[["趋势","trend"],["动量","momentum"],["均线结构","structure"],["行业","sector"],["量价","volume"]];
 $("factors").append(txt("h3","评分依据"));
 if(r.factors&&factors.some(([_,k])=>finite(r.factors[k]))){const grid=txt("div","","factorgrid");for(const [n,k] of factors){const a=txt("div","","factor");a.append(txt("span",n),txt("b",fmt(r.factors[k])));grid.append(a)}$("factors").append(grid)}else $("factors").append(txt("p","原报告未提供评分拆分。","muted"));
 $("factors").append(txt("p","5周期收益："+fmt(f.return_5bar_pct)+"% · ATR："+fmt(f.atr14_pct)+"% · 相对量："+fmt(f.relative_volume),"muted"));
 const t=r.technical;
 $("factors").append(txt("h3","本地技术指标"));
 if(t&&typeof t==="object"){
   const grid=txt("div","","factorgrid");
   for(const [label,val] of [["RSI14 (Wilder)",t.rsi14_wilder],["MACD 12/26",t.macd_12_26],["信号 EMA9",t.macd_signal9],["MACD 柱",t.macd_histogram],["布林上轨",t.bollinger20?.upper],["布林中轨",t.bollinger20?.middle],["布林下轨",t.bollinger20?.lower],["ATR14（价格单位）",t.atr14_wilder]]){
     const cell=txt("div","","factor");cell.append(txt("span",label),txt("b",fmt(val)));grid.append(cell);
   }
   $("factors").append(grid,txt("p","使用已完成K线计算；历史不足显示 —。指标不改变原评分权重，不代表买卖信号。","muted"));
 }else $("factors").append(txt("p","旧版或演示报告没有技术指标字段，请生成新版报告。","muted"));
 $("factors").append(txt("h3","同期收益相关性"));
 const pairs=Array.isArray(m.correlations)?m.correlations.filter(x=>x&&typeof x==="object"&&(x.a===r.symbol||x.b===r.symbol)).slice(0,24):[];
 if(!pairs.length)$("factors").append(txt("p","暂无同期收益相关性。","muted"));
 for(const pair of pairs)$("factors").append(row(pair.a===r.symbol?pair.b:pair.a,"同步收益样本 "+(pair.matched_returns??"未知")+" · "+(pair.status==="DESCRIPTIVE_ONLY"?"描述性统计":"不可计算"),fmt(pair.pearson)));
 if(pairs.length)$("factors").append(txt("p","至少20个完全匹配的收益区间；不补造缺失行情。相关性不等于因果关系。","muted"));

}
$("symbol").onchange=renderSymbol;
// Synthetic-only chart examples. They are not outputs of a backtest or real market.
for(const [j,r] of demo.market.ranked.entries()){
 const candles=[];for(let i=0;i<32;i++){const center=100+j*12+(j===3?-.32:.34)*i+Math.sin(i*.8)*1.1,open=center+Math.sin(i*1.7)*.45,close=center+Math.cos(i*.9)*.6;const round=x=>Number(x.toFixed(2));candles.push({end:new Date(Date.parse(demo.market.as_of)-(31-i)*900000).toISOString(),open:round(open),close:round(close),high:round(Math.max(open,close)+.45),low:round(Math.min(open,close)-.35),volume:Math.round(100+((i*37+j*19)%80))})}r.chart={candles};r.factors={trend:Math.min(100,r.score+3),momentum:r.score-5,structure:j===3?20:80,sector:r.score-4,volume:55};
}
display(demo);
