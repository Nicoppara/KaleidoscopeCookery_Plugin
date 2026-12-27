"""Check the built module ZIP and all embedded adapters without starting a server."""
from pathlib import Path
from release_version import VERSION
from io import BytesIO
from zipfile import ZipFile
import argparse
import json
import re

from ce_yaml import load
from generate_recipe_previews import expand_instance


def effect_images(text):
    config = load(text)
    images = dict(config.get('images', {}))
    for section, factory in config.items():
        if not section.startswith('config_factory#') or 'images' not in factory['blueprint']:
            continue
        for row in factory['instances']:
            for key, image in expand_instance(factory['blueprint']['images'], row).items():
                if key in images:
                    raise ValueError(f'Duplicate image {key}')
                images[key] = image
    return images


ROOT = Path(__file__).resolve().parents[1]
FORBIDDEN = ('net/minecraft/', 'org/bukkit/', 'net/momirealms/craftengine/', 'net/momirealms/antigrieflib/')


PACKS = {
    'cookery': 'kaleidoscopecookery', 'grilling': 'kaleidoscope_grilling', 'tavern': 'kaleidoscope_tavern',
    'chinesefood': 'kaleidoscope_chinesefood', 'nether': 'kaleidoscope_nether',
    'end': 'kaleidoscope_end', 'worldliquor': 'kaleidoscope_world_liquor',
}
NATIVE_MODULES = {'cookery', 'grilling', 'tavern', 'end', 'nether', 'worldliquor'}


