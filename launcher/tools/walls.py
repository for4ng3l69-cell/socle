import numpy as np,sys
from scipy.ndimage import gaussian_filter as G, zoom
from PIL import Image,ImageDraw,ImageFilter
W,H=1080,2400
Y,X=np.mgrid[0:H,0:W].astype(np.float32); u=X/W; v=Y/H
hx=lambda s:np.array([int(s[i:i+2],16) for i in(0,2,4)],np.float32)/255
sm=lambda a,b,x:(lambda t:t*t*(3-2*t))(np.clip((x-a)/(b-a),0,1))
def ramp(t,stops):
    t=np.clip(t,0,1); xs=[s[0] for s in stops]; cs=[hx(s[1]) for s in stops]
    return np.stack([np.interp(t,xs,[c[i] for c in cs]) for i in range(3)],-1).astype(np.float32)
def mix(a,b,t): return a*(1-t[...,None])+b*t[...,None]
def noise(seed,base,octs,sx=1,sy=1,gain=.5):
    r=np.random.default_rng(seed); o=np.zeros((H,W),np.float32); a=1;tot=0
    for k in range(octs):
        ny=max(3,int(base*sy*2**k*H/W))+3; nx=max(3,int(base*sx*2**k))+3
        g=r.random((ny,nx)).astype(np.float32); z=zoom(g,(H/(ny-3),W/(nx-3)),order=3)[:H,:W]
        o+=a*z;tot+=a;a*=gain
    return o/tot
def save(n,im,grain=.008):
    im=im+np.random.default_rng(1).normal(0,grain,(H,W,1))
    Image.fromarray((np.clip(im,0,1)*255).astype(np.uint8)).save(f'{sys.argv[1]}/{n}.webp',quality=86,method=6)

