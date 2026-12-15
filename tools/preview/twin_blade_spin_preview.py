import numpy as np, math, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
H=25.0; R=0.5*12+0.55*H+3; YC=3.0; TH=10.0; ARC=math.radians(70)
UP=np.array([0,1,0.])
def N(v): v=np.array(v,float); return v/np.linalg.norm(v)
def frame(ang, cam, look, W=600, Hh=380):
    img=Image.new('RGB',(W,Hh),(120,150,190)); d=ImageDraw.Draw(img,'RGBA')
    f=N(np.array(look)-cam); r=N(np.cross(f,UP)); u=np.cross(r,f)
    def P(p):
        v=np.array(p,float)-cam; z=v@f
        if z<0.2: return None
        return (W/2+(v@r)/z*380, Hh/2-(v@u)/z*380)
    g=[P((-300,0,z)) for z in (2,400)]+[P((300,0,z)) for z in (400,2)]
    if all(g): d.polygon(g,fill=(80,120,60))
    # trees around at radius 15..35 (cut above YC inside R)
    rnd=np.random.RandomState(3)
    for i in range(40):
        a=rnd.rand()*6.28; rr=8+rnd.rand()*40; x,z=math.cos(a)*rr,math.sin(a)*rr; top=10 if rr>R else YC
        p0,p1=P((x,0,z)),P((x,top,z))
        if p0 and p1: d.line([p0,p1],fill=(90,60,30),width=4)
    glow=Image.new('RGB',(W,Hh)); gd=ImageDraw.Draw(glow)
    for k in (0,1):
        a0=ang+k*math.pi
        for trail in range(4):
            aa=a0-trail*0.35; al=1.0-trail*0.28
            top=[];bot=[]
            for i in range(21):
                s=-1+2*i/20; a=aa+s*ARC/2; t=TH*(1-0.7*abs(s))
                top.append(P((math.sin(a)*R,YC+t,math.cos(a)*R))); bot.append(P((math.sin(a)*R,YC,math.cos(a)*R)))
            poly=[p for p in top if p]+[p for p in reversed(bot) if p]
            if len(poly)>4: gd.polygon(poly,fill=(int(70*al),int(150*al),int(255*al)))
    img=ImageChops.add(img,glow.filter(ImageFilter.GaussianBlur(2)))
    return img
cam=np.array([0,0.55*H+1,-4.]); look=np.array([0,0.55*H-3,30])
out=Image.new('RGB',(1200,760))
for i,a in enumerate([0,math.pi/2,math.pi*0.9,math.pi*1.4]):
    out.paste(frame(a,cam,look),((i%2)*600,(i//2)*380))
out.save(sys.argv[1])
