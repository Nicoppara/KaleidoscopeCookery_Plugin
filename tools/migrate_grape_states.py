"""Prepare a stopped server's grape-state migration; old CE cache IDs are retained."""
from pathlib import Path
from io import BytesIO
import argparse, copy, gzip, hashlib, json, math, re, socket, struct, time, zlib
from compression import zstd
import lz4.block
import nbtlib as n
import xxhash
from ce_yaml import load

NS = 'kaleidoscope_tavern:'
TYPES = 'single north_south east_west six_direction cross_north_south cross_east_west cross_up_down'.split()
TRELLISES = {NS + name for name in ('trellis','grapevine_trellis','ice_grapevine_trellis','gold_grapevine_trellis')}
FRUITS = {NS + name for name in ('grape_crop','ice_grape_crop','gold_grape_crop')}
WILD = {NS+'wild_grapevine',NS+'wild_grapevine_plant'}
IDS = TRELLISES | FRUITS | WILD


def truth(value):
    return str(value).lower() == 'true' if isinstance(value,(str,n.String)) else bool(int(value))


def canonical(block, properties):
    """Return the compact state and the per-position metadata of a legacy palette entry."""
    if block not in IDS:
        return None
    strain = 'ICE' if ':ice_' in block else 'GOLD' if ':gold_' in block else 'NONE' if block == NS+'trellis' or block in WILD else 'NORMAL'
    age = int(properties.get('age',0))
    data = n.Compound({'grape_data_version':n.Int(1),'grape_strain':n.String(strain),
                       'grape_age':n.Int(age),'grape_waxed':n.Byte(truth(properties.get('waxed',properties.get('sheared',0))))})
    if block in TRELLISES:
        shape = str(properties.get('type','single'))
        if shape not in TYPES:raise ValueError(f'Unknown trellis shape: {shape}')
        if strain != 'NONE' and shape != 'single':data['grape_age']=n.Int(3)
        return NS+'grapevine_trellis', {'age':0,'type':shape,'waterlogged':str(truth(properties.get('waterlogged',0))).lower()}, data
    if block in FRUITS:return NS+'grape_crop', {'age':0}, data
    return block, {'age':0,'sheared':'false'} if block==NS+'wild_grapevine' else {}, data


def state_key(block, properties):
    return block + ('[' + ','.join(f'{key}={value}' for key,value in sorted(properties.items())) + ']' if properties else '')


def property_tag(key,value):
    if key=='waterlogged':return n.Byte(truth(value))
    if key=='age':return n.Int(int(value))
    return n.String(value)


def allocation(old, capacity):
    result = dict(old);used=set(old.values());new=[]
    names=[state_key(NS+'grapevine_trellis',{'age':0,'type':shape,'waterlogged':wet}) for shape in TYPES for wet in ('true','false')]
    names += [state_key(NS+'grape_crop',{'age':0}),state_key(NS+'wild_grapevine',{'age':0,'sheared':'false'}),NS+'wild_grapevine_plant']
    for name in names:
        if name in result:continue
        free=next((i for i in range(capacity) if i not in used),None)
        if free is None:raise ValueError('No room for compact grape states within the existing CE limit')
        result[name]=free;used.add(free);new.append(name)
    assert all(result[key]==value for key,value in old.items())
    remap={}
    for key,value in old.items():
        block,_,suffix=key.partition('[')
        props=dict(pair.split('=',1) for pair in suffix.rstrip(']').split(',') if pair)
        converted=canonical(block,props)
        if converted:remap[value]=result[state_key(converted[0],converted[1])]
    return result, remap, new


def read_nbt(raw, nameless=False):
    if nameless:raw=raw[:1]+b'\0\0'+raw[1:]
    return n.File.parse(BytesIO(raw))


def write_nbt(tag, nameless=False):
    stream=BytesIO();tag.write(stream);raw=stream.getvalue()
    return raw[:1]+raw[3:] if nameless else raw


def lz4_decode(raw):
    out=bytearray();at=0
    while at<len(raw):
        if raw[at:at+8]!=b'LZ4Block':raise ValueError('Bad Java LZ4 block magic')
        token=raw[at+8];cl,ul,check=struct.unpack_from('<III',raw,at+9);at+=21
        if cl==ul==0:break
        payload=raw[at:at+cl];at+=cl
        decoded=payload if token&0xf0==0x10 else lz4.block.decompress(payload,uncompressed_size=ul)
        if len(decoded)!=ul or xxhash.xxh32(decoded,seed=0x9747b28c).intdigest() & 0x0fffffff !=check:raise ValueError('Bad LZ4 block checksum')
        out.extend(decoded)
    return bytes(out)


