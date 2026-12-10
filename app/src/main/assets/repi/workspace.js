"use strict";
(function(){
const MAX=24,MAX_FILE=10*1024*1024,MAX_BATCH=24*1024*1024;
const el=id=>document.getElementById(id),make=(tag,t,cls)=>{const e=document.createElement(tag);e.textContent=String(t??"");if(cls)e.className=cls;return e};
const tabs=[];let active=null,selectedReport=null,serial=0,epoch=0;
const identities=new WeakMap();const oldDisplay=display,oldClear=el("clear").onclick;
function idOf(o){if(!identities.has(o))identities.set(o,++serial);return identities.get(o)}
function market(o){return validate(o).market}
function status(t){el("workspacestatus").textContent=t}
function add(o,symbol){const m=market(o);if(!m.ranked.some(r=>r.symbol===symbol))return null;const key=idOf(o)+":"+symbol;
 let t=tabs.find(t=>t.key===key);if(t)return t;if(tabs.length>=MAX)return null;
 t={key,report:o,symbol};tabs.push(t);return t}
function sync(){
 el("workspacecount").textContent=tabs.length+" / "+MAX;const root=el("workspacecards");root.replaceChildren();
 for(const t of tabs){const m=market(t.report),r=m.ranked.find(x=>x.symbol===t.symbol);const card=make("article","","workspacecard"+(t.key===active?" active":""));const b=make("button","","openrow");b.type="button";b.setAttribute("aria-pressed",String(t.key===active));b.append(make("b",t.symbol),make("small",(r.instrument?.product==="US_EQUITY"?"原股 USD · ":m.mode+" · ")+(m.as_of??"时间未知")),make("strong",fmt(r.score)==="—"?"未评分":fmt(r.score)),make("small",r.instrument?.last_completed_close?"收盘 "+r.instrument.last_completed_close+" USD · "+(r.veto.length?"风险否决":"仅研究"):(r.veto.length?"风险否决":"仅研究 · 未授权交易")));b.onclick=()=>{open(t);document.dispatchEvent(new Event("repi:detail"))};const x=make("button","×","closecard");x.type="button";x.setAttribute("aria-label","关闭 "+t.symbol);x.onclick=()=>{const i=tabs.indexOf(t);if(i>=0)tabs.splice(i,1);if(active===t.key){active=null;if(tabs.length)open(tabs[Math.min(i,tabs.length-1)]);}sync()};card.append(b,x);root.append(card)}
 if(!tabs.length)root.append(make("p","暂无分析标签","muted"));
}
function setPicker(o){const sel=el("workspacepick");sel.replaceChildren();if(!o)return;for(const r of market(o).ranked){const opt=make("option",r.symbol);opt.value=r.symbol;sel.append(opt)}}
function renderCurrent(o){selectedReport=o;oldDisplay(o);setPicker(o);if(el("bsource").value==="report"){el("bsource").value="demo";el("bsource").dispatchEvent(new Event("change"))}sync()}
function open(t){active=t.key;renderCurrent(t.report);el("symbol").value=t.symbol;renderSymbol();el("workspacepick").value=t.symbol;sync();status("正在查看 "+t.symbol+" · 独立报告时点")}
function addAll(o){const m=market(o);let added=0;for(const r of m.ranked){const before=tabs.length;add(o,r.symbol);added+=tabs.length-before}sync();return added}
function validateImport(o){
 const v=validate(o),m=v.market;
 if(!Array.isArray(m.ranked)||m.ranked.length>100)throw Error("单报告最多100个标的");
 const set=new Set();for(const r of m.ranked){if(set.has(r.symbol)||r.symbol.length>80)throw Error("重复或异常标的");set.add(r.symbol)}
 if(m.observation_pool.some(s=>typeof s!=="string"||!set.has(s)))throw Error("观察池引用无效");
 if(v.changes.some(c=>!c||typeof c!=="object")||!v.sec||typeof v.sec!=="object")throw Error("报告结构无效");
 if(v.sec.filings!==undefined&&(!Array.isArray(v.sec.filings)||v.sec.filings.some(f=>!f||typeof f!=="object")))throw Error("公告结构无效");
 return o;
}
el("workspaceadd").onclick=()=>{if(!selectedReport)return;const t=add(selectedReport,el("workspacepick").value);if(t)open(t);else status("标签已满或标的不可用")};
el("workspaceall").onclick=()=>{if(selectedReport)status("新增 "+addAll(selectedReport)+" 个标签（上限24）")};
el("workspaceclear").onclick=()=>{tabs.length=0;active=null;sync();status("分析标签已关闭，当前报告仍保留")};
el("clear").onclick=()=>{epoch++;tabs.length=0;active=null;selectedReport=null;oldClear();setPicker(null);sync();status("已清除所有报告及标签")};
el("demo").onclick=()=>{epoch++;const m=market(demo);for(const r of m.ranked.slice(0,3))add(demo,r.symbol);const t=add(demo,m.ranked[0].symbol);if(t)open(t);else{active=null;renderCurrent(demo);status("标签已满，请关闭旧标签")}};
el("symbol").onchange=()=>{renderSymbol();if(selectedReport){const t=add(selectedReport,el("symbol").value);active=t?.key??null;el("workspacepick").value=el("symbol").value;sync()}};
el("file").onchange=async()=>{const list=Array.from(el("file").files??[]),token=++epoch;if(!list.length)return;let errors=[],loaded=0,first=null;
 if(list.length>12||list.reduce((s,f)=>s+f.size,0)>MAX_BATCH){status("一次最多12个报告且合计24MB");el("file").value="";return}
 for(const f of list){try{if(f.size>MAX_FILE)throw Error("单报告超过10MB");const o=validateImport(JSON.parse(await f.text()));if(token!==epoch)return;loaded++;const m=market(o);
 const before=tabs.length;addAll(o);if(!first)first=tabs.slice(before)[0]??null;if(!first&&loaded===1)renderCurrent(o);
 }catch(e){errors.push(f.name+"："+e.message)}}
 if(token!==epoch)return;if(first)open(first);status("成功导入 "+loaded+" 份；当前 "+tabs.length+" 个标签"+(errors.length?"；失败："+errors.join(" / "):""));el("file").value=""};
selectedReport=demo;for(const r of market(demo).ranked.slice(0,3))add(demo,r.symbol);active=tabs[0]?.key??null;setPicker(demo);sync();
})();

// Local Android file handoff only; no native JS interface or network.
window.repiImportLocalReports=function(reports){const d=new DataTransfer();for(const r of reports)d.items.add(new File([r.text],r.name,{type:"application/json"}));const input=document.getElementById("file");input.files=d.files;input.dispatchEvent(new Event("change"));};
