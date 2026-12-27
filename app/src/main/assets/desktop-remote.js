'use strict';
// Full-screen control of Saga on the computer. Talks to the desktop's Mobile remote / Saga TV receiver:
// status returns {mode,title,artist,progress,volume,playing}; everything else is a one-way command.
const DesktopRemote=(()=>{
 const root=$('#desktopRemote'),opener=$('#mobileRemote'),HOLD=1700,RETRIES=4;
 let pair=null,connected=false,goal='remote',mode='',state={},held={},failures=0,timer=0,seq=Math.floor(Math.random()*1e8),artKey=null;
 const icon=d=>`<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${d}"/></svg>`;
 const el=name=>root.querySelector(`[data-r="${name}"]`);
 const lastAddress=()=>{try{return localStorage.getItem('saga-desktop-address')||''}catch{return ''}};

 const shell=(body,foot='')=>`<div class="dr-backdrop" data-r="backdrop" aria-hidden="true"></div>
  <header class="dr-head"><button data-act="close" aria-label="Back to phone">${icon('M5 8.5 12 15.5 19 8.5')}</button>
   <span>SAGA / ON YOUR COMPUTER</span>${foot}</header>
  <div class="dr-screen"><div class="dr-display" data-r="display"><div class="dr-rune"><img src="rune.svg" alt=""></div></div><i class="dr-stand"></i></div>${body}`;

 function showPairing(message=''){
  connected=false;mode='';artKey=null;clearTimeout(timer);opener.classList.remove('paired');
  SagaSync.leave();root.className='dr-pairing';
  root.innerHTML=shell(`<div class="dr-body"><h1>${goal==='sync'?'Sync your music':'Connect your computer'}</h1>
   <p>In Saga on your computer open <b>Settings → Jellyfin → Mobile remote</b>${goal==='sync'?', allow music downloads':', or <b>Saga TV → Remote</b>'}, then copy the address and code.</p>
   <form><label>Address<input name="address" required autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="192.168.1.20:51234"></label>
   <label>Pairing code<input name="code" required autocomplete="off" inputmode="numeric" maxlength="8" pattern="[0-9]{8}" placeholder="••••••••"></label>
   <p class="dr-status" data-r="status" role="status"></p>
   <button class="primary">Connect</button></form>
   <small>Use trusted Wi-Fi only. The code and commands are sent over unencrypted local HTTP.</small></div>`);
  const form=root.querySelector('form');
  form.address.value=pair?.address||lastAddress();
  el('status').textContent=message;
  form.onsubmit=e=>{
   e.preventDefault();
   const address=form.address.value.trim().replace(/^https?:\/\//i,'').replace(/\/$/,'');
   if(!/^\d{1,3}(\.\d{1,3}){3}:\d{1,5}$/.test(address)){el('status').textContent='Enter the address with its port, for example 192.168.1.20:51234.';return}
   pair={address,code:form.code.value};
   form.querySelector('.primary').disabled=true;el('status').textContent='Connecting…';
   send('status');
  };
 }

 function showControls(next){
  mode=next;artKey=null;SagaSync.leave();
  const transport=(prev,following)=>`<div class="dr-transport">
    ${mode==='tv'?'':`<button data-cmd="shuffle" aria-label="Toggle shuffle">⤨</button>`}
    <button data-cmd="prev" aria-label="${prev}">⏮</button>
    <button class="dr-play" data-cmd="pause" data-r="play" aria-label="Play or pause">${mode==='tv'?'▶Ⅱ':'▶'}</button>
    <button data-cmd="next" aria-label="${following}">⏭</button>
    ${mode==='tv'?'':`<button data-cmd="repeat" aria-label="Toggle repeat">↻</button>`}</div>`;
  const body=mode==='tv'?`<div class="dr-track"><h1>Saga TV</h1><p>Playing on your computer</p></div>${transport('Previous channel','Next channel')}
    <div class="dr-tv"><button data-cmd="start">${icon('M4 5v14 M20 5 9 12l11 7z')}From start</button><button data-cmd="live">${icon('M12 12h.01 M8 8a5.7 5.7 0 0 0 0 8 M16 8a5.7 5.7 0 0 1 0 8 M5 5a9.9 9.9 0 0 0 0 14 M19 5a9.9 9.9 0 0 1 0 14')}Live</button><button data-cmd="retro">${icon('M3 8h18v12H3z M8 3l4 5 4-5')}Retro</button></div>`
   :`<div class="dr-track"><h1 data-r="title"></h1><p data-r="artist"></p></div>
    <input class="dr-range" type="range" min="0" max="100" data-range="seek" data-r="progress" aria-label="Position on computer">
    ${transport('Previous track','Next track')}
    <div class="dr-volume"><button data-step="-5" aria-label="Volume down">−</button>
     <label><span>Computer volume <b data-r="level"></b></span><input class="dr-range" type="range" min="0" max="100" data-range="volume" data-r="volume" aria-label="Computer volume"></label>
     <button data-step="5" aria-label="Volume up">+</button></div>
    <button class="dr-sync" data-act="sync">${icon('M20 11a8 8 0 0 0-14-5L3 9 M3 4v5h5 M4 13a8 8 0 0 0 14 5l3-3 M21 20v-5h-5')}<span><b>Sync music</b><small>Copy songs from Jellyfin to this phone</small></span></button>`;
  root.className='dr-live dr-'+mode;
  root.innerHTML=shell(`<div class="dr-body">${body}<div class="dr-foot"><span class="dr-link" data-r="link" role="status"></span><button data-act="disconnect">Disconnect</button></div></div>`);
 }

 // Songs, playlists and favorites from the computer's Jellyfin library.
 function showSync(){
  clearTimeout(timer);++seq;mode='sync';root.className='dr-syncing';
  root.innerHTML=shell('<div class="dr-body" data-r="sync"></div>');
  SagaSync.show(el('sync'),pair,{allowed:!connected||!!state.sync,back:()=>{
   goal='remote';if(!connected)return showPairing();
   mode='';showControls('music');paint();send('status');
  }});
 }

 // Right after a tap the desktop still reports the old value; keep the new one until it catches up.
 function hold(key,value){held[key]={value,until:Date.now()+HOLD};state[key]=value;paint()}
 function fill(range,value){if(!range||range.matches(':active'))return;range.value=value;range.style.setProperty('--fill',value+'%')}

 function paint(){
  if(!connected||mode==='sync')return;
  const link=el('link');link.textContent=failures?'Reconnecting…':'Connected · '+pair.address;link.classList.toggle('lost',failures>0);
  root.classList.toggle('dr-playing',mode==='tv'||!!state.playing);
  if(mode==='tv')return;
  el('title').textContent=state.title||'Nothing playing';el('artist').textContent=state.artist||'';
  el('play').textContent=state.playing?'Ⅱ':'▶';
  el('play').setAttribute('aria-label',state.playing?'Pause':'Play');
  fill(el('progress'),state.progress||0);fill(el('volume'),state.volume||0);
  el('level').textContent=(state.volume||0)+'%';
  paintArt();
 }
 // The desktop does not send covers. Use this phone's copy of the song when there is one.
 function paintArt(){
  const same=(a,b)=>String(a||'').toLowerCase()===String(b||'').toLowerCase();
  const song=songs.find(s=>same(s.Name,state.title)&&same(s.Artists?.join(', '),state.artist)&&s.AlbumPrimaryImageTag);
  const key=song?.AlbumId||'';if(key===artKey)return;artKey=key;
  el('display').innerHTML=song?art(song):'<div class="dr-rune"><img src="rune.svg" alt=""></div>';
  el('backdrop').innerHTML=song?art(song):'';
 }

 function send(command){
  if(!pair)return;
  clearTimeout(timer);Vault.send(pair.address,pair.code,command,++seq);
 }
 function later(ms){clearTimeout(timer);if(!root.hidden&&!document.hidden)timer=setTimeout(()=>send('status'),ms)}

 window.pairResult=(n,raw)=>{
  if(n!==seq||!pair)return;
  if(raw===null){
   // Never retry a first attempt: the desktop locks after ten wrong codes.
   if(!connected||++failures>RETRIES){
    const lost=connected;failures=0;held={};
    showPairing(lost?'Connection lost. If the remote was restarted, enter the new address and code.':'Could not connect. Check the address, the code and that both devices use the same Wi-Fi.');
    return;
   }
   paint();later(1000);return;
  }
  failures=0;
  if(!raw){paint();later(350);return}
  let data;try{data=JSON.parse(raw)}catch{later(1200);return}
  if(!connected){connected=true;opener.classList.add('paired');try{localStorage.setItem('saga-desktop-address',pair.address)}catch{}}
  const next=data.mode==='tv'?'tv':'music';state=data;
  if(goal==='sync'&&next==='music')return showSync();
  if(next!==mode)showControls(next);
  for(const [key,h] of Object.entries(held))if(Date.now()<h.until)state[key]=h.value;else delete held[key];
  paint();later(1200);
 };

 root.addEventListener('click',e=>{
  const b=e.target.closest('button');if(!b)return;
  if(b.dataset.act==='close')return close();
  if(b.dataset.act==='sync'){goal='sync';return showSync()}
  if(b.dataset.act==='disconnect'){pair=null;held={};failures=0;++seq;return showPairing()}
  if(b.dataset.step){
   const v=Math.max(0,Math.min(100,(state.volume||0)+Number(b.dataset.step)));
   hold('volume',v);return send('volume:'+v);
  }
  const cmd=b.dataset.cmd;if(!cmd)return;
  if(cmd==='pause'&&mode==='music')hold('playing',!state.playing);
  if(cmd==='shuffle'||cmd==='repeat')toast(cmd==='shuffle'?'Shuffle switched on your computer.':'Repeat switched on your computer.');
  send(cmd);
 });
 root.addEventListener('input',e=>{
  const r=e.target;if(!r.dataset.range)return;
  r.style.setProperty('--fill',r.value+'%');
  if(r.dataset.range==='volume')el('level').textContent=r.value+'%';
 });
 root.addEventListener('change',e=>{
  const type=e.target.dataset.range;if(!type)return;
  hold(type==='seek'?'progress':'volume',Number(e.target.value));send(type+':'+e.target.value);
 });
 document.addEventListener('visibilitychange',()=>{if(document.hidden)clearTimeout(timer);else if(connected&&!root.hidden&&mode!=='sync')send('status')});

 const behind=on=>{for(const node of document.querySelectorAll('.shell,#sidebar,.player,#tabs'))node.inert=on;document.body.classList.toggle('remote-open',on)};
 function open(target='remote'){
  goal=target==='sync'||SagaSync.running()?'sync':'remote';
  root.hidden=false;behind(true);
  if(goal==='sync'&&(connected||SagaSync.running()))showSync();
  else if(connected&&mode==='sync'){mode='';showControls('music');paint();send('status')}
  else if(connected){paint();send('status')}else showPairing();
  root.querySelector('[data-act=close]').focus();
 }
 function close(){clearTimeout(timer);SagaSync.leave();root.hidden=true;behind(false);opener.focus()}
 return {open,close,isOpen:()=>!root.hidden};
})();
