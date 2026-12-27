'use strict';
const Ygg=(()=>{
 const read=(k,f)=>JSON.parse(localStorage.getItem('yg:'+k)||'null')??f;
 const write=(k,v)=>localStorage.setItem('yg:'+k,JSON.stringify(v));
 const lists=read('lists',[]),patches=read('tags',{}),history=read('plays',{});
 const covers=read('covers',{}),artMap=new Map(),items=new Map();
 const rawFetch=window.fetch.bind(window);
 const key=(prefix,name)=>prefix+Array.from(new TextEncoder().encode(name)).reduce((h,n)=>Math.imul(h^n,16777619)>>>0,2166136261).toString(16);
 function put(t,art){
   const id=t.Id;
   Object.assign(t,patches[id]);
   if(covers[id])art=id;
   if(art){artMap.set(id,art);t.ImageTags={Primary:covers[id]||art}}
   t.UserData={...history[id],IsFavorite:t.Favorite||false};
   items.set(id,t);return t;
 }
 async function build(){
   const data=await (await rawFetch('/catalog')).json();
   items.clear();artMap.clear();
   for(const t of data){
    const artist=t.Artist||'Unknown artist',aid=key('ar',artist),album=key('al',artist+'|'+t.Album);
    const cover=t.Cover?t.Id:null;
    const artists=[{Name:artist,Id:aid}];
    const tags={Artists:[artist],ArtistItems:artists,AlbumArtists:artists,AlbumArtist:artist,ProductionYear:+t.Year||null,
     Genres:t.Genre?[t.Genre]:[],DateCreated:new Date(t.Added||0).toISOString()};
    if(t.Type==='Audio'){
      if(!items.has(aid)||cover&&!artMap.has(aid))put({Type:'MusicArtist',Id:aid,Name:artist,...tags},cover);
      if(!items.has(album))put({Type:'MusicAlbum',Id:album,Name:t.Album,...tags,ChildCount:0,RunTimeTicks:0},cover);
      const record=items.get(album);
      if(cover&&!artMap.has(album))put(record,cover);
      record.ChildCount++;record.RunTimeTicks+=t.RunTimeTicks;
      t.AlbumId=album;t.IndexNumber=parseInt(t.Track)||0;t.AlbumPrimaryImageTag=record.ImageTags?.Primary;
    }
    const stream={Type:t.Type==='Audio'?'Audio':'Video',Codec:t.Mime?.split('/')[1],BitRate:+t.Bitrate||null,SampleRate:+t.Rate||null};
    put({...t,...tags,MediaStreams:[stream],MediaSources:[{Id:t.Id,Container:stream.Codec,Bitrate:stream.BitRate,MediaStreams:[stream]}]},cover);
   }
   for(const l of lists)put(l,artMap.get(l.entries[0]?.id));
 }
 const ready=build();
 function page(rows,q){
    const start=+q.StartIndex||0;
    return {Items:rows.slice(start,start+(+q.Limit||rows.length)),TotalRecordCount:rows.length};
 }
 const entry=id=>({id,key:crypto.randomUUID()});
 async function api(path,{method='GET',query:q={},body={}}={}){
   await ready;
   const parts=path.split('/').filter(Boolean).map(decodeURIComponent),last=parts.at(-1);
   const [base,id,op,which,move,n]=parts;
   const missing=()=>{throw Object.assign(Error('Not in Yggdrasil'),{status:404})};
   const all=[...items.values()];
   if(base==='Sessions'){
     if(!id)return [];
     if(!op&&body.ItemId){
       const item=items.get(body.ItemId);
       if(item){
        history[item.Id]={PlayCount:(history[item.Id]?.PlayCount||0)+1,LastPlayedDate:new Date().toISOString()};
        Object.assign(item.UserData,history[item.Id]);write('plays',history);
       }
     }
     return {};
   }
   if(base==='UserViews'||last==='Views')return {Items:[{Id:'concerts',Name:'Yggdrasil · Concerts',CollectionType:'movies'}]};
   if(base==='Audio'&&op==='Lyrics')return read('lyrics:'+id,null)||missing();
   if(op==='FavoriteItems'){
     const item=items.get(last)||missing();
     if(!!item.Favorite!==(method==='POST'))Vault.fav(last);
     item.Favorite=method==='POST';item.UserData.IsFavorite=item.Favorite;return item.UserData;
   }
   if(base==='Artists')return items.get(key('ar',id))||missing();
   if(base==='Playlists'){
     let list=items.get(id);
     if(!id){
       list=put({Id:crypto.randomUUID(),Name:body.Name,Type:'Playlist',entries:(body.Ids||[]).map(entry)});
       lists.push(list);
     }else if(!list)missing();
     else if(op==='Items'&&method==='GET')return page(list.entries.filter(e=>items.has(e.id)).map(e=>({...items.get(e.id),PlaylistItemId:e.key})),q);
     else if(move==='Move'){
       const from=list.entries.findIndex(e=>e.key===which);if(from<0)missing();
       list.entries.splice(+n,0,...list.entries.splice(from,1));
     }else if(method==='DELETE')list.entries=list.entries.filter(e=>!String(q.EntryIds).split(',').includes(e.key));
     else if(op==='Items')list.entries.push(...String(q.Ids).split(',').map(entry));
     else Object.assign(list,body);
     list.ChildCount=list.entries.length;write('lists',lists);return list;
   }
   if(base==='Items'&&!id){
     const types=(q.IncludeItemTypes||'').split(',');
     const rows=all.filter(t=>(!q.IncludeItemTypes||types.includes(t.Type))&&
      (!q.ParentId||(q.ParentId==='concerts'?t.Type==='Video':t.AlbumId===q.ParentId))&&
      (!q.ArtistIds||t.ArtistItems?.some(a=>a.Id===q.ArtistIds))&&
      (!q.SearchTerm||[t.Name,t.Artist,t.Album].join(' ').toLowerCase().includes(q.SearchTerm.toLowerCase())));
     if(q.SortBy==='SortName')rows.sort((a,b)=>a.Name.localeCompare(b.Name));
     return page(rows,q);
   }
   if(op==='SpecialFeatures')return [];
   if(op==='InstantMix'){
     const song=items.get(id);
     return page(all.filter(t=>t.Type==='Audio'&&t.Id!==id&&(t.Artist===song?.Artist||t.Genres.some(g=>song?.Genres.includes(g)))),q);
   }
   if(op==='PlaybackInfo')return items.get(id)||missing();
   const target=items.get(last)||missing();
   if(method==='POST'){
     const patch=patches[last]||={};
     for(const k of ['Name','Overview','Genres','ProductionYear','PremiereDate','Album','IndexNumber','SortName','CommunityRating'])
       if(k in body)patch[k]=body[k];
     Object.assign(target,patch);write('tags',patches);
   }
   return structuredClone(target);
 }
 function lyrics(text){
    const lines=[];
    for(const line of text.split(/\r?\n/)){
      const matches=[...line.matchAll(/\[(\d+):(\d+(?:\.\d+)?)\]/g)];
      const value=line.replace(/\[.*?\]|<\d+:[\d.]+>/g,'').trim();
      if(matches.length)for(const m of matches)lines.push({Start:Math.round((60*+m[1]+ +m[2])*1e7),Text:value});
      else if(value)lines.push({Text:value});
    }
    return {Lyrics:lines};
 }
 window.fetch=async(url,options={})=>{
   const u=new URL(url,location.href),[,type,id,sub]=u.pathname.split('/');
   if(options.method==='POST'&&sub==='Lyrics'){
      write('lyrics:'+id,lyrics(await options.body.text()));return new Response(null,{status:204});
   }
   if(options.method==='POST'&&sub==='Images'){
      if(!Vault.cover(id,options.body))throw Error('Cover not saved');
      covers[id]=Date.now()+'';write('covers',covers);put(items.get(id),id);return new Response(null,{status:204});
   }
   if(type==='Items'&&sub==='Images'&&artMap.has(id))u.pathname='/Items/'+artMap.get(id)+'/Images/Primary';
   return rawFetch(u,options);
 };
 function open(){view='import';$('#search').value='';render();}
 function renderVault(){
    currentList=[];$('#crumb').textContent='Yggdrasil';
    $('#main').innerHTML='<section class="vault"><small>SAGA  /  ON THIS DEVICE</small><h1>Yggdrasil</h1><p>Your private collection · '+songs.length+' songs · '+albums.length+' albums</p>'+
      '<div class="chips"><button class="primary" data-pick-type="Audio">＋ Music</button><button class="chip" data-pick-type="MusicVideo">Music videos</button><button class="chip" data-pick-type="Video">Concerts</button></div><p id="ygStatus">Imported files stay on this device. Keep your originals.</p>'+
      '<details><summary>Import from YouTube</summary><form id="ytLocal"><input type="url" required placeholder="https://youtu.be/…" aria-label="YouTube URL"><select aria-label="Type"><option value="Audio">Music</option><option value="MusicVideo">Music video</option><option value="Video">Concert</option></select><button class="chip">Import</button></form></details>'+
      '<h3>Manage files</h3><input id="vaultFilter" placeholder="Find a file"><div id="vaultFiles"></div></section>';
    document.querySelectorAll('[data-pick-type]').forEach(b=>b.onclick=()=>Vault.pick(b.dataset.pickType));
    $('#ytLocal').onsubmit=e=>{e.preventDefault();Vault.download(e.target.elements[0].value,e.target.elements[1].value)};
    const show=()=>$('#vaultFiles').innerHTML=[...items.values()].filter(t=>t.Mime!==undefined&&t.Name.toLowerCase().includes($('#vaultFilter').value.toLowerCase())).slice(0,100).map(t=>'<div class="version-row"><span>'+esc(t.Name)+'<small>'+esc(t.Artist)+' · '+t.Type+'</small></span><button data-drop-file="'+t.Id+'">Remove</button></div>').join('');
    $('#vaultFilter').oninput=show;show();
    $('#vaultFiles').onclick=e=>{if(e.target.dataset.dropFile)Vault.remove(e.target.dataset.dropFile)};
 }
 function back(){
   const modal=document.querySelector('dialog[open]');
   if(modal)modal.close();
   else if(document.body.classList.contains('drawer'))document.body.classList.remove('drawer');
   else if(player.classList.contains('expanded'))setPlayerExpanded(false);
   else if(!$('#nowPlayingPanel').hidden)setNowPanelOpen(false);
   else if(!$('#sagaBack').disabled)$('#sagaBack').click();
   else Vault.quit();
 }
 function sleep(){
   if(current&&!audio.paused&&!videoOpen){
      Vault.handoff(JSON.stringify(queue.map(t=>({Id:t.Id,Name:t.Name,Artist:t.Artists?.[0]}))),index,Math.floor(audio.currentTime*1000));
      audio.pause();
   }
 }
 async function wake(id,ms,playing){
   await ready;
   const at=queue.findIndex(t=>t.Id===id);
   if(at>=0&&playing)await start(queue,at,true,ms/1000);
   else if(current?.Id===id)audio.currentTime=ms/1000;
 }
 async function reload(){
    await build();await loadLibrary();await SagaLive.refresh();toast('Yggdrasil · refreshed');
 }
 const progress=(n,total)=>{const label=$('#ygStatus');if(label)label.textContent='Importing '+n+' / '+total};
 document.addEventListener('DOMContentLoaded',()=>{
   $('#sagaMenu').onclick=()=>document.body.classList.toggle('drawer');
   $('#veil').onclick=()=>document.body.classList.remove('drawer');
   $('#sidebar').addEventListener('click',e=>{if(e.target.closest('button,a'))document.body.classList.remove('drawer')});
   $('#mobileRemote').onclick=()=>phoneRemote();
   $('#now').addEventListener('click',()=>{if(current&&!player.classList.contains('expanded'))setPlayerExpanded(true)});
 });
 return {api,render:renderVault,open,back,sleep,wake,reload,progress};
})();

