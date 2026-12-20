#!/usr/bin/env python3
"""Generate eight original FFA arena schematics for NEXUS (Sponge v2)."""
from pathlib import Path
import math, sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_schematics import Build
from generate_ffa_metadata import main as generate_ffa_metadata
OUT=Path(__file__).resolve().parents[1]/'schematics'
C=60

def ring(b,cx,cy,cz,r,blk,th=1):
    for x in range(cx-r,cx+r+1):
      for z in range(cz-r,cz+r+1):
        d=(x-cx)**2+(z-cz)**2
        if (r-th)**2 <= d <= r*r: b.set(x,cy,z,blk)
def path(b,a,d,y,w,blk): b.line(a[0],a[1],d[0],d[1],y,w,blk)
def pillars(b,pts,y,h,blk):
    for x,z in pts: b.tower(x,y,z,blk,h)
def base(name, floor, trim, radius=48):
    b=Build(121,52,121); b.disk(C,8,C,radius,'minecraft:deepslate'); b.disk(C,9,C,radius-2,floor); ring(b,C,9,C,radius-2,trim,2)
    # safe perimeter wall with regular light columns
    for x in range(12,109,8):
      b.tower(x,10,12,trim,5); b.tower(x,10,108,trim,5)
    for z in range(20,101,8):
      b.tower(12,10,z,trim,5); b.tower(108,10,z,trim,5)
    return b

def colosseum():
 b=base('colosseum','minecraft:smooth_sandstone','minecraft:cut_sandstone')
 b.disk(C,10,C,25,'minecraft:sandstone'); ring(b,C,10,C,27,'minecraft:gold_block',2)
 for r,h in [(34,7),(40,10)]:
  ring(b,C,10,C,r,'minecraft:quartz_bricks',2)
  for a in range(0,360,15):
   x=round(C+math.cos(math.radians(a))*r); z=round(C+math.sin(math.radians(a))*r); b.tower(x,11,z,'minecraft:sandstone',h)
 for a in range(0,360,45):
  x=round(C+math.cos(math.radians(a))*18); z=round(C+math.sin(math.radians(a))*18)
  b.disk(x,10,z,5,'minecraft:chiseled_sandstone'); b.tower(x,11,z,'minecraft:cut_sandstone',4)
 b.disk(C,10,C,7,'minecraft:red_sand'); b.tower(C,11,C,'minecraft:gold_block',5)
 b.save('ffa_colosseum')

def ashen():
 b=base('ashen','minecraft:polished_blackstone_bricks','minecraft:cracked_deepslate_bricks')
 # ruined keep and broken walls
 b.fill(48,10,48,72,13,72,'minecraft:stone_bricks'); b.fill(51,14,51,69,14,69,'minecraft:cracked_stone_bricks')
 for x,z,h in [(48,48,17),(72,48,12),(48,72,14),(72,72,19),(60,46,10),(46,60,8),(74,60,11),(60,74,9)]: b.tower(x,10,z,'minecraft: deepslate_bricks'.replace(' ',''),h)
 for x,z in [(30,30),(90,30),(30,90),(90,90),(60,25),(25,60),(95,60),(60,95)]:
  b.fill(x-5,10,z-2,x+5,12,z+2,'minecraft:stone_bricks'); b.fill(x-2,13,z-2,x+2,15,z+2,'minecraft:air')
 for x,z in [(36,60),(84,60),(60,36),(60,84)]: b.disk(x,10,z,7,'minecraft:polished_blackstone'); b.tower(x,11,z,'minecraft:lantern',3)
 b.save('ffa_ashen_kingdom')

def voidlands():
 b=Build(121,58,121); b.disk(C,7,C,42,'minecraft:obsidian'); b.disk(C,8,C,36,'minecraft:crying_obsidian'); b.disk(C,9,C,27,'minecraft:purpur_block')
 # floating satellite islands and bridges
 for a in range(0,360,60):
  x=round(C+math.cos(math.radians(a))*39); z=round(C+math.sin(math.radians(a))*39)
  b.disk(x,12,z,12,'minecraft:end_stone'); b.disk(x,13,z,9,'minecraft:purpur_block'); b.tower(x,14,z,'minecraft:purpur_pillar',8)
  path(b,(x,z),(C,C),11,1,'minecraft:purpur_block')
 for r in [18,25,33]:
  for a in range(0,360,8):
   x=round(C+math.cos(math.radians(a))*r); z=round(C+math.sin(math.radians(a))*r)
   if a%24==0: b.tower(x,10,z,'minecraft:end_rod',3)
 b.disk(C,10,C,10,'minecraft:amethyst_block'); b.tower(C,11,C,'minecraft:beacon',7)
 b.save('ffa_voidlands')

