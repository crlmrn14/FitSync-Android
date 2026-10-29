
var ROOT=document.getElementById('ap'),BOOT=JSON.parse(ROOT.dataset.boot);
var BASE={name:'FitSync',d:'The current brand look',page:'#121212',card:'#1C1C1C',side:'#0A0A0A',btn:'#FFE600',btnt:'#0A0A0A',sec:'#D8141B',acc:'#FFE600',txt:'#FFFFFF',bg:'color',img:'',fx:50,fy:50,dim:50,blur:0,shape:10,fill:'filled',deco:'none',anim:'off'};
function mk(o){var r=JSON.parse(JSON.stringify(BASE)),k;for(k in o){r[k]=o[k];}return r;}
var PRE={
  fitsync:mk({}),
  halloween:mk({name:'Halloween',d:'Ember and violet',page:'#140E1C',card:'#1D1528',side:'#0E0914',btn:'#F26B21',btnt:'#140E1C',sec:'#8B5CF6',acc:'#F2A65A',txt:'#F4EFF8',bg:'gradient',deco:'halloween',anim:'on'}),
  christmas:mk({name:'Christmas',d:'Evergreen and gold',page:'#0F1F19',card:'#17302A',side:'#0A1612',btn:'#C8333B',btnt:'#FFFFFF',sec:'#D9B86C',acc:'#D9B86C',txt:'#F6F2EA',bg:'gradient',deco:'christmas',anim:'on'}),
  newyear:mk({name:'New Year',d:'Midnight and champagne',page:'#0B0B0F',card:'#15151C',side:'#08080B',btn:'#D8B45A',btnt:'#0B0B0F',sec:'#7D7AA0',acc:'#D8B45A',txt:'#F4F2EC',bg:'gradient',shape:4,fill:'outline',deco:'newyear',anim:'on'})
};
var GALL={
  mat:['Rubber mat','radial-gradient(#0000004d 1.2px,transparent 1.8px) 0 0/9px 9px,#2c2e32'],
  plate:['Steel plate','repeating-linear-gradient(45deg,#ffffff14 0 2px,transparent 2px 9px),repeating-linear-gradient(-45deg,#ffffff14 0 2px,transparent 2px 9px),#3b4148'],
  dusk:['Dusk','linear-gradient(#1b1030,#4a1d5e 60%,#c2483a)'],
  steel:['Steel blue','linear-gradient(160deg,#0e1a26,#1f3a52 60%,#5b7f9b)'],
  chalk:['Chalk dust','radial-gradient(circle at 20% 30%,#ffffff26 0 4%,transparent 9%),radial-gradient(circle at 75% 60%,#ffffff1f 0 6%,transparent 12%),#202226']
};
var FIELDS=[['page','Page color','co'],['card','Panels and cards','co'],['side','Sidebar','co'],['txt','Text','co'],['acc','Accent (highlights, active menu)','co'],['btn','Primary button','bt'],['btnt','Primary button text','bt'],['sec','Secondary button','bt']];
var KEYS=['page','card','side','btn','btnt','sec','acc','txt','bg','img','fx','fy','dim','blur','shape','fill','deco','anim'];
/* the member app only uses these (the sidebar, blur, ambience and animation belong to the website) */
var AKEYS=['page','card','btn','btnt','sec','acc','txt','bg','img','dim','shape','fill'];
var target=(location.hash==='#app')?'app':'site';
function clone(o){return JSON.parse(JSON.stringify(o));}
function sig(t){var s='',i,K=(target==='app')?AKEYS:KEYS;for(i=0;i<K.length;i++){s+=String(t[K[i]]).toLowerCase()+'|';}return s;}
var BUILT=clone(PRE),CN=0,curKey='',ANA=null;
/* saved state from the server: custom themes, removed built-ins and the live theme */
BOOT.hidden.forEach(function(k){delete PRE[k];});
Object.keys(BOOT.lib).forEach(function(k){PRE[k]=mk(BOOT.lib[k]);PRE[k].c=1;CN++;});
var appliedSite=mk(BOOT.applied),appliedApp=mk(BOOT.app||BASE),applied=(target==='app')?appliedApp:appliedSite,draft;
(function(){var ks=Object.keys(PRE),i;for(i=0;i<ks.length;i++){if(sig(PRE[ks[i]])===sig(applied)){curKey=ks[i];break;}}
  draft=clone(curKey?PRE[curKey]:applied);})();