def dusk():
    warp=noise(3,2,3)-.5
    yy=v+warp*.10
    im=ramp(yy,[(0,'3a1a12'),(.10,'8a3c16'),(.22,'d9731f'),(.36,'f6a02c'),(.47,'ffc64a'),(.56,'f98e2c'),(.66,'a8401c'),(.78,'3a1510'),(1,'0d0607')])
    # lumière du soleil, à gauche
    d=np.hypot((u-.06)*1.0,(v-.50)*2.0); im+=np.exp(-(d/.16)**2)[...,None]*hx('fff0b0')*.75+np.exp(-(d/.5)**2)[...,None]*hx('ffb040')*.28
    # nuages : sombres en haut, éclairés par dessous
    c=noise(14,1.5,7,1,1.5,.56)+.16*(1-sm(.0,.30,v))-.05; c2=np.roll(c,34,0); lit=np.clip((c2-c)*8,-1,1)
    m=sm(.47,.68,c)*(1-sm(.30,.52,v)); im=mix(im,im*.24+hx('1c0c0c')*.35,m*.93)
    im+=(np.clip(lit,0,1)*m*(.25+.75*sm(.02,.35,v)))[...,None]*hx('ff8a30')*.75
    c=noise(21,3,5,.5,3.5); m=sm(.55,.70,c)*sm(.2,.34,v)*(1-sm(.5,.6,v)); im=mix(im,im*.6+hx('ff7a28')*.25,m*.7)
    # montagnes lointaines
    for k,(b,amp,col,s) in enumerate([(.575,.05,'b5501f',5),(.615,.045,'74301a',8)]):
        n=noise(40+k,2.5,5)[0]; top=b-amp*(n-.5)*3; im=mix(im,np.ones_like(im)*hx(col)*(1-.25*(v[...,None]-b)*6).clip(.3,1),sm(-.0012,.0012,v-top))
    # roche au premier plan, braises dans les creux
    n=noise(55,3,7,gain=.58); n1=n[1200]; top=.775-.10*(u[0]-.35)-.09*(n1-.5); top=top-.03*np.exp(-((u[0]-.55)/.12)**2)
    r=noise(60,5,7,1.2,1.5,.62); ry=np.gradient(r,axis=0)*90; rx=np.gradient(r,axis=1)*90
    rock=hx('150a09')*(.7+.9*r[...,None]); glow=np.clip(-ry*.9-rx*.6,0,1)**1.5*(1-sm(.0,.22,v-top)); rock=rock+glow[...,None]*hx('ff6a1c')*.75
    em=noise(77,9,4,1,1.4); spark=sm(.63,.74,em)*sm(.84,.93,v); rock+=spark[...,None]*hx('d8420f')*.6
    im=mix(im,rock,sm(-.001,.001,v-top))
    # silhouette : une voyageuse en combinaison, dessinée à grande échelle
    K=3; M=Image.new('L',(W*K,H*K)); D=ImageDraw.Draw(M)
    cx,base=.575*W,.772*H; s=H*.30
    P=lambda x,y:((cx+x*s)*K,(base-y*s)*K)
    def el(x,y,a,b): D.ellipse([*P(x-a,y+b),*P(x+a,y-b)],fill=255)
    def rr(x1,y1,x2,y2,q): D.rounded_rectangle([*P(x1,y2),*P(x2,y1)],q*s*K,fill=255)
    def pol(*p): D.polygon([P(*q) for q in p],fill=255)
    def limb(pts,w):
        for (a,b),(c,d),w1,w2 in zip(pts,pts[1:],w,w[1:]):
            for i in range(61):
                t=i/60; q=(w1+(w2-w1)*t); el(a+(c-a)*t,b+(d-b)*t,q,q)
    el(0,.905,.074,.083); el(0,.885,.068,.07)
    limb([(0,.84),(0,.78)],[.05,.075]); limb([(-.10,.755),(0,.785),(.10,.755)],[.05,.05,.05])
    limb([(-.01,.72),(-.01,.60),(0,.50)],[.13,.118,.108]); limb([(.01,.72),(.01,.60),(0,.50)],[.13,.118,.108]); limb([(-.05,.47),(.05,.47)],[.075,.075])
    rr(-.105,.55,.105,.84,.035); rr(.085,.60,.155,.90,.025); rr(.115,.88,.130,.96,.004)
    limb([(-.125,.745),(-.170,.63),(-.178,.54),(-.150,.43)],[.050,.044,.036,.030]); limb([(.125,.745),(.172,.63),(.176,.54),(.158,.43)],[.050,.044,.036,.030])
    limb([(-.055,.46),(-.072,.34),(-.078,.24),(-.088,.13),(-.088,.03)],[.074,.066,.053,.050,.040]); limb([(.055,.46),(.070,.34),(.082,.24),(.080,.13),(.084,.02)],[.074,.066,.053,.050,.040])
    limb([(-.088,.015),(-.115,.005)],[.040,.032]); limb([(.084,.005),(.108,-.005)],[.040,.032])
    M=np.asarray(M.resize((W,H),Image.LANCZOS),np.float32)/255
    M=sm(.40,.60,G(M,5)+.05*(noise(8,40,2)-.5))
    fig=hx('1a0c0a')+(.10*noise(91,12,3))[...,None]*hx('ff9a50')
    edge=np.clip(M-np.roll(G(M,4),7,1),0,1)*(1-sm(.60,.72,v)*.6); fig=fig*.75+edge[...,None]*hx('ffa040')*.8
    im=mix(im,fig,M)
    im+=np.exp(-((v-.70)/.07)**2)[...,None]*hx('ff7a30')*.07
    save('wall_dusk',im)

def fold(sd,inner,outer,glow,w,strength=1):
    """sd<0 : dedans ; un liseré lumineux à l'intérieur du bord."""
    m=sm(-1.2,1.2,-sd); im=mix(outer,inner,m)
    return im+(np.exp(-np.clip(-sd,0,None)/w)*m*strength)[...,None]*glow
def petals():
    cx,cy=.50*W,.43*H; x=X-cx; y=Y-cy; r=np.hypot(x,y); th=np.arctan2(y,x); rr=r/W
    im=ramp(v,[(0,'020104'),(.3,'0a0614'),(.5,'5a2a78'),(.62,'e07a2a'),(.8,'b06a12'),(1,'2a1204')])
    im*=(.45+.55*sm(.0,.9,1-u))[...,None]
    N=7; cols=[('1a0e38','4a8ad8'),('3a1848','c48ae8'),('2a0a30','e08aa0'),('5a1420','f4a078'),('1a0a30','8a5ad0'),('30104a','f0a8d8'),('0a0614','3a6ac0')]
    ph=(th-1.15*np.log(rr+.055))/(2*np.pi)*N
    for k in range(N):
        t=(ph-k)%N  # 0..1 dans le ruban
        wd=.60; m=sm(0,.006/(rr+.03),t)*(1-sm(wd-.006/(rr+.03),wd,t)); q=t/wd
        c0,c1=cols[k]; body=ramp(np.clip(q*.9+.25*np.sin(rr*3+k),0,1)**1.3,[(0,c0),(.7,c1),(1,c1)])*(.55+.55*np.clip(rr*1.6,0,1))[...,None]
        body+=(np.exp(-np.clip(wd-t,0,None)*rr*60)*.45)[...,None]*hx('ffe2ee')
        sh=np.exp(-np.clip(t-wd,0,None)*rr*14)*(t>wd)*(t<1.0); im=im*(1-.6*sh[...,None]); fade=1-sm(.80,1.25,rr)*.85
        im=mix(im,body,m*fade)
    im*=(1-.75*np.exp(-(rr/.05)**2))[...,None]
    save('wall_petals',im)

