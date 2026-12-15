import numpy as np, math, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
UP=np.array([0,1,0.])
def N(v): v=np.array(v,float); return v/np.linalg.norm(v)
def bolt(a,b,r,depth=4,j=0.25):
    pts=[np.array(a,float),np.array(b,float)]
    for _ in range(depth):
        n=[]
        for p,q in zip(pts,pts[1:]):
            n.append(p); seg=q-p; L=np.linalg.norm(seg); perp=N(np.cross(seg,[r.random()-.5,r.random()-.5,r.random()-.5]))
            n.append((p+q)/2+perp*L*j*(r.random()*2-1))
        n.append(pts[-1]); pts=n; j*=0.55
    return pts
def frame(cam,look,seed,W=600,H=380,black=False):
    img=Image.new('RGB',(W,H),(110,140,180)); d=ImageDraw.Draw(img)
    f=N(np.array(look)-cam); rr=N(np.cross(f,UP)); u=np.cross(rr,f)
    def P(p):
        v=np.array(p,float)-cam; z=v@f
        if z<0.2: return None
        return (W/2+(v@rr)/z*420, H/2-(v@u)/z*420)
    g=[P((-50,0,z)) for z in (1,80)]+[P((50,0,z)) for z in (80,1)]
    if all(g): d.polygon(g,fill=(80,115,60))
    # player at z=0, target at z=1.2 (chest 1.0)
    for pos,col in [((0,0,0),(230,230,230)),((0,0,1.2),(200,120,80))]:
        a,b=P(np.array(pos)+[ -0.3,0,0]),P(np.array(pos)+[0.3,1.8,0])
        if a and b: d.rectangle([min(a[0],b[0]),min(a[1],b[1]),max(a[0],b[0]),max(a[1],b[1])],fill=col)
    glow=Image.new('RGB',(W,H)); gd=ImageDraw.Draw(glow); core=Image.new('RGB',(W,H)); cd=ImageDraw.Draw(core)
    r=random.Random(seed); exitp=np.array([0,1.0,1.45])
    for i in range(12):
        th=r.random()*6.28; sp=math.radians(35)*math.sqrt(r.random())
        dvec=np.array([math.sin(sp)*math.cos(th), math.sin(sp)*math.sin(th)*0.7, math.cos(sp)])
        L=4+r.random()*3; pts=[P(p) for p in bolt(exitp, exitp+dvec*L, r)]
        pts=[p for p in pts if p]
        if len(pts)>2:
            col=(70,70,90) if black else (90,170,255)
            gd.line(pts,fill=col,width=7); cd.line(pts,fill=(255,255,255) if not black else (20,20,30),width=2)
    # white through-streaks
    for i in range(4):
        o=np.array([r.random()-.5,r.random()-.5,0])*0.5
        a,b=P(exitp+o),P(exitp+o+[0,0,3+r.random()*2])
        if a and b: cd.line([a,b],fill=(255,255,255),width=2)
    fl=P(np.array([0,1.0,0.9]))
    if fl: gd.ellipse([fl[0]-25,fl[1]-25,fl[0]+25,fl[1]+25],fill=(150,200,255))
    img=ImageChops.add(img,glow.filter(ImageFilter.GaussianBlur(3)))
    img=ImageChops.add(img,core) if not black else ImageChops.subtract(img,core)
    return img
cam=np.array([0.0,2.2,-4.0]); look=np.array([0,1.2,3])
out=Image.new('RGB',(1200,380)); out.paste(frame(cam,look,1),(0,0)); out.paste(frame(np.array([3.5,2.0,-1.5]),look,2),(600,0))
out.save(sys.argv[1])
