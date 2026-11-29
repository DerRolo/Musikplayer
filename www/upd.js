/* Version, Update-Suche (APK) – gemeinsam für Haushaltsbuch und Krypto-Buch */
(function(){
const LS=(k,v)=>{try{if(v===undefined)return localStorage.getItem(k);if(v===null)localStorage.removeItem(k);else localStorage.setItem(k,v)}catch(e){return null}};
const esc=s=>String(s==null?'':s).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const U=window.UPD={info:null,res:null,busy:false,ver:{}};
U.isApk=()=>{try{const C=window.Capacitor;if(C&&C.isNativePlatform&&C.isNativePlatform())return true}catch(e){}return /; wv\)/.test(navigator.userAgent)||(location.hostname==='localhost'&&location.protocol==='https:'&&/Android/.test(navigator.userAgent))};
U.plat=()=>U.isApk()?'Android-App (APK)':(window.matchMedia&&matchMedia('(display-mode: standalone)').matches?'Web-App (zum Startbildschirm hinzugefügt)':'Web-Version im Browser');
U.repo=()=>{const r=(U.info&&U.info.repo)||LS('upd-repo')||'';if(r)return r;const m=location.hostname.match(/^([^.]+)\.github\.io$/),p=location.pathname.split('/')[1];return m&&p?m[1]+'/'+p:''};
U.load=()=>fetch('app-info.json',{cache:'no-store'}).then(r=>r.ok?r.json():null).then(j=>{U.info=j;U.patch()}).catch(()=>{});
U.setVer=(name,ver)=>{U.ver={name,ver};const add=()=>{const s=document.getElementById('sync');if(s&&!s.querySelector('.vtag')){const e=document.createElement('em');e.className='vtag';e.style.cssText='font-style:normal;margin-left:8px;opacity:.7';e.textContent='v'+ver;s.appendChild(e)}};if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',add);else add();setTimeout(add,500)};
U.html=(name,ver,date)=>{U.ver={name,ver,date};const i=U.info||{},apk=U.isApk(),auto=LS('upd-auto')!=='0';
  return`<details class="card" id="upd-det" ${LS('upd-open')==='1'?'open':''}><summary style="cursor:pointer;list-style:none"><b>Version ${esc(ver)}</b> <span class="muted small">· ${esc(name)} · Details und Updates ▾</span></summary>
  <div class="dg" style="margin-top:8px"><div><span class="muted small">App-Version</span><b>${esc(ver)}${date?' ('+esc(date)+')':''}</b></div><div><span class="muted small">Gebaut als</span><b id="upd-build">${i.name?'Build '+esc(i.name)+(i.built?' · '+esc(String(i.built).slice(0,16).replace('T',' '))+' UTC':''):(apk?'unbekannt (älterer Build)':'nur in der APK sichtbar')}</b></div><div><span class="muted small">Läuft als</span><b>${esc(U.plat())}</b></div><div><span class="muted small">Repository</span><b>${esc(U.repo()||'nicht bekannt')}</b></div></div>
  ${U.logHtml()}
  <div class="btns" style="margin-top:8px"><button class="btn pri" data-upd="check" ${U.busy?'disabled':''}>${U.busy?'Suche …':'Nach Update suchen'}</button></div>
  <div id="upd-res" class="small" style="margin-top:8px">${U.resHtml()}</div>
  ${apk?`<label style="display:flex;gap:8px;align-items:center;margin-top:10px"><input type="checkbox" data-upd="auto" ${auto?'checked':''}> Beim Start automatisch nach Updates suchen</label>`:'<div class="small muted" style="margin-top:8px">Die Web-Version aktualisiert sich beim Neuladen selbst. Falls du noch den alten Stand siehst, lade die Seite zweimal neu.</div>'}
  ${!(U.info&&U.info.repo)?`<div class="field" style="margin-top:10px"><label for="upd-repo">GitHub-Repository dieser App (Name/Repo)</label><input id="upd-repo" data-upd="repo" placeholder="z. B. meinname/haushaltsbuch" value="${esc(LS('upd-repo')||'')}"></div>`:''}</details>`};
U.logHtml=()=>{const L=window.CHANGELOG||[];if(!L.length)return'';const H={neu:'Neu',besser:'Besser',fix:'Behoben'},one=e=>`<div style="margin-top:8px"><b>${esc(e.v)}</b> <span class="muted small">${esc(e.d||'')}</span>${['neu','besser','fix'].filter(k=>e[k]&&e[k].length).map(k=>`<div class="small"><span class="muted">${H[k]}:</span> ${e[k].map(esc).join(' · ')}</div>`).join('')}</div>`;
  return`<div style="margin-top:12px"><b>Was ist neu</b>${L.slice(0,3).map(one).join('')}${L.length>3?`<details style="margin-top:8px"><summary class="small muted" style="cursor:pointer">Ältere Versionen</summary>${L.slice(3).map(one).join('')}</details>`:''}</div>`};
U.resHtml=()=>{const r=U.res;if(!r)return'';if(r.err)return`<span class="neg">${esc(r.err)}</span>`;if(r.nw){const nat=!!U.native();return`<b>Update verfügbar: ${esc(r.tag)}</b> <button class="btn sm pri" data-upd="${nat?'install':'get'}" style="margin-left:6px">${nat?'Installieren':'Herunterladen'}</button><div id="upd-prog" class="muted">${esc(U.stat||(nat?'Die App lädt das Update selbst und startet die Installation. Du bestätigst nur noch einmal. Deine Daten bleiben erhalten.':'Danach die heruntergeladene Datei antippen und „Installieren“ wählen. Deine Daten bleiben erhalten.'))}</div>`};return`<span class="pos">${esc(r.msg||'Du hast die neueste Version.')}</span>`};
U.patch=()=>{const e=document.getElementById('upd-res');if(e)e.innerHTML=U.resHtml();const b=document.getElementById('upd-build');if(b&&U.info&&U.info.name)b.textContent='Build '+U.info.name;document.querySelectorAll('[data-upd=check]').forEach(x=>{x.disabled=U.busy;x.textContent=U.busy?'Suche …':'Nach Update suchen'})};
U.check=async(manual)=>{if(U.busy)return;const repo=U.repo();if(!repo){U.res={err:'Das Repository ist nicht bekannt. Trage unten „Name/Repo“ ein, z. B. meinname/haushaltsbuch.'};U.patch();return}
  U.busy=true;U.patch();
  try{const r=await fetch('https://api.github.com/repos/'+repo+'/releases/latest',{headers:{Accept:'application/vnd.github+json'}});if(!r.ok)throw new Error(r.status===404?'Kein Release gefunden. Stimmt „'+repo+'“ und ist das Repository öffentlich?':'GitHub antwortet mit '+r.status);
    const j=await r.json(),m=String(j.body||'').match(/Build-Code:\s*(\d+)/),code=m?+m[1]:0,own=U.info&&U.info.code?+U.info.code:0,a=(j.assets||[]).find(x=>/\.apk$/i.test(x.name));
    if(!a)throw new Error('Im neuesten Release ist keine APK-Datei.');
    const nw=code&&(!own||code>own);U.res=nw?{nw:true,tag:j.tag_name||j.name,url:a.browser_download_url}:{msg:own?'Du hast die neueste Version ('+(U.info.name||'')+').':'Neueste Version: '+(j.tag_name||'')+'. Diese Installation kennt ihre Build-Nummer nicht.'};
    LS('upd-last',String(Date.now()));if(nw)U.banner()}
  catch(e){U.res={err:'Suche fehlgeschlagen: '+(e&&e.message||e)}}
  U.busy=false;U.patch()};
U.native=()=>{try{const C=window.Capacitor;return(C&&C.Plugins&&C.Plugins.Updater)||(C&&C.registerPlugin&&U.isApk()?C.registerPlugin('Updater'):null)}catch(e){return null}};
U.say=t=>{U.stat=t;const e=document.getElementById('upd-prog'),b=document.getElementById('upd-bt');if(e)e.textContent=t;if(b)b.textContent=t};
U.install=async()=>{const r=U.res;if(!r||!r.url)return;const P=U.native();if(!P||!P.install){U.get();return}
  try{const c=await P.canInstall();if(c&&c.ok===false){U.say('Bitte erlaube dieser App einmalig „Apps installieren“ und komm dann zurück.');await P.openSettings();return}}catch(e){U.get();return}
  try{if(P.addListener&&!U.lis){U.lis=true;P.addListener('progress',e=>U.say('Lade … '+(e&&e.pct!=null?e.pct+' %':'')))}
    U.busy2=true;U.say('Lade … 0 %');await P.install({url:r.url});U.say('Fertig geladen. Bestätige jetzt die Installation.')}
  catch(e){U.say('Fehler: '+(e&&e.message||e)+'. Ich öffne den Download im Browser.');setTimeout(U.get,1500)}
  U.busy2=false};
U.get=()=>{const r=U.res;if(!r||!r.url)return;const a=document.createElement('a');a.href=r.url;a.target='_blank';a.rel='noopener';document.body.appendChild(a);a.click();a.remove()};
U.banner=()=>{const r=U.res;if(!r||!r.nw||LS('upd-snooze')===r.tag||document.getElementById('upd-ban'))return;const d=document.createElement('div'),nat=!!U.native();d.id='upd-ban';d.style.cssText='position:fixed;left:12px;right:12px;bottom:76px;z-index:60;background:#0f6b55;color:#fff;border-radius:12px;padding:12px 14px;box-shadow:0 6px 20px rgba(0,0,0,.3);display:flex;gap:10px;align-items:center;font:14px system-ui,sans-serif';d.innerHTML=`<span style="flex:1">Update ${esc(r.tag)} verfügbar</span><button id="upd-bt" data-upd="${nat?'install':'get'}" style="background:#fff;color:#0f6b55;border:0;border-radius:8px;padding:8px 12px;font-weight:700">${nat?'Installieren':'Herunterladen'}</button><button data-upd="later" style="background:transparent;color:#fff;border:1px solid #fff;border-radius:8px;padding:8px 10px">Später</button>`;document.body.appendChild(d)};
document.addEventListener('click',e=>{const b=e.target.closest&&e.target.closest('[data-upd]');if(!b)return;const a=b.dataset.upd;if(a==='check')U.check(true);else if(a==='get')U.get();else if(a==='install')U.install();else if(a==='later'){const r=U.res;if(r&&r.tag)LS('upd-snooze',r.tag);const d=document.getElementById('upd-ban');if(d)d.remove()}});
document.addEventListener('change',e=>{const b=e.target;if(!b.dataset||!b.dataset.upd)return;if(b.dataset.upd==='auto')LS('upd-auto',b.checked?'1':'0');else if(b.dataset.upd==='repo'){LS('upd-repo',b.value.trim().replace(/^https?:\/\/github\.com\//,'').replace(/\/$/,''))}});
document.addEventListener('toggle',e=>{const d=e.target;if(d&&d.id==='upd-det')LS('upd-open',d.open?'1':'0')},true);
U.load().then(()=>{if(U.isApk()&&LS('upd-auto')!=='0'&&Date.now()-(+LS('upd-last')||0)>12*36e5)setTimeout(()=>U.check(false),3500)});
})();
