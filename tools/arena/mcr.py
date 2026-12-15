import struct, zlib, os, sys, glob
import numpy as np
def rnbt(b, i, t):
    if t==1: return b[i:i+1][0], i+1
    if t==2: return struct.unpack('>h',b[i:i+2])[0], i+2
    if t==3: return struct.unpack('>i',b[i:i+4])[0], i+4
    if t==4: return struct.unpack('>q',b[i:i+8])[0], i+8
    if t==5: return struct.unpack('>f',b[i:i+4])[0], i+4
    if t==6: return struct.unpack('>d',b[i:i+8])[0], i+8
    if t==7:
        n=struct.unpack('>i',b[i:i+4])[0]; return b[i+4:i+4+n], i+4+n
    if t==8:
        n=struct.unpack('>H',b[i:i+2])[0]; return b[i+2:i+2+n].decode('utf8','replace'), i+2+n
    if t==9:
        et=b[i]; n=struct.unpack('>i',b[i+1:i+5])[0]; i+=5; out=[]
        for _ in range(n):
            v,i=rnbt(b,i,et); out.append(v)
        return out,i
    if t==10:
        d={}
        while True:
            tt=b[i]; i+=1
            if tt==0: return d,i
            n=struct.unpack('>H',b[i:i+2])[0]; name=b[i+2:i+2+n].decode('utf8','replace'); i+=2+n
            d[name],i=rnbt(b,i,tt)
    if t==11:
        n=struct.unpack('>i',b[i:i+4])[0]; return np.frombuffer(b[i+4:i+4+4*n],'>i4'), i+4+4*n
    raise ValueError(t)
def root(b):
    t=b[0]; n=struct.unpack('>H',b[1:3])[0]; v,_=rnbt(b,3+n,t); return v
def chunks(regdir):
    for f in sorted(glob.glob(os.path.join(regdir,'*.mcr'))):
        data=open(f,'rb').read()
        for k in range(1024):
            off=struct.unpack('>I',data[k*4:k*4+4])[0]
            sec=off>>8
            if sec==0: continue
            o=sec*4096; ln=struct.unpack('>I',data[o:o+4])[0]; c=data[o+4]
            raw=data[o+5:o+4+ln]
            raw=zlib.decompress(raw) if c==2 else __import__('gzip').decompress(raw)
            lvl=root(raw)['Level']
            yield lvl
