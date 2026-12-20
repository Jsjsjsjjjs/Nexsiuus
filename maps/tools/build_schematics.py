#!/usr/bin/env python3
"""Build original NEXUS Minecraft maps as Sponge Schematic v2 (.schem).
Import with WorldEdit: //schem load <name>; //paste -a
"""
from pathlib import Path
import gzip, struct, json, math

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'schematics'
OUT.mkdir(parents=True, exist_ok=True)
META_DIR = ROOT / 'metadata'
META_DIR.mkdir(parents=True, exist_ok=True)

def save_meta(name, data):
    (META_DIR / (name + '.json')).write_text(json.dumps(data, indent=1))

class NBT:
    @staticmethod
    def name(s):
        b=s.encode(); return struct.pack('>H',len(b))+b
    @staticmethod
    def tag(t,n,p): return bytes([t])+NBT.name(n)+p
    @staticmethod
    def string(s): return struct.pack('>H',len(s.encode()))+s.encode()
    @staticmethod
    def int_array(a): return struct.pack('>i',len(a))+b''.join(struct.pack('>i',x) for x in a)
    @staticmethod
    def byte_array(a): return struct.pack('>i',len(a))+bytes(a)
    @staticmethod
    def compound(tags): return b''.join(tags)+b'\x00'

def varint(n):
    out=[]
    while True:
        b=n & 0x7f; n >>= 7
        if n: out.append(b|0x80)
        else: out.append(b); return out

class Build:
    def __init__(self,w,h,l): self.w,self.h,self.l=w,h,l; self.blocks={}
    def set(self,x,y,z,b):
        if 0<=x<self.w and 0<=y<self.h and 0<=z<self.l: self.blocks[(x,y,z)]=b
    def fill(self,x1,y1,z1,x2,y2,z2,b):
        for y in range(y1,y2+1):
            for z in range(z1,z2+1):
                for x in range(x1,x2+1): self.set(x,y,z,b)
    def disk(self,cx,cy,cz,r,b,y2=None):
        top=cy if y2 is None else y2
        for y in range(cy,top+1):
            for z in range(cz-r,cz+r+1):
                for x in range(cx-r,cx+r+1):
                    if (x-cx)**2+(z-cz)**2<=r*r: self.set(x,y,z,b)
    def line(self,x1,z1,x2,z2,y,width,b):
        steps=max(abs(x2-x1),abs(z2-z1),1)
        for i in range(steps+1):
            x=round(x1+(x2-x1)*i/steps); z=round(z1+(z2-z1)*i/steps)
            for dx in range(-width,width+1):
                for dz in range(-width,width+1): self.set(x+dx,y,z+dz,b)
    def tower(self,x,y,z,b,height):
        self.fill(x,y,z,x,y+height,z,b)
    def save(self,name,origin=(0,0,0)):
        palette={'minecraft:air':0}
        for b in self.blocks.values():
            if b not in palette: palette[b]=len(palette)
        raw=[]
        for y in range(self.h):
            for z in range(self.l):
                for x in range(self.w): raw.extend(varint(palette.get(self.blocks.get((x,y,z),'minecraft:air'),0)))
        ptag=[]
        for key,val in palette.items(): ptag.append(NBT.tag(3,key,struct.pack('>i',val)))
        tags=[
          NBT.tag(3,'DataVersion',struct.pack('>i',4189)),
          NBT.tag(2,'Version',struct.pack('>h',2)),
          NBT.tag(2,'Width',struct.pack('>h',self.w)),
          NBT.tag(2,'Height',struct.pack('>h',self.h)),
          NBT.tag(2,'Length',struct.pack('>h',self.l)),
          NBT.tag(11,'Offset',NBT.int_array(list(origin))),
          NBT.tag(10,'Palette',NBT.compound(ptag)),
          NBT.tag(3,'PaletteMax',struct.pack('>i',len(palette))),
          NBT.tag(7,'BlockData',NBT.byte_array(raw)),
          NBT.tag(9,'BlockEntities',b'\x0a'+struct.pack('>i',0)),
          NBT.tag(9,'Entities',b'\x0a'+struct.pack('>i',0)),
        ]
        root=b'\x0a'+NBT.name('')+NBT.compound(tags)
        path=OUT/(name+'.schem')
        with path.open('wb') as f:
            with gzip.GzipFile(fileobj=f,mode='wb',mtime=0) as gz: gz.write(root)
        print(path.name, self.w,self.h,self.l, 'placed',len(self.blocks),'palette',len(palette),'bytes',path.stat().st_size)