def neon():
 b=base('neon','minecraft:gray_concrete','minecraft:cyan_concrete')
 # cyberpunk streets, raised crosswalks and towers
 for x in [30,60,90]:
  b.fill(x-4,10,17,x+4,10,103,'minecraft:black_concrete'); b.fill(17,10,x-4,103,10,x+4,'minecraft:black_concrete')
  for z in range(20,103,8): b.fill(x-1,11,z,x+1,11,z+2,'minecraft:cyan_concrete')
 for x,z,h in [(28,28,22),(92,28,16),(28,92,18),(92,92,25),(60,24,13),(24,60,17),(96,60,20),(60,96,14)]:
  b.fill(x-5,10,z-5,x+5,10+h,z+5,'minecraft:light_gray_concrete'); b.fill(x-3,11,z-3,x+3,10+h,z+3,'minecraft:cyan_stained_glass')
  b.fill(x-6,10+h,z-6,x+6,10+h,z+6,'minecraft:magenta_concrete')
 b.disk(C,10,C,9,'minecraft:purple_concrete'); b.tower(C,11,C,'minecraft:sea_lantern',10)
 b.save('ffa_neon_district')

def desert():
 b=base('desert','minecraft:sand','minecraft:orange_terracotta')
 # fortress courtyard, dunes, oasis and watchtowers
 for x,z in [(30,30),(90,30),(30,90),(90,90)]:
  b.fill(x-7,10,z-7,x+7,14,z+7,'minecraft:sandstone'); b.fill(x-5,15,z-5,x+5,15,z+5,'minecraft:cut_sandstone')
  pillars(b,[(x-6,z-6),(x+6,z-6),(x-6,z+6),(x+6,z+6)],16,9,'minecraft:sandstone_wall')
 for x,z in [(60,25),(25,60),(95,60),(60,95)]:
  b.disk(x,10,z,10,'minecraft:sandstone'); b.disk(x,11,z,7,'minecraft:water'); b.disk(x,12,z,4,'minecraft:oak_leaves')
 for a in range(0,360,45):
  x=round(C+math.cos(math.radians(a))*34); z=round(C+math.sin(math.radians(a))*34); b.disk(x,10,z,8,'minecraft:red_sand'); b.disk(x,11,z,6,'minecraft:sand')
 b.save('ffa_desert_outpost')

def frostfall():
 b=base('frost','minecraft:packed_ice','minecraft:blue_ice')
 b.disk(C,10,C,20,'minecraft:snow_block')
 for a in range(0,360,45):
  x=round(C+math.cos(math.radians(a))*34); z=round(C+math.sin(math.radians(a))*34)
  b.disk(x,10,z,10,'minecraft:blue_ice'); b.disk(x,11,z,7,'minecraft:packed_ice')
  b.tower(x,12,z,'minecraft:ice',12); b.tower(x+3,12,z+3,'minecraft:packed_ice',8)
 for x,z in [(38,38),(82,38),(38,82),(82,82)]:
  b.fill(x-4,10,z-4,x+4,18,z+4,'minecraft:packed_ice'); b.fill(x-2,19,z-2,x+2,19,z+2,'minecraft:snow_block')
 b.save('ffa_frostfall')

def netherforge():
 b=base('nether','minecraft:polished_blackstone','minecraft:nether_bricks')
 # lava moat accents, basalt pillars, fortress bridges
 for r in [18,34]: ring(b,C,10,C,r,'minecraft:magma_block',3)
 for a in range(0,360,45):
  x=round(C+math.cos(math.radians(a))*35); z=round(C+math.sin(math.radians(a))*35)
  b.tower(x,10,z,'minecraft:basalt',16); b.tower(x,26,z,'minecraft:nether_bricks',4)
  path(b,(x,z),(C,C),11,2,'minecraft:nether_bricks')
 for x,z in [(40,40),(80,40),(40,80),(80,80)]:
  b.fill(x-6,10,z-6,x+6,12,z+6,'minecraft:blackstone'); b.tower(x,13,z,'minecraft:chain',8)
 b.disk(C,10,C,10,'minecraft:polished_blackstone_bricks'); b.tower(C,11,C,'minecraft:lodestone',7)
 b.save('ffa_netherforge')

def sakura():
 b=base('sakura','minecraft:moss_block','minecraft:pink_concrete')
 # garden paths and pagodas
 for a in range(0,360,90):
  x=round(C+math.cos(math.radians(a))*25); z=round(C+math.sin(math.radians(a))*25); path(b,(C,C),(x,z),10,2,'minecraft:stone_bricks')
 for x,z in [(32,32),(88,32),(32,88),(88,88),(60,25),(25,60),(95,60),(60,95)]:
  b.disk(x,10,z,7,'minecraft:grass_block'); b.tower(x,11,z,'minecraft:cherry_log',7)
  b.disk(x,18,z,8,'minecraft:cherry_leaves'); b.disk(x,19,z,5,'minecraft:pink_petals')
 for x,z in [(42,60),(78,60),(60,42),(60,78)]:
  b.fill(x-5,10,z-5,x+5,12,z+5,'minecraft:cherry_planks'); b.fill(x-3,13,z-3,x+3,13,z+3,'minecraft:dark_oak_planks')
  b.tower(x,14,z,'minecraft:dark_oak_fence',5)
 b.disk(C,10,C,9,'minecraft:water'); b.disk(C,11,C,5,'minecraft:stone_bricks'); b.tower(C,12,C,'minecraft:lantern',3)
 b.save('ffa_sakura_garden')

if __name__=='__main__':
 for fn in [colosseum,ashen,voidlands,neon,desert,frostfall,netherforge,sakura]: fn()
 generate_ffa_metadata()