def curves(name,top,bot,line):
    # deux grandes nappes de couleur, séparées par un pli fin et lumineux
    base=ramp(v+.06*np.sin(u*3),top)
    def edge(x0,x1,x2): # parabole en x selon v
        return (x0*(1-v)**2+2*x1*v*(1-v)+x2*v*v)*W-X
    e=edge(1.25,-.35,.95); right=ramp(v-.05*u+.02,bot); im=fold(e,right,base,np.ones(3)*0,20,0) # e<0 : à droite
    im=im*(1-.28*(np.exp(-np.clip(e,0,None)/110)*(e>0))[...,None])+(.35*np.exp(-np.clip(-e,0,None)/70)*(e<=0))[...,None]*hx(line)*.6
    h=(.735+.05*np.sin(u*3.4+.6)-.05*u)*H-Y
    low=ramp((v-.70)/.32+.15*(u-.5),[(0,bot[-2][1]),(.35,bot[-1][1]),(1,'0a5fd0')]); m=sm(-60,8,-h); im=mix(im,low,m*.92); im+=(np.exp(-(h/10)**2)*.35)[...,None]
    im+=(np.exp(-(e/2.6)**2)*.9+np.exp(-(e/12)**2)*.25)[...,None]*hx('ffe9f2')
    e2=edge(-.55,1.75,-.25); im+=(np.exp(-(e2/2.2)**2)*.28)[...,None]*hx('ffd9e6'); im*=1-.10*(np.exp(-np.clip(e2,0,None)/120)*(e2>0))[...,None]
    save(name,im)

def abyss():
    im=np.ones((H,W,3),np.float32)*hx('00010a')
    def band(f,w,k):
        global_=0
        sd=f # >0 dedans
        m=sm(-1.5,1.5,sd); return (m*(np.exp(-np.clip(sd,0,None)/w)*.85+np.exp(-np.clip(sd,0,None)/(w*3.2))*.38)*k),(np.exp(-(sd/3.0)**2)*k)
    fs=[(-(np.hypot((X+.05*W)/1.0,(Y+.03*H)/1.25)-.60*W),150,1.0),
        (-( -np.hypot((X-1.35*W)/1.0,(Y-.02*H)/1.35)+ .78*W)*-1,0,0)]
    for sd,w,k in [fs[0], ((X-(.98-.55*sm(.1,.42,v)**.8+.0)*W)*-1*0+ (.80*W-np.hypot((X-1.18*W),(Y-.06*H)/1.55)),120,.55),
                   (Y-(.80-.15*sm(.05,1.0,u)-.05*np.sin(u*5.2+.5))*H,190,1.0),
                   ((Y-(1.02-.30*(1-u)**2*0-.10*np.sin(u*3+1.9)-.02)*H),110,.45)]:
        a,l=band(sd,w,k); side=.35+.65*sm(.0,1,u if sd is not fs[0][0] else 1-u*.4)
        im=im*(1-.55*sm(-1.5,1.5,sd)[...,None])+(a*side)[...,None]*hx('0a3cff')*.95+(l*side)[...,None]*hx('7fb0ff')*.55
    im+=np.exp(-((u-.9)**2/.10+(v-.93)**2/.012))[...,None]*hx('0c2fd8')*.35
    save('wall_abyss',im)