function lum(h){var c=[1,3,5].map(function(i){var v=parseInt(h.substr(i,2),16)/255;return v<=0.03928?v/12.92:Math.pow((v+0.055)/1.055,2.4);});return 0.2126*c[0]+0.7152*c[1]+0.0722*c[2];}
function ratio(a,b){var x=lum(a),y=lum(b);return (Math.max(x,y)+0.05)/(Math.min(x,y)+0.05);}
function readable(h){return lum(h)>0.4?'#0A0A0A':'#FFFFFF';}
function rgb2hsl(r,g,b){r/=255;g/=255;b/=255;var mx=Math.max(r,g,b),mn=Math.min(r,g,b),l=(mx+mn)/2,h=0,s=0,d=mx-mn;
  if(d>0){s=l>0.5?d/(2-mx-mn):d/(mx+mn);if(mx===r){h=(g-b)/d+(g<b?6:0);}else if(mx===g){h=(b-r)/d+2;}else{h=(r-g)/d+4;}h*=60;}
  return {h:h,s:s,l:l};}
function hsl2hex(h,s,l){var a=s*Math.min(l,1-l);function f(n){var k=(n+h/30)%12,c=l-a*Math.max(-1,Math.min(k-3,9-k,1));return ('0'+Math.round(c*255).toString(16)).slice(-2);}return ('#'+f(0)+f(8)+f(4)).toUpperCase();}
function clamp(v,a,b){return Math.max(a,Math.min(b,v));}
function bgCss(t){
  if(t.bg==='gradient'){return 'linear-gradient(160deg,'+t.page+' 0%,color-mix(in srgb,'+t.sec+' 30%,'+t.page+') 100%)';}
  if(t.bg==='stripes'){return 'repeating-linear-gradient(-24deg,'+t.page+' 0 26px,color-mix(in srgb,'+t.acc+' 9%,'+t.page+') 26px 32px)';}
  return t.page;
}
function imgCss(t){
  if(t.img.indexOf('data:')===0){return "url('"+t.img+"') "+t.fx+'% '+t.fy+'%/cover no-repeat';}
  if(t.img.indexOf('u:')===0){return "url('assets/theme/"+t.img.slice(2)+"') "+t.fx+'% '+t.fy+'%/cover no-repeat';}
  return GALL[t.img][1];
}

