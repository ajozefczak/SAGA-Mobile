'use strict';
// Sync screen inside the desktop remote. Java does the work (Sync.java); this page chooses what to copy and shows progress.
const SagaSync=(()=>{
 const size=n=>n>=1e9?(n/1e9).toFixed(1)+' GB':Math.max(n?1:0,Math.round(n/1e6))+' MB';
 const songsText=n=>n.toLocaleString('en')+(n===1?' song':' songs');
 const reasons={
  code:'The computer refused the code. Go back and pair again.',
  lost:'The connection to the computer was lost. Pair again and sync: finished songs are kept.',
  jellyfin:'The computer could not reach Jellyfin. Check that it is running and that you are signed in.',
  notallowed:'Music sync is off for this pairing.',
  space:'There is not enough free space for the next song. Choose less music or free some space.',
  stopped:'Sync stopped. The next one continues from here.',
  failed:'Sync stopped because of an unexpected error. Try again.'};
 let root=null,pair=null,options={},timer=0,shown='',summary=null,filter='';
 let choice={mode:'favorites',playlists:[],albums:[]};
 try{choice={...choice,...JSON.parse(localStorage.getItem('saga-sync-choice')||'{}')}}catch{}
 const state=()=>{try{return JSON.parse(window.Vault?.syncState?.()||'{"phase":"idle"}')}catch{return {phase:'idle'}}};
 const part=name=>root?.querySelector(`[data-s="${name}"]`);

 function show(node,nextPair,nextOptions){
  leave();root=node;pair=nextPair;options=nextOptions;shown='';
  node.onclick=click;node.onchange=change;node.oninput=e=>{if(e.target.dataset.s==='filter'){filter=e.target.value;paintList()}};
  const now=state();
  if(!options.allowed&&!busy(now))return paintBlocked();
  if(!busy(now)){Vault.syncScan(pair.address,pair.code)}
  tick();
 }
 function leave(){clearTimeout(timer);root=null}
 const busy=s=>s.phase==='scanning'||s.phase==='running';
 function tick(){
  if(!root)return;
  const s=state();paint(s);
  if(busy(s))timer=setTimeout(tick,500);
 }

 const page=(title,text,body,back=true)=>{root.innerHTML=`<h1>${title}</h1><p data-s="text" role="status">${text}</p>${body}${back?'<div class="dr-foot"><button data-sync="back">Back to remote</button></div>':''}`};
 function paintBlocked(){
  page('Sync your music','This computer has not allowed music sync.','<p>Update Saga on your computer, open <b>Settings → Jellyfin → Mobile remote</b>, stop the remote, tick <b>Let the paired phone download music</b> and enable it again.</p>');
 }
 function paint(s){
  if(s.phase!==shown){
   shown=s.phase;
   if(s.phase==='scanning')page('Reading your library','','<progress></progress><button class="chip dr-wide" data-sync="stop">Cancel</button>',false);
   else if(s.phase==='running')page('Syncing music','','<progress data-s="bar" max="1" value="0"></progress><p class="dr-now" data-s="now"></p><button class="chip dr-wide" data-sync="stop">Stop</button><small>You can leave Saga. The sync continues in the background.</small>',false);
   else if(s.phase==='ready')return paintChoice();
   else if(s.phase==='done')return paintDone(s);
   else return s.reason==='notallowed'?paintBlocked():page('Sync your music',esc(reasons[s.reason]||'Nothing was changed.'),pair?'<button class="primary dr-wide" data-sync="scan">Try again</button>':'');
  }
  if(s.phase==='scanning')part('text').textContent=s.done?songsText(s.done)+' found':'Asking your computer…';
  if(s.phase==='running'){
   part('text').textContent=s.total?s.done+' of '+songsText(s.total)+' · '+size(s.bytes)+' of '+size(s.totalBytes):'Updating tags, favorites and playlists…';
   const bar=part('bar');
   if(s.total&&s.done<s.total){bar.max=Math.max(1,s.totalBytes);bar.value=s.bytes}else bar.removeAttribute('value');
   part('now').textContent=s.title;
  }
 }
 function paintDone(s){
  const lines=[s.added?songsText(s.added)+' added':'',s.updated?songsText(s.updated)+' updated':'',s.failed?songsText(s.failed)+' could not be copied':''].filter(Boolean);
  page(s.reason?'Sync did not finish':'Your music is in sync',esc(reasons[s.reason]||(lines.length?'':'Everything was already on this phone.')),
   (lines.length?`<p><b>${lines.join(' · ')}</b></p>`:'')+(pair?'<button class="primary dr-wide" data-sync="scan">Sync again</button>':''));
 }

 function paintChoice(){
  summary=JSON.parse(Vault.syncSummary());
  if(!summary.songs)return page('Sync your music','No songs were found in Jellyfin.','');
  const known=kind=>new Set(summary[kind].map(x=>x.id));
  for(const kind of ['playlists','albums']){const ids=known(kind);choice[kind]=choice[kind].filter(id=>ids.has(id))}
  const option=(mode,title,text)=>`<label class="dr-option"><input type="radio" name="syncMode" value="${mode}" ${choice.mode===mode?'checked':''}><span><b>${title}</b><small>${text}</small></span></label>`;
  page('What should be on this phone?','Covers, tags and playlists come along. Favorites sync both ways.',
   `<div class="dr-options">${option('favorites','Favorites','Songs you marked with a heart')}${option('pick','Choose','Playlists and albums')}${option('all','Everything',songsText(summary.songs))}</div>
   <div data-s="pick" class="dr-pick" hidden><input data-s="filter" type="search" placeholder="Find a playlist or album" aria-label="Find a playlist or album" value="${esc(filter)}"><div data-s="list"></div></div>
   <p data-s="estimate" class="dr-estimate" role="status"></p>
   <button class="primary dr-wide" data-sync="start">Sync now</button>`);
  paintList();estimate();
 }
 function paintList(){
  const box=part('pick');if(!box)return;
  box.hidden=choice.mode!=='pick';if(box.hidden)return;
  const text=filter.trim().toLowerCase(),LIMIT=100;
  part('list').innerHTML=['playlists','albums'].map(kind=>{
   const chosen=new Set(choice[kind]);
   const rows=summary[kind].filter(x=>!text||(x.name+' '+(x.by||'')).toLowerCase().includes(text)).sort((a,b)=>chosen.has(b.id)-chosen.has(a.id));
   return rows.length?`<h3>${kind==='albums'?'Albums':'Playlists'}</h3>`+rows.slice(0,LIMIT).map(x=>
    `<label class="dr-row"><input type="checkbox" data-kind="${kind}" value="${esc(x.id)}" ${chosen.has(x.id)?'checked':''}><span><b>${esc(x.name||'Untitled')}</b><small>${esc([x.by,songsText(x.songs),size(x.bytes)].filter(Boolean).join(' · '))}</small></span></label>`).join('')
    +(rows.length>LIMIT?`<small>${rows.length-LIMIT} more. Type to find them.</small>`:''):'';
  }).join('')||'<p>Nothing matches.</p>';
 }
 function estimate(){
  const e=JSON.parse(Vault.syncEstimate(JSON.stringify(choice))),button=root.querySelector('[data-sync=start]'),fits=e.bytes<=e.free;
  part('estimate').textContent=!e.songs?(choice.mode==='favorites'?'You have no favorite songs in Jellyfin yet.':'Choose at least one playlist or album.')
   :(e.missing?songsText(e.missing)+' to download · '+size(e.bytes):songsText(e.songs)+' already on this phone')+' · '+size(e.free)+' free'+(fits?'':'. Not enough space.');
  part('estimate').classList.toggle('lost',!fits);
  button.disabled=!e.songs||!fits;
 }
 function change(e){
  const t=e.target;
  if(t.name==='syncMode')choice.mode=t.value;
  else if(t.dataset.kind){const set=new Set(choice[t.dataset.kind]);if(t.checked)set.add(t.value);else set.delete(t.value);choice[t.dataset.kind]=[...set]}
  else return;
  try{localStorage.setItem('saga-sync-choice',JSON.stringify(choice))}catch{}
  if(t.name==='syncMode')paintList();
  estimate();
 }
 function click(e){
  const act=e.target.closest('[data-sync]')?.dataset.sync;if(!act)return;
  if(act==='back')return options.back();
  if(act==='stop'){Vault.syncStop();e.target.disabled=true;return}
  if(act==='scan')Vault.syncScan(pair.address,pair.code);
  if(act==='start'){
   Vault.syncStart(pair.address,pair.code,JSON.stringify(choice));
   e.target.disabled=true;
   // The service needs a moment before it reports that it is running.
   clearTimeout(timer);timer=setTimeout(function wait(n=0){
    if(!root)return;
    if(state().phase==='ready'&&!(n>20)){timer=setTimeout(wait,150,(n||0)+1);return}
    shown='';tick();
   },150);
   return;
  }
  shown='';clearTimeout(timer);tick();
 }
 return {show,leave,running:()=>busy(state())};
})();
