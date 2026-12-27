"""Manually copy the furniture update to a stopped server, preserving CE state IDs."""
from datetime import datetime
from pathlib import Path
from release_version import VERSION
from zipfile import ZipFile
import argparse, hashlib, json, shutil, socket

ROOT=Path(__file__).resolve().parents[1]


def tavern_asset(path):
    return 'catalog/tavern/assets/' + path.removeprefix('resourcepack/assets/')


FILES={
    f'plugins/KaleidoscopeLib-{VERSION}.jar':None,
    f'plugins/KaleidoscopeLib/modules/KaleidoscopeGrillingModule-{VERSION}.jar':None,
    f'plugins/KaleidoscopeLib/modules/KaleidoscopeTavernModule-{VERSION}.jar':None,
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/appliance/workstations.yml':'catalog/grilling/features/grill/appliance.workstations.yml',
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/appliance/big_vat.yml':'catalog/grilling/features/pantry/appliance.big_vat.yml',
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/appliance/oil_press.yml':'catalog/grilling/features/pantry/appliance.oil_press.yml',
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/appliance/oil_pot.yml':'catalog/grilling/features/pantry/appliance.oil_pot.yml',
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/appliance/skewer_plate.yml':'catalog/grilling/features/skewers/appliance.skewer_plate.yml',
    'plugins/CraftEngine/resources/kaleidoscope_grilling/configuration/crop/crops.yml':'catalog/grilling/features/orchard/crop.crops.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/appliance/workstations.yml':'catalog/tavern/features/cellar/appliance.workstations.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/appliance/tap_collision.yml':'catalog/tavern/features/mixology/appliance.tap_collision.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/appliance/drinks.yml':'catalog/tavern/features/mixology/appliance.drinks.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/appliance/string_lights.yml':'catalog/tavern/features/lighting/appliance.string_lights.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/furniture/decorations.yml':'catalog/tavern/features/interior/furniture.decorations.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/furniture/legacy_decorations.yml':'catalog/tavern/features/interior/furniture.legacy_decorations.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/display/seat_furniture_models.yml':'catalog/tavern/features/interior/display.seat_furniture_models.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/item/items.yml':'catalog/tavern/features/index/item.items.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/display/stool_bodies.yml':'catalog/tavern/features/interior/display.stool_bodies.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/crop/crops.yml':'catalog/tavern/features/vineyard/crop.crops.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/display/grape_models.yml':'catalog/tavern/features/vineyard/display.grape_models.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/display/painting_models.yml':'catalog/tavern/features/signage/display.painting_models.yml',
    'plugins/CraftEngine/resources/kaleidoscope_tavern/configuration/item/tap_break.yml':'catalog/tavern/features/mixology/item.tap_break.yml',
}
for variant in ['close','open']:
    for index in range(10):
        asset=f'resourcepack/assets/kaleidoscope_tavern/models/block/brew/tap/break/{variant}_{index}.json'
        FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
for language in ['en_us','ja_jp','ru_ru','zh_cn']:
    asset=f'resourcepack/assets/kaleidoscope_tavern/lang/{language}.json'
    FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
for name in ['bfxm','bmt','ch','cha','chen','dream','qxxy','rabbit']:
    for asset in [f'resourcepack/assets/kaleidoscope_tavern/models/item/{name}_painting.json',
                  f'resourcepack/assets/kaleidoscope_tavern/models/block/deco/painting/{name}.json',
                  f'resourcepack/assets/kaleidoscope_tavern/textures/block/deco/painting/{"fbxm" if name=="bfxm" else name}.png']:
        FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
asset='resourcepack/assets/kaleidoscope_tavern/models/block/deco/painting/base.json'
FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
asset='resourcepack/assets/kaleidoscope_tavern/textures/entity/tap_carrier.png'
FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
for name in [*(f'body_{i}' for i in range(12)),'close_0','open_r1_0','open_r2_0','interior']:
    asset=f'resourcepack/assets/kaleidoscope_tavern/models/item/ported/barrel/{name}.json'
    FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)
for name in ['bone_0','bone_1','cube_r1_0','cube_r1_1']:
    asset=f'resourcepack/assets/kaleidoscope_tavern/models/item/ported/bar_stool/{name}.json'
    FILES['plugins/CraftEngine/resources/kaleidoscope_tavern/'+asset]=tavern_asset(asset)

def contents():
    archive=ROOT/f'build/distributions/KaleidoscopeLib-modules-{VERSION}.zip'
    if not archive.is_file():
        result={}
        for name,source in FILES.items():
            if source is None:result[name]=(ROOT/name).read_bytes()
            elif (ROOT/source).is_file():result[name]=(ROOT/source).read_bytes()
            else:
                relative=name.split('/resources/',1)[1]
                result[name]=(ROOT/'content-packs'/relative).read_bytes()
        return result
    with ZipFile(archive) as bundle:
        return {name:bundle.read(name) if source is None else (ROOT/source).read_bytes() for name,source in FILES.items()}

def stage():
    path=ROOT/'build/furniture-update';path.mkdir(parents=True,exist_ok=True)
    for name,data in contents().items():
        target=path/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
    return path

def install(server):
    server=server.resolve(strict=True)
    props=dict(line.split('=',1) for line in (server/'server.properties').read_text(encoding='utf8').splitlines() if '=' in line and not line.startswith('#'))
    with socket.socket() as sock:
        sock.settimeout(1)
        if sock.connect_ex(('127.0.0.1',int(props.get('server-port','25565'))))==0:raise RuntimeError('Stop the server before replacing modules and CE configuration')
    before={path:path.read_bytes() for path in (server/'plugins/CraftEngine/cache').glob('*block_states.json')}
    from migrate_grape_states import prepare, apply
    migrations,migration_report=prepare(server)
    payload=contents()
    for path,(old,new) in migrations.items():
        if path in before and old!=new:raise RuntimeError('Existing CE state cache must stay unchanged; migration needs a matching installed baseline')
    backup=server/'deployment-backups'/('furniture-update-'+datetime.now().strftime('%Y%m%d-%H%M%S'))
    backup.mkdir(parents=True,exist_ok=False)
    report={'backup':str(backup),'files':{},'grape_migration':migration_report}
    apply(server,backup,migrations)
    for name,data in payload.items():
        target=server/name;saved=backup/name
        if target.exists():saved.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,saved)
        target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
        assert target.read_bytes()==data
        report['files'][name]=hashlib.sha256(data).hexdigest()
    assert all(path.read_bytes()==data for path,data in before.items()),'Existing CE state cache IDs changed'
    report['ce_caches_unchanged']=True
    (backup/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
    return report

if __name__=='__main__':
    parser=argparse.ArgumentParser(__doc__);parser.add_argument('--server',type=Path);args=parser.parse_args()
    print(json.dumps(install(args.server) if args.server else {'stage':str(stage())},ensure_ascii=True,indent=2))
