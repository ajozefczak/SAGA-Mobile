const {chromium}=require('playwright-core');
const path=require('path'),fs=require('fs'),assert=require('node:assert/strict');
(async()=>{
 for(const file of ['air.js','saga26.js','live.css']){
   assert.doesNotMatch(fs.readFileSync('app/src/main/assets/'+file,'utf8'),/airRemote|air-pair|data-cmd="remote"|tv-remote/);
 }
 assert.equal(fs.existsSync('app/src/main/java/pl/saga/mobile/TvHost.java'),false);
 const browser=await chromium.launch({channel:'chrome',args:['--no-sandbox']});
 try{
 const page=await browser.newPage({viewport:{width:390,height:844},hasTouch:true,isMobile:true});
 const errors=[],missing=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log('UI error',e.stack)});
 const tracks=['Audio','MusicVideo','Video'].map((Type,i)=>({Type,Id:String(i+1).repeat(64),Artist:'Artist',Name:'Title '+i,Album:'Album',RunTimeTicks:2100000000,Genre:'Rock',Mime:'audio/mpeg',Cover:true}));
 const cover=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==','base64');
 // Half a minute of silence, so playback starts instead of showing the error dialog.
 const wav=Buffer.alloc(44+8000*30,128);
 wav.write('RIFF',0);wav.writeUInt32LE(wav.length-8,4);wav.write('WAVEfmt ',8);wav.writeUInt32LE(16,16);
 wav.writeUInt16LE(1,20);wav.writeUInt16LE(1,22);wav.writeUInt32LE(8000,24);wav.writeUInt32LE(8000,28);
 wav.writeUInt16LE(1,32);wav.writeUInt16LE(8,34);wav.write('data',36);wav.writeUInt32LE(wav.length-44,40);
 await page.route('**/*',route=>{
   const name=new URL(route.request().url()).pathname.slice(1);
   if(name==='catalog')return route.fulfill({json:tracks});
   if(name.startsWith('Audio/')){
     // LibraryActivity answers ranges too; without them the browser cannot seek.
     const range=/^bytes=(\d+)-(\d*)$/.exec(route.request().headers().range||'');
     if(!range)return route.fulfill({contentType:'audio/wav',headers:{'Accept-Ranges':'bytes'},body:wav});
     const from=+range[1],to=Math.min(wav.length-1,range[2]?+range[2]:wav.length-1);
     return route.fulfill({status:206,contentType:'audio/wav',headers:{'Accept-Ranges':'bytes','Content-Range':'bytes '+from+'-'+to+'/'+wav.length},body:wav.subarray(from,to+1)});
   }
   // Like LibraryActivity: only tracks have cover files, never albums, artists or playlists.
   const image=/^Items\/([^/]+)\/Images\//.exec(name);
   if(image){
     if(tracks.some(t=>t.Id===image[1]&&t.Cover))return route.fulfill({contentType:'image/png',body:cover});
     missing.push(name);return route.fulfill({status:404,body:''});
   }
   if(!/^[a-zA-Z0-9._-]+$/.test(name))return route.abort();
   return route.fulfill({path:path.resolve('app/src/main/assets',name)});
 });
 await page.addInitScript(()=>window.Vault={fav(){},pick(){}});
 await page.goto('https://saga.invalid/index.html');
 page.setDefaultTimeout(4500);
 await page.waitForFunction(()=>typeof songs!=='undefined'&&songs.length===1);
 await page.click('#sagaMenu');
 await page.click('nav [data-view="songs"]');
 await page.waitForSelector('#main [data-track]');
 for(const name of ['albums','artists','genres','videos','concerts','room','queue','favorites','mixes','journal','care','shelf','search','canvas','import','home']){
   console.log('Page',name);
   await page.evaluate(n=>document.querySelector('nav [data-view="'+n+'"]').click(),name);
   await page.waitForTimeout(100);
   assert.ok(await page.locator('#main').innerText());
 }
 await page.evaluate(async()=>{
   const p=await api('/Playlists',{method:'POST',body:{Name:'Test',Ids:[songs[0].Id]}});
   if((await api('/Playlists/'+p.Id+'/Items')).Items.length!==1)throw Error('Playlist failure');
 });
 // The desktop palette and fonts must survive bundling; without them buttons turn dark on dark.
 const look=await page.evaluate(async()=>{
   await Promise.all([document.fonts.load('800 20px Manrope'),document.fonts.load('14px "DM Sans"')]);
   const loaded=[...document.fonts].filter(f=>f.status==='loaded').map(f=>f.family.replaceAll('"',''));
   return {green:getComputedStyle(document.documentElement).getPropertyValue('--green').trim(),loaded};
 });
 assert.ok(look.green,'theme palette missing');
 assert.ok(look.loaded.includes('Manrope')&&look.loaded.includes('DM Sans'),'fonts missing');
 for(const name of ['home','albums','room','favorites','search']){
   await page.tap('#tabs [data-view="'+name+'"]');
   assert.equal(await page.getAttribute('#tabs [aria-current]','data-view'),name);
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
 }
 await page.fill('#search','Title');
 await page.waitForSelector('#main [data-track]');
 await page.tap('#tabs [data-view="home"]');
 assert.equal(await page.isVisible('#search'),false);
 await page.evaluate(()=>start(songs,0));
 await page.tap('#now');
 assert.ok(await page.locator('.player.expanded').isVisible());
 assert.equal(await page.isVisible('#tabs'),false);
 await page.tap('#trackDetails');
 assert.ok(await page.isVisible('#nowPlayingPanel'));
 await page.tap('#nowPanelClose');
 assert.ok(await page.isVisible('#tabs'));
 // Leaving and coming back: the background player below follows the same bridge as LibraryActivity.
 const fakePlayer=()=>{
   window.bg=null;window.released=[];
   const ms=()=>bg.ms+(bg.playing?performance.now()-bg.at:0);
   Vault.handoff=(list,index,at,again)=>{bg={ids:JSON.parse(list).map(t=>t.Id),index,ms:at,at:performance.now(),playing:true,repeat:again}};
   Vault.background=()=>bg?JSON.stringify({id:bg.ids[bg.index],index:bg.index,ms:Math.round(ms()),playing:bg.playing,repeat:bg.repeat}):'';
   Vault.backgroundQueue=()=>JSON.stringify(bg?bg.ids:[]);
   Vault.release=()=>{if(bg)released.push({player:ms()/1000,page:audio.currentTime,playing:!audio.paused});bg=null};
 };
 await page.evaluate(fakePlayer);
 const returned=()=>page.waitForFunction(()=>released.length===1);
 const smooth=async()=>{
   const r=await page.evaluate(()=>released.pop());
   assert.ok(r.playing,'the background player stopped before the page was playing');
   assert.ok(Math.abs(r.player-r.page)<.3,'the song jumped from '+r.player+' to '+r.page);
 };
 await page.waitForFunction(()=>!audio.paused&&audio.currentTime>.3);
 const before=await page.evaluate(()=>{
   window.loads=0;audio.addEventListener('loadstart',()=>loads++);
   Ygg.sleep();return {paused:audio.paused,session:playSession};
 });
 assert.equal(before.paused,true);
 await page.waitForTimeout(700);
 await page.evaluate(()=>Ygg.wake());
 await returned();await smooth();
 assert.deepEqual(await page.evaluate(()=>[loads,playSession]),[0,before.session],'returning must not load the song again');
 // Leaving again straight away keeps the background player going.
 await page.evaluate(()=>{Ygg.sleep();Ygg.wake();Ygg.sleep()});
 await page.waitForTimeout(900);
 assert.deepEqual(await page.evaluate(()=>[released.length,audio.paused,!!bg?.playing]),[0,true,true]);
 // The next song started in the background.
 const second='9'.repeat(64);
 await page.evaluate(id=>{
   queue.push({...queue[0],Id:id,Name:'Second',ImageTags:{}});
   bg={ids:queue.map(t=>t.Id),index:1,ms:5000,at:performance.now(),playing:true};Ygg.wake();
 },second);
 await returned();await smooth();
 assert.deepEqual(await page.evaluate(()=>[current.Id,index]),[second,1]);
 // Paused from the notification: the page shows that song and stays quiet.
 await page.evaluate(()=>{Ygg.sleep();bg={...bg,index:0,ms:8000,playing:false};Ygg.wake()});
 await returned();
 await page.waitForFunction(()=>index===0&&Math.abs(audio.currentTime-8)<.1);
 assert.equal(await page.evaluate(()=>{released.pop();return audio.paused}),true);
 // The heart and repeat buttons of the player in the notification panel.
 assert.deepEqual(await page.evaluate(()=>{
   const id=songs[0].Id;Ygg.favorite(id,true);
   const seen=[songs[0].UserData.IsFavorite,queue[0].UserData.IsFavorite];
   Ygg.favorite(id,false);return [...seen,songs[0].UserData.IsFavorite];
 }),[true,true,false]);
 await page.evaluate(()=>{bg={ids:queue.map(t=>t.Id),index:0,ms:8000,at:performance.now(),playing:false,repeat:true};Ygg.wake()});
 await returned();
 assert.deepEqual(await page.evaluate(()=>{released.pop();const on=repeat;$('#repeat').click();return [on,repeat]}),[true,false]);
 // Android closed the page while the music played on.
 await page.addInitScript(fakePlayer);
 await page.addInitScript(id=>{bg={ids:[id],index:0,ms:12000,at:performance.now(),playing:true}},'1'.repeat(64));
 await page.reload();
 await returned();await smooth();
 assert.deepEqual(await page.evaluate(()=>[queue.length,current.Id]),[1,'1'.repeat(64)]);
 // In-app updates: check, offer, download, confirm, and a refused install.
 await page.evaluate(()=>{
   Vault.version=()=>'0.3.101';
   Vault.checkUpdate=()=>setTimeout(()=>sagaUpdate({type:'checked',available:true,latest:'0.3.102',mb:196}),10);
   Vault.installUpdate=()=>{sagaUpdate({type:'progress',percent:42})};
   openSettings('updates');
 });
 await page.tap('#updateAction');
 await page.waitForFunction(()=>document.querySelector('#updateAction').textContent==='Update & restart');
 assert.equal(await page.isVisible('#updateReady'),true);
 await page.tap('#updateAction');
 assert.match(await page.innerText('#updateStatus'),/42%/);
 assert.equal(await page.isDisabled('#updateAction'),true);
 await page.evaluate(()=>sagaUpdate({type:'confirm'}));
 await page.evaluate(()=>sagaUpdate({type:'failed',reason:'cancelled'}));
 assert.equal(await page.isDisabled('#updateAction'),false);
 await page.evaluate(()=>dialog.close());
 // Desktop remote against a fake receiver that speaks the saga-player protocol.
 await page.evaluate(()=>{
   window.sent=[];window.desk={mode:'music',title:'Desktop song',artist:'Artist',progress:20,volume:50,playing:true};
   Vault.send=(address,code,cmd,n)=>{sent.push(cmd);setTimeout(()=>{
     if(code!=='12345678')return pairResult(n,null);
     if(cmd==='status')return pairResult(n,JSON.stringify(desk));
     if(cmd==='pause')desk.playing=!desk.playing;
     if(cmd.startsWith('volume:'))desk.volume=+cmd.slice(7);
     pairResult(n,'');
   },20)};
 });
 await page.tap('#mobileRemote');
 await page.fill('#desktopRemote [name=address]','http://192.168.1.20:51234');
 await page.fill('#desktopRemote [name=code]','00000000');
 await page.tap('#desktopRemote .primary');
 await page.waitForFunction(()=>document.querySelector('.dr-status')?.textContent.startsWith('Could not connect'));
 assert.equal(await page.evaluate(()=>sent.length),1,'a wrong code must not be retried');
 await page.fill('#desktopRemote [name=code]','12345678');
 await page.tap('#desktopRemote .primary');
 await page.waitForSelector('.dr-play');
 assert.equal(await page.innerText('.dr-track h1'),'Desktop song');
 await page.tap('.dr-play');
 await page.waitForFunction(()=>desk.playing===false);
 await page.tap('#desktopRemote [data-step="5"]');
 await page.waitForFunction(()=>desk.volume===55);
 // Music sync: refused by an older desktop, then choose, run and stop.
 await page.evaluate(()=>{
   window.syncNow={phase:'idle'};
   window.syncCalls=[];
   Vault.syncState=()=>JSON.stringify(syncNow);
   Vault.syncScan=(a,c)=>{syncCalls.push(['scan',a,c]);syncNow={phase:'scanning',done:500};setTimeout(()=>syncNow={phase:'ready'},50)};
   Vault.syncSummary=()=>JSON.stringify({songs:1240,playlists:[{id:'p1',name:'Road trip',songs:34,bytes:9e8}],albums:[{id:'a1',name:'Folkesange',by:'Myrkur',songs:12,bytes:3.1e8},{id:'a2',name:'In Rainbows',by:'Radiohead',songs:10,bytes:4.2e8},{id:'a3',name:'Mezzanine',by:'Massive Attack',songs:11,bytes:4.6e8}]});
   Vault.syncEstimate=c=>{c=JSON.parse(c);const n=c.mode==='all'?1240:c.mode==='favorites'?86:c.albums.length*11+c.playlists.length*34;return JSON.stringify({songs:n,missing:n,bytes:n*3e7,free:2.4e10})};
   Vault.syncStart=(a,c,choice)=>{syncCalls.push(['start',choice]);setTimeout(()=>syncNow={phase:'running',done:12,total:46,bytes:4.1e8,totalBytes:1.21e9,title:'Leaves of Yggdrasil'},200)};
   Vault.syncStop=()=>{syncNow={phase:'done',reason:'stopped',added:12,updated:0,failed:0}};
 });
 await page.tap('#desktopRemote [data-act="sync"]');
 assert.match(await page.innerText('#desktopRemote'),/has not allowed music sync/);
 assert.equal(await page.evaluate(()=>syncCalls.length),0);
 await page.tap('#desktopRemote [data-sync="back"]');
 await page.evaluate(()=>{desk.sync=true;sent.length=0});
 await page.waitForFunction(()=>sent.filter(c=>c==='status').length>1);
 await page.tap('#desktopRemote [data-act="sync"]');
 await page.waitForSelector('#desktopRemote [value="pick"]');
 await page.tap('#desktopRemote [value="pick"]');
 assert.equal(await page.isDisabled('#desktopRemote [data-sync="start"]'),true,'nothing chosen yet');
 await page.tap('#desktopRemote [value="p1"]');
 await page.fill('#desktopRemote [type="search"]','myrkur');
 assert.equal(await page.locator('#desktopRemote .dr-row').count(),1);
 await page.tap('#desktopRemote [value="a1"]');
 await page.tap('#desktopRemote [data-sync="start"]');
 await page.waitForFunction(()=>/12 of 46 songs/.test(document.querySelector('#desktopRemote').innerText));
 const chosen=JSON.parse(await page.evaluate(()=>syncCalls.at(-1)[1]));
 assert.deepEqual(chosen,{mode:'pick',playlists:['p1'],albums:['a1']});
 await page.evaluate(()=>{DesktopRemote.close();DesktopRemote.open()});
 assert.match(await page.innerText('#desktopRemote'),/Syncing music/,'a running sync must be shown again');
 await page.tap('#desktopRemote [data-sync="stop"]');
 await page.waitForFunction(()=>/12 songs added/.test(document.querySelector('#desktopRemote').innerText));
 await page.tap('#desktopRemote [data-sync="back"]');
 await page.waitForSelector('.dr-play');
 // The page must refresh through the exact script the app runs when a sync ends.
 const synced=/librarySynced=\(\)->js\("(.*?)"\);/.exec(fs.readFileSync('app/src/main/java/pl/saga/mobile/LibraryActivity.java','utf8'))[1];
 // A synced library: album artist groups the album, each artist gets a page, playlists follow the desktop.
 tracks.push({Type:'Audio',Id:'9'.repeat(64),Artist:'One, Two',Artists:['One','Two'],AlbumArtist:'One',Name:'Duet',Album:'Pair',Disc:2,Cover:true,RunTimeTicks:2100000000,Mime:'audio/flac'});
 for(const ids of [['9'.repeat(64),'1'.repeat(64)],['9'.repeat(64)]]){
   await page.evaluate(ids=>{Vault.syncedPlaylists=()=>JSON.stringify({stamp:ids.length,items:[{id:'jf-x',name:'From desktop',ids}]})},ids);
   await page.evaluate(synced);
   await page.waitForFunction(n=>playlists.find(p=>p.Id==='jf-x')?.ChildCount===n&&albums.some(a=>a.Name==='Pair'),ids.length);
   assert.equal(await page.evaluate(async()=>(await api('/Playlists/jf-x/Items')).Items.length),ids.length);
 }
 assert.deepEqual(await page.evaluate(()=>{const s=songs.find(s=>s.Name==='Duet');return [s.Artists,s.AlbumArtist,s.ParentIndexNumber]}),[['One','Two'],'One',2]);
 await page.evaluate(()=>DesktopRemote.close());
 for(const name of ['home','albums','artists']){
   await page.evaluate(n=>document.querySelector('nav [data-view="'+n+'"]').click(),name);
   await page.waitForFunction(()=>[...document.querySelectorAll('#main .art img')].some(i=>i.naturalWidth));
 }
 await page.evaluate(()=>DesktopRemote.open());
 await page.waitForSelector('.dr-play');
 await page.evaluate(()=>{desk={mode:'tv'}});
 await page.waitForSelector('#desktopRemote [data-cmd="retro"]');
 await page.evaluate(()=>Ygg.back());
 assert.equal(await page.isVisible('#desktopRemote'),false);
 // The interface removes broken pictures, so look at the requests instead.
 assert.deepEqual(missing,[],'covers without a file');
 assert.deepEqual(errors,[]);
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
