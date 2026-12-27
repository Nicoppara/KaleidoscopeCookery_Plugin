from pathlib import Path
import copy,json,math,unittest
from ce_yaml import expand_static, load

ROOT=Path(__file__).resolve().parents[1]
COLORS='white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()


class FurnitureConversionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data=expand_static(load((ROOT/'catalog/tavern/features/interior/furniture.decorations.yml').read_text(encoding='utf8')))

    def test_all_seat_colors_use_furniture_and_shulker_supports(self):
        for color in COLORS:
            for suffix in ['sofa','bar_stool']:
                item=self.data['items'][f'kaleidoscope_tavern:{color}_{suffix}']
                self.assertNotIn(f'kaleidoscope_tavern:{color}_{suffix}',self.data.get('furniture',{}))
                self.assertEqual('furniture_item',item['behavior']['type'])
                furniture=item['behavior']['furniture']
                self.assertEqual('kaleidoscope_tavern:seat_furniture',furniture['behaviors'][0]['type'])
                for variant in furniture['variants'].values():
                    self.assertTrue(any(box['type']=='shulker' for box in variant['hitboxes']))
                    self.assertTrue(any(box['type']=='interaction' for box in variant['hitboxes']))
                    self.assertNotIn('blocks',variant)
                if suffix=='sofa':self.assertEqual({'ground','single','left','right','middle','left_corner','right_corner'},set(furniture['variants']))

    def test_placed_board_has_blank_face_and_preserves_flowers(self):
        models = ROOT/'catalog/tavern/assets/kaleidoscope_tavern/models'
        def read(path):
            return json.loads((models/(path.split(':')[-1]+'.json')).read_text(encoding='utf8'))
        boards = {k:v for k,v in self.data['items'].items() if k.endswith('_sandwich_board')}
        self.assertEqual(14,len(boards))
        for key,item in boards.items():
            style = item['model']['arguments']['style']
            self.assertEqual(key, f'kaleidoscope_tavern:{style}_sandwich_board')
            template = self.data['templates'][item['model']['template']]
            self.assertEqual('minecraft:display_context',template['property'])
            case, = template['cases']
            self.assertEqual('none',case['when'])
            placed = read(case['model'].replace('${style}',style))
            held = read(template['fallback'].replace('${style}',style))
            if style != 'base':
                self.assertEqual(held['textures'],placed['textures'])
                placed,held = read(placed['parent']),read(held['parent'])
            face = next(e for e in held['elements'] if e['from'][0]==2)['faces']['north']
            self.assertEqual([8,.5,14,8.5],face['uv'])
            face['uv'] = [1.5,.5,7.5,8.5]
            self.assertEqual(held['elements'],placed['elements'])

    def test_sandwich_boards_place_no_block_behavior(self):
        for key,item in self.data['items'].items():
            if key.endswith('_sandwich_board'):
                self.assertEqual('furniture_item',item['behavior']['type'])
                for variant in item['behavior']['furniture']['variants'].values():
                    self.assertTrue(any(box['type']=='shulker' for box in variant['hitboxes']))

    def test_sofa_seats_and_backs_follow_model_coordinates(self):
        for color in COLORS:
            item=self.data['items'][f'kaleidoscope_tavern:{color}_sofa']
            for name,variant in item['behavior']['furniture']['variants'].items():
                boxes=[box for box in variant['hitboxes'] if box['type']=='shulker']
                seats=[box for box in boxes if box['scale']==.5]
                self.assertEqual(4,len(seats))
                self.assertTrue(all(box['peek']==0 for box in seats))
                back=[box for box in boxes if box['position'].endswith(',0.5,-0.34375')]
                self.assertEqual(4,len(back))
                self.assertTrue(all(box['direction']=='up' for box in boxes))

    def test_barrel_open_and_closed_share_identical_body_and_hinged_lid(self):
        data=load((ROOT/'catalog/tavern/features/index/item.items.yml').read_text(encoding='utf8'))['items']
        closed=data['show:kaleidoscope_tavern/barrel_closed']['model']['models']
        opened=data['show:kaleidoscope_tavern/barrel_open']['model']['models']
        self.assertEqual(closed[1:],opened[1:])
        self.assertEqual(closed[0]['model'],opened[0]['model'])
        # Real item pipeline: T(-.5) * exported matrix * uncentered cube vertex.
        def transform(matrix,point):return [sum(matrix[i*4+j]*(point[j]+.5) for j in range(3))+matrix[i*4+3]-.5 for i in range(3)]
        # The rear top edge is fixed; changing pose cannot make the lid float away from the rim.
        for x in [-.5,.5]:
            before=transform(closed[0]['transformation'],[x,-.0625,-.5])
            after=transform(opened[0]['transformation'],[x,-.0625,-.5])
            for a,b in zip(before,after):self.assertAlmostEqual(a,b,places=6)


if __name__=='__main__':unittest.main()