/* read an uploaded image: its real colors (k-means palette) for the theme, and where its visual weight sits */
function analyze(d,w,h){
  var n=w*h,i,j,k,P=[],mean=0,L=new Float32Array(n);
  for(i=0;i<n;i++){
    var r=d[i*4],g=d[i*4+1],b=d[i*4+2];L[i]=0.299*r+0.587*g+0.114*b;mean+=L[i];
    if(d[i*4+3]>=128){P.push([r,g,b]);}
  }
  mean/=n;
  /* where the picture's visual weight sits (used to center the background) */
  var sx=0,sy=0,sw=0,wt;
  for(i=0;i<n;i++){wt=Math.abs(L[i]-mean)+1;sx+=wt*(i%w);sy+=wt*Math.floor(i/w);sw+=wt;}
  if(P.length===0){P.push([18,18,18]);}
  function dist(a,c){var dr=a[0]-c[0],dg=a[1]-c[1],db=a[2]-c[2];return 2*dr*dr+4*dg*dg+3*db*db;}  /* weighted RGB: close to how the eye sees difference */
  /* k-means, started from well-spread colors so the result is the same every time */
  var K=Math.min(8,P.length),C=[],m=[0,0,0];
  for(i=0;i<P.length;i++){m[0]+=P[i][0];m[1]+=P[i][1];m[2]+=P[i][2];}
  m=[m[0]/P.length,m[1]/P.length,m[2]/P.length];
  var far=0,fd=-1;for(i=0;i<P.length;i++){var q=dist(P[i],m);if(q>fd){fd=q;far=i;}}
  C.push(P[far].slice());
  while(C.length<K){
    var best=-1,bd=-1;
    for(i=0;i<P.length;i++){var md=1e12;for(j=0;j<C.length;j++){var dd=dist(P[i],C[j]);if(dd<md){md=dd;}}if(md>bd){bd=md;best=i;}}
    C.push(P[best].slice());
  }
  var cnt;
  for(var it=0;it<14;it++){
    var S=C.map(function(){return [0,0,0,0];});
    for(i=0;i<P.length;i++){var bi=0,bv=1e12;for(j=0;j<C.length;j++){var v=dist(P[i],C[j]);if(v<bv){bv=v;bi=j;}}
      S[bi][0]+=P[i][0];S[bi][1]+=P[i][1];S[bi][2]+=P[i][2];S[bi][3]++;}
    cnt=S.map(function(s){return s[3];});
    for(j=0;j<C.length;j++){if(S[j][3]){C[j]=[S[j][0]/S[j][3],S[j][1]/S[j][3],S[j][2]/S[j][3]];}}
  }
  var cl=[];
  for(j=0;j<C.length;j++){if(cnt[j]>0){var c=rgb2hsl(C[j][0],C[j][1],C[j][2]);c.share=cnt[j]/P.length;cl.push(c);}}
  function hd(a,b){var x=Math.abs(a-b);return Math.min(x,360-x);}
  /* the look of the picture: its biggest areas */
  cl.sort(function(a,b){return b.share-a.share;});
  var dom=cl[0];
  /* accent: the strongest real color in the picture (vivid + a good share of the area), never a grey */
  var vivid=cl.filter(function(c){return c.s>0.25&&c.l>0.12&&c.l<0.9;});
  function score(c){return (c.share+0.04)*Math.pow(c.s,1.3)*(1-Math.abs(c.l-0.55)*0.9);}
  vivid.sort(function(a,b){return score(b)-score(a);});
  var acc=vivid[0]||cl.slice().sort(function(a,b){return b.s-a.s;})[0];
  /* secondary: next strongest color that is clearly a different hue (else the nearest vivid shade, else a neighbouring hue) */
  var sec=null,pool=vivid.filter(function(c){return hd(c.h,acc.h)>35;});
  if(pool.length){sec=pool[0];}
  else{var other=cl.filter(function(c){return c!==acc&&c.s>0.12&&hd(c.h,acc.h)>12;}).sort(function(a,b){return b.s*b.share-a.s*a.share;});sec=other[0]||null;}
  var secH=sec?sec.h:(acc.h+30)%360,secS=sec?sec.s:acc.s;
  /* dark surfaces carry the picture's own hue and tint */
  var tintSrc=dom.s>0.08?dom:acc;
  var ds=clamp(tintSrc.s*0.75,0.1,0.5);
  /* keep the real hue/saturation of the accent; only move lightness until it reads well on the dark page */
  var page=hsl2hex(tintSrc.h,ds,0.08);
  function fit(c,minL){
    var s=clamp(c.s,0.4,1),l=clamp(c.l,minL,0.78),hex=hsl2hex(c.h,s,l),t=0;
    while(ratio(hex,page)<4.5&&t<40){l=Math.min(0.85,l+0.015);hex=hsl2hex(c.h,s,l);t++;}
    return hex;
  }
  var accHex=fit(acc,0.5),secHex=fit({h:secH,s:secS,l:sec?sec.l:acc.l},0.5);
  var pal=[accHex,secHex,hsl2hex(dom.h,clamp(dom.s,0.15,0.8),clamp(dom.l,0.25,0.6)),page];
  return {fx:Math.round(clamp(sx/sw/w*100,25,75)),fy:Math.round(clamp(sy/sw/h*100,25,75)),
    colors:{page:page,card:hsl2hex(tintSrc.h,ds,0.125),side:hsl2hex(tintSrc.h,ds,0.055),acc:accHex,btn:accHex,btnt:readable(accHex),sec:secHex,txt:'#F4F4F5'},
    pal:pal};
}
function isImg(f){return /^image\//.test(f.type)||/\.(jpe?g|jfif|png|webp|gif|bmp|avif)$/i.test(f.name);}
function handleFile(f){
  var n=document.getElementById('ap-fnote');
  if(!f){return;}
  if(!isImg(f)){n.textContent='Choose an image file (JPG, PNG or WebP).';return;}
  if(f.size>12582912){n.textContent='That image is over 12 MB. Choose a smaller one.';return;}
  function use(src,iw,ih){
    var m=Math.min(1,1920/Math.max(iw,ih)),W=Math.max(1,Math.round(iw*m)),H=Math.max(1,Math.round(ih*m));
    var c=document.createElement('canvas');c.width=W;c.height=H;var cx=c.getContext('2d');cx.fillStyle='#000';cx.fillRect(0,0,W,H);cx.drawImage(src,0,0,W,H);
    var s=document.createElement('canvas');s.width=96;s.height=96;var x=s.getContext('2d');x.imageSmoothingEnabled=true;x.imageSmoothingQuality='high';x.drawImage(src,0,0,96,96);
    var res=analyze(x.getImageData(0,0,96,96).data,96,96);
    ANA=res;
    draft=Object.assign(clone(draft),res.colors,{img:c.toDataURL('image/jpeg',0.86),bg:'image',fx:res.fx,fy:res.fy,dim:55,blur:0});
    commit();
    n.textContent='Using '+f.name+'. It fills the page edge to edge, centered on its main subject.';
    draw();
  }
  function fail(){n.textContent='That file could not be read as an image. If it is an iPhone/HEIC photo, save or export it as JPG or PNG first.';}
  function viaBitmap(){
    if(!window.createImageBitmap){fail();return;}
    createImageBitmap(f).then(function(bm){try{use(bm,bm.width,bm.height);}catch(err){fail();}},fail);
  }
  var u=URL.createObjectURL(f),im=new Image();
  im.onload=function(){
    URL.revokeObjectURL(u);
    if(!im.naturalWidth){viaBitmap();return;}
    try{use(im,im.naturalWidth,im.naturalHeight);}catch(err){viaBitmap();}
  };
  im.onerror=function(){URL.revokeObjectURL(u);viaBitmap();};
  im.src=u;
}

var BURST='<svg class="ap-fw" viewBox="-20 -20 40 40"><g stroke="currentColor" stroke-width="1" stroke-linecap="round"><path d="M0 -6V-16M0 6V16M-6 0H-16M6 0H16M-4.2 -4.2L-11 -11M4.2 -4.2L11 -11M-4.2 4.2L-11 11M4.2 4.2L11 11"/></g><circle r="1.2" fill="currentColor"/></svg>';
function bits(n,cls,x0,xr,col){var h='',i;for(i=0;i<n;i++){var x=x0+((i*37)%xr),y=5+((i*53)%80),s=2+(i%3),d=7+((i*5)%6),dl=-((i*3)%d);
  h+='<i class="'+cls+'" style="--x:'+x+'%;--y:'+y+'%;--s:'+s+'px;--d:'+d+'s;--dl:'+dl+'s;--c:'+col+'"></i>';}return h;}
function sideCls(t){var c='';if(t.deco!=='none'){c+=' dc';}if(t.anim==='on'){c+=' an';}return c;}
function sideDeco(t){
  var a=(t.anim==='on'),h='<div class="pv-a">';
  if(t.deco==='none'){return '';}
  if(t.deco==='halloween'){h+='<div class="fog a"></div><div class="fog b"></div>'+bits(9,'em',6,86,'var(--btn)');}
  if(t.deco==='christmas'){h+='<div class="sweep"></div><div class="fog a" style="--sec:var(--acc);opacity:.5"></div>'+bits(12,'sn',4,88,'#fff');}
  if(t.deco==='newyear'){h+='<div class="sweep"></div>'+BURST.replace('class="ap-fw"','class="ap-fw" style="left:8px;top:32%"')+BURST.replace('class="ap-fw"','class="ap-fw" style="right:6px;top:50%;width:42px"')+bits(8,'em',6,86,'var(--acc)')+'<div class="cdw"><small>Midnight in</small><b class="ap-cd"></b></div>';}
  return h+'</div>';
}
function mainDeco(t){
  var h,i,c=['#F2D9A0','#D9B86C','#E8A2A2','#F6F2EA'];
  if(t.deco==='none'){return '';}
  if(t.deco==='halloween'){return '<div class="pv-d"><div class="moon"></div><div class="glow"></div>'+bits(8,'em',52,44,'var(--btn)')+'</div>';}
  if(t.deco==='christmas'){h='<div class="pv-d"><div class="wire"></div>';for(i=0;i<12;i++){h+='<i class="ap-bl" style="left:'+(4+i*8.6)+'%;--c:'+c[i%4]+'"></i>';}return h+bits(10,'sn',52,44,'#fff')+'<div class="glow"></div></div>';}
  return '<div class="pv-d">'+bits(12,'em',52,44,'var(--acc)')+BURST.replace('class="ap-fw"','class="ap-fw f1"')+BURST.replace('class="ap-fw"','class="ap-fw ap-f2"')+'<div class="yr">'+(new Date().getFullYear()+1)+'</div></div>';
}
function pvStyle(t){
  return '--pg:'+t.page+';--dim:'+t.dim+'%;--blur:'+t.blur+'px;--card:'+t.card+';--side:'+t.side+';--btn:'+t.btn+';--btnt:'+t.btnt+';--sec:'+t.sec+';--sect:'+readable(t.sec)+';--acc:'+t.acc+';--txt:'+t.txt+';--r:'+t.shape+'px;background:'+(t.bg==='image'?t.page:bgCss(t));
}
function phStyle(t){
  return '--pg:'+t.page+';--dim:'+t.dim+'%;--card:'+t.card+';--btn:'+t.btn+';--btnt:'+t.btnt+';--sec:'+t.sec+';--acc:'+t.acc+';--onacc:'+readable(t.acc)+';--txt:'+t.txt+';--r:'+t.shape+'px;background:'+(t.bg==='image'?t.page:bgCss(t));
}
function pvApp(t){
  var im=(t.bg==='image'&&t.img)?'<div class="ph-i" style="background:'+imgCss(t)+'"></div><div class="ph-x"></div>':'';
  return '<div class="ph'+(t.fill==='outline'?' o':'')+'" style="'+phStyle(t)+'">'+im+
   '<div class="ph-bar"></div><div class="ph-hd"><i>BF</i><b>Bright Fitness</b><s></s></div>'+
   '<div class="ph-bd"><h3>Good <em>morning</em></h3>'+
   '<div class="ph-c"><small>Inside now</small><b>24 / 80</b></div>'+
   '<div class="ph-c"><small>Next visit</small><b>Mon 6:00 PM</b></div>'+
   '<span class="ph-st">Cancelled</span>'+
   '<div class="ph-b1">Book a visit</div><div class="ph-b2">View pass</div></div>'+
   '<div class="ph-nv"><span class="on">Home</span><span>Book</span><span>Pass</span><span>Me</span></div></div>';
}
function pvAny(t){return target==='app'?'<div class="stage-in" style="display:contents">'+pvApp(t)+'</div>':pv(t);}
function pv(t){
  var im=(t.bg==='image'&&t.img)?'<div class="pv-i" style="background:'+imgCss(t)+'"></div><div class="pv-x"></div>':'';
  return '<div class="pv'+(t.fill==='outline'?' o':'')+'" style="'+pvStyle(t)+'">'+
   '<div class="pv-s'+sideCls(t)+'">'+sideDeco(t)+'<div class="pv-l"><i>BF</i>Bright Fitness</div><a class="pv-n on">Overview</a><a class="pv-n">Members</a><a class="pv-n">Visits</a><a class="pv-n">Payments</a><a class="pv-n">Rates</a></div>'+
   '<div class="pv-m">'+im+mainDeco(t)+'<div class="pv-t"><div class="pv-q">Search member or ID…</div><div class="pv-av">AD</div></div>'+
   '<h2>Good <em>morning</em></h2>'+
   '<div class="pv-g"><div class="pv-c h"><small>Inside now</small><b>24</b></div><div class="pv-c"><small>Expiring soon</small><b>7</b></div><div class="pv-c"><small>Check-ins today</small><b>112</b></div></div>'+
   '<div class="pv-b"><span class="pb">Add member</span><span class="ps2">Send notice</span><span class="pg">Export</span></div>'+
   '<div class="pv-tb"><div class="pv-r"><span>Ana Reyes</span><span class="pp a">Active</span></div><div class="pv-r"><span>Mark Dela Cruz</span><span class="pp w">Ends in 3 days</span></div><div class="pv-r"><span>Joy Santos</span><span class="pp x">Expired</span></div></div>'+
   '</div></div>';
}

/* controls */
var inputs={},segs={};
function row(host,html){var r=document.createElement('div');r.className='fld';r.innerHTML=html;document.getElementById('ap-'+host).appendChild(r);return r;}
function webOnly(r){r.classList.add('web-only');return r;}
function seg(host,key,opts,label){
  var r=row(host,'<span>'+label+'</span>'),s=document.createElement('div');s.className='seg';
  opts.forEach(function(o){var b=document.createElement('button');b.textContent=o[1];b.dataset.v=o[0];
    b.addEventListener('click',function(){var v=o[0];if(key==='shape'){v=parseInt(v,10);}set(key,v);});s.appendChild(b);});
  r.appendChild(s);segs[key]=s;return r;
}
function slider(host,key,label,max){
  var r=row(host,'<span>'+label+'</span><input type="range" min="0" max="'+max+'" aria-label="'+label+'">'),i=r.children[1];
  inputs[key]=i;i.addEventListener('input',function(){set(key,parseInt(i.value,10));});return r;
}
seg('p-bg','bg',[['color','Color'],['gradient','Gradient'],['stripes','Stripes'],['image','Image']],'Type');
slider('p-bg','dim','Darken image',85);
webOnly(slider('p-bg','blur','Blur image',12));
FIELDS.forEach(function(f){
  var r=row('p-'+f[2],'<span>'+f[1]+'</span><input type="color" aria-label="'+f[1]+'"><input type="text" maxlength="7" spellcheck="false" aria-label="'+f[1]+' hex">'),c=r.children[1],x=r.children[2];
  inputs[f[0]]=[c,x];if(f[0]==='side'){webOnly(r);}
  c.addEventListener('input',function(){set(f[0],c.value.toUpperCase());});
  x.addEventListener('input',function(){var v=x.value.trim();if(v.charAt(0)!=='#'){v='#'+v;}
    if(/^#[0-9a-fA-F]{6}$/.test(v)){x.className='';set(f[0],v.toUpperCase());}else{x.className='bad';}});
});
seg('p-bt','shape',[['4','Square'],['10','Rounded'],['99','Pill']],'Shape');
seg('p-bt','fill',[['filled','Filled'],['outline','Outline']],'Style');
var nmr=row('p-ex','<span>Theme name</span><input type="text" id="ap-tname" maxlength="24" aria-label="Theme name" style="width:150px;font-family:inherit;font-size:14px">');
nmr.children[1].addEventListener('input',function(){var e=PRE[curKey];if(e&&e.c){var v=this.value.trim()||'Untitled';draft.name=v;e.name=v;drawRack();queueSave();}});
webOnly(seg('p-ex','deco',[['none','None'],['halloween','Halloween'],['christmas','Christmas'],['newyear','New Year']],'Seasonal ambience'));
webOnly(seg('p-ex','anim',[['off','Off'],['on','On']],'Sidebar animation'));

var gal=document.getElementById('ap-gal'),rack=document.getElementById('ap-rack'),drop=document.getElementById('ap-drop');
Object.keys(GALL).forEach(function(k){var b=document.createElement('button');b.className='ap-th';b.dataset.k=k;b.style.background=GALL[k][1];b.textContent=GALL[k][0];
  b.addEventListener('click',function(){draft.img=k;draft.bg='image';commit();draw();});gal.appendChild(b);});
document.getElementById('ap-file').addEventListener('change',function(e){handleFile(e.target.files[0]);e.target.value='';});
['dragover','dragenter'].forEach(function(ev){drop.addEventListener(ev,function(e){e.preventDefault();drop.classList.add('ov');});});
['dragleave','drop'].forEach(function(ev){drop.addEventListener(ev,function(e){e.preventDefault();drop.classList.remove('ov');});});
drop.addEventListener('drop',function(e){handleFile(e.dataTransfer.files[0]);});
document.getElementById('ap-rematch').addEventListener('click',function(){if(ANA){draft=Object.assign(draft,ANA.colors);commit();draw();}});

function entry(key,t){
  var b=document.createElement('div');b.className='ap-row'+(key===curKey?' on':'');b.dataset.k=key;
  b.innerHTML='<button class="pick"><b>'+esc(t.name)+'</b><small>'+esc(t.d)+'</small><div class="sw">'+[t.page,t.card,t.btn,t.acc,t.sec].map(function(c){return '<i style="background:'+c+'"></i>';}).join('')+'</div></button><button class="del" aria-label="Delete '+esc(t.name)+'"><svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/></svg></button>';
  b.children[0].addEventListener('click',function(){curKey=key;draft=clone(PRE[key]);draw();});
  b.children[1].addEventListener('click',function(){askDelete(key);});
  return b;
}
function drawRack(){
  var ks=Object.keys(PRE),i;
  rack.innerHTML='';
  for(i=0;i<ks.length;i++){rack.appendChild(entry(ks[i],PRE[ks[i]]));}
  if(ks.length===0){rack.innerHTML='<p class="note" style="padding:8px 12px">No themes in the list. Add a custom theme to start.</p>';}
}
document.getElementById('ap-tabs').addEventListener('click',function(e){var p=e.target.dataset.p;if(!p){return;}
  [].forEach.call(ROOT.querySelectorAll('.tab'),function(t){t.classList.toggle('on',t===e.target);});
  [].forEach.call(ROOT.querySelectorAll('.pane'),function(x){x.classList.toggle('on',x.id==='ap-p-'+p);});});
function set(k,v){draft[k]=v;commit();draw();}

function tick(){
  var d=Math.max(0,new Date(new Date().getFullYear()+1,0,1)-new Date()),p=function(n){return (n<10?'0':'')+n;};
  var s=Math.floor(d/864e5)+'d '+p(Math.floor(d/36e5)%24)+':'+p(Math.floor(d/6e4)%60)+':'+p(Math.floor(d/1e3)%60);
  [].forEach.call(ROOT.querySelectorAll('.ap-cd'),function(e){e.textContent=s;});
}
var lastRack='';
function draw(){
  var lv=document.getElementById('ap-live'),lk=target+'|'+draft.deco+'|'+draft.anim+'|'+draft.bg+'|'+draft.img+'|'+draft.fx+'|'+draft.fy;
  lv.classList.toggle('ph-stage',target==='app');
  if(target==='app'){
    if(lv.dataset.k===lk&&lv.firstChild&&lv.firstChild.firstChild){var ph=lv.firstChild.firstChild;ph.setAttribute('style',phStyle(draft));ph.className='ph'+(draft.fill==='outline'?' o':'');}
    else{lv.innerHTML=pvAny(draft);lv.dataset.k=lk;}
  }else if(lv.firstChild&&lv.dataset.k===lk){lv.firstChild.setAttribute('style',pvStyle(draft));lv.firstChild.className='pv'+(draft.fill==='outline'?' o':'');}
  else{lv.innerHTML=pv(draft);lv.dataset.k=lk;}
  ROOT.classList.toggle('t-app',target==='app');
  [].forEach.call(document.getElementById('ap-target').children,function(b){b.classList.toggle('on',b.dataset.t===target);});
  document.getElementById('ap-crumb').textContent=target==='app'?'Member app / Appearance':'Admin site / Appearance';
  document.getElementById('ap-cap').textContent=target==='app'?'Preview · Member app (Home screen)':'Preview · Overview page';
  FIELDS.forEach(function(f){var c=inputs[f[0]];c[0].value=draft[f[0]].toLowerCase();if(document.activeElement!==c[1]){c[1].value=draft[f[0]];c[1].className='';}});
  ['dim','blur'].forEach(function(k){inputs[k].value=draft[k];});
  Object.keys(segs).forEach(function(k){[].forEach.call(segs[k].children,function(b){b.classList.toggle('on',String(b.dataset.v)===String(draft[k]));});});
  [].forEach.call(gal.children,function(b){b.classList.toggle('on',draft.bg==='image'&&b.dataset.k===draft.img);});
  var im=(draft.bg==='image');
  inputs.dim.parentNode.style.display=im?'':'none';inputs.blur.parentNode.style.display=im?'':'none';
  document.getElementById('ap-pal').innerHTML=(ANA&&im&&(draft.img.indexOf('data:')===0||draft.img.indexOf('u:')===0))?ANA.pal.map(function(c){return '<i style="background:'+c+'"></i>';}).join(''):'';
  document.getElementById('ap-rematch').disabled=!ANA;
  drawRack();
  var tn=document.getElementById('ap-tname');tn.disabled=!(PRE[curKey]&&PRE[curKey].c);if(document.activeElement!==tn){tn.value=draft.name;}
  document.getElementById('ap-restore').hidden=Object.keys(BUILT).every(function(k){return PRE[k];});
  var dirty=sig(draft)!==sig(applied);
  document.getElementById('ap-un-chip').hidden=!dirty;
  document.getElementById('ap-review').disabled=!dirty;document.getElementById('ap-revert').disabled=!dirty;
  document.getElementById('ap-live-chip').innerHTML=(target==='app'?'Live in the app: <b>':'Live now: <b>')+esc(applied.name)+'</b>';
  var w=[],cb=draft.fill==='outline'?ratio(draft.btn,draft.card):ratio(draft.btn,draft.btnt);
  if(cb<3){w.push('Primary button is hard to read ('+cb.toFixed(1)+':1). Change the button or its text color.');}
  if(ratio(draft.txt,draft.page)<4.5){w.push('Text is hard to read on the page color.');}
  document.getElementById('ap-warn').textContent=w.join(' ');
  tick();
}

var dlg=document.getElementById('ap-dlg');
document.getElementById('ap-review').addEventListener('click',function(){
  var isApp=(target==='app'),pk=isApp?pvApp:pv;
  document.getElementById('ap-cur').className='stage'+(isApp?' ph-stage':'');document.getElementById('ap-nw').className='stage'+(isApp?' ph-stage':'');
  document.getElementById('ap-cur').innerHTML=pk(applied);document.getElementById('ap-nw').innerHTML=pk(draft);
  document.getElementById('ap-dnote').textContent=isApp?'Every member app switches to this look right away if it is open, or the next time it opens. Members do not need to update the app.':'Everyone who signs in to the admin site will see the new theme.';
  document.getElementById('ap-apply').textContent=isApp?'Publish to app':'Apply theme';
  var h='';
  FIELDS.forEach(function(f){if(isApp&&f[0]==='side'){return;}if(applied[f[0]].toLowerCase()!==draft[f[0]].toLowerCase()){h+='<div>'+f[1]+' <i style="background:'+applied[f[0]]+'"></i> to <i style="background:'+draft[f[0]]+'"></i></div>';}});
  if(applied.bg!==draft.bg){h+='<div>Background: '+applied.bg+' to '+draft.bg+'</div>';}
  if(applied.img!==draft.img){h+='<div>Background image changed</div>';}
  if(applied.shape!==draft.shape){h+='<div>Button shape changed</div>';}
  if(applied.fill!==draft.fill){h+='<div>Button style: '+applied.fill+' to '+draft.fill+'</div>';}
  if(!isApp&&applied.deco!==draft.deco){h+='<div>Seasonal ambience: '+applied.deco+' to '+draft.deco+'</div>';}
  if(!isApp&&applied.anim!==draft.anim){h+='<div>Sidebar animation: '+applied.anim+' to '+draft.anim+'</div>';}
  document.getElementById('ap-chg').innerHTML=h;dlg.showModal();tick();
});
document.getElementById('ap-keep').addEventListener('click',function(){dlg.close();});
document.getElementById('ap-apply').addEventListener('click',function(){
  var b=this;b.disabled=true;
  persist(true).then(function(r){
    b.disabled=false;
    if(r&&r.ok&&target==='app'){applied=clone(draft);appliedApp=applied;dlg.close();lastRack='';draw();toast('Published. Members see it now.');}
    else if(r&&r.ok){applied=clone(draft);appliedSite=applied;dlg.close();lastRack='';draw();toast('Theme applied');setTimeout(function(){location.reload();},900);}
    else{dlg.close();toast((r&&r.msg)||'Could not apply the theme. Try again.');}
  });
});
document.getElementById('ap-revert').addEventListener('click',function(){draft=clone(applied);draw();});
function esc(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/"/g,'&quot;');}
function fork(){if(PRE[curKey]&&PRE[curKey].c){return;}CN++;curKey='c'+Date.now();draft.name='Custom '+CN;draft.d='Your own design';draft.c=1;}
function commit(){fork();PRE[curKey]=clone(draft);queueSave();}
function toast(m){var t=document.getElementById('ap-toast');t.textContent=m;t.classList.add('on');setTimeout(function(){t.classList.remove('on');},2600);}
var delKey='',ddlg=document.getElementById('ap-ddlg');
function askDelete(k){
  delKey=k;
  var m='“'+PRE[k].name+'” will be removed from the list.';
  if(sig(PRE[k])===sig(applied)){m+=' It is the live theme, so the site keeps this look until you apply another one.';}
  m+=PRE[k].c?' A custom theme can’t be recovered.':' You can bring it back with Restore built-in themes.';
  document.getElementById('ap-dmsg').textContent=m;ddlg.showModal();
}
document.getElementById('ap-dno').addEventListener('click',function(){ddlg.close();});
document.getElementById('ap-dyes').addEventListener('click',function(){
  var ks;
  delete PRE[delKey];ddlg.close();
  if(curKey===delKey){ks=Object.keys(PRE);if(ks.length>0){curKey=ks[0];draft=clone(PRE[curKey]);}else{curKey='';}}
  queueSave();draw();toast('Theme deleted');
});
document.getElementById('ap-add').addEventListener('click',function(){
  var d=clone(draft);CN++;d.c=1;d.name='Custom '+CN;d.d='Your own design';
  curKey='c'+Date.now();PRE[curKey]=d;draft=clone(d);queueSave();draw();
  ROOT.querySelector('[data-p=ex]').click();
  var tn=document.getElementById('ap-tname');tn.focus();tn.select();
});
document.getElementById('ap-restore').addEventListener('click',function(){
  var np={};
  Object.keys(BUILT).forEach(function(k){np[k]=PRE[k]||clone(BUILT[k]);});
  Object.keys(PRE).forEach(function(k){if(!np[k]){np[k]=PRE[k];}});
  PRE=np;queueSave();draw();toast('Built-in themes restored');
});
document.getElementById('ap-target').addEventListener('click',function(e){
  var t=e.target.dataset&&e.target.dataset.t;if(!t||t===target){return;}
  var clean=sig(draft)===sig(applied);          /* nothing edited: show what is live on the other side */
  target=t;applied=(t==='app')?appliedApp:appliedSite;
  if(clean){var ks=Object.keys(PRE),i;curKey='';for(i=0;i<ks.length;i++){if(sig(PRE[ks[i]])===sig(applied)){curKey=ks[i];break;}}
    draft=clone(curKey?PRE[curKey]:applied);}
  try{history.replaceState(null,'',t==='app'?'#app':location.pathname+location.search);}catch(err){}
  ROOT.querySelector('[data-p=bg]').click();
  draw();
});
setInterval(tick,1000);
draw();

/* ---------- saving (new for the site: the editor keeps its list and the live theme in the database) ---------- */
var saveTimer=0,saveChain=Promise.resolve();
function payload(apply){
  var lib={},hidden=[];
  Object.keys(PRE).forEach(function(k){if(PRE[k].c){lib[k]=PRE[k];}});
  Object.keys(BUILT).forEach(function(k){if(!PRE[k]){hidden.push(k);}});
  return {lib:lib,hidden:hidden,apply:!!apply,applied:apply?draft:null,target:target};
}
function adopt(sent,resp){
  /* uploaded pictures are now files on the server: swap the big in-page copies for their short names */
  var map={};
  Object.keys(sent.lib).forEach(function(k){var a=sent.lib[k].img;if(a.indexOf('data:')===0&&resp.lib&&resp.lib[k]){map[a]=resp.lib[k].img;}});
  if(sent.applied&&sent.applied.img.indexOf('data:')===0&&resp.applied){map[sent.applied.img]=resp.applied.img;}
  function sw(t){if(t&&map[t.img]){t.img=map[t.img];}}
  Object.keys(PRE).forEach(function(k){sw(PRE[k]);});sw(draft);sw(applied);sw(appliedSite);sw(appliedApp);
}
function persist(apply){
  clearTimeout(saveTimer);
  var sent=clone(payload(apply));
  saveChain=saveChain.then(function(){
    var fd=new FormData();fd.append('csrf',BOOT.csrf);fd.append('data',JSON.stringify(sent));
    return fetch('appearance.php',{method:'POST',body:fd,credentials:'same-origin'}).then(function(r){return r.json();}).then(function(r){
      if(r&&r.ok){adopt(sent,r);if(!apply){draw();}}
      return r;
    },function(){return {ok:0,msg:'Could not reach the server.'};}).catch(function(){return {ok:0,msg:'Could not save. Refresh the page and try again.'};});
  });
  return saveChain;
}
function queueSave(){
  clearTimeout(saveTimer);
  saveTimer=setTimeout(function(){persist(false).then(function(r){if(r&&!r.ok){toast(r.msg||'Could not save your themes.');}});},700);
}
