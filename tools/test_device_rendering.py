from pathlib import Path
import unittest
from ce_yaml import load
from fix_device_rendering import BODY
import json,itertools,math

ROOT=Path(__file__).resolve().parents[1]

def barrel_fixtures():
    items=load((ROOT/'catalog/tavern/features/index/item.items.yml').read_text(encoding='utf8'))['items']
    fixtures=[]
    for opened in (False,True):
        pose='open' if opened else 'closed'
        parts=items['show:kaleidoscope_tavern/barrel_'+pose]['model']['models']
        for index,(part,cube) in enumerate(zip(parts,[(-16,-33,1,16,2,16),*BODY[:7]])):
            model=json.loads((ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models'/ (part['model'].split(':')[1]+'.json')).read_text(encoding='utf8'))
            element=model['elements'][0]
            for corner in itertools.product((0,1),repeat=3):
                point=[(element['to'][i] if corner[i] else element['from'][i])/16 for i in range(3)]
                x,y,z=[cube[i]+corner[i]*cube[i+3] for i in range(3)]
                expected=[-(x+8)/16,1-(y+9)/16,(z-9)/16]
                if opened and index==0:
                    c,s=math.cos(math.radians(75)),math.sin(math.radians(75));dy,dz=expected[1]-2.5,expected[2]+.5
                    expected[1]=2.5+c*dy+s*dz;expected[2]=-.5-s*dy+c*dz
                for yaw in (0,90,180,270):
                    angle=math.radians(180-yaw);c,s=math.cos(angle),math.sin(angle)
                    world=[c*expected[0]+s*expected[2]+.5,expected[1]+.5,-s*expected[0]+c*expected[2]+.5]
                    fixtures.append({'name':pose+'/'+part['model'],'matrix':part['transformation'],'vertex':point,'yaw':yaw,'expected':world})
    return fixtures

def stool_fixtures():
    data=load((ROOT/'catalog/tavern/features/interior/display.stool_bodies.yml').read_text(encoding='utf8'))['items']
    fixtures=[]
    source=[(-6,-15,-5,12,3,11),(-6,-21,3,12,6,3),(-1,-.5,-3.5,2,4,7),(-13,-.5,-3.5,2,4,7)]
    for key,item in data.items():
        for i,part in enumerate(item['model']['models']):
            # Colored files inherit the four common geometry templates.
            base=ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models/item/ported/bar_stool'
            model=json.loads((base/(part['model'].split('/')[-1]+'.json')).read_text(encoding='utf8'))
            element=model['elements'][0];cube=source[i]
            for corner in itertools.product((0,1),repeat=3):
                point=[(element['to'][j] if corner[j] else element['from'][j])/16 for j in range(3)]
                x,y,z=[cube[j]+corner[j]*cube[j+3] for j in range(3)]
                if i>=2:
                    c,s=math.cos(.3927),math.sin(.3927);y,z=c*y-s*z,s*y+c*z
                    x+=6;y-=16.6;z+=.3
                expected=[-x/16,1-(y+24)/16,z/16]
                for yaw in range(0,360,45):
                    c,s=math.cos(math.radians(180-yaw)),math.sin(math.radians(180-yaw))
                    world=[c*expected[0]+s*expected[2]+.5,expected[1]+.5,-s*expected[0]+c*expected[2]+.5]
                    fixtures.append({'name':key+'/'+part['model'],'matrix':part['transformation'],'vertex':point,'yaw':yaw,'expected':world})
    return fixtures

class DeviceRenderingTest(unittest.TestCase):
    def test_barrel_facing_matches_upstream_renderer(self):
        data=load((ROOT/'catalog/tavern/features/cellar/appliance.workstations.yml').read_text(encoding='utf8'))
        appearances=data['blocks']['kaleidoscope_tavern:barrel']['states']['appearances']
        items=load((ROOT/'catalog/tavern/features/index/item.items.yml').read_text(encoding='utf8'))['items']
        # Independent oracle: BarrelBlockEntityRender rotates ZN 180, then YN
        # (180 - Direction.get2DDataValue()*90), after translating to (.5,1.5,.5).
        for facing,index in [('north',2),('east',3),('south',0),('west',1)]:
            angle=math.radians(180-index*90);c,s=math.cos(angle),math.sin(angle)
            for pose in ('false','true'):
                renderer=appearances[facing+'_'+pose]['entity_renderer']
                yaw=math.radians(180-renderer['yaw']);cy,sy=math.cos(yaw),math.sin(yaw)
                parts=items[renderer['item']]['model']['models'][1:8]
                for part,cube in zip(parts,BODY[:7]):
                    model=json.loads((ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models'/(part['model'].split(':')[1]+'.json')).read_text(encoding='utf8'))
                    element=model['elements'][0];m=part['transformation']
                    for corner in itertools.product((0,1),repeat=3):
                        point=[(element['to'][i] if corner[i] else element['from'][i])/16 for i in range(3)]
                        local=[sum(m[i*4+j]*point[j] for j in range(3))+m[i*4+3]-.5 for i in range(3)]
                        actual=[cy*local[0]+sy*local[2]+.5,local[1]+.5,-sy*local[0]+cy*local[2]+.5]
                        x,y,z=[cube[i]+corner[i]*cube[i+3] for i in range(3)]
                        x,z=(x+8)/16,(z-9)/16
                        expected=[.5-c*x+s*z,1.5-(y+9)/16,.5+s*x+c*z]
                        for a,b in zip(actual,expected):self.assertAlmostEqual(a,b,places=6,msg=facing+'/'+pose+'/'+part['model'])

    def test_barrel_vertices_use_real_item_transform_order(self):
        for fixture in barrel_fixtures()+stool_fixtures():
            m=fixture['matrix'];p=fixture['vertex']
            local=[sum(m[i*4+j]*p[j] for j in range(3))+m[i*4+3]-.5 for i in range(3)]
            angle=math.radians(180-fixture['yaw']);c,s=math.cos(angle),math.sin(angle)
            actual=[c*local[0]+s*local[2]+.5,local[1]+.5,-s*local[0]+c*local[2]+.5]
            for a,b in zip(actual,fixture['expected']):self.assertAlmostEqual(a,b,places=6,msg=fixture['name'])
    def test_appliances_do_not_hide_terrain_or_block_light(self):
        for name in ('big_vat','oil_press'):
            data=load((ROOT/f'catalog/grilling/features/pantry/appliance.{name}.yml').read_text(encoding='utf8'))
            block=data['blocks']['kaleidoscope_grilling:'+name]
            self.assertFalse(block['settings']['can_occlude']);self.assertEqual(0,block['settings']['light_block'])
            appearances=[block['state']] if 'state' in block else block['states']['appearances'].values()
            for appearance in appearances:self.assertEqual('minecraft:barrier',appearance['state'])
        data=load((ROOT/'catalog/tavern/features/cellar/appliance.workstations.yml').read_text(encoding='utf8'))
        for name in ('barrel','barrel_part','pressing_tub'):
            block=data['blocks']['kaleidoscope_tavern:'+name]
            self.assertFalse(block['settings']['can_occlude']);self.assertEqual(0,block['settings']['light_block'])
            for variant, appearance in block['states']['appearances'].items():
                state = appearance['state']
                if name != 'pressing_tub':
                    self.assertIn(state, ('minecraft:barrier', 'minecraft:light[level=0,waterlogged=true]'))
                    continue
                self.assertTrue(appearance['transparent'])
                props = dict(pair.split('=') for pair in variant.split(','))
                self.assertIn('waterlogged=' + props['waterlogged'], state)
                if props['tilt'] == 'true':
                    self.assertIn('_stairs[facing=' + props['facing'] + ',half=bottom,shape=straight', state)
                else:
                    self.assertIn('_slab[type=bottom', state)

if __name__=='__main__':unittest.main()
