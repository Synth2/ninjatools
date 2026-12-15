"""Leaf kick rework proposal: offline pose/staging study, not in-game footage.
Only writes preview artifacts. Does not regenerate or change installed animations.
"""
import math
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent)]
import anims
import pose_preview as pp
from electric_fist_preview import norm

W, H = 480, 340
FONT = ImageFont.truetype('/usr/share/fonts/TTF/DejaVuSans.ttf', 15) if Path('/usr/share/fonts/TTF/DejaVuSans.ttf').exists() else ImageFont.load_default()


def kick_pose(kind, stage):
    if kind == 'Tornado':
        return anims.pose(body=(-9, 0, 8), right=(-65, -15, 18), left=(-58, 12, -25),
                          right_leg=(-92, 0, -8), left_leg=(-38, 0, 10), left_leg_pos=(0, 1, 0))
    if stage == 0:
        return anims.pose(body=(15, -12, 10), right=(-60, -10, 30), left=(-85, 20, -20),
                          right_leg=(-50, 0, -12), left_leg=(-20, 0, 8))
    if stage == 1:
        return anims.pose(body=(-22, 10, 12), right=(-40, -20, 45), left=(-75, 20, -20),
                          right_leg=(-133, -5, -8), left_leg=(-25, 0, 10))
    return anims.pose(body=(-8, 0, 0), right=(-60, -10, 20), left=(-55, 10, -20),
                      right_leg=(-35, 0, -8), left_leg=(-25, 0, 8))


def frame(kind, stage, side=False, phase=None):
    cam = np.array([4.2, 2.3, -2.5] if side else [0, 2.2, -4.0])
    look = np.array([0, 1.15, 1.3])
    f = norm(look-cam); r = norm(np.cross(f,[0,1,0])); u = np.cross(r,f)
    def project(p):
        v = np.array(p)-cam; z=v@f
        if z < .1: return None
        return (W/2+(v@r)*330/z, H*.55-(v@u)*330/z)
    img = Image.new('RGB',(W,H),(34,45,59)); d=ImageDraw.Draw(img)
    for n in range(-7,16):
        for a,b in [((n,0,-1),(n,0,22)),((-12,0,n),(12,0,n))]:
            a,b=project(a),project(b)
            if a and b:d.line([a,b],fill=(48,64,73))
    # Rotate the entire posed fighter, including the head; the camera stays independent.
    angle = ([.25,1.45,2.5][stage] if kind=='Tornado' else [.45,1.1,1.5][stage]) if phase is None else phase
    turn = angle*math.tau
    c,s=math.cos(turn),math.sin(turn)
    root=np.array([0,.15,0])
    lift=([0,.1,1.25] if kind=='Tornado' else [0,.25,1.3])[stage]
    distance=([1.3,1.6,2.25] if kind=='Tornado' else [1.3,1.3,1.5])[stage]
    target=np.array([0,lift,distance])
    def player_world(p):
        x,y,z=-p[0]/16,(24-p[1])/16,-p[2]/16
        return np.array([x*c+z*s,y,-x*s+z*c])+root
    faces=[]
    def add_face(points,color):
        screen=[project(p) for p in points]
        if all(p is not None for p in screen):
            faces.append((sum((p-cam)@f for p in points)/len(points),screen,color))
    for points,color in pp.world(kick_pose(kind,stage)):
        add_face([player_world(p) for p in points],color)
    enemy=anims.pose(body=(-10 if stage==2 else 8,0,0),right=(-50,0,15),left=(-50,0,-15),right_leg=(10,0,0),left_leg=(-15,0,0))
    for points,_ in pp.world(enemy):
        add_face([np.array([-p[0]/16,(24-p[1])/16,-p[2]/16])+target for p in points],(175,143,112))
    # Wind ribbons integrated into the same depth sort, so the character remains visible.
    def ribbon(start,end,radius,height,width,color,tilt=0):
        for k in range(36):
            a=start+(end-start)*k/36; b=start+(end-start)*(k+1)/36
            taper=math.sin(math.pi*(k+.5)/36)**.65
            def pos(t,rad):
                return root+np.array([math.sin(t)*rad,height+math.cos(t)*tilt,math.cos(t)*rad])
            add_face([pos(a,radius),pos(b,radius),pos(b,radius-width*taper),pos(a,radius-width*taper)],color)
    if kind=='Tornado':
        for j in range(3):
            ribbon(turn-j*.17-2.6,turn-j*.17,1.28+j*.15,.85+j*.12,.13-j*.03,
                   [(221,237,231),(158,192,184),(106,145,144)][j],.12)
    elif stage<2:
        ribbon(turn-3.9,turn,1.7 if stage==0 else 1.8,.55 if stage==0 else 1.1,.25,
               (229,239,223),.12 if stage==0 else .55)
        ribbon(turn-3.7,turn-.15,1.9,.55 if stage==0 else 1.1,.055,(132,171,151),.12 if stage==0 else .55)
    else:
        ribbon(turn-3.8,turn-1,2.1,.8,.08,(104,142,129),.5)
    for _,points,color in sorted(faces,key=lambda x:-x[0]):
        d.polygon(points,fill=color)
    if kind=='Tornado':
        for i in range(5):
            a=project((-.7+i*.35,.65+(i%2)*.25,-.35));b=project((-.7+i*.35,.65+(i%2)*.25,-1.25))
            if a and b:d.line([a,b],fill=(131,168,166),width=1)
    label = (['1  Travel + first kick','2  Second kick pushes them along','3  Final kick launches / wall splat'] if kind=='Tornado'
             else ['1  Low sweep staggers','2  Rising roundhouse lifts','3  Recover into an aerial follow-up'])[stage]
    d.rectangle((0,0,W,30),fill=(17,23,31));d.text((10,6),label,font=FONT,fill=(225,238,230))
    d.text((10,H-23),'Side staging' if side else 'Behind-player camera approximation',font=FONT,fill=(178,194,200))
    return img


def main():
    out=HERE/'output';out.mkdir(exist_ok=True)
    for kind in ['Tornado','Hurricane']:
        sheet=Image.new('RGB',(W*3,H*2+45),(17,23,31))
        ImageDraw.Draw(sheet).text((12,12),f'LEAF {kind.upper()} — proposed poses + mechanics / offline concept',font=FONT,fill=(227,240,232))
        for row in range(2):
            for stage in range(3):sheet.paste(frame(kind,stage,bool(row)),(W*stage,45+H*row))
        path=out/f'leaf_{kind.lower()}_concept.png';sheet.save(path);print(path)
    frames=[]
    for i in range(30):
        progress=i/29
        stage=min(2,int(progress*3))
        pair=Image.new('RGB',(W*2,H+36),(17,23,31))
        ImageDraw.Draw(pair).text((12,10),'POSE / WIND STUDY — slowed down, camera stays fixed',font=FONT,fill=(227,240,232))
        pair.paste(frame('Tornado',stage,True,progress*3),(0,36))
        pair.paste(frame('Hurricane',stage,True,min(1,progress*1.25)),(W,36))
        frames.append(pair)
    path=out/'leaf_kicks_motion_concept.gif'
    frames[0].save(path,save_all=True,append_images=frames[1:],duration=80,loop=0)
    print(path)


if __name__=='__main__':main()