STONE='minecraft:polished_deepslate'; TRIM='minecraft:cyan_concrete'; GLASS='minecraft:light_blue_stained_glass'; LIGHT='minecraft:sea_lantern'; FLOOR='minecraft:smooth_quartz'

def duel():
    b=Build(65,20,65); c=32
    b.fill(0,0,0,64,2,64,'minecraft:polished_blackstone')
    b.fill(5,3,5,59,3,59,FLOOR); b.fill(7,4,7,57,4,57,'minecraft:white_concrete')
    b.fill(7,4,7,57,4,7,TRIM); b.fill(7,4,57,57,4,57,TRIM); b.fill(7,4,7,7,4,57,TRIM); b.fill(57,4,7,57,4,57,TRIM)
    for x,z in [(32,9),(32,55),(9,32),(55,32)]:
        b.fill(x-2,4,z-2,x+2,4,z+2,'minecraft:cyan_terracotta')
        b.tower(x,5,z,LIGHT,3)
    b.disk(c,4,c,5,'minecraft:sea_lantern')
    for x in range(12,53,4):
        for z in [12,52]: b.set(x,5,z,GLASS); b.set(z,5,x,GLASS)
    # symmetric spawn pads
    b.fill(12,4,28,18,4,36,'minecraft:red_concrete'); b.fill(46,4,28,52,4,36,'minecraft:blue_concrete')
    b.fill(13,5,30,17,5,34,'minecraft:red_carpet'); b.fill(47,5,30,51,5,34,'minecraft:blue_carpet')
    for x,z in [(5,5),(59,5),(5,59),(59,59)]: b.tower(x,4,z,TRIM,5)
    save_meta('aether_ring', {'type':'duel','size':[65,20,65],
        'spawns':[[15.5,5.1,32.5,-90,0],[49.5,5.1,32.5,90,0]]})
    b.save('aether_ring')

COLORS8 = ['red','blue','green','yellow','cyan','white','pink','gray']
COLORS4 = ['red','blue','green','yellow']

