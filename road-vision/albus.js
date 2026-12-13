// AIL Albus: local extracted drive, never uploaded. Reference annotations are predictions.
const base=s=>String(s??'').trim().replace(/\\/g,'/').split('/').pop();
const numeric=new Intl.Collator(undefined,{numeric:true});
export function csv(text){
 text=text.replace(/^\uFEFF/,'');const header=text.split(/\r?\n/,1)[0];const sep=header.includes(';')?';':',';
 let rows=[],row=[],cell='',quoted=false;
 for(let i=0;i<text.length;i++){const c=text[i];if(c==='"'){if(quoted&&text[i+1]==='"'){cell+='"';i++}else quoted=!quoted}else if(c===sep&&!quoted){row.push(cell);cell=''}else if((c==='\n'||c==='\r')&&!quoted){if(c==='\r'&&text[i+1]==='\n')i++;row.push(cell);if(row.some(x=>x.trim()))rows.push(row);row=[];cell=''}else cell+=c}
 if(cell||row.length){row.push(cell);rows.push(row)}const keys=(rows.shift()||[]).map(x=>x.trim().toLowerCase());return rows.map(r=>Object.fromEntries(keys.map((k,i)=>[k,(r[i]??'').trim()])))
}
function records(text){try{const d=JSON.parse(text);return Array.isArray(d)?d:[d]}catch{return text.split(/\r?\n/).filter(x=>x.trim()).flatMap(line=>{try{return [JSON.parse(line)]}catch{return []}})}}
const path=f=>(f.webkitRelativePath||f.name).replace(/\\/g,'/');
const folder=(f,n)=>path(f).split('/').includes(n);
const required=['frame','sign_class','sign_confidence','sign_x1','sign_y1','sign_x2','sign_y2'];
const value=x=>x===''||x==null?NaN:Number(x);
export class Albus {
 constructor(){this.images=[];this.signs=new Map();this.lanes=new Map();this.telemetry=new Map();this.index=0;this.bitmap=null;this.signSources=0;this.laneSources=0;this.bad=0}
 close(){this.bitmap?.close();this.bitmap=null}
 async load(files,report=()=>{}){
  this.close();this.images=[...files].filter(f=>/\.jpe?g$/i.test(f.name)).sort((a,b)=>numeric.compare(path(a),path(b)));
  if(!this.images.length)throw Error('Priečinok neobsahuje JPG snímky.');
  const names=new Set();for(const f of this.images){if(names.has(f.name))throw Error('Duplicitné názvy snímok: vyber iba jednu rozbalenú jazdu.');names.add(f.name)}
  const add=(map,key,data)=>{if(!names.has(key))return;if(!map.has(key))map.set(key,[]);map.get(key).push(data)};
  const tables=[...files].filter(f=>/\.csv$/i.test(f.name)&&!folder(f,'road_lines'));
  for(const f of tables){report('Čítam '+f.name);const rows=csv(await f.text());if(!rows.length)continue;
   if(required.every(k=>k in rows[0])){this.signSources++;for(const r of rows){const a=[r.sign_x1,r.sign_y1,r.sign_x2,r.sign_y2,r.sign_confidence].map(value);if(!a.every(Number.isFinite)||a[2]<=a[0]||a[3]<=a[1]||!r.sign_class){this.bad++;continue}add(this.signs,base(r.frame),{label:r.sign_class,score:a[4],box:{xmin:a[0],ymin:a[1],xmax:a[2],ymax:a[3]}})}}
   else if('frame_name'in rows[0]&&'lat'in rows[0]){for(const r of rows){const name=base(r.frame_name);if(names.has(name))this.telemetry.set(name,{time:r.time,lat:value(r.lat),lon:value(r.lon),speedKmh:value(r.ggs)*.036,heading:value(r.gc)})}}
  }
  for(const f of [...files].filter(f=>folder(f,'road_lines')&&/\.(log|json|jsonl)$/i.test(f.name))){report('Čítam '+f.name);let parsed=false;for(const r of records(await f.text())){if(!r?.frame||!Array.isArray(r.detections))continue;parsed=true;for(const lane of r.detections){if(!Array.isArray(lane))continue;const points=lane.map(p=>Array.isArray(p)?[value(p[0]),value(p[1])]:[value(p?.x),value(p?.y)]).filter(p=>p.every(Number.isFinite)&&p[0]>=0&&p[1]>=0);if(points.length>1)add(this.lanes,base(r.frame),points)}}if(parsed)this.laneSources++}
  await this.seek(0)
 }
 async seek(i){const n=Math.max(0,Math.min(this.images.length-1,Number(i)|0));const image=await createImageBitmap(this.images[n]);this.close();this.bitmap=image;this.index=n}
 get name(){return this.images[this.index]?.name}
 get reference(){return {frame:this.name,signs:this.signs.get(this.name)||[],lanes:this.lanes.get(this.name)||[],telemetry:this.telemetry.get(this.name)||null,signAnnotationsAvailable:this.signSources>0,laneAnnotationsAvailable:this.laneSources>0,source:'AIL Albus automatic annotations (not ground truth)'}}
}
export function drawReference(ctx,d,w,h){const r=d.reference,sx=w/d.bitmap.width,sy=h/d.bitmap.height;ctx.save();ctx.strokeStyle='#ff78a9';ctx.fillStyle='#ff78a9';ctx.lineWidth=2;ctx.font='13px system-ui';ctx.setLineDash([6,4]);for(const a of r.signs){const b=a.box,x=b.xmin*sx,y=b.ymin*sy;ctx.strokeRect(x,y,(b.xmax-b.xmin)*sx,(b.ymax-b.ymin)*sy);ctx.fillText('STU: '+a.label,x,Math.max(14,y-4))}ctx.strokeStyle='#b9a2ff';for(const l of r.lanes){ctx.beginPath();l.forEach(([x,y],i)=>i?ctx.lineTo(x*sx,y*sy):ctx.moveTo(x*sx,y*sy));ctx.stroke()}ctx.restore()}
function iou(a,b){const x=Math.max(0,Math.min(a.xmax,b.xmax)-Math.max(a.xmin,b.xmin)),y=Math.max(0,Math.min(a.ymax,b.ymax)-Math.max(a.ymin,b.ymin)),i=x*y;const area=c=>Math.max(0,c.xmax-c.xmin)*Math.max(0,c.ymax-c.ymin);return i/(area(a)+area(b)-i||1)}
export function agreement(d,detections,w,h){if(!d.signSources)return null;const sx=w/d.bitmap.width,sy=h/d.bitmap.height;const ref=d.reference.signs.map(a=>({xmin:a.box.xmin*sx,ymin:a.box.ymin*sy,xmax:a.box.xmax*sx,ymax:a.box.ymax*sy}));const pred=detections.filter(x=>x.group==='sign').sort((a,b)=>b.score-a.score);const used=new Set();let matched=0;for(const p of pred){let best=-1,score=.5;ref.forEach((b,i)=>{const s=iou(p.box,b);if(!used.has(i)&&s>=score){score=s;best=i}});if(best>=0){used.add(best);matched++}}return {reference:ref.length,predicted:pred.length,matched,unmatchedReference:ref.length-matched,unmatchedPrediction:pred.length-matched,criterion:'class-agnostic IoU >= 0.5; agreement with automatic annotations only'}}
