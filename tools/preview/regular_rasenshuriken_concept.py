from pathlib import Path
import math,random
out=Path(__file__).parent/'output'
parts=['''<svg xmlns="http://www.w3.org/2000/svg" width="1440" height="980" viewBox="0 0 1440 980"><defs>
<radialGradient id="core"><stop stop-color="#ffffff"/><stop offset=".28" stop-color="#d8fbff"/><stop offset=".66" stop-color="#65d9ff"/><stop offset="1" stop-color="#229ed0" stop-opacity="0"/></radialGradient>
<radialGradient id="sphere"><stop stop-color="#d5faff" stop-opacity=".85"/><stop offset=".55" stop-color="#76ddff" stop-opacity=".13"/><stop offset=".92" stop-color="#a4f3ff" stop-opacity=".3"/><stop offset="1" stop-color="#dcffff" stop-opacity="0"/></radialGradient>
<filter id="glow"><feGaussianBlur stdDeviation="5"/></filter></defs>
<rect width="1440" height="980" fill="#0b111d"/>
<g font-family="DejaVu Sans,sans-serif"><text x="50" y="53" fill="#edfaff" font-size="30" font-weight="bold">WIND RELEASE / RASENSHURIKEN</text>
<text x="50" y="82" fill="#8bacc3" font-size="15">Proposed visual storyboard • regular jutsu • schematic, not game footage</text>''']
def text(x,y,s,size=17,col='#c6d9e5'):
 parts.append(f'<text x="{x}" y="{y}" fill="{col}" font-size="{size}">{s}</text>')
def line(x1,y1,x2,y2,col='#2b3b50',w=1):parts.append(f'<path d="M{x1} {y1} L{x2} {y2}" fill="none" stroke="{col}" stroke-width="{w}"/>')
def orb(cx,cy,r,blades=False,seed=7):
 parts.append(f'<circle cx="{cx}" cy="{cy}" r="{r*1.6}" fill="url(#core)"/>')
 rng=random.Random(seed)
 for i in range(15):
  rr=r*(.35+.6*rng.random()); a=rng.random()*math.tau; b=a+1.2+rng.random()*2
  x,y=cx+rr*math.cos(a),cy+rr*math.sin(a);xx,yy=cx+rr*math.cos(b),cy+rr*math.sin(b)
  parts.append(f'<path d="M{x} {y} A{rr} {rr*.7} {i*19} 0 1 {xx} {yy}" fill="none" stroke="#e4fcff" stroke-width="1.8" opacity=".75"/>')
 parts.append(f'<circle cx="{cx}" cy="{cy}" r="{r*.22}" fill="#fff"/>')
 if blades:
  for a in [15,105,195,285]:
   parts.append(f'<path d="M {cx+r*.4} {cy-r*.22} Q {cx+r*1.6} {cy-r*.8} {cx+r*2.8} {cy-r*.25} Q {cx+r*1.5} {cy+r*.03} {cx+r*.4} {cy+r*.23}Z" fill="#d9faff" opacity=".92" transform="rotate({a} {cx} {cy})"/>')
  parts.append(f'<ellipse cx="{cx}" cy="{cy}" rx="{r*2.45}" ry="{r*1.1}" fill="none" stroke="#7ce6ff" stroke-width="2" opacity=".45"/>')
for x,y,title,sub in [(40,110,'01 / FORM','Chakra gathers in the palm; wind blades unfurl.'),(740,110,'02 / THROW','Four sharp blades, aimed release, thin wind wake.'),(40,510,'03 / COMPRESS','The projectile connects and contracts for a beat.'),(740,510,'04 / EXPAND','Cutting winds fill a sphere, then peel away.')]:
 parts.append(f'<rect x="{x}" y="{y}" width="660" height="370" rx="16" fill="#111d2d" stroke="#233c51"/>')
 text(x+24,y+36,title,19,'#9cecff');text(x+24,y+61,sub,14)
 for yy in [y+260,y+290,y+325]:line(x+20,yy,x+640,yy)
 for xx in range(x+60,x+640,90):line(x+330,y+195,xx,y+345)
# A minimal block figure identifies scale and the hand-held charge.
parts.append('<g fill="#4c637a" stroke="#8da4b6"><rect x="236" y="307" width="44" height="47"/><rect x="231" y="355" width="54" height="66"/><rect x="233" y="421" width="20" height="34"/><rect x="264" y="421" width="20" height="34"/><path d="M280 365 L329 339 L338 354 L288 392Z"/></g>')
orb(359,305,45,True)
for i in range(5):parts.append(f'<path d="M{950-i*18} {265+i*16} Q860 {260+i*10} 810 {285+i*10}" stroke="#72dafc" fill="none" opacity=".4"/>')
orb(1110,330,45,True)
orb(371,697,28,False)
for rr in [57,76]:parts.append(f'<circle cx="371" cy="697" r="{rr}" fill="none" stroke="#d8fbff" stroke-width="2" opacity=".4"/>')
line(280,697,322,697,'#d8fbff',3);line(420,697,462,697,'#d8fbff',3)
parts.append('<circle cx="1075" cy="710" r="120" fill="url(#sphere)" stroke="#bdf8ff" stroke-width="2"/>')
for i in range(12):
 parts.append(f'<ellipse cx="1075" cy="710" rx="115" ry="{19+i%4*13}" fill="none" stroke="#e4fcff" opacity=".38" stroke-width="1.4" transform="rotate({i*29} 1075 710)"/>')
orb(1075,710,27)
text(65,927,'COMBAT: readable charge  →  committed throw  →  bounded damage pulses  →  outward wind release',17)
text(65,955,'Existing jutsu controls • no homing • no long hard stun • server-driven damage, client-rendered wind',14,'#8bacc3')
parts.append('</g></svg>')
(out/'regular_rasenshuriken_concept.svg').write_text(''.join(parts))
print(out/'regular_rasenshuriken_concept.svg')
