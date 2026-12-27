package io.github.vikramma27.railcomet.gl

internal const val RAD = 57.3f

internal object Sh {
    const val COMMON = """
#define PI 3.14159265
uniform float T,day,dusk;uniform vec3 sun,eye;
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h1(i),h1(i+vec2(1,0)),f.x),mix(h1(i+vec2(0,1)),h1(i+vec2(1,1)),f.x),f.y);}
float fb(vec2 p){float s=0.,a=.5;for(int i=0;i<4;i++){s+=a*ns(p);p=p*2.03+7.1;a*=.5;}return s;}
vec3 limb(vec3 d){float w=pow(max(dot(normalize(d.xz+1e-4),normalize(sun.xz)),0.),2.5);
 vec3 n=vec3(.07,.17,.30),k=mix(vec3(.20,.30,.50),vec3(1.,.50,.20),w*.95),a=vec3(.66,.83,.95);
 return mix(mix(n,k,dusk),a,day);}
"""
    private const val TEX = "uniform sampler2D tA,tB;\nvec4 tex(vec2 p){return mix(texture(tB,(p+vec2(0.,10.))/40.+.5),texture(tA,p/8.+.5),smoothstep(4.,3.6,max(abs(p.x),abs(p.y))));}\n"
    const val GV = "layout(location=0) in vec3 position;uniform mat4 vp;varying vec3 W;\n" + TEX + "void main(){vec3 p=position;p.y+=tex(p.xz).r*.10;W=p;gl_Position=vp*vec4(p,1.);}"
    const val GF = COMMON + TEX + """
uniform float alarm,dim,near,thin;uniform vec3 aCol;varying vec3 W;
vec3 speck(vec2 p,float f,float d){vec2 q=p*f,w=fwidth(q);float lod=smoothstep(.9,.25,max(w.x,w.y));if(lod<=0.)return vec3(0);
 vec2 i=floor(q),c=fract(q)-.5;float r=h1(i),b=h1(i+7.3);vec2 o=(vec2(h1(i+3.1),h1(i+5.7))-.5)*.6;
 float s=.10+.12*b,v=smoothstep(s,0.,length(c-o))*step(r,d)*(.35+b)*(.85+.15*sin(T*2.+r*40.));
 return mix(vec3(1.,.62,.28),vec3(.86,.93,1.),step(.78,b))*v*lod;}
void main(){
 vec2 p=W.xz;vec4 m=tex(p);float n=fb(p*7.),n2=fb(p*34.);
 float ld=smoothstep(.44,.56,m.g+(n2-.5)*.22);float e=.011;
 vec3 N=normalize(vec3(m.r-tex(p+vec2(e,0.)).r,e/.16,m.r-tex(p+vec2(0.,e)).r)+vec3((n2-.5)*.012,0.,(n-.5)*.01));
 vec3 v=W-eye;float t=length(v);v/=t;
 vec3 L=normalize(mix(vec3(-.55,.5,-.35),vec3(sun.x,max(sun.y,.16),sun.z),max(day,dusk)));float lam=max(dot(N,L),0.);
 float delta=exp(-dot((p-vec2(.42,.12))*vec2(1.6,2.4),(p-vec2(.42,.12))*vec2(1.6,2.4))*1.6);
 vec3 dl=mix(vec3(.55,.53,.36),vec3(.40,.46,.27),smoothstep(.3,.7,n));dl=mix(dl,vec3(.70,.61,.45),smoothstep(.55,.8,n2)*.5);
 dl=mix(dl,vec3(.27,.45,.22),clamp(delta*.9+smoothstep(-2.,-2.9,p.x)*.8,0.,1.));dl=mix(dl,vec3(.13,.28,.15),clamp(m.r*2.2,0.,1.));
 // Close to the ground: fields of about a kilometre and a half, trees, and the shadows of slow clouds.
 if(near>.01){vec2 q=mat2(.92,.39,-.39,.92)*p*74.+vec2(ns(p*19.),ns(p*19.+5.))*1.4,w=fwidth(q);float lod=smoothstep(.85,.25,max(w.x,w.y))*near;vec2 c=fract(q);float r=h1(floor(q)),b=smoothstep(.0,.09,min(min(c.x,1.-c.x),min(c.y,1.-c.y)));
  dl*=1.+((r-.5)*.17-(1.-b)*.10)*lod;dl=mix(dl,dl*vec3(.90,1.07,.84),step(.62,r)*.7*lod);dl*=1.+(ns(p*420.)-.5)*.13*near*smoothstep(.5,.15,fwidth(p.x)*420.)-.12*near*smoothstep(.48,.72,fb(p*3.2+vec2(T*.012,T*.005)));}
 // Where the lamps are at night, there are streets and houses by day. The streets are a pattern, not a map.
 float town=smoothstep(.22,.60,m.b);if(town>.01){vec2 g=mat2(.98,.17,-.17,.98)*p*260.,gw=fwidth(g),gc=abs(fract(g)-.5);float bl=smoothstep(.6,.2,max(gw.x,gw.y))*near;vec3 tw=mix(vec3(.60,.58,.55),vec3(.71,.65,.58),h1(floor(g)));tw=mix(tw,vec3(.80,.79,.76),smoothstep(.43,.48,max(gc.x,gc.y))*.6);dl=mix(dl,mix(vec3(.60,.59,.54),tw,bl),town*mix(.35,.8,near));}
 dl*=.52+.62*lam;
 vec3 ds=mix(vec3(.02,.17,.33),vec3(.12,.50,.56),smoothstep(.02,.5,m.a+(n-.5)*.06));
 vec3 wn=normalize(vec3((ns(p*46.+T*.25)-.5)*.10,1.,(ns(p*46.-T*.2+9.)-.5)*.10));
 float gl=pow(max(dot(reflect(v,wn),normalize(vec3(sun.x,max(sun.y,.12),sun.z))),0.),70.);
 ds+=vec3(1.,.93,.78)*gl*.7;vec3 dc=mix(ds,dl,ld);
 vec2 cp=p*1.5+vec2(T*.006,0.);float cm=smoothstep(.56,.80,fb(cp)+.12*(fb(p*9.)-.5)),cs=smoothstep(.56,.80,fb(cp+vec2(.07,-.05)));
 dc=mix(dc*(1.-.28*cs),vec3(.97,.98,1.),cm*.72);
 vec3 nl=vec3(.030,.050,.080)+vec3(.05,.075,.11)*lam*(.35+m.r*1.7)+n2*.012,nsea=vec3(.010,.026,.052)+vec3(.02,.05,.07)*smoothstep(.0,.5,m.a);
 nsea+=limb(v)*gl*2.2*dusk;vec3 nc=mix(nsea,nl,ld);float d=m.b;
 vec3 lt=(vec3(1.,.58,.25)*(d*d*1.5+d*.13)*(.55+.9*n2)+vec3(1.,.86,.66)*d*d*d*1.6)*mix(1.,.4,near)+(speck(p,900.,d*1.1)*near+speck(p,13.,d*1.1)*1.1+speck(p,34.,d*.95)+speck(p,88.,d*1.2)+speck(p,230.,d*1.25));
 nc+=lt*ld*dim*(1.-.25*dusk);nc=nc/(1.+.6*max(nc.r,nc.g));
 vec3 kc=nc+dc*vec3(.42,.34,.38)*.55;kc+=vec3(.9,.42,.18)*max(dot(N,normalize(vec3(sun.x,.10,sun.z))),0.)*ld*.10;
 vec3 c=mix(mix(nc,kc,dusk),dc,day);
 c=mix(c,c*vec3(.75,.35,.35)+aCol*(.10+.42*exp(-length(p-eye.xz)*.22))*(.55+m.b+.5*n2),alarm);
 float f=1.-exp(-t*t*thin*mix(.0032,.0042,day));c=mix(c,mix(limb(v),aCol*.5,alarm*.7)*mix(.72,1.,day),clamp(f,0.,.97));
 // The far edge of the ground melts into the sky, so no step shows along the horizon.
 float up=max(length(eye+vec3(0.,57.3,0.))-57.3,.001),far=sqrt(up*(114.6+up));vec3 l=mix(limb(v),aCol,alarm*.75),s=mix(mix(vec3(.008,.017,.040),vec3(.035,.065,.15),dusk),vec3(.11,.38,.66),day);s=mix(s,aCol*.05,alarm*.8);
 vec3 hz=s+(l-s*day)*mix(.85,.95,day)+l*(1.-day)*.75;c=mix(c,hz,max(smoothstep(.70,.96,t/far),smoothstep(.86,.98,max(abs(p.x),abs(p.y))/34.)));
 gl_FragColor=vec4(c,1.);}"""
    const val SV = "layout(location=0) in vec3 position;uniform mat4 view,proj;varying vec3 D;void main(){D=position;gl_Position=proj*vec4(mat3(view)*position,1.);}"
    const val SF = COMMON + """
varying vec3 D;uniform float alarm;uniform vec3 aCol;
void main(){vec3 d=normalize(D),o=eye+vec3(0.,57.3,0.);float b=dot(o,d),hm=max(sqrt(max(dot(o,o)-b*b,0.))-57.3,0.);
 vec3 l=mix(limb(d),aCol,alarm*.75);
 vec3 s=mix(mix(vec3(.008,.017,.040),vec3(.035,.065,.15),dusk),vec3(.11,.38,.66),day);s=mix(s,aCol*.05,alarm*.8);
 vec3 c=s+(l-s*day)*exp(-hm*mix(1.5,.62,day))*mix(.85,.95,day);c+=l*exp(-hm*11.)*(1.-day)*.75;
 vec2 q=vec2(atan(d.x,-d.z),d.y)*110.,i=floor(q);float r=h1(i);vec2 k=fract(q)-.5-(vec2(h1(i+1.7),h1(i+4.2))-.5)*.7;
 c+=vec3(.85,.92,1.)*step(.90,r)*smoothstep(.11,.0,length(k))*(1.-day)*smoothstep(.3,2.2,hm)*(.4+.6*sin(T*(1.+r*2.)+r*90.)*.5+.3)*(1.-dusk*.55);
 gl_FragColor=vec4(c,1.);}"""
    const val LV = """layout(location=0) in vec3 position;layout(location=1) in vec3 pa;layout(location=2) in vec3 pb;layout(location=3) in vec2 sd;uniform mat4 vp;uniform vec2 R;uniform float w;varying float v;varying float S;
void main(){vec4 c=vp*vec4(position,1.),a=vp*vec4(pa,1.),b=vp*vec4(pb,1.);vec2 d=(b.xy/max(b.w,.01)-a.xy/max(a.w,.01))*R;float l=length(d);d=l>1e-5?d/l:vec2(1,0);
v=sd.x;S=sd.y;c.xy+=vec2(-d.y,d.x)*sd.x*w/R*c.w;gl_Position=c;if(c.w<.05)gl_Position=vec4(2,2,2,1);}"""
    const val LF = """uniform vec3 col;uniform float al,head,len,mode,T,brk,rc,rr,solid,cutA,cutB;varying float v;varying float S;
void main(){float e=1.-abs(v),a=smoothstep(0.,.45,e);if(abs(S-rc)>rr)discard;
 if(mode>.5&&mode<1.5)a=e*e*.55;
 if(mode>1.5&&mode<2.5){float q=(S-(head-len))/len;if(q<0.||q>1.)discard;float sp=.72+.28*sin(S*70.-T*-9.);a=pow(q,2.2)*smoothstep(0.,.12+.88*q,e*(.25+.95*q))*mix(1.,sp,.6);}
 if(mode>2.5){float q=fract((S-head)/1.4-T*.22);if(S<head)discard;a*=smoothstep(.75,1.,q)*.9;}
 float br=max(brk,step(cutA,S)*step(S,cutB));
 if(br>.01&&mode<1.5)a*=mix(1.,step(.42,fract(S*15.))*.95,br);
 a*=al;gl_FragColor=vec4(col*a,a*solid);}"""
    const val HV = "layout(location=0) in vec3 position;uniform mat4 vp;uniform float sz;void main(){gl_Position=vp*vec4(position,1.);gl_PointSize=sz;}"
    const val HF = """uniform vec3 col;uniform float al,ghost,day,T,big;void main(){vec2 p=(gl_PointCoord-.5)*2.;float d=length(p);
 float core=smoothstep(.115,.06,d),coma=pow(max(1.-d,0.),3.4),fl=smoothstep(.022,.0,abs(p.y))*pow(max(1.-abs(p.x),0.),3.)*big;
 float ring=smoothstep(.03,.0,abs(d-.21))*step(.32,fract(atan(p.y,p.x)*1.274));
 vec3 c=col*coma*.95+vec3(1.)*core+mix(col,vec3(1.),.5)*fl*.75;float a=max(core,coma*.2)*mix(.35,1.,day);
 float rim=smoothstep(.19,.16,d)*day;c=mix(c,mix(col,vec3(1.),core),rim);a=max(a,rim);
 vec3 g=vec3(.86,.9,.96)*ring;c=mix(c,mix(g,vec3(.12,.17,.26)*ring,day),ghost);a=mix(a,ring,ghost);
 gl_FragColor=vec4(c*al,a*al);}"""
    const val QV = "layout(location=0) in vec2 position;uniform mat4 mvp;varying vec2 u;void main(){u=position;gl_Position=mvp*vec4(position,0.,1.);}"
    const val RINGF = "varying vec2 u;uniform float k;uniform vec3 col;void main(){float d=length(u),r=k*.95,w=.02+.12*k;float a=smoothstep(w,0.,abs(d-r))*(1.-k)+smoothstep(r,0.,d)*.35*pow(1.-k,3.);gl_FragColor=vec4(col*a*1.5,a);}"
    const val PILLARF = "varying vec2 u;uniform vec3 col;uniform float k,T,day;void main(){float x=abs(u.x),y=u.y*.5+.5,a=(smoothstep(.16,.0,x)+pow(max(1.-x,0.),3.)*.5)*pow(1.-y,1.6)*k*(.88+.12*sin(T*3.));gl_FragColor=vec4(mix(col,vec3(1.),smoothstep(.1,.0,x)*.6)*a,a*day);}"
    const val EV = "layout(location=0) in vec3 position;layout(location=1) in float l;uniform mat4 vp;uniform float t,z;varying float a;void main(){a=clamp(1.-t/l,0.,1.);gl_Position=vp*vec4(position,1.);gl_PointSize=z*(1.5+3.5*a)*clamp(2.2/gl_Position.w,.5,3.);}"
    const val EF = "varying float a;uniform vec3 col;void main(){float d=length(gl_PointCoord-.5)*2.;gl_FragColor=vec4(mix(col,vec3(1.,.9,.7),a*a)*smoothstep(1.,.1,d)*a,1.);}"
    const val DV = "layout(location=0) in vec3 position;uniform mat4 vp;uniform vec3 at;uniform float r;varying vec3 n;varying vec3 w;varying float y;void main(){n=position;w=at+position*r;y=position.y;gl_Position=vp*vec4(w,1.);}"
    const val DF = "varying vec3 n;varying vec3 w;varying float y;uniform vec3 col,eye;uniform float k,T,day;void main(){float f=pow(1.-abs(dot(normalize(eye-w),normalize(n))),2.2),l=smoothstep(.06,.0,y)*.9,a=(f*.85+l+.07)*k;gl_FragColor=vec4(col*a,a*day*.8);}"
    /** A coach of the small train: red and cream by day, a row of lit windows by night. */
    const val BV = "layout(location=0) in vec3 position;layout(location=1) in vec3 nor;uniform mat4 vp,M;uniform vec3 S;varying vec3 N;varying vec3 P;varying vec3 O;void main(){P=position;O=nor;N=mat3(M)*nor;gl_Position=vp*M*vec4(position*S,1.);}"
    const val BF = """varying vec3 N;varying vec3 P;varying vec3 O;uniform float day,dusk,al,eng;uniform vec3 sun;
void main(){float side=step(.5,abs(O.x)),top=step(.5,O.y),band=step(-.02,P.y)*step(P.y,.30)*side;float win=band*step(.34,fract(P.z*7.+.17))*step(abs(P.z),.43)*(1.-eng);
 vec3 c=mix(vec3(.66,.13,.09),vec3(.93,.87,.74),band*(1.-eng)+eng*side*step(-.30,P.y)*step(P.y,-.14));c=mix(c,vec3(.60,.63,.66),top);c=mix(c,vec3(.10,.13,.18),win*max(day,.4));
 float lam=max(dot(normalize(N),normalize(vec3(sun.x,max(sun.y,.35),sun.z))),0.);vec3 o=c*mix(.16+.22*dusk,.46+.66*lam,day)+vec3(1.,.72,.34)*win*(1.-day)*1.25;
 float front=eng*step(.5,O.z)*(1.-day)*smoothstep(.34,.0,length(P.xy-vec2(0.,.06)));o+=vec3(1.,.95,.8)*front*1.6;gl_FragColor=vec4(o*al,al);}"""
    /** Flat on the ground: the soft shadow of a coach (0) or the beam in front of the engine (1). */
    const val FLATF = "varying vec2 u;uniform float kind,k;uniform vec3 col;void main(){float y=u.y*.5+.5;float a=kind<.5?smoothstep(1.,.45,max(abs(u.x),abs(u.y))):smoothstep(.10+.9*y,.0,abs(u.x))*pow(1.-y,1.5);a*=k;gl_FragColor=vec4(col*a,kind<.5?a:0.);}"
    const val OV = "layout(location=0) in vec2 position;varying vec2 u;void main(){u=position;gl_Position=vec4(position,0.,1.);}"
    const val OF = COMMON + """varying vec2 u;uniform float k,z,asp;
void main(){vec2 p=u*vec2(asp,1.);float a=0.,s=0.;for(int i=0;i<3;i++){float f=fract(z*.9+float(i)/3.);float w=sin(f*PI);s+=w*fb(p*(4.2-3.6*f)+float(i)*17.3);a+=w;}s/=a;
float m=smoothstep(1.02-k*1.15,1.30-k*1.0,s+k*.42+length(p)*.10);vec3 n=mix(mix(vec3(.07,.10,.17),vec3(.42,.30,.32),dusk),vec3(.80,.87,.94),day);
gl_FragColor=vec4(n*(.62+.75*s),max(m,smoothstep(.80,1.,k)));}"""
}
