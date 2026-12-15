import numpy as np, math, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
def N(v): v=np.array(v,float); return v/np.linalg.norm(v)
def box_between(a,b,up,hx,hy):
    a=np.array(a,float); b=np.array(b,float); z=b-a; L=np.linalg.norm(z); z=z/L; x=np.cross(z,up)
    if np.linalg.norm(x)<1e-2: x=np.cross(z,[1,0,0])
    x=N(x); y=N(np.cross(x,z)); return ((a+b)/2,x,y,z,hx,hy,L/2)
def box(c,h): return (np.array(c,float),np.array([1,0,0.]),np.array([0,1,0.]),np.array([0,0,1.]),h[0],h[1],h[2])
def corners(B):
    c,x,y,z,hx,hy,hz=B
    return [c+x*(hx if i&1 else -hx)+y*(hy if i&2 else -hy)+z*(hz if i&4 else -hz) for i in range(8)]
FACES=[(0,1,3,2),(4,6,7,5),(0,4,5,1),(2,3,7,6),(0,2,6,4),(1,5,7,3)]
UP=np.array([0,1,0.])
def susanoo(swing):
    B=[]
    off=np.array([0,1.3-16,0.])
    B.append(box((0,16,-1),(7,7,4)))            # torso
    B.append(box((0,21,1.5),(7.5,3.5,1)))       # chest plate
    B.append(box((0,11,0),(6,3,3.5)))           # waist (fades into mist)
    B.append(box((0,28,-1),(3.2,3.5,3.2)))      # head
    B.append(box_between((0,28.3,2.2),(0,27.6,5.2),UP,0.7,0.7))  # tengu nose
    for s in(-1,1):
        B.append(box_between((s*2,31,-1),(s*3.6,36,-4),[0,0,1],0.6,0.6))   # horns
        B.append(box((s*9.5,23,-1),(3,2.5,3.5)))                           # shoulder
        B.append(box_between((s*9.5,21,-1),(s*8,14,4),UP,1.6,1.6))         # upper arm
        B.append(box_between((s*8,14,4),(s*1.5,16,8),UP,1.5,1.5))          # forearm
        for k in range(2):                                                  # wings: 2 panels each side
            a=np.array([s*7,24-4*k,-4]); b=np.array([s*(26-4*k),36-6*k,-14])
            B.append(box_between(a,b,[0,0,1],5-1.5*k,0.3))
    # the sword: from the hands, horizontal, swung round a vertical axis through the hands
    hand=np.array([0,16,9.]); L=110
    ang=math.radians(swing); d=np.array([math.sin(ang),0,math.cos(ang)])
    blade=box_between(hand,hand+d*L,UP,1.6,0.5)
    B=[(b[0]+off,)+tuple(b[1:]) for b in B]; blade=(blade[0]+off,)+tuple(blade[1:])
    return B,[blade]
def render(swing,cam,look,img,ox,oy,fov=420,W=600,H=420,ground=True):
    B,S=susanoo(swing)
    fwd=N(np.array(look)-cam); right=N(np.cross(fwd,UP)); upv=np.cross(right,fwd)
    def P(p):
        d=p-cam; z=d@fwd; z=max(z,0.3); return (ox+W/2+(d@right)/z*fov, oy+H/2-(d@upv)/z*fov, z)
    layer=Image.new('RGB',img.size,(0,0,0)); dr=ImageDraw.Draw(layer)
    faces=[]
    for Bx,col in [(b,(40,90,255)) for b in B]+[(b,(120,180,255)) for b in S]:
        cs=corners(Bx)
        for fc in FACES:
            pts=[P(cs[i]) for i in fc]
            if min(p[2] for p in pts)<0.5: continue
            faces.append((np.mean([p[2] for p in pts]),[(p[0],p[1]) for p in pts],col))
    for z,pts,col in sorted(faces,key=lambda x:-x[0]): dr.polygon(pts,fill=tuple(int(c*0.35) for c in col),outline=col)
    # madara + target figures
    for pos,col in [((0,0,0),(255,255,255)),((0,0,22),(255,200,120))]:
        a=P(np.array(pos)+[0,0,0]); b=P(np.array(pos)+[0,1.8,0])
        ImageDraw.Draw(img).line([a[:2],b[:2]],fill=col,width=3)
    return ImageChops.add(img,layer.filter(ImageFilter.GaussianBlur(0.6)))
img=Image.new('RGB',(1200,840),(105,105,108))
img=render(-80,np.array([0,95,-70.]),[0,0,45],img,0,0,fov=420)
img=render(0,np.array([0,95,-70.]),[0,0,45],img,600,0,fov=420)
img=render(70,np.array([0,95,-70.]),[0,0,45],img,0,420,fov=420)
img=render(100,np.array([0,110,-90.]),[0,0,50],img,600,420,fov=420)
img.save(sys.argv[1])
