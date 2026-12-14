import * as THREE from 'three';
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';
import {worldPoint,VoxelCloud} from './core.js?v=1.0';

const $=id=>document.getElementById(id);
const CAP=200000,PATH_CAP=10000,MIN_DEPTH=.25;
const cloud=new VoxelCloud(CAP,.05);
let renderer,controls,session=null,starting=false,scanning=false,supported=false,dirty=true;
let depthFrames=0,lastSample=-Infinity,lastHUD=0,lastDepthAt=0,travel=0,pathCount=0,showARPoints=true,hasScan=false,refSpace=null,finishReason='',lastError='',depthMeta=null,lastSampleStats=null,resetHandler=null,depthErrors=0;
const pathData=new Float32Array(PATH_CAP*3),tmp=[0,0,0],inv=new THREE.Matrix4();
const scene=new THREE.Scene(),previewBG=new THREE.Color(0x060b14);
scene.background=previewBG;
const camera=new THREE.PerspectiveCamera(55,1,.03,100);
camera.position.set(3,2,4);
const geometry=new THREE.BufferGeometry(),positions=new THREE.BufferAttribute(cloud.xyz,3).setUsage(THREE.DynamicDrawUsage);
geometry.setAttribute('position',positions);geometry.setDrawRange(0,0);
const material=new THREE.PointsMaterial({color:0x42e1c0,size:.02,sizeAttenuation:true,transparent:false});
const points=new THREE.Points(geometry,material);points.frustumCulled=false;scene.add(points);
const pathGeometry=new THREE.BufferGeometry(),pathAttr=new THREE.BufferAttribute(pathData,3).setUsage(THREE.DynamicDrawUsage);
pathGeometry.setAttribute('position',pathAttr);pathGeometry.setDrawRange(0,0);
const pathLine=new THREE.Line(pathGeometry,new THREE.LineBasicMaterial({color:0xffbb55}));pathLine.frustumCulled=false;scene.add(pathLine);
const grid=new THREE.GridHelper(12,24,0x405e75,0x1a3246);grid.position.y=-1.5;scene.add(grid);
const axes=new THREE.AxesHelper(.35);scene.add(axes);

