"""Earth as seen from the moon (ninjatools:textures/environment/earth.png): oceans, continents, clouds, a lit side."""
import math, random
from PIL import Image
N=128
random.seed(4)
def noise_grid(n,seed):
    random.seed(seed); return [[random.random() for _ in range(n+1)] for _ in range(n+1)]
G=[noise_grid(8,1),noise_grid(16,2),noise_grid(32,3)]
def smooth(g,n,x,y):
    gx,gy=x*n,y*n; i,j=int(gx),int(gy); fx,fy=gx-i,gy-j
    fx=fx*fx*(3-2*fx); fy=fy*fy*(3-2*fy)
    a=g[j][i]+(g[j][i+1]-g[j][i])*fx; b=g[j+1][i]+(g[j+1][i+1]-g[j+1][i])*fx
    return a+(b-a)*fy
def fbm(x,y,off=0):
    return (smooth(G[0],8,x,y)*0.55+smooth(G[1],16,(x+off)%1,y)*0.3+smooth(G[2],32,x,(y+off)%1)*0.15)
img=Image.new('RGBA',(N,N),(0,0,0,0)); px=img.load()
lx,ly,lz=-0.55,-0.35,0.76
for j in range(N):
    for i in range(N):
        x=(i+0.5)/N*2-1; y=(j+0.5)/N*2-1; r2=x*x+y*y
        if r2>1: continue
        z=math.sqrt(1-r2)
        u=(math.atan2(x,z)/math.pi*0.5+0.5)*0.999; v=(math.asin(max(-1,min(1,y)))/math.pi+0.5)*0.999
        land=fbm(u,v)
        lat=abs(y)
        if lat>0.86: col=(235,240,245)
        elif land>0.56: col=(70+int(land*60),120,55) if land<0.66 else (150,130,90)
        else: col=(20,60+int(land*50),140+int(land*60))
        cloud=fbm((u+0.37)%1,(v+0.21)%1,0.5)
        if cloud>0.6:
            t=min(1,(cloud-0.6)*4); col=tuple(int(c*(1-t)+245*t) for c in col)
        light=max(0.0,x*lx+y*ly+z*lz)
        shade=0.12+0.88*light
        edge=min(1,(1-r2)*12)
        col=tuple(min(255,int(c*shade)) for c in col)
        # thin blue atmosphere rim
        rim=max(0,1-(1-r2)*6)
        col=tuple(min(255,int(c*(1-rim*0.5)+(90,150,255)[k]*rim*0.5*max(0.3,light))) for k,c in enumerate(col))
        px[i,j]=col+(int(255*edge),)
img.save('/home/homer/Documents/ninjatools-src/res/assets/ninjatools/textures/environment/earth.png')
img.resize((512,512),Image.NEAREST).save('/tmp/claude-1000/-home-homer/565958b3-84d4-4321-8b3e-286eaf4e31fc/scratchpad/earth_preview.png')