def liquid():
    im=np.ones((H,W,3),np.float32)*hx('23272b')*(1-.25*v[...,None])
    def smin(a,b,k): h=np.clip(.5+.5*(b-a)/k,0,1); return b*(1-h)+a*h-k*h*(1-h)
    def cap(p):
        d=None
        for (x1,y1,r1),(x2,y2,r2) in zip(p,p[1:]):
            ax,ay=x1*W,y1*H; bx,by=x2*W-ax,y2*H-ay; t=np.clip(((X-ax)*bx+(Y-ay)*by)/(bx*bx+by*by),0,1)
            q=np.hypot(X-ax-bx*t,Y-ay-by*t)-(r1+(r2-r1)*t)*W; d=q if d is None else smin(d,q,170)
        return d
    shapes=[cap([(1.02,-.04,.20),(1.0,.12,.24),(1.15,.2,.2)]),
            cap([(.20,-.06,.25),(.30,.18,.20),(.24,.36,.20),(.45,.46,.16),(.74,.42,.17),(.72,.62,.14),(.68,.80,.24),(1.0,.90,.20)]),
            cap([(.08,.80,.30),(.0,.98,.34)])]
    for i,d in enumerate(shapes):
        d=G(d,34)
        sh=np.exp(-np.clip(d,0,None)/120)*(d>0); im*=1-.45*sh[...,None]
        R=.25*W; t=np.clip(-d/R,0,1); hgt=np.sqrt(np.clip(1-(1-t)**2,0,1)); hg=G(hgt,26); nx=-np.gradient(hg,axis=1)*R; ny=-np.gradient(hg,axis=0)*R
        q=1/np.sqrt(1+nx*nx+ny*ny); nx*=q; ny*=q
        li=np.clip(.42+.55*(nx*.75-ny*.35),0,1)
        body=ramp(li,[(0,'23242a'),(.28,'45424e'),(.5,'736f80'),(.75,'97a6b6'),(1,'d3e4ea')])
        ph=nx*2.4+ny*1.7+v*3.2+i; film=np.stack([.5+.5*np.cos(ph*2.2),.5+.5*np.cos(ph*2.2-1.9),.5+.5*np.cos(ph*2.2-3.7)],-1)
        rim=(.30+.7*sm(.1,.8,1-q))*(.2+.8*li); body=body*(1-.40*rim[...,None])+film*(rim*.42)[...,None]*1.1
        body+=(np.exp(-np.clip(-d,0,None)/3)*.30*sm(.2,.9,li))[...,None]
        im=mix(im,body,sm(-1.3,1.3,-d))
    save('wall_liquid',im)

def copper():
    w=noise(5,1.4,2)-.5; im=ramp(v+w*.2,[(0,'1c0d10'),(.3,'3a2019'),(.55,'2a1a1c'),(.8,'15131c'),(1,'0c0c14')])
    for x,y,a,b,c,k in [(.0,.36,.42,.17,'f1cfa3',.95),(.30,.42,.30,.10,'c98f5c',.55),(1.05,.16,.5,.2,'6b2f22',.7),(.95,.55,.45,.16,'7a4a35',.45),(.15,.72,.5,.12,'3c2f45',.6)]:
        im+=np.exp(-(((u+w*.25-x)/a)**2+((v+w*.1-y)/b)**2))[...,None]*hx(c)*k
    e=(.5+.28*np.sin(v*5.0+.4)+.1*np.sin(v*11))*W-X; im+=(np.exp(-np.clip(e,0,None)/140)*(e>0)*.16*np.exp(-((v-.4)/.25)**2))[...,None]*hx('ffe0b8'); im*=1-.22*(np.exp(-np.clip(-e,0,None)/160)*(e<=0))[...,None]
    save('wall_copper',im)
J={'dusk':dusk,'petals':petals,'abyss':abyss,'liquid':liquid,'copper':copper,
 'fire':lambda:curves('wall_fire',[(0,'4a0636'),(.25,'a80d33'),(.5,'e8321d'),(.68,'ff8a2a'),(1,'ffb0c8')],[(0,'5d0a4a'),(.3,'c41636'),(.52,'f4501c'),(.68,'ffab3c'),(.8,'f6b0e8'),(1,'5aa8ff')],'ffb070'),
 'violet':lambda:curves('wall_violet',[(0,'1c0a5c'),(.3,'4a1a94'),(.55,'a23cc0'),(.72,'f58ad0'),(1,'8ac4ff')],[(0,'12105e'),(.3,'3526a8'),(.55,'8a48d8'),(.7,'f0a0e0'),(.82,'a8d8ff'),(1,'2a86ff')],'c8a0ff')}
J[sys.argv[2]]()
