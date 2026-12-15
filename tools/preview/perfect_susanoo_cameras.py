import numpy as np, math, sys
from PIL import Image, ImageDraw
H=18.0; RING=64
def N(v): v=np.array(v,float); return v/np.linalg.norm(v)
UP=np.array([0,1,0.])
fwd=np.array([0,0,1.]); right=np.array([-1,0,0.])  # matches client: right=(-fwd.z,0,fwd.x)
def shots():
    o=np.zeros(3)
    yield "punch", o+right*6.5+fwd*3.5+UP*2.4, o+fwd*4+UP*1.3, 0
    yield "seed", o+fwd*3.3+right*1.4+UP*1.6, o+UP*1.5, 0
    yield "rise", o+fwd*(H*1.7)+right*(H*0.45)+UP*(H*0.22), o+UP*(H*0.55), 0
    yield "swing", o+right*(H*1.6)+fwd*(H*0.9)+UP*(H*0.35), o+fwd*(H*0.4)+UP*(H*0.45), 0
    yield "ring", o-fwd*(RING*0.95+6)+UP*(RING*0.85+5), o+fwd*8, 40
def draw(img,ox,oy,cam,look,ring,name,W=400,Hh=300):
    f=N(look-cam); r=N(np.cross(f,UP)); u=np.cross(r,f); d=ImageDraw.Draw(img)
    def P(p):
        v=p-cam; z=v@f
        if z<0.3: return None
        return (ox+W/2+(v@r)/z*330, oy+Hh/2-(v@u)/z*330)
    d.rectangle([ox,oy,ox+W-1,oy+Hh-1],outline=(60,60,60),fill=(120,120,125))
    # ground grid
    for g in range(-100,101,10):
        a,b=P(np.array([g,0,-100.])),P(np.array([g,0,140.]))
        if a and b: d.line([a,b],fill=(105,105,110))
    # stand-in susanoo: body box + wings
    def box(c,h):
        c=np.array(c,float); h=np.array(h,float)
        pts=[c+h*np.array([sx,sy,sz]) for sx in(-1,1) for sy in(-1,1) for sz in(-1,1)]
        for i in range(8):
            for j in range(8):
                if bin(i^j).count('1')==1:
                    a,b=P(pts[i]),P(pts[j])
                    if a and b: d.line([a,b],fill=(70,120,255),width=2)
    box([0,H/2,0],[H*0.22,H/2,H*0.15]); box([0,H*0.9,0],[H*0.1,H*0.08,H*0.1])
    for s in(-1,1): box([s*H*0.45,H*0.75,-H*0.1],[H*0.25,H*0.12,0.3])
    # madara + target
    for p,col in [((0,0,0),(255,255,255)),((0,0,14),(255,170,80))]:
        a,b=P(np.array(p,float)),P(np.array(p,float)+UP*1.8)
        if a and b: d.line([a,b],fill=col,width=3)
    if ring:
        pts=[P(np.array([math.cos(a)*ring,1.5,math.sin(a)*ring])) for a in np.linspace(0,6.29,90)]
        pts=[p for p in pts if p]
        if len(pts)>2: d.line(pts,fill=(220,240,255),width=3)
    d.text((ox+5,oy+5),name,fill=(255,255,255))
img=Image.new('RGB',(1200,600),(0,0,0))
for i,(name,cam,look,ring) in enumerate(shots()):
    draw(img,(i%3)*400,(i//3)*300,cam,look,ring,name)
img.save(sys.argv[1])