function phoneRemote(){
 modal(`<h2>SAGA Desktop</h2><p>On your computer open Settings → Jellyfin → Mobile remote or Saga TV → Remote. Use trusted Wi-Fi only: commands and the code travel over local HTTP.</p>
 <form id="pairPc"><label>Computer address<input required placeholder="192.168.1.20:51234"></label>
 <label>Pairing code<input type="password" inputmode="numeric" required pattern="[0-9]{8}" maxlength="8"></label>
 <button class="primary">Connect</button></form>
 <p id="pcStatus" role="status"></p><div id="pcControls" hidden>
 <h3 id="pcTitle"></h3><div class="chips"><button class="chip" data-pc="prev">⏮</button><button class="primary" data-pc="pause">Play / Pause</button><button class="chip" data-pc="next">⏭</button></div>
 <div id="pcMusic"><label>Position<input type="range" id="pcSeek"></label><label>Volume<input type="range" id="pcVolume"></label>
 <button class="chip" data-pc="shuffle">Shuffle</button><button class="chip" data-pc="repeat">Repeat</button></div>
 <div id="pcTv"><button class="chip" data-pc="start">From start</button><button class="chip" data-pc="live">Live</button><button class="chip" data-pc="retro">Retro</button></div>
 <button class="chip" id="disconnectPc">Disconnect</button></div>`);
 const form=$('#pairPc'),status=$('#pcStatus'),controls=$('#pcControls');
 let timer,seq=Math.floor(Math.random()*1e8);
 function send(cmd){clearTimeout(timer);Vault.send(form.elements[0].value.trim().replace(/^http:\/\//,'').replace(/\/$/,''),form.elements[1].value,cmd,++seq)}
 window.pairResult=(n,raw)=>{
   if(n!==seq||!form.isConnected||!dialog.open)return;
   if(raw===null){status.textContent='Connection failed. Check address and code.';form.hidden=false;controls.hidden=true;return}
   if(!raw){timer=setTimeout(()=>send('status'),300);return}
   const data=JSON.parse(raw);
   form.hidden=true;controls.hidden=false;status.textContent='Connected';
   $('#pcMusic').hidden=data.mode==='tv';$('#pcTv').hidden=data.mode!=='tv';
   $('#pcTitle').textContent=data.mode==='tv'?'Saga TV':[data.title,data.artist].filter(Boolean).join(' · ');
   if(!$('#pcSeek').matches(':active'))$('#pcSeek').value=data.progress||0;
   if(!$('#pcVolume').matches(':active'))$('#pcVolume').value=data.volume||0;
   timer=setTimeout(()=>{if(form.isConnected&&dialog.open)send('status')},1200);
 };
 form.onsubmit=e=>{e.preventDefault();status.textContent='Connecting…';send('status')};
 controls.onclick=e=>{if(e.target.dataset.pc)send(e.target.dataset.pc)};
 $('#pcSeek').onchange=e=>send('seek:'+e.target.value);
 $('#pcVolume').onchange=e=>send('volume:'+e.target.value);
 $('#disconnectPc').onclick=()=>dialog.close();
 dialog.addEventListener('close',()=>{clearTimeout(timer);delete window.pairResult},{once:true});
}