def verify(path):
    module_ids = set()
    report = {'distribution': str(path), 'jars': 0, 'classes': 0, 'adapters': {}}

    def archive(label, payload):
        report['jars'] += 1
        with ZipFile(BytesIO(payload)) as jar:
            client_mod = label.startswith('client-mods/')
            for name in jar.namelist():
                assert 'v1_21_R1' not in name, f'{label}: removed Minecraft adapter {name}'
                if name.endswith('.class'):
                    assert not name.startswith(FORBIDDEN), f'{label}: bundled server/dependency implementation {name}'
                    assert not any(value in name.lower() for value in ('fluidcore', 'fluidservice', 'modulefluids')), f'{label}: stale FluidCore class {name}'
                    code = jar.read(name)
                    assert code[:4] == b'\xca\xfe\xba\xbe', f'{label}: invalid class {name}'
                    modern_native = '/adapters/' in label and '/ce/' not in label and ('v26_' in label or '/adapters/KaleidoscopeLib-' in label)
                    if 'CookeryModule' in label:
                        assert '/nms/v' not in name, f'{label}: duplicate kitchen native class {name}'
                    multi_release = name.startswith('META-INF/versions/')
                    if client_mod:
                        assert int.from_bytes(code[6:8], 'big') <= 69, f'{label}: Java 25 cannot load {name}'
                        assert name.startswith(('net/kaleidoscope/client/', 'net/kaleidoscope/lib/api/client/EffectHudPacket', 'net/kaleidoscope/lib/api/client/TipsyMotion', 'net/kaleidoscope/lib/api/client/PreviewPacket')) or name in {
                            'net/kaleidoscope/lib/api/client/FriendsDrinkPacket.class',
                            'net/kaleidoscope/lib/api/client/FriendsDrinkPacket$Target.class',
                            'net/kaleidoscope/lib/api/client/FastBlockRender.class',
                            'net/kaleidoscope/lib/api/client/ClientProtocol.class',
                            'net/kaleidoscope/lib/api/client/OilSection.class'}, name
                    elif not (modern_native or multi_release):
                        assert int.from_bytes(code[6:8], 'big') <= 65, f'{label}: Java 21 cannot load {name}'
                    report['classes'] += 1
                elif name.endswith('.jar'):
                    if name.startswith('adapters/'):
                        category = name.split('/')[1] if name.count('/') > 1 else 'native'
                        report['adapters'][category] = report['adapters'].get(category, 0) + 1
                    archive(label + '!/' + name, jar.read(name))
            if label == f'plugins/KaleidoscopeLib-{VERSION}.jar':
                plugin = jar.read('plugin.yml').decode('utf8')
                assert f"version: '{VERSION}'" in plugin, 'Host version mismatch'
                assert "api-version: '1.21.2'" in plugin, 'Unexpected minimum server version'
                assert 'FluidCore' not in plugin, 'Unexpected FluidCore dependency'
            elif client_mod:
                metadata = json.loads(jar.read('fabric.mod.json'))
                assert metadata['version'] == VERSION, 'Client version mismatch'
                assert 'net/kaleidoscope/lib/api/client/ClientProtocol.class' in jar.namelist()
                assert metadata['id'] == 'kaleidoscope_effect_hud' and metadata['environment'] == 'client'
                assert metadata['depends']['minecraft'] == '26.2'
                assert 'plugin.yml' not in jar.namelist() and 'kaleidoscope-module.properties' not in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/EffectHudPacket.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/TipsyMotion.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/PreviewPacket.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/FriendsDrinkPacket.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/FriendsDrinkPacket$Target.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/FastBlockRender.class' in jar.namelist()
                assert 'net/kaleidoscope/lib/api/client/OilSection.class' in jar.namelist()
                for entrypoint in metadata['entrypoints']['client']:
                    assert entrypoint.replace('.', '/') + '.class' in jar.namelist()
                for config in metadata['mixins']:
                    mixins = json.loads(jar.read(config))
                    package = mixins['package'].replace('.', '/')
                    for mixin in mixins['client']:
                        assert f'{package}/{mixin}.class' in jar.namelist()
            elif label.startswith('plugins/KaleidoscopeLib/modules/'):
                metadata = dict(line.split('=', 1) for line in jar.read('kaleidoscope-module.properties').decode('utf8').splitlines() if '=' in line)
                assert metadata['version'] == VERSION and label.endswith(f'-{VERSION}.jar'), label
                assert metadata['java'] == '21', (label, metadata)
                assert metadata['minecraft.min'] == '1.21.2', (label, metadata)
                assert metadata['minecraft.max'] == '26.4.1', (label, metadata)
                assert 'datapack.zip' not in jar.namelist(), f'{label}: embedded datapacks are disabled'
                module = metadata['id']
                assert module in PACKS and module not in module_ids, (label, module)
                module_ids.add(module)
                expected = set() if module == 'cookery' else {'cookery'}
                if module == 'worldliquor':
                    expected.add('tavern')
                assert set(filter(None, metadata.get('depends', '').split(','))) == expected, metadata
                if module != 'cookery':
                    assert metadata['namespace'] == PACKS[module], metadata
                native = 'native_resources' in metadata.get('capabilities', '').split(',')
                assert native == (module in NATIVE_MODULES), metadata
                if native:
                    index = jar.read('native-content/index.txt').decode('utf8').splitlines()
                    actual = {n.removeprefix('native-content/') for n in jar.namelist()
                              if n.startswith('native-content/') and n.endswith('.json')}
                    assert index and len(set(index)) == len(index) and actual == set(index), (module, actual ^ set(index))
                    for entry in index:
                        assert re.fullmatch(r'[a-z0-9_./-]+[.]json', entry) and '..' not in entry, entry
                        value = json.loads(jar.read('native-content/' + entry))
                        assert isinstance(value, dict), (module, entry)
                    report.setdefault('native_resources', {})[module] = len(index)

    with ZipFile(path) as bundle:
        jars = [name for name in bundle.namelist() if name.endswith('.jar')]
        assert f'plugins/KaleidoscopeLib-{VERSION}.jar' in jars, 'Host plugin missing'
        modules = [name for name in jars if name.startswith('plugins/KaleidoscopeLib/modules/')]
        assert len(modules) == len(PACKS), f'Expected seven modules: {modules}'
        clients = [name for name in jars if name.startswith('client-mods/')]
        assert len(clients) == 1, f'Expected one Fabric client mod: {clients}'
        names = set(bundle.namelist())
        assert not any(name.startswith('plugins/CraftEngine/') for name in names), 'Content packs must be copied manually'
        report['content_files'] = {}
        effects = set()
        required = set()
        translations = {lang: set() for lang in ('zh_cn', 'en_us')}
        fonts = {}
        for module, namespace in PACKS.items():
            folder = 'content-pack-patches' if module == 'cookery' else 'content-packs'
            prefix = f'{folder}/{namespace}/'
            pack = bundle.read(prefix + 'pack.yml').decode('utf8')
            assert re.search(rf'^namespace:\s*{namespace}\s*$', pack, re.MULTILINE), (module, pack)
            assert any(name.startswith(prefix + 'configuration/') and name.endswith('.yml') for name in names)
            report['content_files'][module] = sum(name.startswith(prefix) and not name.endswith('/') for name in names)
            for lang, keys in translations.items():
                entries = json.loads(bundle.read(prefix + f'resourcepack/assets/{namespace}/lang/{lang}.json'))
                keys.update(key for key, value in entries.items() if value and key.startswith('effect.'))
            if module not in ('chinesefood', 'worldliquor'):
                profiles = bundle.read(prefix + 'configuration/effect/food_effects.yml').decode('utf8')
                required.update('effect.' + effect.replace(':', '.') for effect in
                                re.findall(r'\beffect:\s*(kaleidoscope[a-z_]*:[a-z0-9_]+)', profiles))
            if module != 'chinesefood':
                font_path, = [name for name in names if name.startswith(prefix + 'configuration/') and name.endswith('/effect_icons.yml')]
                fonts[namespace] = effect_images(bundle.read(font_path))
                status = f'{namespace}:status/{namespace}/'
                icons = [key.removeprefix(status) for key in fonts[namespace] if key.startswith(status)]
                assert icons and len(set(icons)) == len(icons), (module, icons)
                effects.update(f'effect.{namespace}.{icon}' for icon in icons)
        for lang, keys in translations.items():
            assert not required - keys, (lang, sorted(required - keys))
        assert not required - effects, ('Missing food effect icons', sorted(required - effects))
        report['profile_effects'] = len(required)
        for name in ('cookery.yml', 'grilling_bowls.yml', 'source_cooking.yml'):
            assert f'content-packs/kaleidoscope_grilling/configuration/compat/{name}' in names
            assert f'content-packs/kaleidoscope_grilling/compat/{name}' not in names
        patch='content-pack-patches/kaleidoscopecookery/configuration/furniture/teapot.yml'
        assert patch in names, 'Manual kitchen carrier patch missing'
        assert 'kaleidoscope:thin_entity_carrier' in bundle.read(patch).decode('utf8')
        for key in sorted(effects):
            _, namespace, effect = key.split('.', 2)
            folder = 'content-pack-patches' if namespace == 'kaleidoscopecookery' else 'content-packs'
            prefix = f'{folder}/{namespace}/'
            font = fonts[namespace]
            assert font[f'{namespace}:status/{namespace}/{effect}']['file'] == f'{namespace}:mob_effect/{effect}.png', key
            icon = bundle.read(prefix + f'resourcepack/assets/{namespace}/textures/mob_effect/{effect}.png')
            assert icon.startswith(b'\x89PNG\r\n\x1a\n') and icon[16:24] == (18).to_bytes(4, 'big') * 2, key
        report['effect_icons'] = len(effects)
        assert 'tools/install_directional_pack_update.py' in names
        for name in jars:
            archive(name, bundle.read(name))
    assert module_ids == set(PACKS), module_ids
    assert report['adapters'] == {'native': 3, 'ce': 8, 'player': 10, 'gameplay': 10, 'integrations': 1, 'runtime': 1}, report
    return report


if __name__ == '__main__':
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument('zip', nargs='?', type=Path, default=ROOT / f'build/distributions/KaleidoscopeLib-modules-{VERSION}.zip')
    print(json.dumps(verify(parser.parse_args().zip), ensure_ascii=True, indent=2))
