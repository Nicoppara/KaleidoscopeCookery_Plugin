import copy,struct,unittest,zlib
import nbtlib as n
import xxhash
from compression import zstd
from migrate_barrel_facing import *
from migrate_grape_states import write_nbt


def state(name,**properties):
    return n.Compound({'id':n.String(NS+name),'properties':n.Compound({k:n.String(v) for k,v in properties.items()})})


def structure(face):
    root=(15,64,-1);x,y,z=root
    blocks={root:state('barrel',facing=face,part='root_closed')}
    for layer in range(3):
        for row in range(3):
            for col in range(3):
                if (layer,row,col)!=(0,1,1):blocks[(x+col-1,y+layer,z+row-1)]=state('barrel_part',part=f'part_{layer}_{row*3+col}')
    dx,dz=VECTORS[OPPOSITE[face]];blocks[(x+2*dx,y+1,z+2*dz)]=state('tap',facing=OPPOSITE[face])
    return root,blocks


def fixture(native=False):
    values=[0]*4096;values[17]=values[18]=1
    palette=n.List[n.Compound]([n.Compound({'Name':n.String('minecraft:air')}),n.Compound({'Name':n.String('craftengine:custom_1019')})]) if native else n.List[n.Compound]([state('empty'),state('barrel',facing='west',part='root_closed')])
    section=n.Compound({'Y' if native else 'y':n.Byte(4),'block_states':n.Compound({'palette':palette,'data':packed_indices(values,2)})})
    tag=n.File({'sections':n.List[n.Compound]([section]),'block_entities':n.List[n.Compound]([n.Compound({'x':n.Int(1),'y':n.Int(64),'z':n.Int(1),'wine':n.String('original-batch'),'quality':n.Int(5),'count':n.Int(16)})])})
    if native:tag.update(xPos=n.Int(0),zPos=n.Int(0))
    else:tag['block_entity_renderers']=n.List[n.Compound]([n.Compound({'x':n.Int(1),'y':n.Int(64),'z':n.Int(1)})])
    return tag


class BarrelFacingMigrationTest(unittest.TestCase):
    def test_only_reverse_mounted_complete_barrels_change_and_visual_pose_is_retained(self):
        old_yaw={'north':0,'east':90,'south':180,'west':270};new_yaw={'north':180,'east':270,'south':0,'west':90}
        for face in VECTORS:
            root,blocks=structure(face);targets=plan(blocks)
            self.assertEqual({root:(face,OPPOSITE[face],'root_closed')},targets)
            self.assertEqual(old_yaw[face],new_yaw[OPPOSITE[face]])
            blocks[root]['properties']['facing']=n.String(OPPOSITE[face]);self.assertEqual({},plan(blocks))
            root,blocks=structure(face);dx,dz=VECTORS[face];blocks[(root[0]+2*dx,root[1]+1,root[2]+2*dz)]=state('tap',facing=face)
            self.assertEqual({},plan(blocks),'two taps must not choose an arbitrary front')
            root,blocks=structure(face);del blocks[(root[0],root[1]+2,root[2])];self.assertEqual({},plan(blocks),'incomplete shell must not migrate')

    def test_ce_changes_one_position_in_a_shared_palette_and_preserves_all_entity_nbt(self):
        tag=fixture();entities=copy.deepcopy(tag['block_entities']);renderers=copy.deepcopy(tag['block_entity_renderers']);targets={(1,64,1):('west','east','root_closed')}
        self.assertEqual(1,fix_ce(tag,0,0,targets));blocks={};collect(tag,0,0,blocks)
        self.assertEqual('east',str(blocks[(1,64,1)]['properties']['facing']));self.assertEqual('west',str(blocks[(2,64,1)]['properties']['facing']))
        self.assertEqual(entities,tag['block_entities']);self.assertEqual(renderers,tag['block_entity_renderers'])
        before=write_nbt(tag);self.assertEqual(0,fix_ce(tag,0,0,targets));self.assertEqual(before,write_nbt(tag))

    def test_native_changes_one_position_and_rejects_a_mismatched_world(self):
        tag=fixture(True);entities=copy.deepcopy(tag['block_entities']);targets={(1,64,1):('craftengine:custom_1019','craftengine:custom_1013')}
        self.assertEqual(1,fix_native(tag,targets));states=tag['sections'][0]['block_states'];values=indices(states['palette'],states['data'])
        self.assertEqual('craftengine:custom_1013',str(states['palette'][values[17]]['Name']));self.assertEqual('craftengine:custom_1019',str(states['palette'][values[18]]['Name']))
        self.assertEqual(entities,tag['block_entities']);before=write_nbt(tag);self.assertEqual(0,fix_native(tag,targets));self.assertEqual(before,write_nbt(tag))
        with self.assertRaises(ValueError):fix_native(fixture(True),{(1,64,1):('minecraft:stone','craftengine:custom_1013')})

    def test_ce_linear_roundtrip_checksums_and_second_run_are_unchanged(self):
        tag=fixture();compressed=zlib.compress(write_nbt(tag,True));payload=struct.pack('>IB',len(compressed)+1,10)+compressed
        record=struct.pack('>IqI',len(payload),12345,xxhash.xxh32(payload,seed=0x721).intdigest())+payload
        rows=struct.pack('>I',len(record))+record+bytes(63*4);compressed=zstd.compress(rows)
        original=struct.pack('>qBBI',-0x200812250269,3,6,0x721)+struct.pack('>16Q',142,*([0]*15))+struct.pack('>II',len(rows),len(compressed))+compressed
        targets={(1,64,1):('west','east','root_closed')};callback=lambda tag,cx,cz,_:fix_ce(tag,cx,cz,targets)
        after,count=linear_bytes(original,0,0,migrate=callback);self.assertEqual(1,count)
        again,count=linear_bytes(after,0,0,migrate=callback);self.assertEqual(0,count);self.assertEqual(after,again)
        blocks={};linear_bytes(after,0,0,migrate=lambda tag,cx,cz,_:collect(tag,cx,cz,blocks));self.assertEqual('east',str(blocks[(1,64,1)]['properties']['facing']))

    def test_native_region_roundtrip_and_second_run_are_unchanged(self):
        compressed=zlib.compress(write_nbt(fixture(True)));record=struct.pack('>IB',len(compressed)+1,2)+compressed
        original=bytearray(12288);struct.pack_into('>I',original,0,(2<<8)|1);original[8192:8192+len(record)]=record
        targets={(1,64,1):('craftengine:custom_1019','craftengine:custom_1013')}
        after,count=native_region_bytes(bytes(original),targets,migrate=fix_native);self.assertEqual(1,count)
        again,count=native_region_bytes(after,targets,migrate=fix_native);self.assertEqual(0,count);self.assertEqual(after,again)


if __name__=='__main__':unittest.main()
