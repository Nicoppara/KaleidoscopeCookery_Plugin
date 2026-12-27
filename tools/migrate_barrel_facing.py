"""Align barrels with taps installed on the old, visually reversed front; preserve all brewing NBT."""
import argparse,copy,json,re,socket,time
from pathlib import Path
import nbtlib as n
from ce_yaml import load
from migrate_grape_states import indices,packed_indices,linear_bytes,native_region_bytes,state_key,apply

NS='kaleidoscope_tavern:'
VECTORS={'north':(0,-1),'east':(1,0),'south':(0,1),'west':(-1,0)}
OPPOSITE={'north':'south','east':'west','south':'north','west':'east'}


def collect(tag,cx,cz,blocks):
    for section in tag.get('sections',[]):
        states=section.get('block_states',{});palette=states.get('palette',[])
        wanted={i:row for i,row in enumerate(palette) if str(row.get('id','')) in {NS+'barrel',NS+'barrel_part',NS+'tap'}}
        if not wanted:continue
        for i,slot in enumerate(indices(palette,states.get('data',[]))):
            if slot in wanted:blocks[(cx*16+(i&15),int(section['y'])*16+(i>>8),cz*16+((i>>4)&15))]=wanted[slot]
    return 0


def plan(blocks):
    targets={}
    for pos,row in blocks.items():
        props=row.get('properties',{});part=str(props.get('part',''));old=str(props.get('facing',''))
        if str(row.get('id',''))!=NS+'barrel' or part not in {'root_open','root_closed'} or old not in VECTORS:continue
        new=OPPOSITE[old];x,y,z=pos
        def tap(face):
            ax,az=VECTORS[face];return blocks.get((x+ax*2,y+1,z+az*2))
        back=tap(new);front=tap(old)
        # Leave working/ambiguous setups alone; repair only a reversed, correctly mounted tap.
        if back is None or str(back.get('id',''))!=NS+'tap' or str(back.get('properties',{}).get('facing',''))!=new:continue
        if front is not None and str(front.get('id',''))==NS+'tap':continue
        complete=True
        for layer in range(3):
            for row_index in range(3):
                for col in range(3):
                    if (layer,row_index,col)==(0,1,1):continue
                    shell=blocks.get((x+col-1,y+layer,z+row_index-1),{})
                    if str(shell.get('id',''))!=NS+'barrel_part' or str(shell.get('properties',{}).get('part',''))!=f'part_{layer}_{row_index*3+col}':complete=False
        if complete:targets[pos]=(old,new,part)
    return targets


def replace_at(states,values,index,replacement):
    palette=states['palette']
    try:slot=palette.index(replacement)
    except ValueError:slot=len(palette);palette.append(replacement)
    values[index]=slot


