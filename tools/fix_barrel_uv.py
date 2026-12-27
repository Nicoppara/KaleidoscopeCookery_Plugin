"""Convert the original entity-cube UVs to Java block-model face coordinates.

Source: KaleidoscopeMods/KaleidoscopeTavern, BarrelModel.createBodyLayer().
Entity cubes use Y-down coordinates. These ported cubes keep that geometry and
apply the Y flip in their item transformation, so each side face needs reversed
V as well as U. Up/down UVs already have the correct entity vertex orientation.
"""
from pathlib import Path
import json

ROOT=Path(__file__).resolve().parents[1]
MODELS=ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models/item/ported/barrel'
# texture offset X/Y and the original cube dimensions (before normalization).
SPECS={
    'body_0':(28,136,4,8,4), 'body_1':(28,136,4,8,4),
    'body_2':(174,118,28,4,2), 'body_3':(174,118,28,4,2),
    'body_4':(28,136,4,8,4), 'body_5':(28,136,4,8,4),
    'body_6':(0,0,40,40,48), 'body_7':(0,160,16,21,0),
    'body_8':(0,144,0,24,16), 'body_9':(0,144,0,21,16),
    'body_10':(32,160,16,0,16), 'body_11':(0,160,16,21,0),
    'close_0':(102,113,16,2,16), 'open_r1_0':(106,114,0,2,20),
    'open_r2_0':(102,113,16,2,16),
}

def faces(spec,mirrored=False):
    u,v,x,y,z=spec
    result={name:[n/16 for n in coords] for name,coords in {
        'west':(u+z,v+z+y,u,v+z),
        'north':(u+z+x,v+z+y,u+z,v+z),
        'east':(u+z+x+z,v+z+y,u+z+x,v+z),
        'south':(u+z+x+z+x,v+z+y,u+z+x+z,v+z),
        'down':(u+z,v,u+z+x,v+z),
        'up':(u+z+x,v+z,u+z+x+x,v),
    }.items()}
    if mirrored:
        # Original open_r1 is a mirrored zero-width plane. Its two visible
        # faces exchange normals, retaining the UV at each geometric corner.
        result['west'],result['east']=result['east'],result['west']
        for name in ('west','east'):
            a,b,c,d=result[name];result[name]=[c,b,a,d]
    return result

def fix():
    changed=0
    for name,spec in SPECS.items():
        path=MODELS/(name+'.json');data=json.loads(path.read_text(encoding='utf8'))
        assert len(data['elements'])==1,name
        for face,uv in faces(spec,name=='open_r1_0').items():data['elements'][0]['faces'][face]['uv']=uv
        encoded=json.dumps(data,indent=2,ensure_ascii=False)+'\n'
        if path.read_text(encoding='utf8')!=encoded:
            path.write_text(encoded,encoding='utf8');changed+=1
    print(f'Updated {changed} barrel model files; geometry and texture atlas unchanged.')

if __name__=='__main__':fix()
