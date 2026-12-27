"""Repair client model coordinates and opaque invisible appliance carriers."""
from pathlib import Path
import math
import json
import yaml
from ce_yaml import load

ROOT=Path(__file__).resolve().parents[1]
# Original BarrelModel body cuboids, before normalization, in ModelPart coordinates.
BODY=[(6,7,-10,4,8,4),(-26,7,-10,4,8,4),(-22,7,-8,28,4,2),
      (-22,7,22,28,4,2),(6,7,22,4,8,4),(-26,7,22,4,8,4),
      (-28,-33,-15,40,40,48),(-16,-33,1,16,21,0),(0,-33,1,0,24,16),
      (-16,-33,1,0,21,16),(-16,-12,1,16,0,16),(-16,-33,17,16,21,0)]

def raw_item_matrix(centered):
    # Minecraft applies ItemTransform's -0.5 translation BEFORE this matrix.
    # To transform centered geometry, emit T(+.5) * M * T(-.5).
    result=list(centered)
    for row in range(3):result[row*4+3]+=.5-sum(centered[row*4+j]*.5 for j in range(3))
    return result

def centered_body(cube):
    x,y,z,w,h,d=cube;s=max(1,w/16,h/16,d/16)
    return [-s,0,0,-(x+w/2+8)/16,0,-s,0,1-(y+h/2+9)/16,0,0,s,(z+d/2-9)/16,0,0,0,1]

def barrel_models(opened):
    c,s=math.cos(math.radians(75)),math.sin(math.radians(75))
    lid=([-1,0,0,0,0,-c,s,2.5-c*.0625+s*.5,0,s,c,-.5+s*.0625+c*.5,0,0,0,1]
         if opened else [-1,0,0,0,0,-1,0,2.4375,0,0,1,0,0,0,0,1])
    # ModelPart's zero-thickness inner planes rely on entityCutoutNoCull.
    # Item models cull their back faces: replace those five planes with one
    # positive-thickness shell whose inward faces have opaque wood UVs.
    models=[('close_0',lid),*((f'body_{i}',centered_body(cube)) for i,cube in enumerate(BODY[:7]))]
    parts=[{'type':'model','model':'kaleidoscope_tavern:item/ported/barrel/'+name,
             'transformation':raw_item_matrix(matrix)} for name,matrix in models]
    parts.append({'type':'model','model':'kaleidoscope_tavern:item/ported/barrel/interior',
                  'transformation':[1,0,0,0,0,1,0,2,0,0,1,0,0,0,0,1]})
    return parts

def barrel_interior():
    # Local item coordinates; the model's single +2 Y transform places the
    # floor at the original 27/16 world height and the rim at 3 blocks.
    thin=.25
    boxes=[([0,-5,0],[16,-5+thin,16]),
           ([0,-5,0],[thin,16,16]),([16-thin,-5,0],[16,16,16]),
           ([0,-5,0],[16,16,thin]),([0,-5,16-thin],[16,16,16])]
    wall=[0,160/16,16/16,181/16]
    # The source floor patch is solid black. Use the opaque plank patch so an
    # empty barrel reads as a wooden floor, rather than another apparent hole.
    floor=[0,160/16,16/16,176/16]
    return {'ambientocclusion':False,'textures':{'skin':'kaleidoscope_tavern:entity/brew/barrel',
            'particle':'kaleidoscope_tavern:entity/brew/barrel'},'elements':[
        {'from':a,'to':b,'shade':False,'faces':{
            face:{'texture':'#skin','uv':floor if face in ('up','down') else wall}
            for face in ('up','down','north','south','west','east')}} for a,b in boxes]}

def transparent_settings(block):
    block['settings'].update(can_occlude=False,is_suffocating=False,is_view_blocking=False,
                             is_redstone_conductor=False,light_block=0)

def fix():
    interior=ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models/item/ported/barrel/interior.json'
    interior.write_text(json.dumps(barrel_interior(),indent=2)+'\n',encoding='utf8')
    path=ROOT/'catalog/tavern/features/index/item.items.yml'
    text=path.read_text(encoding='utf8');start=text.index('  show:kaleidoscope_tavern/barrel_closed:')
    end=text.index('  show:kaleidoscope_tavern/pressing_tub/flat:',start)
    data=load('items:\n'+text[start:end])
    for pose in ('open','closed'):
        data['items']['show:kaleidoscope_tavern/barrel_'+pose]['model']['models']=barrel_models(pose=='open')
    replacement=yaml.safe_dump(data,sort_keys=False,allow_unicode=True,width=120).split('items:\n',1)[1]
    path.write_text(text[:start]+replacement+text[end:],encoding='utf8')
    path=ROOT/'catalog/tavern/features/cellar/appliance.workstations.yml'
    data=load(path.read_text(encoding='utf8'))
    for name in ('barrel','barrel_part','pressing_tub'):
        block=data['blocks']['kaleidoscope_tavern:'+name];transparent_settings(block)
        if name=='barrel':
            # ModelPart's Z flip is already baked into the item matrices. CE's
            # display yaw adds its own 180 degrees; cancel that extra rotation.
            for facing,yaw in [('north',180),('east',270),('south',0),('west',90)]:
                for pose in ('false','true'):
                    block['states']['appearances'][facing+'_'+pose]['entity_renderer']['yaw']=yaw
        if name=='pressing_tub':
            for appearance in block['states']['appearances'].values():
                if 'waterlogged=true' in appearance.get('state',''):
                    appearance['state']='minecraft:light[level=0,waterlogged=true]'
    path.write_text(yaml.safe_dump(data,sort_keys=False,allow_unicode=True,width=120),encoding='utf8')
    for name in ('big_vat','oil_press'):
        path=ROOT/f'catalog/grilling/features/pantry/appliance.{name}.yml'
        data=load(path.read_text(encoding='utf8'));block=data['blocks']['kaleidoscope_grilling:'+name]
        transparent_settings(block)
        appearances=[block['state']] if 'state' in block else block['states']['appearances'].values()
        for appearance in appearances:
            appearance['state']='minecraft:barrier';appearance.pop('model',None)
        # The slab is no longer reserved, so leave vanilla slab rendering intact.
        data.pop('block_state_mappings',None)
        path.write_text(yaml.safe_dump(data,sort_keys=False,allow_unicode=True,width=120),encoding='utf8')

if __name__=='__main__':fix()