def fix_ce(tag,cx,cz,targets):
    count=0
    for section in tag.get('sections',[]):
        y=int(section['y']);local={pos:value for pos,value in targets.items() if (pos[0]//16,pos[1]//16,pos[2]//16)==(cx,y,cz)}
        if not local:continue
        states=section['block_states'];values=indices(states['palette'],states.get('data',[]));dirty=False
        for pos,(old,new,part) in local.items():
            index=((pos[1]&15)<<8)|((pos[2]&15)<<4)|(pos[0]&15);row=states['palette'][values[index]]
            if str(row.get('id',''))!=NS+'barrel' or str(row.get('properties',{}).get('part',''))!=part:raise ValueError(f'CE barrel changed at {pos}')
            face=str(row['properties']['facing'])
            if face==new:continue
            if face!=old:raise ValueError(f'CE barrel facing changed at {pos}')
            replacement=copy.deepcopy(row);replacement['properties']['facing']=n.String(new)
            replace_at(states,values,index,replacement);count+=1;dirty=True
        if dirty:states['data']=packed_indices(values,len(states['palette']))
    return count


def fix_native(tag,targets):
    root=tag.get('Level',tag);cx,cz=int(root['xPos']),int(root['zPos']);count=0
    for section in root.get('sections',root.get('Sections',[])):
        y=int(section.get('Y',section.get('y')))
        local={pos:value for pos,value in targets.items() if (pos[0]//16,pos[1]//16,pos[2]//16)==(cx,y,cz)}
        if not local:continue
        states=section['block_states'];values=indices(states['palette'],states.get('data',[]));dirty=False
        for pos,(before,after) in local.items():
            index=((pos[1]&15)<<8)|((pos[2]&15)<<4)|(pos[0]&15);row=states['palette'][values[index]]
            current=str(row['Name'])
            if current==after:continue
            if current!=before:raise ValueError(f'Native barrel changed at {pos}: {current}')
            replacement=copy.deepcopy(row);replacement['Name']=n.String(after)
            replace_at(states,values,index,replacement);count+=1;dirty=True
        if dirty:states['data']=packed_indices(values,len(states['palette']))
    return count


def prepare(server):
    server=server.resolve(strict=True)
    properties=dict(line.split('=',1) for line in (server/'server.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
    with socket.socket() as sock:
        sock.settimeout(1)
        if sock.connect_ex(('127.0.0.1',int(properties.get('server-port',25565))))==0:raise RuntimeError('Stop the server before repairing barrel directions')
    definition=load((server/'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/appliance/workstations.yml').read_text(encoding='utf8'))
    appearances=definition['blocks'][NS+'barrel']['states']['appearances']
    updates={};report={'barrels':[],'ce_roots':0,'native_roots':0}
    # Once the corrected renderer is installed, never apply the old-layout repair again.
    if any(appearances[face+'_'+pose]['entity_renderer']['yaw']!=yaw for face,yaw in [('north',0),('east',90),('south',180),('west',270)] for pose in ['false','true']):return updates,report
    cache=json.loads((server/'plugins/CraftEngine/cache/custom_block_states.json').read_text(encoding='utf8'))
    dimensions={path.parent for world in server.glob('world*') if world.is_dir() for path in world.rglob('r.*.*.linear') if path.parent.name=='craftengine'}
    for dimension in sorted(dimensions):
        regions={};blocks={}
        for path in sorted(dimension.glob('r.*.*.linear')):
            match=re.fullmatch(r'r\.(-?\d+)\.(-?\d+)\.linear',path.name)
            if not match:continue
            original=path.read_bytes();rx,rz=map(int,match.groups());regions[path]=(original,rx,rz)
            linear_bytes(original,rx,rz,migrate=lambda tag,cx,cz,_:collect(tag,cx,cz,blocks))
        targets=plan(blocks)
        if not targets:continue
        for path,(original,rx,rz) in regions.items():
            after,count=linear_bytes(original,rx,rz,migrate=lambda tag,cx,cz,_:fix_ce(tag,cx,cz,targets))
            if count:updates[path]=(original,after);report['ce_roots']+=count
        native={pos:tuple('craftengine:custom_'+str(cache[state_key(NS+'barrel',{'facing':face,'part':part})]) for face in [old,new]) for pos,(old,new,part) in targets.items()}
        for rx,rz in sorted({(pos[0]//512,pos[2]//512) for pos in native}):
            path=dimension.parent/'region'/f'r.{rx}.{rz}.mca';original=path.read_bytes()
            after,count=native_region_bytes(original,native,migrate=fix_native)
            if count:updates[path]=(original,after);report['native_roots']+=count
        report['barrels'] += [{'dimension':str(dimension.relative_to(server)),'pos':pos,'from':old,'to':new} for pos,(old,new,part) in targets.items()]
    if report['ce_roots']!=len(report['barrels']) or report['native_roots']!=len(report['barrels']):raise ValueError('CE and native barrel repair counts disagree')
    return updates,report


if __name__=='__main__':
    parser=argparse.ArgumentParser(__doc__);parser.add_argument('server',type=Path);parser.add_argument('--apply',action='store_true');args=parser.parse_args()
    updates,report=prepare(args.server);report.update(files=len(updates),applied=args.apply)
    if args.apply:
        backup=args.server/'deployment-backups'/time.strftime('barrel-facing-%Y%m%d-%H%M%S');backup.mkdir(parents=True,exist_ok=False)
        apply(args.server.resolve(),backup,updates);report['backup']=str(backup)
        (backup/'report.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    print(json.dumps(report,ensure_ascii=True,indent=2))