def decompress(raw, method, ce=False):
    if method==2:return zlib.decompress(raw)
    if method==(3 if ce else 1):return gzip.decompress(raw)
    if method==(1 if ce else 3):return raw
    if method==4:return lz4_decode(raw)
    if ce and method==5:return zstd.decompress(raw)
    raise ValueError(f'Unsupported chunk compression: {method}')


def indices(palette, packed):
    if len(palette)==1:return [0]*4096
    bits=max(4,(len(palette)-1).bit_length());per=64//bits;mask=(1<<bits)-1
    if len(packed)!=(4096+per-1)//per:raise ValueError('Invalid packed CE palette')
    return [(int(packed[i//per])>>(i%per*bits))&mask for i in range(4096)]


def packed_indices(values, size):
    if size==1:return None
    bits=max(4,(size-1).bit_length());per=64//bits;words=[0]*((4096+per-1)//per)
    for i,value in enumerate(values):words[i//per]|=value<<(i%per*bits)
    return n.LongArray([word if word<1<<63 else word-(1<<64) for word in words])


def recover_native(tag,cx,cz,recovered):
    """Old worldgen or interrupted saves may contain native grapes without a CE record."""
    sections=tag.setdefault('sections',n.List[n.Compound]());by_y={int(row['y']):row for row in sections};changed=0
    grouped={}
    for pos,entry in recovered.items():grouped.setdefault(pos[1]//16,[]).append((pos,entry))
    for y,entries in grouped.items():
        if y not in by_y:
            section=n.Compound({'y':n.Byte(y),'block_states':n.Compound({'palette':n.List[n.Compound]([n.Compound({'id':n.String('craftengine:empty'),'properties':n.Compound()})])})})
            sections.append(section);by_y[y]=section
        section=by_y[y];states=section['block_states'];palette=states['palette'];values=indices(palette,states.get('data',[]));dirty=False
        for pos,(block,properties) in entries:
            index=((pos[1]&15)<<8)|((pos[2]&15)<<4)|(pos[0]&15)
            old=palette[values[index]];old_id=str(old.get('id',''))
            if old_id in IDS:continue
            if old_id!='craftengine:empty':raise ValueError(f'Native and CE block data disagree at {pos}: {old_id} / {block}')
            entry=n.Compound({'id':n.String(block),'properties':n.Compound({k:property_tag(k,v) for k,v in properties.items()})})
            try:slot=palette.index(entry)
            except ValueError:slot=len(palette);palette.append(entry)
            values[index]=slot;changed+=1;dirty=True
        if dirty:
            packed=packed_indices(values,len(palette))
            if packed is not None:states['data']=packed
    return changed


def migrate_ce(tag,cx,cz,recovered=None):
    recovered_count=recover_native(tag,cx,cz,recovered) if recovered else 0
    entities=tag.get('block_entities',n.List[n.Compound]());by_pos={tuple(int(e[k]) for k in ('x','y','z')):e for e in entities};changed=0;dynamic=set()
    for section in tag.get('sections',[]):
        states=section.get('block_states',{});palette=states.get('palette',[]);converted={}
        for i,row in enumerate(palette):
            block=str(row.get('id',''));props=row.get('properties',{});value=canonical(block,props)
            if value is None:continue
            target,properties,data=value
            # Already compact states are migrated only when metadata is absent.
            converted[i]=(target,data,block,dict(props))
            row['id']=n.String(target);row['properties']=n.Compound({k:property_tag(k,v) for k,v in properties.items()})
        if not converted:continue
        for i,index in enumerate(indices(palette,states.get('data',[]))):
            if index not in converted:continue
            target,data,old,props=converted[index];pos=(cx*16+(i&15),int(section['y'])*16+(i>>8),cz*16+((i>>4)&15))
            if target in (NS+'grapevine_trellis',NS+'grape_crop'):dynamic.add(pos)
            existing=by_pos.get(pos)
            if existing is not None and int(existing.get('grape_data_version',0))==1:continue
            if existing is None:
                existing=n.Compound({key:n.Int(value) for key,value in zip(('x','y','z'),pos)});entities.append(existing);by_pos[pos]=existing
            existing.update(copy.deepcopy(data));changed+=1
    if changed:
        tag['block_entities']=entities
        # Dynamic renderers replace old constant trellis/fruit renderers. Wild vines remain constant.
        if 'block_entity_renderers' in tag:tag['block_entity_renderers']=n.List[n.Compound]([e for e in tag['block_entity_renderers'] if tuple(int(e[k]) for k in ('x','y','z')) not in dynamic])
    return max(changed,recovered_count)


def migrate_native(tag,remap):
    changed=0;root=tag.get('Level',tag)
    for section in root.get('sections',root.get('Sections',[])):
        states=section.get('block_states',{});palette=states.get('palette',section.get('Palette',[]))
        for row in palette:
            match=re.fullmatch(r'craftengine:custom_(\d+)',str(row.get('Name','')))
            if match and int(match[1]) in remap and remap[int(match[1])]!=int(match[1]):
                row['Name']=n.String('craftengine:custom_'+str(remap[int(match[1])]));changed+=1
    return changed


def linear_bytes(original,rx,rz,recovered=None,*,migrate=migrate_ce):
    recovered=recovered or {}
    magic,version,level,seed=struct.unpack_from('>qBBI',original)
    if magic!=-0x200812250269 or version!=3:raise ValueError('Unsupported CE linear region version')
    chunks=[];counts=0
    for bucket,offset in enumerate(struct.unpack_from('>16Q',original,14)):
        if not offset and not any((rx*32+(index&31),rz*32+(index>>5)) in recovered for index in range(bucket*64,bucket*64+64)):chunks.append(None);continue
        if offset:
            size,cl=struct.unpack_from('>II',original,offset);raw=zstd.decompress(original[offset+8:offset+8+cl]);assert len(raw)==size
        else:raw=bytes(64*4);cl=0
        cursor=0;rows=[];dirty=False
        for i in range(64):
            length=struct.unpack_from('>I',raw,cursor)[0];cursor+=4;record=raw[cursor:cursor+length];cursor+=length
            index=bucket*64+i;cx,cz=rx*32+(index&31),rz*32+(index>>5);fallback=recovered.get((cx,cz),{})
            if length:
                declared,stamp,check=struct.unpack_from('>IqI',record);payload=record[16:]
                if len(payload)!=declared or xxhash.xxh32(payload,seed=seed).intdigest()!=check:raise ValueError('Invalid CE region record')
                compressed_len,flags=struct.unpack_from('>IB',payload)
                if flags&128:raise ValueError('External CE linear stream unsupported')
                if compressed_len!=len(payload)-4:raise ValueError('Invalid CE chunk length')
                version=(flags>>3)&15;tag=read_nbt(decompress(payload[5:],flags&7,True),nameless=version==1)
                count=migrate(tag,cx,cz,fallback)
                if count:
                    compressed=zlib.compress(write_nbt(tag,True));payload=struct.pack('>IB',len(compressed)+1,10)+compressed
                    record=struct.pack('>IqI',len(payload),stamp,xxhash.xxh32(payload,seed=seed).intdigest())+payload
                    counts+=count;dirty=True
            elif fallback:
                tag=n.File();count=migrate(tag,cx,cz,fallback)
                compressed=zlib.compress(write_nbt(tag,True));payload=struct.pack('>IB',len(compressed)+1,10)+compressed
                record=struct.pack('>IqI',len(payload),int(time.time()*1000),xxhash.xxh32(payload,seed=seed).intdigest())+payload
                counts+=count;dirty=True
            rows.append(record)
        chunks.append((rows,dirty,offset,8+cl))
    if not counts:return original,0
    out=bytearray(original[:14]+bytes(128));offsets=[]
    for chunk in chunks:
        if chunk is None:offsets.append(0);continue
        rows,dirty,offset,length=chunk;offsets.append(len(out))
        if dirty:
            raw=b''.join(struct.pack('>I',len(row))+row for row in rows);compressed=zstd.compress(raw,level=level);out.extend(struct.pack('>II',len(raw),len(compressed))+compressed)
        else:out.extend(original[offset:offset+length])
    struct.pack_into('>16Q',out,14,*offsets)
    return bytes(out),counts


def native_region_bytes(original,remap,legacy=None,recovered=None,*,migrate=migrate_native):
    out=bytearray(original);changes=0
    for i in range(1024):
        location=struct.unpack_from('>I',original,i*4)[0];sector=location>>8
        if not sector:continue
        size,method=struct.unpack_from('>IB',original,sector*4096)
        if method&128:raise ValueError('External native chunks need explicit migration support')
        payload=original[sector*4096+5:sector*4096+4+size]
        tag=read_nbt(decompress(payload,method))
        if legacy is not None and recovered is not None:
            root=tag.get('Level',tag);cx,cz=int(root['xPos']),int(root['zPos'])
            for section in root.get('sections',root.get('Sections',[])):
                states=section.get('block_states',{});palette=states.get('palette',section.get('Palette',[]));matches={}
                for index,row in enumerate(palette):
                    match=re.fullmatch(r'craftengine:custom_(\d+)',str(row.get('Name','')))
                    if match and int(match[1]) in legacy:matches[index]=legacy[int(match[1])]
                if not matches:continue
                for index,slot in enumerate(indices(palette,states.get('data',[]))):
                    if slot in matches:
                        pos=(cx*16+(index&15),int(section.get('Y',section.get('y')))*16+(index>>8),cz*16+((index>>4)&15))
                        recovered.setdefault((cx,cz),{})[pos]=matches[slot]
        count=migrate(tag,remap)
        if not count:continue
        compressed=zlib.compress(write_nbt(tag));record=struct.pack('>IB',len(compressed)+1,2)+compressed;needed=(len(record)+4095)//4096
        if needed>255:raise ValueError('Migrated chunk exceeds native region capacity')
        at=(len(out)+4095)//4096;out.extend(bytes(at*4096-len(out)));out.extend(record);out.extend(bytes(needed*4096-len(record)))
        struct.pack_into('>I',out,i*4,(at<<8)|needed);changes+=count
    return bytes(out),changes


def prepare(server):
    server=server.resolve(strict=True);config=load((server/'plugins/CraftEngine/config.yml').read_text(encoding='utf8'))
    properties=dict(line.split('=',1) for line in (server/'server.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
    with socket.socket() as sock:
        sock.settimeout(1)
        if sock.connect_ex(('127.0.0.1',int(properties.get('server-port',25565))))==0:raise RuntimeError('Stop the target server before preparing world migration')
    if config.get('chunk-system',{}).get('storage-type')!='linear':raise ValueError('This migration currently requires CE linear storage')
    cache=server/'plugins/CraftEngine/cache/custom_block_states.json';old=json.loads(cache.read_text(encoding='utf8'));new,remap,added=allocation(old,int(config['block']['serverside-blocks']))
    legacy={}
    for key,value in old.items():
        block,_,suffix=key.partition('[')
        if block in IDS:legacy[value]=(block,dict(pair.split('=',1) for pair in suffix.rstrip(']').split(',') if pair))
    updates={};counts={'ce_blocks':0,'native_palette_entries':0,'added_state_ids':len(added)}
    for world in server.glob('world*'):
        if not world.is_dir():continue
        recoveries={}
        for path in world.rglob('*.mca'):
            if path.parent.name!='region':continue
            original=path.read_bytes();recovered=recoveries.setdefault(path.parent.parent,{})
            after,count=native_region_bytes(original,remap,legacy,recovered);counts['native_palette_entries']+=count
            if after!=original:updates[path]=(original,after)
        linear_files={path for path in world.rglob('*.linear') if path.parent.name=='craftengine'}
        for dimension,recovered in recoveries.items():
            for cx,cz in recovered:linear_files.add(dimension/'craftengine'/f'r.{cx>>5}.{cz>>5}.linear')
        for path in linear_files:
            match=re.fullmatch(r'r\.(-?\d+)\.(-?\d+)\.linear',path.name)
            if not match:continue
            original=path.read_bytes() if path.exists() else None
            base=original if original is not None else struct.pack('>qBBI',-0x200812250269,3,6,0x721)+bytes(128)
            after,count=linear_bytes(base,int(match[1]),int(match[2]),recoveries.get(path.parent.parent));counts['ce_blocks']+=count
            if after!=base:updates[path]=(original,after)
    if new!=old:updates[cache]=(cache.read_bytes(),json.dumps(new,ensure_ascii=False,indent=2).encode())
    return updates,counts


def apply(server,backup,updates):
    for path,(before,after) in updates.items():
        if (path.read_bytes() if path.exists() else None)!=before:raise RuntimeError(f'Changed during migration: {path}')
        if before is not None:
            saved=backup/path.relative_to(server);saved.parent.mkdir(parents=True,exist_ok=True);saved.write_bytes(before)
    for path,(before,after) in updates.items():
        path.parent.mkdir(parents=True,exist_ok=True)
        tmp=path.with_name(path.name+'.grape-migration.tmp');tmp.write_bytes(after);tmp.replace(path)
        if path.read_bytes()!=after:raise RuntimeError(f'Write verification failed: {path}')


if __name__=='__main__':
    parser=argparse.ArgumentParser(__doc__);parser.add_argument('server',type=Path);parser.add_argument('--apply',action='store_true');args=parser.parse_args()
    updates,counts=prepare(args.server);report={**counts,'files':len(updates),'applied':args.apply}
    if args.apply:
        backup=args.server/'deployment-backups'/time.strftime('grape-compaction-%Y%m%d-%H%M%S');backup.mkdir(parents=True,exist_ok=False);apply(args.server.resolve(),backup,updates);report['backup']=str(backup)
        (backup/'report.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    print(json.dumps(report,ensure_ascii=True,indent=2))
