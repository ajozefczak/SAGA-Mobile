'use strict';
// Phone shell around the shared Saga pages: tab bar, page state for phone.css and the mini player.
(()=>{
 const names={home:'Sanctuary',albums:'Albums',room:'Room',favorites:'Favorites',search:'Search'};
 const tabs=document.querySelectorAll('#tabs [data-view]'),input=$('#search');
 tabs.forEach(b=>b.innerHTML=sagaIcon(b.dataset.view)+'<span>'+names[b.dataset.view]+'</span>');
 const parent={album:'albums'};
 function sync(){
  const searching=view==='search'||!!input.value.trim();
  document.body.dataset.page=view;
  document.body.classList.toggle('searching',searching);
  const active=searching?'search':parent[view]||view;
  tabs.forEach(b=>{
   const on=b.dataset.view===active;
   b.classList.toggle('active',on);
   if(on)b.setAttribute('aria-current','page');else b.removeAttribute('aria-current');
  });
 }
 new MutationObserver(sync).observe($('#main'),{childList:true});
 input.addEventListener('input',sync);
 sync();

 // The mini player shows a thin line instead of a draggable slider.
 const progress=()=>player.style.setProperty('--progress',(+$('#seek').value||0)+'%');
 for(const media of [audio,musicVideo])for(const type of ['timeupdate','seeked','loadedmetadata'])media.addEventListener(type,progress);

 // The side panel only opens on request; a remembered desktop preference would cover the phone.
 nowPanelPreference=false;
 $('#trackDetails').onclick=()=>setNowPanelOpen(true,false);

 // Give the page back the room taken by the bars while the keyboard is open.
 let full=innerHeight,width=innerWidth;
 addEventListener('resize',()=>{
  if(innerWidth!==width){width=innerWidth;full=innerHeight}
  full=Math.max(full,innerHeight);
  document.body.classList.toggle('typing',full-innerHeight>150);
 });

 // Android status and navigation bars follow the selected theme.
 const meta=document.querySelector('meta[name="theme-color"]');
 const bars=()=>window.Vault?.bars?.(meta.content);
 new MutationObserver(bars).observe(meta,{attributes:true});
 bars();
})();
