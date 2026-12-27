from io import BytesIO
import json, struct, unittest, zlib
import nbtlib as n
import xxhash
from compression import zstd
from migrate_grape_states import *


def fixture():
    rows = [(NS+'ice_grapevine_trellis',{'age':n.Int(2),'type':n.String('single'),'waterlogged':n.String('true')}),
            (NS+'trellis',{'type':n.String('cross_east_west'),'waterlogged':n.String('false'),'waxed':n.String('true')}),
            (NS+'gold_grape_crop',{'age':n.Int(5)}),
            (NS+'wild_grapevine',{'age':n.Int(24),'sheared':n.String('true')})]
    palette=n.List[n.Compound]([n.Compound({'id':n.String('craftengine:empty'),'properties':n.Compound()})]+
                              [n.Compound({'id':n.String(key),'properties':n.Compound(props)}) for key,props in rows])
    packed=[0]*256
    packed[0]=1|(2<<4)|(3<<8)|(4<<12)
    return n.File({'sections':n.List[n.Compound]([n.Compound({'y':n.Byte(5),'block_states':n.Compound({'palette':palette,'data':n.LongArray(packed)})})]),
                   'block_entities':n.List[n.Compound]([n.Compound({'x':n.Int(34),'y':n.Int(80),'z':n.Int(-16),'custom_plugin_data':n.String('retained')})]),
                   'block_entity_renderers':n.List[n.Compound]([n.Compound({'x':n.Int(32),'y':n.Int(80),'z':n.Int(-16)})])})


class GrapeMigrationTest(unittest.TestCase):
    def test_all_267_legacy_states_have_exact_metadata_and_17_targets(self):
        old={};targets=set();i=0
        import itertools
        definitions={
            **{NS+name:{'age':range(4),'type':TYPES,'waterlogged':['false','true']} for name in ['grapevine_trellis','ice_grapevine_trellis','gold_grapevine_trellis']},
            NS+'trellis':{'type':TYPES,'waterlogged':['false','true'],'waxed':['false','true']},
            **{NS+name:{'age':range(6)} for name in ['grape_crop','ice_grape_crop','gold_grape_crop']},
            NS+'wild_grapevine':{'age':range(26),'sheared':['false','true']},NS+'wild_grapevine_plant':{}}
        for name,props in definitions.items():
            values=list(props.values())
            for combo in itertools.product(*values):
                row=dict(zip(props,combo));old[state_key(name,row)]=i;i+=1
                new,physical,stored=canonical(name,row);targets.add(state_key(new,physical))
                if 'age' in row and (name not in TRELLISES or row['type']=='single'):self.assertEqual(int(row['age']),int(stored['grape_age']))
                self.assertEqual(truth(row.get('waxed',row.get('sheared',0))),bool(stored['grape_waxed']))
        self.assertEqual(267,len(old));self.assertEqual(17,len(targets))
        new,remap,added=allocation(old,2000)
        self.assertTrue(all(new[k]==v for k,v in old.items()))
        self.assertEqual(17,len(set(remap.values())))

    def test_ce_palette_migrates_per_position_and_is_idempotent(self):
        tag=fixture();self.assertEqual(4,migrate_ce(tag,2,-1))
        entities={int(e['x']):e for e in tag['block_entities']}
        self.assertEqual('ICE',str(entities[32]['grape_strain']))
        self.assertEqual(2,int(entities[32]['grape_age']))
        self.assertTrue(entities[33]['grape_waxed'])
        self.assertEqual('GOLD',str(entities[34]['grape_strain']))
        self.assertEqual('retained',str(entities[34]['custom_plugin_data']))
        self.assertEqual(24,int(entities[35]['grape_age']))
        self.assertTrue(entities[35]['grape_waxed'])
        self.assertFalse(tag['block_entity_renderers'])
        migrated=tag['sections'][0]['block_states']['palette'][1]['properties']
        self.assertIsInstance(migrated['waterlogged'],n.Byte)
        self.assertTrue(migrated['waterlogged'])
        self.assertIsInstance(migrated['age'],n.Int)
        before=write_nbt(tag);self.assertEqual(0,migrate_ce(tag,2,-1));self.assertEqual(before,write_nbt(tag))

    def test_linear_checksum_compression_and_unmodified_buckets(self):
        compressed=zlib.compress(write_nbt(fixture(),True));payload=struct.pack('>IB',len(compressed)+1,10)+compressed
        record=struct.pack('>IqI',len(payload),12345,xxhash.xxh32(payload,seed=0x721).intdigest())+payload
        rows=struct.pack('>I',len(record))+record+bytes(63*4);compressed=zstd.compress(rows)
        original=struct.pack('>qBBI',-0x200812250269,3,6,0x721)+struct.pack('>16Q',142,*([0]*15))+struct.pack('>II',len(rows),len(compressed))+compressed
        changed,count=linear_bytes(original,0,0);self.assertEqual(4,count)
        again,count=linear_bytes(changed,0,0);self.assertEqual(0,count);self.assertEqual(changed,again)

    def test_native_region_only_changes_targeted_palette_ids(self):
        tag=n.File({'sections':n.List[n.Compound]([n.Compound({'block_states':n.Compound({'palette':n.List[n.Compound]([
            n.Compound({'Name':n.String('minecraft:stone')}),n.Compound({'Name':n.String('craftengine:custom_5')})])})})])})
        compressed=zlib.compress(write_nbt(tag));record=struct.pack('>IB',len(compressed)+1,2)+compressed
        region=bytearray(12288);struct.pack_into('>I',region,0,(2<<8)|1);region[8192:8192+len(record)]=record
        changed,count=native_region_bytes(bytes(region),{5:100});self.assertEqual(1,count)
        again,count=native_region_bytes(changed,{5:100});self.assertEqual(0,count);self.assertEqual(changed,again)

    def test_native_only_grapes_recover_into_missing_ce_region(self):
        original=struct.pack('>qBBI',-0x200812250269,3,6,0x721)+bytes(128)
        recovered={(2,-1):{(34,80,-16):(NS+'gold_grape_crop',{'age':'5'})}}
        changed,count=linear_bytes(original,0,-1,recovered);self.assertEqual(1,count)
        again,count=linear_bytes(changed,0,-1,recovered);self.assertEqual(0,count);self.assertEqual(changed,again)


if __name__=='__main__':unittest.main()
