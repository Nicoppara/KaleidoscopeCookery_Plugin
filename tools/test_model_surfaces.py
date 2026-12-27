"""Check the visible inward faces; vertex-only checks do not detect missing surfaces."""
from pathlib import Path
import json,unittest,math
from PIL import Image
from ce_yaml import load

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'catalog/tavern/assets/kaleidoscope_tavern'

class ModelSurfacesTest(unittest.TestCase):
    def test_barrel_interior_is_closed_with_opaque_inward_faces(self):
        model=json.loads((ASSETS/'models/item/ported/barrel/interior.json').read_text())
        texture=Image.open(ASSETS/'textures/entity/brew/barrel.png').convert('RGBA')
        floor,left,right,back,front=model['elements']
        for element in model['elements']:
            self.assertTrue(all(a<b for a,b in zip(element['from'],element['to'])))
            for face in element['faces'].values():
                self.assertNotIn('cullface',face)
                u,v,x,y=[round(n*16) for n in face['uv']]
                alpha=texture.crop((min(u,x),min(v,y),max(u,x),max(v,y))).getchannel('A')
                self.assertEqual((255,255),alpha.getextrema(),'interior samples transparent pixels')
        # Ray origins are inside the open cavity. Require an inward-facing
        # opaque surface between the opening and the world outside, for a grid
        # of downward rays and all four side directions.
        for x in (1,4,8,12,15):
            for z in (1,4,8,12,15):
                self.assertLessEqual(floor['from'][0],x);self.assertGreaterEqual(floor['to'][0],x)
                self.assertLessEqual(floor['from'][2],z);self.assertGreaterEqual(floor['to'][2],z)
                self.assertIn('up',floor['faces'])
        for wall,face,axis,edge in ((left,'east',0,0),(right,'west',0,16),(back,'south',2,0),(front,'north',2,16)):
            self.assertIn(face,wall['faces']);self.assertLessEqual(wall['from'][1],-5)
            self.assertGreaterEqual(wall['to'][1],16)
            self.assertTrue(wall['from'][axis]<=edge<=wall['to'][axis])
        items=load((ROOT/'catalog/tavern/features/index/item.items.yml').read_text(encoding='utf8'))['items']
        for pose in ('open','closed'):
            parts=items['show:kaleidoscope_tavern/barrel_'+pose]['model']['models']
            self.assertTrue(any(p['model'].endswith('/barrel/interior') for p in parts))
            self.assertFalse(any(p['model'].endswith('/body_'+str(i)) for p in parts for i in range(7,12)))

    def test_stool_seat_sits_on_fixed_column_for_all_colors(self):
        items=load((ROOT/'catalog/tavern/features/interior/display.stool_bodies.yml').read_text(encoding='utf8'))['items']
        # Seat bottom is 12/16; fixed column ends at 12/16. Compute with the
        # actual T(-.5) * M * vertex order and the furniture +.5 offset.
        for item in items.values():
            seat=item['model']['models'][0];m=seat['transformation']
            geometry=json.loads((ASSETS/'models/item/ported/bar_stool/bone_0.json').read_text())['elements'][0]
            low,high=geometry['from'],geometry['to']
            ys=[sum(m[4+j]*([8,y,8][j]/16) for j in range(3))+m[7] for y in (low[1],high[1])]
            self.assertAlmostEqual(.75,min(ys),places=6)
            self.assertAlmostEqual(.9375,max(ys),places=6)
            self.assertAlmostEqual(0,m[0]*.5+m[3]-.5,places=6)

    def test_freezer_and_bamboo_bench_overhang_uvs(self):
        # The default face UVs are derived from world coordinates and extend past 0..16 on overhangs.
        models = ROOT / 'catalog/chinesefood/assets/kaleidoscope_chinesefood/models'
        benches = ROOT / 'catalog/chinesefood/assets/kaleidoscopecookery/models/block'
        items = list(models.glob('item/freezer*.json'))
        blocks = list(models.glob('block/freezer*.json'))
        seats = list(benches.glob('stripped_bamboo_bench_*.json'))
        self.assertEqual((len(items), len(blocks), len(seats)), (6, 12, 4))
        files = [*items, *blocks, *seats]
        for file in files:
            for part in json.loads(file.read_text('utf8'))['elements']:
                x, y, z = part['from']
                X, Y, Z = part['to']
                defaults = {
                    'down': (x, 16-Z, X, 16-z), 'up': (x, z, X, Z),
                    'north': (16-X, 16-Y, 16-x, 16-y), 'south': (x, 16-Y, X, 16-y),
                    'west': (z, 16-Y, Z, 16-y), 'east': (16-Z, 16-Y, 16-z, 16-y),
                }
                for name, face in part['faces'].items():
                    u, v, U, V = face.get('uv', defaults[name])
                    self.assertTrue(0 <= u < U <= 16 and 0 <= v < V <= 16, (file, name, part))
                    a, b, A, B = defaults[name]
                    self.assertAlmostEqual(U - u, A - a)
                    self.assertAlmostEqual(V - v, B - b)

if __name__=='__main__':unittest.main()
