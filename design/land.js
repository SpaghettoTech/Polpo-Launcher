// Landscape window: scene(ctx,w,h,{place,hour,kind,theme:{bg,t,a},time})
const hex=c=>[1,3,5].map(i=>parseInt(c.substr(i,2),16)),lum=c=>(.299*c[0]+.587*c[1]+.114*c[2])/255
const mx=(a,b,p)=>a.map((v,i)=>v+(b[i]-v)*Math.max(0,Math.min(1,p))),css=(c,o=1)=>`rgba(${c.map(v=>Math.round(v)).join()},${o})`
function rnd(s){return()=>{s|=0;s=s+0x6D2B79F5|0;let t=Math.imul(s^s>>>15,1|s);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296}}
const sm=(a,b,x)=>{x=Math.max(0,Math.min(1,(x-a)/(b-a)));return x*x*(3-2*x)}
function noise(seed){let r=rnd(seed),v=Array.from({length:512},r);return x=>{let i=Math.floor(x),f=x-i;f=f*f*(3-2*f);return v[i&511]*(1-f)+v[i+1&511]*f}}
const fbm=(n,x,o=5)=>{let s=0,a=.5;for(let i=0;i<o;i++){s+=a*n(x);x*=2.03;a*=.5}return s}
const RISE=7.6,SET=16.8
function scene(c,w,h,o){
 const B=hex(o.theme.bg),T=hex(o.theme.t),A=hex(o.theme.a),D=mx(lum(B)<lum(T)?B:T,[0,0,0],.25),L=lum(B)<lum(T)?T:B
 const hr=o.hour,t=o.time||0,k=o.kind,wet=k=='rain'||k=='storm',grey=wet||k=='snow'||k=='cloudy'||k=='fog'
 const el=Math.sin((hr-RISE)/(SET-RISE)*Math.PI),up=hr>RISE&&hr<SET,sunEl=up?el:-Math.min(1,Math.min(Math.abs(hr-RISE),Math.abs(hr-SET),24-Math.abs(hr-SET),24-Math.abs(hr-RISE))/3)
 const day=sm(-.35,.45,sunEl),gold=Math.exp(-Math.pow((sunEl-.08)/.3,2))*(grey?.3:1),dim=grey?.75:1
 let top=mx(mx(D,L,.05),mx(D,L,.70*dim),day),hor=mx(mx(D,L,.24),mx(D,L,1*dim),day)
 hor=mx(hor,mx(A,L,.18),gold*.78);top=mx(top,A,gold*.14)
 const H=h*(o.place=='sea'?.60:.72)
 let g=c.createLinearGradient(0,0,0,H);g.addColorStop(0,css(top));g.addColorStop(.55,css(mx(top,hor,.42)));g.addColorStop(1,css(hor));c.fillStyle=g;c.fillRect(0,0,w,h)
 // stars
 let r=rnd(5);if(day<.5&&!grey)for(let i=0;i<110;i++){let x=r()*w,y=r()*H*.8,z=r();c.fillStyle=css(L,(1-day*2)*(.25+.6*z)*(.75+.25*Math.sin(t*1.3+i)));c.beginPath();c.arc(x,y,.4+z*.8,0,7);c.fill()}
 // sun or moon on its way across the sky
 let p=up?(hr-RISE)/(SET-RISE):((hr-SET+24)%24)/(24-SET+RISE),R=up?w*.052:w*.046
 let sx=w*(.10+.80*p),sy=H*1.0-Math.sin(p*Math.PI)*H*.80,body=up?mx(mx(L,[255,255,255],.55),A,.10+.12*gold):L,vis=grey?.16:1
 let gl=c.createRadialGradient(sx,sy,0,sx,sy,w*(up?.55:.3));gl.addColorStop(0,css(up?mx(A,L,.55):L,(up?.75:.26)*vis));gl.addColorStop(.25,css(up?mx(A,L,.3):L,(up?.22:.08)*vis));gl.addColorStop(1,css(A,0));c.fillStyle=gl;c.fillRect(0,0,w,h)
 if(k!='rain'&&k!='storm'&&k!='snow'&&k!='fog'){c.save();c.globalAlpha=grey?.45:1;c.fillStyle=css(body);c.beginPath();c.arc(sx,sy,R,0,7);c.fill()
  if(!up){c.clip();let s=rnd(9);for(let i=0;i<9;i++){c.fillStyle=css(D,.10+.08*s());c.beginPath();c.arc(sx+(s()-.5)*R*1.6,sy+(s()-.5)*R*1.6,R*(.12+.25*s()),0,7);c.fill()}
   let sh=c.createRadialGradient(sx-R*1.1,sy-R*.4,R*1.1,sx-R*1.1,sy-R*.4,R*2);sh.addColorStop(0,css(mx(top,hor,.3),0));sh.addColorStop(.75,css(mx(top,hor,.3),.95));sh.addColorStop(1,css(mx(top,hor,.3),1));c.fillStyle=sh;c.fillRect(sx-R,sy-R,2*R,2*R)}c.restore()}
 // clouds: soft bodies lit from the side of the sun
 const cloud=(cx,cy,s,seed,al)=>{let q=rnd(seed),n=26;for(let pass=0;pass<2;pass++){q=rnd(seed);for(let i=0;i<n;i++){let u=q()*2-1,x=cx+u*s,rad=s*(.16+.24*q())*(1-.55*u*u),y=cy-q()*s*.20*(1-u*u)+(pass?-rad*.20:rad*.10)
   let lit=mx(mx(D,L,.38),mx(L,A,gold*.35),day*(grey?.62:.95)),dk=mx(hor,D,grey?.38:.22),col=pass?lit:dk
   let gg=c.createRadialGradient(x,y,0,x,y,rad);gg.addColorStop(0,css(col,al*(pass?.42:.5)));gg.addColorStop(.55,css(col,al*.22));gg.addColorStop(1,css(col,0));c.fillStyle=gg;c.save();c.translate(0,y*.42);c.scale(1,.58);c.fillRect(x-rad,y-rad,2*rad,2*rad);c.restore()}}}
 const wrap=x=>((x%(w*1.8))+w*1.8)%(w*1.8)-w*.4
 if(k=='partly'){[[.30,.24,.30,3],[1.0,.40,.26,8],[1.5,.17,.22,21]].forEach(([x,y,s,e],i)=>cloud(wrap(x*w+t*(3+i)),y*h,s*w,e,1))}
 else if(grey)for(let i=0;i<9;i++)cloud(wrap(i*w*.21+t*(3+i%3)),h*(.06+.09*(i%4)),w*(.34+.05*(i%3)),30+i,1)
 // land
 const near=q=>mx(mx(hor,mx(D,A,.10),.30+.62*q),D,(1-day)*.30*(.4+q)),shape=(f,fill,step=1.5)=>{c.beginPath();c.moveTo(0,h);for(let x=0;x<=w+step;x+=step)c.lineTo(x,f(x));c.lineTo(w,h);c.closePath();c.fillStyle=fill;c.fill()}
 const down=(y0,y1,a,b)=>{let q=c.createLinearGradient(0,y0,0,y1);q.addColorStop(0,css(a));q.addColorStop(1,css(b));return q}
 const haze=(y,hh,al)=>{let q=c.createLinearGradient(0,y-hh,0,y+hh);q.addColorStop(0,css(hor,0));q.addColorStop(.5,css(hor,al));q.addColorStop(1,css(hor,0));c.fillStyle=q;c.fillRect(0,y-hh,w,2*hh)}
 const lit=sx/w
 if(o.place=='mountain'){
  const ridge=(sd,base,amp,fq)=>{let n=noise(sd);return x=>{let u=x/w*fq,v=fbm(n,u,6),rg=1-Math.abs(2*fbm(n,u*.9+40,5)-1);return base-amp*(rg*.75+v*.35)}}
  shape(ridge(3,h*.72,h*.24,3.2),down(h*.45,h*.72,near(.02),mx(near(.02),hor,.6)))
  // the massif: faces turned to the light or away from it, snow high up
  let pk=[[-.05,.60],[.13,.47],[.24,.53],[.46,.235],[.60,.41],[.70,.35],[.86,.52],[1.05,.44]],n=noise(12),n2=noise(71),n3=noise(33)
  let yy=u=>{for(let i=0;i<pk.length-1;i++)if(u<=pk[i+1][0]){let f=(u-pk[i][0])/(pk[i+1][0]-pk[i][0]);return pk[i][1]+(pk[i+1][1]-pk[i][1])*f}return .5}
  let top2=x=>h*(yy(x/w)+(fbm(n,x/w*16,5)-.48)*.075),base=near(.30),dkf=near(.55),snow=mx(mx(hor,L,.72),D,(1-day)*.42)
  shape(top2,down(h*.25,h*.80,base,mx(base,hor,.55)),1)
  for(let x=0;x<w;x+=1){let u=x/w,y0=top2(x);   for(let y=y0;y<h*.80;y+=1.5){let d=(y-y0)/h,uu=u+(fbm(n3,y/h*13+u*5+7,5)-.485)*.34*Math.min(1,d*5),s=1;for(let i=0;i<pk.length-1;i++)if(uu>=pk[i][0]&&uu<pk[i+1][0])s=pk[i+1][1]>pk[i][1]?1:-1;let drift=x+(y-y0)*.42*s,f=fbm(n2,drift/w*15+3,4)+.35*fbm(n3,(x*.6+y*1.2)/w*30,3)-.17,shade=s*(lit<.5?1:-1)>0?1:0,on=f>.47
    let hi=(h*.60-y)/(h*.34),sn=hi>0&&f<.40+hi*.42
    if(sn){c.fillStyle=css(on||shade?mx(snow,dkf,.42):snow,Math.min(1,.3+hi*2));c.fillRect(x,y,1.2,1.7)}else if(on||shade){c.fillStyle=css(dkf,(on?.5:.28)*Math.max(0,1-d*2.4));c.fillRect(x,y,1.2,1.7)}}}
  haze(h*.74,h*.13,.75)
  trees(.80,.050,.62,11,5);haze(h*.86,h*.06,.35);trees(.92,.085,.95,17,3.4)
 }
 function fir(x,y,s,col,q){c.fillStyle=col;c.beginPath();c.moveTo(x,y-s);let m=9;for(let i=1;i<=m;i++){let f=i/m,ww=s*.19*Math.pow(f,.85)*(.8+.4*q());c.lineTo(x+ww,y-s+s*f*.95+s*.02);c.lineTo(x+ww*.45,y-s+s*f*.95-s*.012)}c.lineTo(x+s*.02,y+s*.1);c.lineTo(x-s*.02,y+s*.1);for(let i=m;i>=1;i--){let f=i/m,ww=s*.19*Math.pow(f,.85)*(.8+.4*q());c.lineTo(x-ww*.45,y-s+s*f*.95-s*.012);c.lineTo(x-ww,y-s+s*f*.95+s*.02)}c.closePath();c.fill()}
 function trees(base,size,q,sd,gap,sway=0){let n=noise(sd),z=rnd(sd),f=x=>h*(base-(fbm(n,x/w*2.4,4)-.5)*.16),col=near(q);shape(f,down(h*(base-.08),h,col,mx(col,D,.25)));for(let x=-8;x<w+8;x+=gap*(.6+.9*z())){fir(x+Math.sin(t*.9+x*.03)*sway,f(x)+2,h*size*(.55+.8*z()),css(col),z)}}
 if(o.place=='forest'){
  let n=noise(4);shape(x=>h*(.60-.20*fbm(n,x/w*2,4)),down(h*.44,h*.66,near(.05),mx(near(.05),hor,.55)))
  trees(.60,.045,.20,23,3.2);haze(h*.63,h*.08,.62);trees(.70,.085,.40,31,5);haze(h*.74,h*.09,.50);trees(.81,.15,.66,47,9,.3);haze(h*.88,h*.08,.28)
  let z=rnd(6),col=css(near(1));[[-.02,.86],[.07,.62],[.155,.44],[.845,.50],[.93,.72],[1.02,.92]].forEach(([x,s])=>fir(x*w+Math.sin(t*.8+x*9)*.8,h*1.02,h*s,col,z));trees(.99,.10,1,59,7,.4)}
 if(o.place=='sea'){
  let n=noise(8),far=near(.22);shape(x=>x<w*.62?h*2:H-h*.115*sm(.62,.80,x/w)*(.75+.5*fbm(n,x/w*9,5)),far)
  let sea0=mx(hor,D,.20),sea1=mx(mx(D,top,.55),A,.05);c.fillStyle=down(H,h,sea0,sea1);c.fillRect(0,H,w,h-H)
  let z=rnd(14);for(let i=0;i<620;i++){let f=Math.pow(z(),1.7),y=H+f*(h-H)+1,l=(3+f*34)*(.5+z()),x=((z()*w*1.2+Math.sin(t*.7+i)*f*7)%(w*1.2))-w*.1,b=z();c.fillStyle=css(b>.5?mx(sea0,L,.45*day+.08):D,(b>.5?.20:.16)*(.6+.4*Math.sin(t*1.4+i)));c.fillRect(x,y,l,.6+f*1.5)}
  if(!wet&&k!='fog'&&k!='snow')for(let i=0;i<230;i++){let f=Math.pow(z(),1.3),y=H+f*(h-H),sp=R*(.45+f*2.3),x=sx+(z()+z()-1)*sp,l=(2+f*15)*(.4+z());c.fillStyle=css(up?mx(A,L,.55):L,(.62-.40*f)*(grey?.35:1)*(.55+.45*Math.sin(t*2.1+i*1.7)));c.fillRect(x-l/2,y,l,.8+f*1.3)}
  // headland with a lighthouse
  let m=noise(19),cl=x=>{let u=x/w;return u>.40?h*2:h*(.80-.205*(1-sm(.10,.40,u))+.05*(fbm(m,u*13,5)-.5)+.24*sm(.33,.40,u))},rc=near(.86);shape(cl,down(h*.55,h*.92,rc,mx(rc,D,.45)),1)
  let q=rnd(77);for(let i=0;i<220;i++){let x=q()*w*.37,y=cl(x)+q()*h*.2;c.fillStyle=css(q()>.6?mx(rc,hor,.30):D,.22);c.fillRect(x,y,1+q()*2,3+q()*12)}
  let x=w*.135,y=cl(x)+3,hh=h*.155,body2=mx(near(.35),L,.30*day+.1);c.fillStyle=css(body2);c.beginPath();c.moveTo(x-hh*.115,y);c.lineTo(x-hh*.07,y-hh*.74);c.lineTo(x+hh*.07,y-hh*.74);c.lineTo(x+hh*.115,y);c.fill();c.fillStyle=css(D,.28);c.beginPath();c.moveTo(x+(lit>.3?-1:1)*hh*.115,y);c.lineTo(x+(lit>.3?-1:1)*hh*.07,y-hh*.74);c.lineTo(x,y-hh*.74);c.lineTo(x,y);c.fill()
  c.fillStyle=css(near(1));c.fillRect(x-hh*.105,y-hh*.77,hh*.21,hh*.035);c.fillRect(x-hh*.055,y-hh*.90,hh*.11,hh*.14);c.beginPath();c.moveTo(x-hh*.075,y-hh*.90);c.quadraticCurveTo(x,y-hh*1.05,x+hh*.075,y-hh*.90);c.fill()
  let on=1-day;if(on>.25){let an=Math.sin(t*.7)*.5-.12,ly=y-hh*.83;c.fillStyle=css(mx(A,L,.6),on);c.fillRect(x-hh*.035,ly-hh*.045,hh*.07,hh*.09);c.save();c.translate(x,ly);c.rotate(an);let b=c.createLinearGradient(0,0,w*.8,0);b.addColorStop(0,css(mx(A,L,.6),.34*on));b.addColorStop(1,css(A,0));c.fillStyle=b;c.beginPath();c.moveTo(0,-1);c.lineTo(w*.8,-h*.045);c.lineTo(w*.8,h*.045);c.lineTo(0,1);c.fill();c.restore()}
 }
 if(o.place=='city'){
  let n=noise(15);shape(x=>h*(.655-.17*fbm(n,x/w*2.6+2,5)),down(h*.48,h*.70,near(.06),mx(near(.06),hor,.5)));shape(x=>h*(.70-.13*fbm(n,x/w*3.4+31,5)),down(h*.56,h*.74,near(.18),mx(near(.18),hor,.45)));haze(h*.70,h*.08,.5)
  const bld=(x,ww,hh,q,crown,sd,warm=.35)=>{let y=h*.80-hh,col=near(q),z=rnd(sd),side=lit<.5?1:-1;c.fillStyle=down(y,h*.80,col,mx(col,hor,.42*(1-q*.6)));let path=()=>{c.beginPath();if(crown=='round'){c.moveTo(x,h*.8);c.lineTo(x,y+ww*.35);c.quadraticCurveTo(x+ww*.5,y-ww*.22,x+ww,y+ww*.35);c.lineTo(x+ww,h*.8)}else if(crown=='sail'){c.moveTo(x,h*.8);c.lineTo(x,y+ww*.75);c.quadraticCurveTo(x+ww*.45,y+ww*.05,x+ww,y);c.lineTo(x+ww,h*.8)}else if(crown=='step'){c.moveTo(x,h*.8);c.lineTo(x,y+ww*.55);c.lineTo(x+ww*.13,y+ww*.55);c.lineTo(x+ww*.13,y+ww*.22);c.lineTo(x+ww*.27,y+ww*.22);c.lineTo(x+ww*.27,y);c.lineTo(x+ww*.73,y);c.lineTo(x+ww*.73,y+ww*.22);c.lineTo(x+ww*.87,y+ww*.22);c.lineTo(x+ww*.87,y+ww*.55);c.lineTo(x+ww,y+ww*.55);c.lineTo(x+ww,h*.8)}else c.rect(x,y,ww,hh);c.closePath()};path();c.fill();c.save();path();c.clip()
    c.fillStyle=css(mx(hor,L,.3),.20*day*(1-q*.4));c.fillRect(side>0?x:x+ww*.62,y-9,ww*.38,hh+9);let st=q>.6?3.1:2.5;for(let yy=y+4;yy<h*.80;yy+=st+1)for(let xx=x+1.6;xx<x+ww-1.6;xx+=st){let v=z(),lt=(1-day)*.8+gold*.15;if(v<lt*warm*1.3){c.fillStyle=css(mx(A,L,.35+.4*z()),.45+.5*z());c.fillRect(xx,yy,st*.55,st*.62)}else{c.fillStyle=css(v>.6?hor:D,.12);c.fillRect(xx,yy,st*.55,st*.62)}}c.restore();if(crown=='sail'||crown=='mast'){c.fillStyle=css(col);c.fillRect(x+ww*(crown=='mast'?.48:.90),y-ww*.8,1.1,ww*.85)}}
  let z=rnd(3);for(let x=-4;x<w;x+=w*.036*(1+z()*.4)){let d=Math.exp(-Math.pow((x/w-.52)/.26,2));bld(x,w*(.030+.02*z()),h*(.035+.05*z()+.10*d*z()),.26,'',900+x|0,.4)}
  haze(h*.76,h*.07,.42);[[.27,.052,.155,''],[.325,.050,.225,'step'],[.385,.056,.29,'mast'],[.455,.050,.235,''],[.515,.066,.405,'round'],[.592,.046,.255,'step'],[.645,.062,.43,'sail'],[.715,.052,.275,''],[.775,.048,.185,'step'],[.215,.045,.105,''],[.83,.05,.12,'']].forEach(([x,ww,hh,cr],i)=>bld(x*w,ww*w,hh*h,.52+.08*(i%3),cr,50+i,.42))
  let m=rnd(8);for(let x=-6;x<w;x+=w*.05*(.7+m()*.6))bld(x,w*(.045+.03*m()),h*(.03+.05*m()),.80,'',300+x|0,.5)
  let gr=near(.96);shape(x=>h*(.815-.03*fbm(n,x/w*7+60,4)),down(h*.79,h,gr,mx(gr,D,.5)))
  let s=rnd(21);if(day<.6)for(let i=0;i<150;i++){let f=s();c.fillStyle=css(mx(A,L,.5*s()),(1-day)*(.25+.6*s()));c.fillRect(s()*w,h*(.82+.15*f),1+f,1+f*.6)}
  // palms: a curved trunk and long, hanging fronds
  const palm=(x,b,hh,sd,q)=>{let z=rnd(sd),sw=Math.sin(t*.8+sd)*hh*.010*(wet?2.5:1),bend=(z()-.5)*hh*.13,tx=x+bend+sw,ty=b-hh,col=css(near(q));c.strokeStyle=col;c.lineCap='round';let px=x,py=b;for(let i=1;i<=14;i++){let f=i/14,X=x+(bend+sw)*f*f,Y=b-hh*f;c.lineWidth=hh*(.028-.013*f);c.beginPath();c.moveTo(px,py);c.lineTo(X,Y);c.stroke();px=X;py=Y}
   for(let i=0;i<17;i++){let a=-Math.PI*(-.18+1.36*i/16)+(z()-.5)*.12,l=hh*(.20+.06*z()),ex=tx+Math.cos(a)*l+sw*1.5,ey=ty+Math.sin(a)*l*.75+l*.42,mxx=tx+Math.cos(a)*l*.62,my=ty+Math.sin(a)*l*.95-l*.06;c.lineWidth=Math.max(.6,hh*.006);c.beginPath();c.moveTo(tx,ty);c.quadraticCurveTo(mxx,my,ex,ey);c.stroke();for(let j=2;j<=15;j++){let f=j/15,g=1-f,X=g*g*tx+2*g*f*mxx+f*f*ex,Y=g*g*ty+2*g*f*my+f*f*ey,ll=l*.20*Math.sin(Math.PI*Math.min(1,f*.9+.1));c.lineWidth=Math.max(.5,hh*.0045);c.beginPath();c.moveTo(X,Y);c.lineTo(X+Math.cos(a)*ll*.7,Y+ll*.75);c.moveTo(X,Y);c.lineTo(X+Math.cos(a)*ll*.9,Y+ll*.10-ll*.15);c.stroke()}}}
  palm(w*.085,h*1.02,h*.56,4,1);palm(w*.165,h*1.02,h*.40,9,1);palm(w*.93,h*1.02,h*.47,14,1);palm(w*.30,h*.88,h*.11,6,.95);palm(w*.80,h*.88,h*.13,7,.95);palm(w*.86,h*.89,h*.10,2,.95)
 }
 if(k=='fog'){for(let i=0;i<5;i++){let y=h*(.45+.12*i)+Math.sin(t*.3+i)*5;haze(y,h*.12,.6)}}
 // weather in front
 let q=rnd(99);if(wet){c.lineCap='round';for(let i=0;i<170;i++){let z=.35+.65*q(),l=h*.055*z,sp=h*(1.3+z),y=(q()*h*1.2+t*sp)%(h*1.2)-h*.1,x=(q()*w*1.25-y*.16+w)%(w*1.1);c.strokeStyle=css(mx(L,hor,.2),.12+.30*z*z);c.lineWidth=.5+.8*z;c.beginPath();c.moveTo(x,y);c.lineTo(x-l*.16,y+l);c.stroke()}}
 if(k=='snow')for(let i=0;i<190;i++){let z=Math.pow(q(),2),y=(q()*h*1.1+t*h*(.05+.10*z))%(h*1.1)-h*.05,x=(q()*w+Math.sin(t*.7+i)*6+w)%w,rr=.7+2.3*z,gg=c.createRadialGradient(x,y,0,x,y,rr*1.5);gg.addColorStop(0,css(mx(L,[255,255,255],.5),.92));gg.addColorStop(.5,css(L,.7));gg.addColorStop(1,css(L,0));c.fillStyle=gg;c.fillRect(x-rr*1.5,y-rr*1.5,rr*3,rr*3)}
 if(k=='storm'){let f=t%5;if(f>.0&&f<.16){c.fillStyle=css(L,.32);c.fillRect(0,0,w,h)}}
}
