'use strict';
// Updates from the main branch on GitHub. Java downloads, verifies and hands the APK to Android.
const SagaUpdates=(()=>{
 const DAY=864e5,read=(key,fallback)=>{try{return localStorage.getItem(key)??fallback}catch{return fallback}};
 const write=(key,value)=>{try{localStorage.setItem(key,value)}catch{}};
 const auto=()=>read('saga-auto-update','on')==='on';
 let info=null,phase='idle',percent=0,quiet=false;
 const messages={
  check:'Could not check GitHub. Check your connection and try again.',
  download:'The download failed or could not be verified. Nothing was changed.',
  permission:'Allow installs from SAGA Mobile in the Android settings that just opened, then tap the button again.',
  cancelled:'Installation cancelled. You can install it any time.',
  conflict:'Android refused this update because the installed app was signed with a different key. Install the new APK by hand once.',
  install:'Android could not install the update. Check free storage and try again.'};
 let message='';

 function check(silent=false){
  if(phase!=='idle')return;
  quiet=silent;phase='checking';message='';paint();window.Vault?.checkUpdate?.();
 }
 function install(){if(phase!=='idle')return;phase='downloading';percent=0;message='';paint();Vault.installUpdate()}

 window.sagaUpdate=event=>{
  if(event.type==='progress'){percent=event.percent;paint();return}
  if(event.type==='confirm'){phase='confirm';paint();return}
  phase='idle';
  if(event.type==='checked'){
   write('saga-update-checked',String(Date.now()));
   info=event;message=event.available?'':'You have the latest version.';
   $('#updateReady').hidden=!event.available;
   if(event.available&&quiet)toast('A Saga update is ready.');
  }else if(!(quiet&&event.reason==='check'))message=messages[event.reason]||messages.install;
  paint();
 };

 function paint(){
  const status=$('#updateStatus'),button=$('#updateAction');if(!status||!button)return;
  const ready=!!info?.available;
  status.textContent={checking:'Checking main on GitHub…',downloading:'Downloading… '+percent+'%',confirm:'Confirm the update in the Android window.'}[phase]
   ||message||(ready?'Version '+info.latest+' is ready · '+info.mb+' MB':'Updates come from the main branch on GitHub.');
  button.textContent=ready?'Update & restart':'Check for updates';
  button.disabled=phase!=='idle';
  const bar=$('#updateBar');bar.hidden=phase!=='downloading';bar.value=percent;
 }
 function panel(root){
  root.innerHTML=`<h4>SAGA Mobile</h4>
   <div class="update-card"><b>Installed version ${esc(window.Vault?.version?.()||'')}</b>
    <p id="updateStatus" role="status"></p><progress id="updateBar" max="100" value="0" hidden></progress>
    <button id="updateAction" class="primary"></button></div>
   <div class="pref-row"><div><b>Check automatically</b><p>Once a day when Saga starts. Installing always needs your tap.</p></div><button id="updateAuto" class="pref-switch" aria-label="Check automatically" aria-pressed="${auto()}"></button></div>
   <p>Your library, playlists and settings stay in place. Playback stops while Saga restarts.</p>`;
  $('#updateAction').onclick=()=>info?.available?install():check();
  $('#updateAuto').onclick=e=>{write('saga-auto-update',auto()?'off':'on');e.currentTarget.setAttribute('aria-pressed',String(auto()))};
  paint();
 }
 $('#updateReady').onclick=()=>openSettings('updates');
 if(auto()&&navigator.onLine&&Date.now()-Number(read('saga-update-checked','0'))>DAY)setTimeout(()=>check(true),4000);
 return {panel,check};
})();
