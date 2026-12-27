"""Manual source-pack conversion. Existing blocks stay defined for safe in-world migration."""
from pathlib import Path
import copy
import yaml
from ce_yaml import load

ROOT=Path(__file__).resolve().parents[1]
COLORS='white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
CONNECTIONS=['single','left','right','middle','left_corner','right_corner']


def collider(x,y,z,scale,peek=0,direction='up'):
    return {'type':'shulker','position':f'{x},{y},{z}','scale':scale,'peek':peek,'direction':direction,
            'interactive':False,'interaction_entity':False,'can_use_item_on':True,'blocks_building':True,'invisible':True}


def interaction(width,height):
    return {'type':'interaction','position':'0,0,0','width':width,'height':height,'interactive':True,'blocks_building':True}


def furniture(item,variants,behaviors,rotation='four'):
    return {'type':'furniture_item','rules':{'ground':{'rotation':rotation,'alignment':'center'}},
            'furniture':{'settings':{'item':item,'hit_times':3},'variants':variants,'behaviors':behaviors,
                         'loot':{'pools':[{'rolls':1,'entries':[{'type':'furniture_item'}]}]}}}


def convert():
    path=ROOT/'catalog/tavern/features/interior/furniture.decorations.yml'
    data=load(path.read_text(encoding='utf8'))
    # Retire the old menu-preview furniture definitions. A top-level definition
    # wins over the item's inline furniture and would silently hide its behavior.
    previews=data.get('furniture',{})
    for key in list(previews):
        if key.endswith(('_incense','_sofa','_bar_stool')):previews.pop(key)
    # Keep old definitions in a separate file until every saved chunk has been migrated.
    legacy=data.setdefault('blocks',{})
    retired={key:legacy.pop(key) for key in list(legacy) if key.endswith(('_incense','_sofa','_bar_stool'))}
    legacy_path=path.parent/'legacy_decorations.yml'
    previous=load(legacy_path.read_text(encoding='utf8'))['blocks'] if legacy_path.exists() else {}
    previous.update(retired)
    legacy_path.write_text(yaml.safe_dump({'blocks':previous},allow_unicode=True,sort_keys=False,width=120),encoding='utf8')
    for key,block in previous.items():
        if not key.endswith('_incense'):continue
        name=key.split(':')[1]
        cfg={k:copy.deepcopy(v) for k,v in block['behavior'].items() if k!='type'}
        cfg['type']='kaleidoscope_tavern:incense'
        variants={}
        for variant,suffix in [('ground','closed'),('open','open')]:
            variants[variant]={'elements':[{'item':f'show:kaleidoscope_tavern/incense/{name}/{suffix}','display_transform':'NONE','translation':'0,0.5,0'}],
                               'hitboxes':[interaction(.7,.7),collider(0,0,0,.5)]}
        data['items'][key]['behavior']=furniture(key,variants,[cfg])
    for color in COLORS:
        key=f'kaleidoscope_tavern:{color}_bar_stool'
        base=collider(0,0,0,.375)
        # Closed shulker cubes under the seat supply hard collision without touching block culling.
        variants={'ground':{'elements':[{'item':f'show:kaleidoscope_tavern/stool_base/{color}','translation':'0,0.5,0','display_transform':'NONE'}],
                            'hitboxes':[interaction(.85,1.35),base,collider(0,.375,0,.25),collider(0,.625,0,.3125)]}}
        data['items'][key]['behavior']=furniture(key,variants,[{'type':'kaleidoscope_tavern:seat_furniture','sofa':False,
            'seat':{'position':'0,0.3125,0','yaw':180,'limit_player_rotation':False}}])
        key=f'kaleidoscope_tavern:{color}_sofa'
        variants={}
        for connection in CONNECTIONS:
            boxes=[interaction(1,1.125)]
            # Closed half-block cubes keep the seat within its cell at every yaw.
            for x in [-.25,.25]:
                for z in [-.25,.25]:boxes.append(collider(x,0,z,.5))
            # CE hitbox Z is reversed relative to model Z.
            for x in [-11/32,-11/96,11/96,11/32]:
                boxes.append(collider(x,.5,-11/32,5/16,100))
            if connection in ('left_corner','right_corner'):
                x=11/32 if connection=='left_corner' else -11/32
                for z in [-11/96,11/96,11/32]:boxes.append(collider(x,.5,z,5/16,100))
            variants[connection]={'elements':[{'item':f'show:kaleidoscope_tavern/sofa/{color}/{connection}','translation':'0,0.5,0','display_transform':'NONE'}],'hitboxes':boxes}
        # The placement variant is the single sofa; names are reused for persisted connections.
        variants['ground']=copy.deepcopy(variants['single'])
        data['items'][key]['behavior']=furniture(key,variants,[{'type':'kaleidoscope_tavern:seat_furniture','sofa':True,
            'seat':{'position':'0,-0.05,0','yaw':180,'limit_player_rotation':False}}])
    for key,item in data['items'].items():
        if not key.endswith('_sandwich_board'):continue
        item['behavior']['type']='furniture_item'
        for variant in item['behavior']['furniture']['variants'].values():
            if not any(box['type']=='shulker' for box in variant['hitboxes']):
                variant['hitboxes'] += [collider(0,0,0,.5,100),collider(0,1,0,.375)]
    path.write_text(yaml.safe_dump(data,allow_unicode=True,sort_keys=False,width=120),encoding='utf8')
    helper={'items':{f'show:kaleidoscope_tavern/stool_base/{color}':{'material':'minecraft:paper','model':f'kaleidoscope_tavern:block/deco/bar_stool/{color}'} for color in COLORS}}
    (path.parent.parent/'display/seat_furniture_models.yml').write_text(yaml.safe_dump(helper,allow_unicode=True,sort_keys=False),encoding='utf8')


if __name__=='__main__':convert()