function status(message,kind=''){const e=$('status');e.textContent=message;e.className='status '+kind}
function arStatus(message){$('arStatus').textContent=message}
function diag(){
 const d={version:'1.0',secureContext:window.isSecureContext,webxr:!!navigator.xr,immersiveAR:supported,webgl2:!!renderer,threeRevision:THREE.REVISION,session:!!session,trackingSpace:refSpace?'local':null,depthUsage:session?.depthUsage??depthMeta?.usage??null,depthDataFormat:session?.depthDataFormat??depthMeta?.format??null,domOverlay:session?.domOverlayState?.type??depthMeta?.overlay??null,depth:depthMeta,depthFrames,points:cloud.count,voxelM:cloud.voxel,lastSample:lastSampleStats,device:navigator.userAgent,lastError:lastError||null};
 $('diagnostics').textContent=JSON.stringify(d,null,2);return d;
}
function buttons(){
 const active=!!session||starting;$('start').disabled=!supported||!renderer||active;$('check').disabled=active;$('export').disabled=active||!cloud.count;$('clear').disabled=active||!hasScan;$('fit').disabled=active||!cloud.count;$('voxel').disabled=active;$('samples').disabled=active;$('interval').disabled=active;$('range').disabled=active;$('pointSize').disabled=active;
 $('empty').hidden=cloud.count>0;$('arPause').textContent=scanning?'Pozastaviť':'Pokračovať';$('arPause').disabled=cloud.count>=CAP;$('arVisible').textContent=showARPoints?'Skryť body':'Zobraziť body';
}
function stats(){
 $('points').textContent=cloud.count.toLocaleString('sk-SK');$('distance').textContent=travel.toFixed(2)+' m';$('frames').textContent=depthFrames.toLocaleString('sk-SK');$('arStats').textContent=cloud.count.toLocaleString('sk-SK')+' / '+CAP.toLocaleString('sk-SK')+' bodov · '+travel.toFixed(1)+' m · '+depthFrames+' depth snímok';
}
function updateAttributes(start,count){
 if(count>0){positions.clearUpdateRanges();positions.addUpdateRange(start*3,count*3);positions.needsUpdate=true;geometry.setDrawRange(0,cloud.count)}
}
function resetScan(){
 cloud.clear(Number($('voxel').value));geometry.setDrawRange(0,0);pathGeometry.setDrawRange(0,0);pathCount=0;travel=0;depthFrames=0;lastSample=-Infinity;lastHUD=0;lastDepthAt=0;depthMeta=null;lastSampleStats=null;depthErrors=0;hasScan=false;finishReason='';lastError='';showARPoints=true;points.visible=true;grid.position.y=-1.5;stats();buttons();dirty=true;
}
function fit(){
 if(!cloud.count)return;
 const center=new THREE.Vector3(...cloud.min).add(new THREE.Vector3(...cloud.max)).multiplyScalar(.5);
 const span=new THREE.Vector3(...cloud.max).sub(new THREE.Vector3(...cloud.min));
 const radius=Math.max(.5,span.length()/2),distance=radius/Math.sin(THREE.MathUtils.degToRad(Math.min(camera.fov,2*Math.atan(Math.tan(THREE.MathUtils.degToRad(camera.fov/2))*camera.aspect)*180/Math.PI)/2))*1.15;
 controls.target.copy(center);camera.position.copy(center).add(new THREE.Vector3(1,.65,1).normalize().multiplyScalar(distance));camera.near=.02;camera.far=Math.max(100,distance*6);camera.updateProjectionMatrix();controls.maxDistance=Math.max(30,distance*4);controls.update();grid.position.y=cloud.min[1];dirty=true;
}
function resize(){
 if(!renderer||session||starting)return;
 const w=$('viewer').clientWidth,h=$('viewer').clientHeight;if(!w||!h)return;
 renderer.setSize(w,h,false);camera.aspect=w/h;camera.updateProjectionMatrix();dirty=true;
}
function initRenderer(){
 renderer=new THREE.WebGLRenderer({alpha:true,antialias:false,powerPreference:'high-performance'});
 renderer.setPixelRatio(Math.min(window.devicePixelRatio||1,1.5));renderer.setClearColor(0x000000,0);renderer.xr.enabled=false;renderer.xr.setReferenceSpaceType('local');renderer.xr.setFramebufferScaleFactor(.8);
 $('viewer').prepend(renderer.domElement);
 controls=new OrbitControls(camera,renderer.domElement);controls.enableDamping=false;controls.minDistance=.05;controls.maxDistance=100;controls.addEventListener('change',()=>dirty=true);controls.update();
 new ResizeObserver(resize).observe($('viewer'));resize();
 renderer.setAnimationLoop(loop);
 renderer.domElement.addEventListener('webglcontextlost',e=>{e.preventDefault();lastError='WebGL kontext stratený. Obnov stránku.';status(lastError,'error');if(session){finishReason=lastError;session.end().catch(()=>{})}diag()});
}
async function check(){
 if(session||starting)return;
 supported=false;lastError='';
 try{if(!window.isSecureContext)throw Error('Stránka musí byť na HTTPS.');if(!navigator.xr)throw Error('WebXR API nie je v tomto prehliadači dostupné.');supported=await navigator.xr.isSessionSupported('immersive-ar');if(!supported)throw Error('Immersive AR nie je dostupné na tomto zariadení alebo prehliadači.');
 $('compat').textContent='Immersive AR je dostupné. CPU Depth Sensing a DOM overlay sa overia až pri spustení skenu.';
 status('Pripravené na nový sken.','ok');
 }catch(e){lastError=String(e?.message||e);$('compat').textContent=lastError;status(renderer?'3D prehliadač je dostupný; AR sken nie je.':'WebGL / WebXR nie je dostupné.','error')}
 diag();buttons();
}
function addPath(p){
 if(!p||![p.x,p.y,p.z].every(Number.isFinite)||pathCount>=PATH_CAP)return;
 if(pathCount){const i=(pathCount-1)*3,d=Math.hypot(p.x-pathData[i],p.y-pathData[i+1],p.z-pathData[i+2]);if(d<.05)return;travel+=d}
 const i=pathCount*3;pathData[i]=p.x;pathData[i+1]=p.y;pathData[i+2]=p.z;pathCount++;pathAttr.clearUpdateRanges();pathAttr.addUpdateRange(i,3);pathAttr.needsUpdate=true;pathGeometry.setDrawRange(0,pathCount);
}
function sample(frame,pose,t){
 const began=performance.now(),before=cloud.count;let valid=0,attempted=0,found=false;
 for(const view of pose.views){
  // getDepthInMeters takes normalized VIEW coordinates (top-left origin) and
  // applies normDepthBufferFromNormView internally. Do not transform twice.
  const info=frame.getDepthInformation(view);if(!info)continue;
  if(typeof info.getDepthInMeters!=='function')throw Error('CPU depth buffer is unavailable.');
  found=true;
  const projection=info.projectionMatrix||view.projectionMatrix,world=(info.transform||view.transform).matrix;
  inv.fromArray(projection).invert();
  const budget=Math.floor(Number($('samples').value)/Math.max(1,pose.views.length));
  const aspect=Math.max(.2,Math.min(5,Math.abs(projection[5]/projection[0])||1));
  const cols=Math.max(1,Math.floor(Math.sqrt(budget*aspect))),rows=Math.max(1,Math.floor(budget/cols)),max=Number($('range').value);
  depthMeta={usage:session.depthUsage??'cpu-optimized',format:session.depthDataFormat??'unknown',overlay:session.domOverlayState?.type??null,width:info.width,height:info.height,rawValueToMeters:info.rawValueToMeters,coordinateSystem:'local, meters, +Y up, camera -Z forward',sampleGrid:[cols,rows]};
  for(let j=0;j<rows&&cloud.count<CAP;j++)for(let i=0;i<cols&&cloud.count<CAP;i++){
   const u=(i+.5)/cols,v=(j+.5)/rows;
   attempted++;const d=info.getDepthInMeters(u,v);
   if(!Number.isFinite(d)||d<MIN_DEPTH||d>max)continue;
   valid++;
   if(worldPoint(u,v,d,inv.elements,world,tmp))cloud.add(tmp[0],tmp[1],tmp[2]);
  }
 }
 if(found){depthFrames++;lastDepthAt=t;depthErrors=0;lastSampleStats={attempted,valid,added:cloud.count-before,ms:Math.round((performance.now()-began)*10)/10};updateAttributes(before,cloud.count-before);if(valid>0)addPath(pose.transform.position);hasScan=hasScan||cloud.count>0;
  arStatus(valid?'Skenujem skutočnú hĺbku · '+lastSampleStats.added+' nových bodov / vzorka':'Hĺbka dostupná, ale bez platných bodov v rozsahu. Pomaly sa pohybuj.')}
 else arStatus('Čakám na hĺbkové dáta. Pomaly pohybuj telefónom do strán.');
 if(cloud.count>=CAP){scanning=false;arStatus('Pamäťový limit dosiahnutý. Dokonči sken a exportuj.');buttons()}
}
function loop(t,frame){
 if(!renderer)return;
 if(session&&frame){
  let pose=null;try{pose=refSpace?frame.getViewerPose(refSpace):null}catch(e){lastError='Tracking: '+String(e?.message||e)}
  if(!pose){arStatus(lastError.startsWith('Tracking:')?lastError:'Tracking dočasne nedostupný.');}
  else if(pose.emulatedPosition){arStatus('Poloha je emulovaná; nepridávam body.');}
  else if(scanning&&t-lastSample>=Number($('interval').value)){
   lastSample=t;
   try{sample(frame,pose,t)}catch(e){lastError='Depth: '+String(e?.name||'Error')+' · '+String(e?.message||e);depthErrors++;arStatus(lastError);if(depthErrors>=3){scanning=false;arStatus(lastError+' · zber pozastavený');buttons()}}
  }
  if(t-lastHUD>=300){lastHUD=t;stats();diag();$('empty').hidden=cloud.count>0}
  renderer.render(scene,camera);
 }else if(!session&&!starting&&dirty){dirty=false;renderer.render(scene,camera)}
}
function onFinished(s){
 if(session!==s)return;
 if(refSpace&&resetHandler)refSpace.removeEventListener('reset',resetHandler);refSpace=null;resetHandler=null;
 session=null;starting=false;scanning=false;renderer.xr.enabled=false;controls.enabled=true;scene.background=previewBG;grid.visible=$('showGrid').checked;axes.visible=true;points.visible=true;pathLine.visible=$('showPath').checked;$('arOverlay').classList.remove('active');resize();fit();stats();buttons();diag();dirty=true;
 status(finishReason||(cloud.count?'Sken dokončený. Prezri a exportuj '+cloud.count.toLocaleString('sk-SK')+' bodov.':'AR skončilo bez platných hĺbkových bodov.'),cloud.count&&!finishReason?'ok':'error');
}
async function start(){
 if(starting||session||!supported)return;
 if(hasScan&&!confirm('Nová AR relácia vymaže aktuálny sken. Najprv ho môžeš exportovať. Pokračovať?'))return;
 starting=true;buttons();status('Žiadam ARCore / WebXR Depth Sensing…');
 let s=null;
 try{
  // requestSession must run in the user's click gesture. CPU depth is required.
  s=await navigator.xr.requestSession('immersive-ar',{
   requiredFeatures:['local','depth-sensing','dom-overlay'],
   domOverlay:{root:$('arOverlay')},
   depthSensing:{usagePreference:['cpu-optimized'],dataFormatPreference:['luminance-alpha','float32'],matchDepthView:true}
  });
  if(s.depthUsage&&s.depthUsage!=='cpu-optimized')throw Error('XR neposkytlo CPU hĺbkové dáta.');
  if(!s.domOverlayState)throw Error('XR DOM overlay nie je dostupné.');
  session=s;s.addEventListener('end',()=>queueMicrotask(()=>onFinished(s)),{once:true});resetScan();controls.enabled=false;renderer.xr.enabled=true;scene.background=null;grid.visible=false;axes.visible=false;pathLine.visible=false;$('arOverlay').classList.add('active');
  await renderer.xr.setSession(s);
  if(session!==s)throw Error('AR relácia bola ukončená počas inicializácie.');
  refSpace=renderer.xr.getReferenceSpace();if(!refSpace)throw Error('Chýba lokálny referenčný priestor.');
  resetHandler=()=>{scanning=false;finishReason='Súradnicový priestor XR sa zresetoval. Sken bol ukončený, aby sa nezmiešali nekompatibilné body.';lastError=finishReason;s.end().catch(()=>{})};refSpace.addEventListener('reset',resetHandler);
  starting=false;scanning=true;lastSample=-Infinity;arStatus('Čakám na prvé hĺbkové dáta…');buttons();diag();
 }catch(e){
  lastError=String(e?.name||'Error')+': '+String(e?.message||e);finishReason='AR sken sa nepodarilo spustiť: '+lastError;
  if(s){try{await s.end()}catch{}}
  if(session===s&&s)onFinished(s);
  starting=false;status(finishReason,'error');$('compat').textContent='Immersive AR môže byť dostupné, ale táto relácia vyžaduje CPU depth-sensing a dom-overlay. Žiadne simulované dáta sa nepoužijú.';buttons();diag()
 }
}
function download(blob,name){const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=name;document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),2000)}
$('start').onclick=start;$('check').onclick=check;$('fit').onclick=fit;$('clear').onclick=()=>{if(!session&&!starting&&confirm('Vymazať aktuálny sken?')){resetScan();status('Sken vymazaný.')}};
$('export').onclick=()=>{if(!cloud.count||session||starting)return;download(new Blob(cloud.plyParts(),{type:'application/octet-stream'}),'skycom-scan-'+new Date().toISOString().replace(/[:.]/g,'-')+'.ply');status('PLY export vytvorený · '+cloud.count+' bodov.','ok')};
$('showPath').onchange=()=>{pathLine.visible=$('showPath').checked&&!session;dirty=true};$('showGrid').onchange=()=>{grid.visible=$('showGrid').checked&&!session;dirty=true};
$('range').oninput=()=>{$('rangeLabel').textContent=$('range').value+' m'};$('pointSize').oninput=()=>{material.size=Number($('pointSize').value)/100;$('sizeLabel').textContent=$('pointSize').value+' cm';dirty=true};
$('arPause').onclick=()=>{if(cloud.count>=CAP)return;scanning=!scanning;if(scanning){depthErrors=0;lastSample=-Infinity;arStatus('Pokračujem v skenovaní…')}else arStatus('Zber pozastavený. Body ostávajú v priestore.');buttons()};
$('arVisible').onclick=()=>{showARPoints=!showARPoints;points.visible=showARPoints;buttons()};
$('arEnd').onclick=()=>{if(session){scanning=false;session.end().catch(e=>{lastError=String(e?.message||e);arStatus(lastError)})}};
$('arOverlay').addEventListener('beforexrselect',e=>e.preventDefault());
$('copy').onclick=async()=>{const text=JSON.stringify(diag(),null,2);try{await navigator.clipboard.writeText(text);status('Diagnostika skopírovaná.','ok')}catch{status('Kopírovanie nepovolené. Označ text diagnostiky ručne.','error')}};
window.addEventListener('pagehide',()=>{if(session)session.end().catch(()=>{})});
try{initRenderer();window.scannerReady=true;buttons();check()}catch(e){lastError=String(e?.message||e);window.scannerReady=true;status('WebGL inicializácia: '+lastError,'error');diag();buttons()}
