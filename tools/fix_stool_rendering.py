"""Export the original stool body with the correct item-model origin and UVs."""
from pathlib import Path
import math,json,yaml
from ce_yaml import load
from fix_device_rendering import raw_item_matrix

ROOT=Path(__file__).resolve().parents[1]
COLORS='white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
SPECS={'bone_0':(0,18,12,3,11),'bone_1':(0,0,12,6,3),
       'cube_r1_0':(46,11,2,4,7),'cube_r1_1':(46,0,2,4,7)}

def centered_matrices():
    c,s=math.cos(.3927),math.sin(.3927)
    arm_y=1-(24-16.6+1.5*c)/16
    arm_z=(.3+1.5*s)/16
    return {'bone_0':[-1,0,0,0,0,-1,0,.34375,0,0,1,.03125,0,0,0,1],
            'bone_1':[-1,0,0,0,0,-1,0,.625,0,0,1,.28125,0,0,0,1],
            'cube_r1_0':[-1,0,0,-.375,0,-c,s,arm_y,0,s,c,arm_z,0,0,0,1],
            'cube_r1_1':[-1,0,0,.375,0,-c,s,arm_y,0,s,c,arm_z,0,0,0,1]}

def uv_faces(spec):
    u,v,x,y,z=spec
    return {name:[a/4,b/2,c/4,d/2] for name,(a,b,c,d) in {
        'west':(u+z,v+z+y,u,v+z),'north':(u+z+x,v+z+y,u+z,v+z),
        'east':(u+z+x+z,v+z+y,u+z+x,v+z),'south':(u+2*z+2*x,v+z+y,u+2*z+x,v+z),
        'down':(u+z,v,u+z+x,v+z),'up':(u+z+x,v+z,u+2*x+z,v),
    }.items()}

def fix():
    path=ROOT/'catalog/tavern/features/interior/display.stool_bodies.yml'
    data=load(path.read_text(encoding='utf8'));matrices=centered_matrices()
    for color in COLORS:
        data['items'][f'show:kaleidoscope_tavern/bar_stool/{color}/body']['model']['models']=[
            {'type':'model','model':f'kaleidoscope_tavern:item/ported/bar_stool/{color}/{name}',
             'transformation':raw_item_matrix(matrix)} for name,matrix in matrices.items()]
    path.write_text(yaml.safe_dump(data,sort_keys=False,allow_unicode=True,width=120),encoding='utf8')
    base=ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models/item/ported/bar_stool'
    for name,spec in SPECS.items():
        path=base/(name+'.json');data=json.loads(path.read_text(encoding='utf8'))
        for face,uv in uv_faces(spec).items():data['elements'][0]['faces'][face]['uv']=uv
        path.write_text(json.dumps(data,indent=2)+'\n',encoding='utf8')

if __name__=='__main__':fix()
