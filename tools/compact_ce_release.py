"""Build compact CE and server ZIPs from the complete replacement ZIP. Requires Pillow."""
import json
import io
import hashlib
import re
import zipfile
from collections import defaultdict
from pathlib import Path
from PIL import Image

root = Path(__file__).resolve().parents[1] / 'build/distributions'
src = root / 'Kaleidoscope-Server-Replacement.zip'
prefix = 'plugins/CraftEngine/resources/'


def encode(obj):
    return json.dumps(obj, ensure_ascii=False, separators=(',', ':'), allow_nan=False).encode()


def png(data):
    with Image.open(io.BytesIO(data)) as im:
        if im.mode not in ('RGBA','RGB','P','LA','L') or im.info or im.is_animated:
            return data
        buf = io.BytesIO()
        im.save(buf, format='PNG', optimize=True)
        candidate = buf.getvalue()
        if len(candidate) >= len(data):
            return data
        with Image.open(io.BytesIO(candidate)) as check:
            assert check.size == im.size and check.convert('RGBA').tobytes() == im.convert('RGBA').tobytes()
        return candidate


def compact(files):
    result = dict(files)
    groups = defaultdict(list)
    for name, data in files.items():
        if not name.startswith(prefix):
            continue
        if name.endswith('.png'):
            result[name] = png(data)
        elif name.endswith(('.json','.mcmeta')):
            obj = json.loads(data)
            mini = encode(obj)
            if len(mini) < len(data):
                result[name] = mini
            if '/models/' not in name or not isinstance(obj,dict) or not obj.get('elements') or not obj.get('textures'):
                continue
            if not set(obj) <= {'textures','elements','display','ambientocclusion','gui_light','credit','groups','texture_size','format_version'}:
                continue
            textures = obj.pop('textures')
            folder, model = name.split('/models/',1)
            if not re.fullmatch(r'[a-z0-9_./-]+',model):
                continue
            groups[folder,tuple(sorted(textures)),encode(obj)].append((name,textures))
    shared = 0
    for (folder,keys,body), group in groups.items():
        if len(group)<2:
            continue
        # Keep a self-contained parent for this pack only, without default texture bindings.
        stem = 'dirges/shared/' + hashlib.sha256(body).hexdigest()[:16]
        path = folder+'/models/'+stem+'.json'
        parent = folder.rsplit('/',1)[1]+':'+stem
        children = {n:encode({'parent':parent,'textures':tx}) for n,tx in group}
        if sum(len(result[n])-len(child) for n,child in children.items()) < len(body)+500:
            continue
        assert path not in files and result.get(path,body)==body
        result[path]=body
        result.update(children)
        shared+=len(group)
    print('shared model children',shared)
    for name,data in files.items():
        if not name.endswith(('.json','.mcmeta')):
            continue
        after=json.loads(result[name])
        before=json.loads(data)
        if after != before and isinstance(after,dict) and after.get('parent','').split(':')[-1].startswith('dirges/shared/'):
            namespace,stem=after.pop('parent').split(':')
            folder=name.split('/models/')[0]
            assert folder.endswith('/'+namespace)
            after.update(json.loads(result[folder+'/models/'+stem+'.json']))
        assert after==before,name
    return result


def write(name, files):
    target=root/name
    with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as out:
        for n,data in files.items():
            out.writestr(n,data)
    with zipfile.ZipFile(target) as check:
        assert check.testzip() is None
        assert all(check.read(n)==data for n,data in files.items())
    print(name, target.stat().st_size, sum(map(len,files.values())))


if __name__=='__main__':
    with zipfile.ZipFile(src) as archive:
        files={n:archive.read(n) for n in archive.namelist() if not n.endswith('/')}
    result=compact(files)
    write('Kaleidoscope-CE-Compact.zip',{n:data for n,data in result.items() if n.startswith(prefix)})
    write('Kaleidoscope-Server-Compact.zip',result)
