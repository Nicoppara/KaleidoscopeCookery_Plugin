"""Check all rendered states, model dependencies and visual-cache upgrade safety."""
from pathlib import Path
import copy
import tempfile
import unittest
import math
from ce_yaml import load
from audit_block_states import inventory
from install_directional_pack_update import migrate_visuals, SHARED_WIRE

ROOT=Path(__file__).resolve().parents[1]
WIRE={'type':'lower_tripwire','id':'kaleidoscope:thin_entity_carrier'}
YAWS={'north':0,'east':90,'south':180,'west':270}


def document(path):
    return load((ROOT/path).read_text(encoding='utf8'))


class DirectionalPacksTest(unittest.TestCase):
    def assert_render(self,module,appearance,shows):
        self.assertTrue(appearance['transparent'])
        render=appearance['entity_renderer']
        item=shows[render['item']]
        namespace,model=item['model'].split(':',1)
        self.assertTrue((ROOT/f'catalog/{module}/assets/{namespace}/models/{model}.json').is_file())
        self.assertEqual('none',render['display_context'])

    def test_lamps_keep_halves_direction_brightness_and_models(self):
        data=document('catalog/tavern/features/interior/furniture.decorations.yml')
        shows=document('catalog/tavern/features/cellar/display.directional_models.yml')['items']
        for name in ['bell_pendant_lamp','yellow_pendant_lamp','blue_pendant_lamp']:
            states=data['blocks']['kaleidoscope_tavern:'+name]['states']
            self.assertEqual({'facing','half'},set(states['properties']))
            self.assertEqual(8,len(states['variants']))
            for key,variant in states['variants'].items():
                props=dict(pair.split('=') for pair in key.split(','))
                appearance=states['appearances'][variant['appearance']]
                self.assertEqual('minecraft:weeping_vines[age=24]', appearance['state'])
                self.assertEqual(YAWS[props['facing']],appearance['entity_renderer']['yaw'])
                self.assertTrue(appearance['entity_renderer']['item'].endswith('/top' if props['half']=='upper' else '/bottom'))
                self.assertEqual(0 if props['half']=='upper' else 13,variant['settings']['luminance'])
                self.assert_render('tavern',appearance,shows)

    def test_grill_only_registers_light_and_keeps_all_four_display_models(self):
        block = document('catalog/grilling/features/grill/appliance.workstations.yml')['blocks']['kaleidoscope_grilling:grill']
        shows = document('catalog/grilling/features/grill/display.directional_models.yml')['items']
        self.assertEqual({'lit'}, set(block['states']['properties']))
        self.assertEqual({'lit=false', 'lit=true'}, set(block['states']['variants']))
        self.assertEqual(4, len(shows))
        for lit in [False, True]:
            variant = block['states']['variants'][f'lit={str(lit).lower()}']
            appearance = block['states']['appearances'][variant['appearance']]
            self.assertEqual('minecraft:iron_trapdoor[open=false,half=bottom,powered=true]', appearance['state'])
            self.assertTrue(appearance['transparent'])
            self.assertNotIn('entity_renderer', appearance)
            self.assertEqual(7 if lit else 0, variant['settings']['luminance'])
            for base in ('flat', 'legged'):
                model = 'grill_' + base + ('_lit' if lit else '')
                self.assertEqual('kaleidoscope_grilling:block/' + model, shows['show:kaleidoscope_grilling/' + model]['model'])
                self.assertTrue((ROOT / f'catalog/grilling/assets/kaleidoscope_grilling/models/block/{model}.json').is_file())

    def test_tap_keeps_water_redstone_and_open_closed(self):
        tap=document('catalog/tavern/features/cellar/appliance.workstations.yml')['blocks']['kaleidoscope_tavern:tap']
        states=tap['states']
        self.assertEqual({'facing','open','triggered','waterlogged'},set(states['properties']))
        for key,variant in states['variants'].items():
            props=dict(pair.split('=') for pair in key.split(','))
            appearance=states['appearances'][variant['appearance']]
            render=appearance['entity_renderer']
            self.assertEqual((YAWS[props['facing']]+180)%360,render['yaw'])
            self.assertTrue(render['item'].endswith('/open' if props['open']=='true' else '/close'))
            suffix=props['facing']+'_'+('wet' if props['waterlogged']=='true' else 'dry')
            self.assertEqual('${tap_state_'+suffix+'}',appearance['state'])
            argument=tap['arguments']['tap_state_'+suffix]
            self.assertEqual('kaleidoscope_tavern:tap_carrier',argument['type'])
            self.assertEqual(props['facing'],argument['facing'])
            self.assertEqual(props['waterlogged']=='true',argument['waterlogged'])
            if props['waterlogged']=='true':
                self.assertEqual('water',variant['settings']['fluid_state'])
            self.assertNotIn('auto_state',appearance)

    def test_tap_mounting_plate_faces_the_source_container(self):
        states=document('catalog/tavern/features/cellar/appliance.workstations.yml')['blocks']['kaleidoscope_tavern:tap']['states']
        source={'north':(0,.5),'east':(-.5,0),'south':(0,-.5),'west':(.5,0)}
        for selector,appearance in states['appearances'].items():
            facing=dict(pair.split('=') for pair in selector.split(','))['facing']
            angle=math.radians(180-appearance['entity_renderer']['yaw'])
            x,z=math.sin(angle)*.5,math.cos(angle)*.5
            self.assertAlmostEqual(source[facing][0],x,places=6)
            self.assertAlmostEqual(source[facing][1],z,places=6)

    def test_hidden_tap_colliders_have_no_visible_elements_or_loot(self):
        config=document('catalog/tavern/features/mixology/appliance.tap_collision.yml')['furniture']['kaleidoscope_tavern:tap_collision']
        self.assertEqual([],config['loot']['pools'])
        self.assertEqual({'north','east','south','west'},set(config['variants']))
        for variant in config['variants'].values():
            self.assertEqual([],variant['elements'])
            self.assertEqual('${legacy_hitboxes}',variant['hitboxes'])
            argument=variant['arguments']['legacy_hitboxes']
            self.assertEqual('kaleidoscope_tavern:legacy_tap_hitboxes',argument['type'])
            box=argument['value'][0]
            self.assertTrue(box['invisible']);self.assertEqual('shulker',box['type'])
            self.assertEqual(.5,box['scale']);self.assertEqual(0,box['peek'])

    def test_coaster_preserves_four_directions_and_one_shared_carrier(self):
        data=document('catalog/cookery/features/tea/furniture.teapot.yml')
        self.assertEqual(WIRE,data['templates']['kaleidoscopecookery:appearance/tea_coaster']['auto_state'])
        states=data['items']['kaleidoscopecookery:teacup_coaster']['behavior']['block']['states']
        self.assertEqual(4,len(states['variants']))
        self.assertEqual({'facing'},set(states['properties']))

    def test_upgrade_only_reclaims_retired_visuals_and_is_idempotent(self):
        wire='minecraft:tripwire[attached=true,disarmed=true,east=false,north=false,powered=false,south=false,west=false]'
        cached={'kaleidoscope_tavern:tap[appearance=facing=north,open=false,waterlogged=false]':wire,
                'kaleidoscope_tavern:bell_pendant_lamp[appearance=facing=north,half=lower]':'old_lamp',
                'kaleidoscope_grilling:grill[appearance=facing=north,legged=false,lit=false]':'old_grill',
                'kaleidoscope_grilling:canola_crop[appearance=age=0]':'crop',
                'other:tap[appearance=facing=north]':'other'}
        original=copy.deepcopy(cached)
        updated,retired=migrate_visuals(cached)
        self.assertEqual(original,cached)
        self.assertEqual(3,len(retired))
        self.assertEqual(wire,updated[SHARED_WIRE])
        self.assertEqual('crop',updated['kaleidoscope_grilling:canola_crop[appearance=age=0]'])
        self.assertEqual('other',updated['other:tap[appearance=facing=north]'])
        self.assertEqual((updated,{}),migrate_visuals(updated))

    def test_explicit_axis_values_override_three_axis_default(self):
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);(root/'configuration').mkdir()
            (root/'configuration/block.yml').write_text('blocks:\n  test:table:\n    states:\n      properties:\n        axis: {type: axis, values: [x, z]}\n        position: {type: int, min: 0, max: 3}\n        waterlogged: {type: boolean}\n',encoding='utf8')
            self.assertEqual(16,inventory([root])[0]['states'])


if __name__=='__main__':
    unittest.main()
