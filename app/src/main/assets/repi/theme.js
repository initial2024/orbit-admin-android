"use strict";
(function(){
 const allowed=["system","light","dark","soft"],key="repi.appearance.v1";
 function normalize(v){return allowed.includes(v)?v:"system"}
 function load(storage){try{return normalize(storage.getItem(key))}catch{return "system"}}
 function save(storage,v){try{storage.setItem(key,normalize(v));return true}catch{return false}}
 if(typeof module!=="undefined"&&module.exports)module.exports={normalize,load,save};
 if(typeof document==="undefined")return;
 const select=document.getElementById("appearance-mode");
 if(!select)return;
 let storage;try{storage=window.localStorage}catch{}
 function apply(v){v=normalize(v);document.documentElement.dataset.appearance=v;select.value=v}
 apply(load(storage));
 select.addEventListener("change",()=>{apply(select.value);save(storage,select.value)});
 // CSS media query follows live OS changes; only explicit preference is persisted.
 window.addEventListener("storage",e=>{if(e.key===key||e.key===null)apply(load(storage))});
})();
