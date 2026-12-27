"""Install only the reviewed lazy-path-cache fix, after the server has stopped."""
from datetime import datetime
from pathlib import Path
from release_version import VERSION
from zipfile import ZipFile
import argparse
import hashlib
import json
import shutil
import socket

ROOT=Path(__file__).resolve().parents[1]
JARS=(f'plugins/KaleidoscopeLib-{VERSION}.jar',f'plugins/KaleidoscopeLib/modules/KaleidoscopeGrillingModule-{VERSION}.jar')


def prepare():
    stage=ROOT/'build/oil-cache-fix'
    with ZipFile(ROOT/f'build/distributions/KaleidoscopeLib-modules-{VERSION}.zip') as archive:
        for name in JARS:
            target=stage/name
            target.parent.mkdir(parents=True,exist_ok=True)
            target.write_bytes(archive.read(name))
    return stage


def install(server):
    server=server.resolve(strict=True)
    properties=dict(line.split('=',1) for line in (server/'server.properties').read_text(encoding='utf8').splitlines()
                    if '=' in line and not line.startswith('#'))
    with socket.socket() as sock:
        sock.settimeout(1)
        if sock.connect_ex(('127.0.0.1',int(properties.get('server-port','25565'))))==0:
            raise RuntimeError('Stop the server before replacing the injected native bridge')
    stage=prepare()
    backup=server/'deployment-backups'/('oil-cache-fix-'+datetime.now().strftime('%Y%m%d-%H%M%S'))
    before={path:path.read_bytes() for path in (server/'plugins/CraftEngine/cache').glob('*block_states.json')}
    report={'backup':str(backup),'files':{}}
    for name in JARS:
        source=stage/name;target=server/name
        old=backup/name;old.parent.mkdir(parents=True,exist_ok=True)
        if target.exists():shutil.copy2(target,old)
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(source,target)
        assert target.read_bytes()==source.read_bytes(),name
        report['files'][name]=hashlib.sha256(target.read_bytes()).hexdigest()
    assert all(path.read_bytes()==data for path,data in before.items()), 'CE state caches changed'
    report['ce_caches_unchanged']=True
    (backup/'report.json').write_text(json.dumps(report,indent=2),encoding='utf8')
    return report


if __name__=='__main__':
    parser=argparse.ArgumentParser(__doc__)
    parser.add_argument('--server',type=Path)
    args=parser.parse_args()
    print(json.dumps(install(args.server) if args.server else {'stage':str(prepare())},indent=2))