def bedwars(name,teams,rad,size,accent,midaccent):
    """Floating-island BedWars map. Every team gets its own colour, a real bed, a generator pad and a
    spawn point. Coordinates for the game plugin are written to metadata/<name>.json."""
    n=rad*2+1; b=Build(n,54,n); c=rad
    colors = COLORS8 if teams==8 else COLORS4
    # centre island
    b.disk(c,18,c,19,'minecraft:end_stone')
    b.disk(c,19,c,15,'minecraft:purpur_block' if midaccent=='purple' else 'minecraft:cyan_terracotta')
    b.disk(c,20,c,8,'minecraft:emerald_block'); b.disk(c,21,c,3,'minecraft:sea_lantern')
    b.tower(c,22,c,'minecraft:glass',12); b.tower(c,22,c,'minecraft:emerald_block',2)
    meta_teams=[]
    for i in range(teams):
        col=colors[i]
        a=2*math.pi*i/teams-math.pi/2; x=round(c+math.cos(a)*rad*.68); z=round(c+math.sin(a)*rad*.68)
        b.disk(x,13,z,size+3,'minecraft:stone'); b.disk(x,14,z,size+2,'minecraft:end_stone'); b.disk(x,15,z,size,'minecraft:end_stone')
        b.disk(x,16,z,size-2,accent)
        b.disk(x,16,z,4,'minecraft:%s_concrete'%col)            # team-coloured pad
        # real bed: foot at (x,17,z), head one block east
        b.set(x,17,z,'minecraft:%s_bed[facing=east,occupied=false,part=foot]'%col)
        b.set(x+1,17,z,'minecraft:%s_bed[facing=east,occupied=false,part=head]'%col)
        # generator pad sits flush with the deck, items rest on y=17
        gz=z+size-5
        b.disk(x,16,gz,2,'minecraft:gold_block')
        # base arch
        for dx in [-size+2,size-2]:
            b.tower(x+dx,17,z-2,accent,6)
        b.fill(x-size+2,23,z-2,x+size-2,23,z-2,accent)
        # bridge towards the middle
        bx=round(c+(x-c)*.55); bz=round(c+(z-c)*.55)
        b.line(x,z,bx,bz,14,2,'minecraft:stone_bricks')
        b.line(bx,bz,c,c,14,1,'minecraft:polished_andesite')
        for t in range(0,8):
            px=round(x+(c-x)*t/8); pz=round(z+(c-z)*t/8)
            b.set(px,16,pz,accent)
        yaw=round(math.degrees(math.atan2(-(c-x),(c-z))),1)
        meta_teams.append({'name':col.upper(),'spawn':[x+0.5,17,z-2.5,yaw,0],'bed':[x,17,z],
                           'gen':[x+0.5,17.2,gz+0.5],'shop':[x+4.5,17,z+0.5,yaw,0]})
    # mid ring and four diamond satellites
    b.disk(c,17,c,22,'minecraft:stone_bricks')
    diamonds=[]
    for dx,dz in [(0,-27),(27,0),(0,27),(-27,0)]:
        b.disk(c+dx,16,c+dz,7,'minecraft:emerald_block'); b.disk(c+dx,17,c+dz,4,'minecraft:lime_concrete')
        b.line(c+dx,c+dz,c,c,15,1,'minecraft:quartz_bricks')
        diamonds.append([c+dx+0.5,18.2,c+dz+0.5])
    for i in range(teams):
        a=2*math.pi*i/teams
        x=round(c+math.cos(a)*rad*.68); z=round(c+math.sin(a)*rad*.68)
        for dx,dz in [(0,-size),(size,0),(0,size),(-size,0)]: b.set(x+dx,16,z+dz,LIGHT)
    # waiting deck high above the map (players wait here until the game starts)
    b.disk(c,48,c,7,'minecraft:smooth_quartz')
    for dx,dz in [(6,0),(-6,0),(0,6),(0,-6)]: b.set(c+dx,49,c+dz,LIGHT)
    save_meta(name,{'type':'bedwars','size':[n,54,n],'teams':meta_teams,'diamond':diamonds,
                    'emerald':[[c+2.5,22.2,c+0.5],[c-1.5,22.2,c+0.5]],'waiting':[c+0.5,49,c+0.5,0,0],
                    'void_y':5,'max_build_y':40})
    b.save(name)

