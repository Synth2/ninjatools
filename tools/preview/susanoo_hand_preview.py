import numpy as np, math, sys
from PIL import Image, ImageDraw
def N(v): return v/np.linalg.norm(v)
def box_between(a,b,up,hx,hy):
    z=b-a; L=np.linalg.norm(z); z=z/max(L,1e-4); x=np.cross(z,up)
    if np.linalg.norm(x)<1e-2: x=np.cross(z,[1,0,0])
    x=N(x); y=N(np.cross(x,z)); return ((a+b)/2,x,y,z,hx,hy,L/2)
def corners(B):
    c,x,y,z,hx,hy,hz=B
    return [c+x*(hx if i&1 else -hx)+y*(hy if i&2 else -hy)+z*(hz if i&4 else -hz) for i in range(8)]
FACES=[(0,1,3,2),(4,6,7,5),(0,4,5,1),(2,3,7,6),(0,2,6,4),(1,5,7,3)]
def build(close, player=np.array([0,0,0.]), target=np.array([0,0,7.0])):
    f=np.array([0,0,1.]); side=np.array([-1,0,0.]); # side = f x up
    side=N(np.cross(f,[0,1,0])); up=N(np.cross(side,f))
    shoulder=player+np.array([0,1.7,0])+side*-0.75
    hc=target+np.array([0,0.9+0.3+1.6,0])
    fa=N(hc-shoulder); sd=N(np.cross(fa,[0,1,0])); u=N(np.cross(sd,fa))
    out=[]; grip=0.62
    palm=hc-fa*grip; wrist=palm-fa*0.45
    out.append((palm,sd,u,fa,0.5,0.66,0.2))
    elbow=(shoulder+wrist)/2+u*min(1.2,np.linalg.norm(hc-shoulder)*0.08)
    for a,b,r0,r1 in [(shoulder,elbow,.32,.36),(elbow,wrist,.36,.4)]:
        L=np.linalg.norm(b-a); n=max(1,round(L/1.1))
        for i in range(n):
            out.append(box_between(a+(b-a)*i/n, a+(b-a)*(i+.86)/n, u, r0+(r1-r0)*(i+.5)/n, r0+(r1-r0)*(i+.5)/n))
    def finger(h,sign,thick,segs,sweep):
        cen=hc+u*h; st=math.radians(40); prev=None
        for i in range(segs+1):
            t=i/segs; ang=st+math.radians(sweep)*t
            rnd=cen-fa*math.cos(ang)*grip+sd*math.sin(ang)*grip*sign
            root=cen-fa*math.cos(st)*grip+sd*math.sin(st)*grip*sign
            p=(root+fa*grip*1.5*t)*(1-close)+rnd*close
            if prev is not None: out.append(box_between(prev,p,u,thick,thick))
            prev=p
    for h in [.42,.14,-.14,-.42]: finger(h,1,.15,3,230)
    finger(.55,-1,.16,2,140)
    return out, hc
def render(close, cam, look, fn_img, offx):
    out,hc=build(close)
    fwd=N(look-cam); right=N(np.cross(fwd,[0,1,0])); upv=np.cross(right,fwd)
    def P(p):
        d=p-cam; z=d@fwd; return (offx+300+ (d@right)/z*500, 300-(d@upv)/z*500, z)
    dr=ImageDraw.Draw(fn_img,'RGBA')
    # target body
    t=np.array([0,0,7.0]); body=[(t+np.array([dx,dy,dz])) for dx in(-.3,.3) for dy in(1.6,3.4) for dz in(-.15,.15)]
    faces=[]
    tb=( (t+np.array([0,2.5,0])), np.array([1,0,0.]),np.array([0,1,0.]),np.array([0,0,1.]),.3,.9,.15)
    for B,col in [(tb,(200,170,140,255))]+[(B,(150,70,230,90)) for B in out]:
        cs=corners(B)
        for fc in FACES:
            pts=[P(cs[i]) for i in fc]; z=np.mean([p[2] for p in pts]); faces.append((z,[(p[0],p[1]) for p in pts],col))
    faces.sort(key=lambda x:-x[0])
    for z,pts,col in faces: dr.polygon(pts,fill=col,outline=(220,180,255,200) if col[3]<255 else (90,70,50,255))
img=Image.new('RGB',(1200,600),(150,190,220))
render(1.0, np.array([3.5,4.5,-3.0]), np.array([0,2.5,5]), img, 0)
render(1.0, np.array([6.0,3.0,7.5]), np.array([0,2.5,6.5]), img, 600)
img.save(sys.argv[1])
