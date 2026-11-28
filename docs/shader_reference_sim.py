import numpy as np
from PIL import Image
STD=75.0; RC=1.0/1.333
def sstep(a,b,x):
    t=np.clip((x-a)/(b-a),0,1); return t*t*(3-2*t)
def bez(p,t):
    # cubic-bezier easing (x1,y1,x2,y2) solve x(t)
    x1,y1,x2,y2=p
    lo,hi=0.0,1.0
    for _ in range(40):
        m=(lo+hi)/2
        x=3*(1-m)**2*m*x1+3*(1-m)*m*m*x2+m**3
        if x<t: lo=m
        else: hi=m
    m=(lo+hi)/2
    return 3*(1-m)**2*m*y1+3*(1-m)*m*m*y2+m**3
def track(keys,t):
    if t<=keys[0][0]: return keys[0][1]
    for (t0,v0,_),(t1,v1,b1) in zip(keys,keys[1:]):
        if t<=t1:
            # bezier of the *segment start key* per coz? use start key's bezier
            return v0+(v1-v0)*bez(_,(t-t0)/(t1-t0))
    return keys[-1][1]
def shader(W,H,dens,src,minR,R,amp,rip,fade,fade2,off,cfa,rspeed,aS,aE,t,flipY,bg):
    ys,xs=np.mgrid[0:H,0:W].astype(np.float32)
    ys=H-1-ys+0.5; xs=xs+0.5   # gl_FragCoord bottom-left
    sx,sy=src[0]*W,(1-src[1] if flipY else src[1])*H
    r=R*dens
    rx,ry=xs-sx,ys-sy; dist=np.hypot(rx,ry)
    mr=minR*dens
    appear=sstep(mr-50,mr,dist)
    p=np.stack([rx,ry],-1)/np.maximum(dist,1e-4)[...,None]
    def g(x):
        A=amp*dens; Rp=rip*dens; F=fade*dens
        return A/Rp*np.exp(-(x/Rp)**2/F)*(np.sin(x/Rp)-2*x/((Rp*STD)**2)*np.cos(x/Rp))/Rp
    x=dist-r; o=off*dens
    col=np.stack([g(x-o),g(x),g(x+o)],-1)*appear[...,None]
    pd=appear[...,None]*p*g(x)[...,None]/((r*fade2)**2+1)
    nx,ny,nz=-pd[...,0],np.ones_like(dist),-pd[...,1]
    c1=-ny
    c2=np.sqrt(np.maximum(0,1-RC**2*(1-c1**2)))
    bx=xs-W*0.5; by=ys-H*0.5
    rad=np.deg2rad(3.14*t*rspeed/180*180/np.pi)  # rotate2d: radian=3.14*angle/180, angle=t*speed
    ang=t*rspeed; radn=3.14*ang/180
    c,s=np.cos(radn),np.sin(radn)
    # buv * mat2(c,-s,s,c) (row-vector * matrix in GLSL): (x*c + y*s, x*(-s)+ y*c)
    ux=bx*c+by*s; uy=-bx*s+by*c
    ux,uy=np.abs(ux),np.abs(uy)
    angle=np.degrees(np.arctan2(uy,np.maximum(ux,1e-4)))
    mask=sstep(aS,aE,angle)
    k=RC*c1-c2
    ref_x=RC*0+k*nx; ref_z=RC*0+k*nz   # refracted.xz (eye.xz=0)
    return col,mask,ref_x,ref_z,xs,ys
def make_bg(W,H):
    y,x=np.mgrid[0:H,0:W].astype(np.float32)
    img=np.stack([0.25+0.2*np.sin(x/60.)+0.1*(y/H),0.1+0.2*(y/H),0.35+0.3*(1-y/H)],-1)
    # some "text" bars to see refraction
    for yy in range(H//10,H,H//12): img[yy:yy+3,W//8:W*7//8]=1
    for xx in range(W//10,W,W//8): img[:, xx:xx+2]=np.maximum(img[:, xx:xx+2],0.8)
    return np.clip(img,0,1)
def tex(bg,u,v):
    H,W,_=bg.shape
    xi=np.clip((u*W).astype(int),0,W-1); yi=np.clip(((1-v)*H).astype(int),0,H-1)
    return bg[yi,xi]
if __name__=="__main__":
    W,H=360,800; sc=W/1080.0
    bg=make_bg(W,H)
    P1=dict(src=(0.5,0.5),minR=143,fade=7,fade2=0.0077,off=3.3,cfa=0.2,rspeed=60,aS=25,aE=90,flipY=False)
    keysA=[(0,0,[.33,0,.67,1]),(0.6,127,[.33,0,.67,1]),(1.8,0,[.33,0,.67,1])]
    keysR=[(0.4,4.7,[.33,0,.67,1]),(1.8,10,[.33,0,.67,1])]
    keysRad=[(0,127,[.33,0,.67,1]),(2,200,[.33,0,.67,1])]
    tiles=[]
    for t in [0.3,0.6,0.9,1.2,1.5,1.8]:
        amp=track(keysA,t); rip=track(keysR,t); rad=track(keysRad,t)
        col,mask,rx,rz,xs,ys=shader(W,H,3*sc,P1['src'],P1['minR'],rad,amp,rip,P1['fade'],P1['fade2'],P1['off'],P1['cfa'],P1['rspeed'],P1['aS'],P1['aE'],t,P1['flipY'],bg)
        u=xs/W+rx*mask; v=ys/H+rz*mask
        real=np.clip(tex(bg,u,v)+col*P1['cfa']*mask[...,None],0,1)
        tiles.append((real*255).astype(np.uint8))
        print(t,"amp",round(amp,1),"rip",round(rip,2),"rad",round(rad,1),"col range",col.min()*0.2,col.max()*0.2,"max disp px",np.abs(rx*mask).max()*W)
    Image.fromarray(np.concatenate(tiles,1)).save("pass1_real.png")
