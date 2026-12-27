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
 const errors=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log('UI error',e.stack)});
 const tracks=['Audio','MusicVideo','Video'].map((Type,i)=>({Type,Id:String(i+1).repeat(64),Artist:'Artist',Name:'Title '+i,Album:'Album',RunTimeTicks:2100000000,Genre:'Rock',Mime:'audio/mpeg'}));
 await page.route('**/*',route=>{
   const name=new URL(route.request().url()).pathname.slice(1);
   if(name==='catalog')return route.fulfill({json:tracks});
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
 assert.deepEqual(errors,[]);
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
