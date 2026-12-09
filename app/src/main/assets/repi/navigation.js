"use strict";
(function(){
 const allowed=["market","watch","detail","lab","settings"];
 function page(p){return allowed.includes(p)?p:"market"}
 if(typeof module!=="undefined"&&module.exports)module.exports={page};
 if(typeof document==="undefined")return;
 function switchPage(p){
  p=page(p);
  for(const e of document.querySelectorAll("[data-screen]"))e.hidden=e.dataset.screen!==p;
  for(const e of document.querySelectorAll("[data-page]"))e.setAttribute("aria-pressed",String(e.dataset.page===p));
  window.scrollTo(0,0);
 }
 function lab(p){if(!["0","1","2"].includes(p))p="0";
  for(const e of document.querySelectorAll("[data-lab-screen]"))e.hidden=e.dataset.labScreen!==p;
  for(const e of document.querySelectorAll("[data-lab]"))e.setAttribute("aria-pressed",String(e.dataset.lab===p));
 }
 for(const e of document.querySelectorAll("[data-page]"))e.addEventListener("click",()=>switchPage(e.dataset.page));
 for(const e of document.querySelectorAll("[data-lab]"))e.addEventListener("click",()=>lab(e.dataset.lab));
 document.addEventListener("repi:detail",()=>switchPage("detail"));
 switchPage("market");lab("0");
})();
