"""Manually install the directional-render update on a stopped test server."""
from datetime import datetime
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import socket

ROOT = Path(__file__).resolve().parents[1]
SHARED_WIRE = 'lower_tripwire[id=kaleidoscope:thin_entity_carrier]'
LAMP_IDS = ('bell_pendant_lamp','yellow_pendant_lamp','blue_pendant_lamp')
RETIRED = {
    'kaleidoscopecookery:teacup_coaster',
    'kaleidoscope_grilling:grill',
    'kaleidoscope_tavern:tap',
    *('kaleidoscope_tavern:'+name for name in LAMP_IDS),
}
FILES = {
    'kaleidoscopecookery/configuration/furniture/teapot.yml': 'catalog/cookery/features/tea/furniture.teapot.yml',
    'kaleidoscope_grilling/configuration/appliance/workstations.yml': 'catalog/grilling/features/grill/appliance.workstations.yml',
    'kaleidoscope_grilling/configuration/display/directional_models.yml': 'catalog/grilling/features/grill/display.directional_models.yml',
    'kaleidoscope_tavern/configuration/appliance/workstations.yml': 'catalog/tavern/features/cellar/appliance.workstations.yml',
    'kaleidoscope_tavern/configuration/furniture/decorations.yml': 'catalog/tavern/features/interior/furniture.decorations.yml',
    'kaleidoscope_tavern/configuration/display/directional_models.yml': 'catalog/tavern/features/cellar/display.directional_models.yml',
}


def retired(key):
    return key.split('[appearance=', 1)[0] in RETIRED


def migrate_visuals(cached):
    """Reuse a retired lower wire; never reassign another block's texture slot."""
    removed = {key:value for key,value in cached.items() if retired(key)}
    result = {key:value for key,value in cached.items() if key not in removed}
    if SHARED_WIRE not in result:
        carrier = next((value for value in removed.values()
                        if value.startswith('minecraft:tripwire[') and 'attached=true' in value), None)
        if carrier is not None:
            if carrier in result.values():
                raise ValueError('Retired carrier is still owned by another appearance')
            result[SHARED_WIRE] = carrier
    return result, removed


def source_file(relative, source):
    repository = ROOT/source
    if repository.is_file():
        return repository
    folder = 'content-pack-patches' if relative.startswith('kaleidoscopecookery/') else 'content-packs'
    return ROOT/folder/relative


def install(server):
    server = server.resolve(strict=True)
    properties = dict(line.split('=',1) for line in (server/'server.properties').read_text(encoding='utf8').splitlines()
                      if '=' in line and not line.startswith('#'))
    port = int(properties.get('server-port','25565'))
    try:
        with socket.create_connection(('127.0.0.1',port), timeout=1):
            raise RuntimeError(f'Stop this server before installation (port {port} is listening)')
    except (ConnectionRefusedError, TimeoutError):
        pass
    ce = server/'plugins/CraftEngine'
    cache = ce/'cache/visual_block_states.json'
    visual = json.loads(cache.read_text(encoding='utf8')) if cache.exists() else {}
    migrated,removed = migrate_visuals(visual)
    states = ce/'cache/custom_block_states.json'
    state_bytes = states.read_bytes() if states.exists() else None
    backup = server/'deployment-backups'/('directional-render-'+datetime.now().strftime('%Y%m%d-%H%M%S'))
    backup.mkdir(parents=True, exist_ok=False)
    targets = [(source_file(name,source),ce/'resources'/name) for name,source in FILES.items()]
    for source,target in targets:
        if not source.is_file():
            raise FileNotFoundError(source)
        if target.is_file():
            saved = backup/target.relative_to(server)
            saved.parent.mkdir(parents=True,exist_ok=True)
            shutil.copy2(target,saved)
    if cache.exists():
        saved=backup/cache.relative_to(server)
        saved.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(cache,saved)
    for source,target in targets:
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(source,target)
    if migrated != visual:
        cache.parent.mkdir(parents=True,exist_ok=True)
        cache.write_text(json.dumps(migrated,separators=(',',':')),encoding='utf8')
    assert (states.read_bytes() if states.exists() else None) == state_bytes, 'Server state IDs changed'
    report={'backup':str(backup),'copied':len(targets),'retired_visual_entries':len(removed),
            'shared_carrier':migrated.get(SHARED_WIRE),'server_state_sha256':hashlib.sha256(state_bytes or b'').hexdigest()}
    (backup/'report.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    return report


if __name__ == '__main__':
    parser=argparse.ArgumentParser(__doc__)
    parser.add_argument('server',type=Path)
    parser.add_argument('--apply',action='store_true',required=True,help='Explicit manual file installation')
    print(json.dumps(install(parser.parse_args().server),indent=2))