def parkour():
    """Fair, jumpable course: gaps of 2-4 air blocks, at most +1 rise (never with a 4-gap), a checkpoint pad
    every 9 platforms, gold finish. Deterministic, so every build is identical."""
    import random
    rnd=random.Random(7)
    W,H,L=240,60,61
    b=Build(W,H,L)
    colors=['lime','yellow','orange','red','magenta','purple','blue','cyan']
    sx,sy,sz=10,10,30
    b.disk(sx,sy,sz,6,'minecraft:stone_bricks'); b.disk(sx,sy,sz,3,'minecraft:lime_concrete')
    px,py,pz=sx+7,sy,sz-1          # first platform starts 1 air block past the hub edge
    cps=[]; ys=[sy]
    n=36
    for i in range(1,n+1):
        last = i==n
        cp = (i%9==0) and not last
        size = 5 if last else 3 if cp else rnd.choice([1,2,2,3])
        blk = 'minecraft:gold_block' if last else 'minecraft:diamond_block' if cp else 'minecraft:%s_concrete'%colors[(i//9)%len(colors)]
        for dx in range(size):
            for dz in range(size):
                b.set(px+dx,py,pz+dz,blk)
        cx=px+size/2.0; cz=pz+size/2.0
        if cp: cps.append([round(cx,1),py+1,round(cz,1)])
        ys.append(py)
        if last:
            finish=[round(cx,1),py+1,round(cz,1)]
            b.tower(px,py+1,pz,'minecraft:sea_lantern',6); b.tower(px+4,py+1,pz+4,'minecraft:sea_lantern',6)
            break
        gap=rnd.choice([2,2,3,3,4])
        dy=rnd.choice([-1,0,0,1])
        if gap==4 and dy>0: dy=0
        dz=rnd.choice([-2,-1,0,0,1,2])
        if gap==4: dz=0
        elif gap==3: dz=max(-1,min(1,dz))
        if not 6<=py+dy<=40: dy=0
        nz=pz+dz
        if not 8<=nz<=50: dz=0
        px=px+size+gap-1+1-1+1 if False else px+size+gap
        py+=dy; pz+=dz
    meta={'type':'parkour','size':[W,H,L],'start':[sx+0.5,sy+1,sz+0.5,-90,0],'checkpoints':cps,'finish':finish,
          'void_y':min(ys)-4}
    save_meta('skyline_circuit',meta)
    b.save('skyline_circuit')

def spleef():
    b=Build(101,32,101); c=50
    b.disk(c,12,c,43,'minecraft:packed_ice'); b.disk(c,13,c,40,'minecraft:snow_block')
    # concentric rings, radial markings and perimeter wall
    for r,blk in [(38,'minecraft:blue_ice'),(30,'minecraft:snow_block'),(22,'minecraft:packed_ice'),(14,'minecraft:snow_block')]:
        for x in range(c-r,c+r+1):
            for z in range(c-r,c+r+1):
                d=x*x+z*z
                if (r-1)**2 <= d <= (r+1)**2: b.set(x,14,z,blk)
    for x,z in [(50,7),(50,93),(7,50),(93,50)]:
        b.tower(x,14,z,'minecraft:sea_lantern',4)
    b.disk(c,10,c,5,'minecraft:blue_ice')
    b.disk(c,26,c,6,'minecraft:smooth_quartz')
    spawns=[[round(c+math.cos(math.radians(a))*30)+0.5,16,round(c+math.sin(math.radians(a))*30)+0.5,0,0] for a in range(0,360,45)]
    save_meta('frostbite',{'type':'spleef','size':[101,32,101],'spawns':spawns,'waiting':[c+0.5,27,c+0.5,0,0],
                           'void_y':8,'floor_blocks':['SNOW_BLOCK','PACKED_ICE','BLUE_ICE']})
    b.save('frostbite')

def tntrun():
    b=Build(101,50,101); c=50
    # four concentric circular decks with open gaps between tiers
    for y,r,top in [(12,42,'minecraft:sand'),(22,34,'minecraft:red_sand'),(32,26,'minecraft:sand'),(42,18,'minecraft:red_sand')]:
        b.disk(c,y,c,r,'minecraft:tnt'); b.disk(c,y+1,c,r-2,top)
        # alternating radial stripes
        for ang in range(0,360,45):
            import math
            x=round(c+math.cos(math.radians(ang))*r*.72); z=round(c+math.sin(math.radians(ang))*r*.72)
            b.disk(x,y+1,z,2,'minecraft:orange_concrete')
        # support columns, visually decorative and structural
        for dx,dz in [(r-3,0),(-(r-3),0),(0,r-3),(0,-(r-3))]: b.tower(c+dx,3,c+dz,'minecraft:chain',y-3)
    b.disk(c,8,c,7,'minecraft:sea_lantern')
    b.disk(c,47,c,6,'minecraft:smooth_quartz')
    spawns=[[round(c+math.cos(math.radians(a))*10)+0.5,44.1,round(c+math.sin(math.radians(a))*10)+0.5,0,0] for a in range(0,360,45)]
    save_meta('fusefall',{'type':'tntrun','size':[101,50,101],'spawns':spawns,'waiting':[c+0.5,48,c+0.5,0,0],
                          'void_y':8,'floor_blocks':['SAND','RED_SAND']})
    b.save('fusefall')

if __name__=='__main__':
    duel()
    bedwars('astral_divide_solo',8,80,9,'minecraft:white_concrete','cyan')
    bedwars('orbit_8_doubles',8,90,11,'minecraft:blue_concrete','cyan')
    bedwars('event_horizon_quads',4,80,15,'minecraft:purple_concrete','purple')
    parkour(); spleef(); tntrun()
