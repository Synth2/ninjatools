import numpy as np, math, sys
from PIL import Image, ImageDraw, ImageFilter, ImageChops
H=25.0; HALF=30.0; BOW=12.0; THICK=6.0; YC=3.0
UP=np.array([0,1,0.])
def N(v): v=np.array(v,float); return v/np.linalg.norm(v)
def scene(dist, cut_upto, cam, look, W=600, Hh=380):
    img=Image.new('RGB',(W,Hh),(120,150,190)); d=ImageDraw.Draw(img,'RGBA')
    f=N(np.array(look)-cam); r=N(np.cross(f,UP)); u=np.cross(r,f)
    def P(p):
        v=np.array(p,float)-cam; z=v@f
        if z<0.2: return None
        return (W/2+(v@r)/z*380, Hh/2-(v@u)/z*380)
    # ground
    g=[P((-400,0,z)) for z in (5,600)]+[P((400,0,z)) for z in (600,5)]
    if all(g): d.polygon(g,fill=(80,120,60))
    # a mountain ridge ahead at z 70..160, peak 45; cut flat at YC where z <= cut_upto and |x|<HALF
    for x0 in range(-120,121,6):
        for z0 in range(70,170,6):
            hgt=max(0,45-0.012*((z0-115)**2)-0.004*(x0**2))
            if hgt<=0: continue
            top=hgt
            if abs(x0)<HALF and z0<=cut_upto: top=min(hgt,YC)
            a=P((x0,top,z0)); b=P((x0+6,top,z0)); c=P((x0+6,0,z0)); e=P((x0,0,z0))
            if a and b and c and e:
                shade=int(90+top*2.5)
                d.polygon([a,b,c,e],fill=(shade,shade-10,shade-25))
    # susanoo stand-in (translucent box)
    def box(c,h,col):
        c=np.array(c,float); h=np.array(h,float)
        pts=[c+h*np.array([sx,sy,sz]) for sx in(-1,1) for sy in(-1,1) for sz in(-1,1)]
        for (i,j,k,l) in [(0,1,3,2),(4,5,7,6),(0,1,5,4),(2,3,7,6),(0,2,6,4),(1,3,7,5)]:
            q=[P(pts[i]),P(pts[j]),P(pts[k]),P(pts[l])]
            if all(q): d.polygon(q,fill=col)
    box((0,H/2,0),(6,H/2,3),(60,110,255,40))
    # crescent: arc in horizontal plane at height YC..YC+THICK, bowed forward, at distance dist
    glow=Image.new('RGB',(W,Hh)); gd=ImageDraw.Draw(glow)
    if dist is not None:
        pts_top=[];pts_bot=[]
        for i in range(41):
            s=-1+2*i/40; x=s*HALF; z=dist+BOW*(1-s*s); t=THICK*(1-0.7*abs(s))
            pts_top.append(P((x,YC+t,z))); pts_bot.append(P((x,YC,z)))
        poly=[p for p in pts_top if p]+[p for p in reversed(pts_bot) if p]
        if len(poly)>4:
            gd.polygon(poly,fill=(90,170,255))
            core=[P((s*HALF,YC+THICK*0.45*(1-0.7*abs(s)),dist+BOW*(1-s*s))) for s in np.linspace(-1,1,41)]
            gd.line([p for p in core if p],fill=(255,255,255),width=4)
    img=ImageChops.add(img,glow.filter(ImageFilter.GaussianBlur(3)))
    img=ImageChops.add(img,glow.filter(ImageFilter.GaussianBlur(0.5)))
    return img
cam=np.array([0,0.55*H+1.0,-4.0]); look=np.array([0,0.55*H-2,40])
out=Image.new('RGB',(1200,760))
out.paste(scene(25,0,cam,look),(0,0)); out.paste(scene(80,70,cam,look),(600,0))
out.paste(scene(140,135,cam,look),(0,380)); out.paste(scene(None,170,cam,look),(600,380))
out.save(sys.argv[1])
