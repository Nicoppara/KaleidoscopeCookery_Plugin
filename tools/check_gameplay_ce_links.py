"""Verify compiled gameplay CE member references against each supported real API JAR set."""
import argparse
import os
import shutil
from pathlib import Path
from struct import unpack_from
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
PREFIX = 'net/momirealms/craftengine/'


def parse(data):
    offset = 8
    def u2():
        nonlocal offset
        value = unpack_from('>H', data, offset)[0]
        offset += 2
        return value
    pool = [None] * u2()
    i = 1
    while i < len(pool):
        tag = data[offset]
        offset += 1
        if tag == 1:
            length = u2()
            pool[i] = (tag, data[offset:offset + length].decode('utf8', errors='replace'))
            offset += length
        elif tag in (7, 8, 16, 19, 20):
            pool[i] = (tag, u2())
        elif tag in (9, 10, 11, 12, 17, 18):
            pool[i] = (tag, u2(), u2())
        elif tag in (3, 4):
            offset += 4
        elif tag in (5, 6):
            offset += 8
            i += 1
        elif tag == 15:
            offset += 3
        else:
            raise ValueError(f'Unknown class constant {tag}')
        i += 1
    def text(index):
        value = pool[index]
        return value[1] if value[0] == 1 else text(value[1])
    u2()
    name = text(u2())
    parent = u2()
    parents = ([text(parent)] if parent else []) + [text(u2()) for _ in range(u2())]
    members = set()
    for kind in ('field', 'method'):
        for _ in range(u2()):
            u2()
            members.add((kind, text(u2()), text(u2())))
            for _ in range(u2()):
                u2()
                length = unpack_from('>I', data, offset)[0]
                offset += 4 + length
    refs = []
    for value in pool:
        if value and value[0] in (9, 10, 11):
            owner = text(value[1])
            member = pool[value[2]]
            if owner.startswith(PREFIX) and '/libraries/' not in owner:
                refs.append((owner, 'field' if value[0] == 9 else 'method', text(member[1]), text(member[2])))
    return name, parents, members, refs


def check(version, java_home, paper_api):
    api = {}
    for path in (ROOT / '.tmp/ce-api' / version).glob('*.jar'):
        if path.name.endswith(('-sources.jar', '-javadoc.jar')):
            continue
        with ZipFile(path) as jar:
            for name in jar.namelist():
                if name.endswith('.class'):
                    parsed = parse(jar.read(name))
                    api[parsed[0]] = parsed
    # Include Java collection/base parents for inherited CE members such as ListTag.add().
    for source in (java_home / 'jmods/java.base.jmod', paper_api):
        with ZipFile(source) as jar:
            for name in jar.namelist():
                if name.endswith('.class') and (source == paper_api or name.startswith('classes/java/')):
                    parsed = parse(jar.read(name))
                    api[parsed[0]] = parsed
    def exists(owner, member, visited=None):
        visited = set() if visited is None else visited
        if owner in visited:
            return False
        visited.add(owner)
        entry = api.get(owner)
        if entry is None:
            # External Java/Bukkit superclass resolution is outside this CE API audit.
            return owner in ('java/lang/Object', 'java/lang/Enum') and member[1] in ('toString', 'equals', 'hashCode', 'getClass', 'name', 'ordinal')
        return member in entry[2] or any(exists(parent, member, visited) for parent in entry[1])
    failures = set()
    # Runtime-selected signatures do not appear as ordinary JVM method references.
    user = PREFIX + 'core/plugin/network/NetWorkUser'
    for method, variants in {
        'sendPacket': ('(Ljava/lang/Object;Z)V', '(Ljava/lang/Object;)V'),
        'sendPackets': ('(Ljava/util/List;Z)V', '([Ljava/lang/Object;)V'),
    }.items():
        if not any(exists(user, ('method', method, signature)) for signature in variants):
            failures.add(f'{user}.{method}: no supported signature')
    plugin = PREFIX + 'core/plugin/'
    executor = 'Ljava/util/concurrent/Executor;'
    future = 'Ljava/util/concurrent/CompletableFuture;'
    engine = plugin + 'CraftEngine'
    if not exists(engine, ('method', 'reloadPlugin', f'({executor}{executor}ZZ){future}')):
        options = plugin + 'ReloadOptions'
        builder = options + '$Builder'
        for owner, method, signature in (
            (engine, 'reloadPlugin', f'(L{options};){future}'),
            (options, 'builder', f'()L{builder};'),
            (builder, 'asyncExecutor', f'({executor})L{builder};'),
            (builder, 'syncExecutor', f'({executor})L{builder};'),
            (builder, 'reloadRecipe', f'(Z)L{builder};'),
            (builder, 'callEvent', f'(Z)L{builder};'),
            (builder, 'build', f'()L{options};'),
        ):
            if not exists(owner, ('method', method, signature)):
                failures.add(f'{owner}.{method}{signature}')
    count = 0
    series = version.split('-')[0].split('.')[:2]
    adapter = ROOT / 'compat/craftengine' / ('v' + '_'.join(series))
    if not (adapter / 'build/classes/java/main').is_dir():
        raise FileNotFoundError(f'Compile {adapter.name} before checking CE links')
    for project in (adapter, 'content-runtime', 'gameplay/cookery', 'gameplay/grilling', 'gameplay/tavern',
                    'gameplay/chinesefood', 'gameplay/worldliquor', 'gameplay/nether', 'gameplay/end'):
        for path in (ROOT / project / 'build/classes/java/main').rglob('*.class'):
            name, _, _, refs = parse(path.read_bytes())
            for owner, kind, member, descriptor in refs:
                count += 1
                if not exists(owner, (kind, member, descriptor)):
                    failures.add(f'{owner}.{member}{descriptor}')
    print(f'CE {version}: {count} references, {len(failures)} unresolved')
    for failure in sorted(failures)[:80]:
        print(failure)
    return not failures


if __name__ == '__main__':
    parser = argparse.ArgumentParser(__doc__)
    parser.add_argument('versions', nargs='*', default=['26.9.1', '26.10', '26.11', '26.12', '26.12.1'])
    parser.add_argument('--java-home', type=Path, default=Path(os.environ.get('JAVA_HOME') or Path(shutil.which('java')).resolve().parents[1]))
    parser.add_argument('--paper-api', type=Path, required=True)
    args = parser.parse_args()
    results = [check(version, args.java_home, args.paper_api) for version in args.versions]
    raise SystemExit(0 if all(results) else 1)
