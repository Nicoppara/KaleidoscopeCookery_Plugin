"""Isolated native-break, grape, sound, gallery and advancement regression checks."""
from pathlib import Path
from release_version import VERSION
import subprocess,zipfile,time,shutil,socket,sys,json,argparse,os
ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description="Run Tavern integration checks in an isolated Folia 26.2 server under build/.")
parser.add_argument('--server',type=Path,required=True)
parser.add_argument('--runtime',type=Path,required=True)
parser.add_argument('--java-home',type=Path,default=Path('D:/Java/jdk25'))
parser.add_argument('--generate-pack',action='store_true',help='Reload CE and generate the resource pack before the regression checks')
args=parser.parse_args();TARGET=args.server.resolve(strict=True);SOURCE=args.runtime.resolve(strict=True)
test_temp=Path('D:/code_home/kaleidoscope-smoke-tmp');test_temp.mkdir(parents=True,exist_ok=True)
test_env={**os.environ,'JAVA_TOOL_OPTIONS':'-Djava.io.tmpdir='+str(test_temp)}
props=dict(line.split('=',1) for line in (TARGET/'server.properties').read_text(encoding='utf8').splitlines() if '=' in line and not line.startswith('#'))
port=int(props.get('server-port','25565'))
assert TARGET.resolve().is_relative_to((ROOT/'build').resolve())
with socket.socket() as sock:
 if sock.connect_ex(('127.0.0.1',port))==0:raise SystemExit('Smoke server running')
classes=ROOT/'.tmp/tavern-sync-probe-classes';classes.mkdir(exist_ok=True)
cp=[next(p for p in (ROOT/'KaleidoscopeLib-Bukkit/api/build/libs').glob('*.jar') if 'sources' not in p.name),SOURCE/'versions/26.2/shiroha-26.2.jar',SOURCE/'plugins/craft-engine-paper-plugin-26.9.2.jar',*list((SOURCE/'libraries').rglob('*.jar')),*list((TARGET/'plugins').glob('*Advancement*.jar'))]
subprocess.run([str(args.java_home/'bin/javac.exe'),'-encoding','UTF-8','-cp',';'.join(map(str,cp)),'-d',str(classes),str(ROOT/'tests/integration/tavern/TavernSyncProbe.java')],check=True)
with zipfile.ZipFile(TARGET/'plugins/TavernSyncProbe.jar','w') as jar:
 for p in classes.rglob('*.class'):jar.write(p,p.relative_to(classes).as_posix())
 jar.writestr('plugin.yml','name: TavernSyncProbe\nversion: 1\nmain: TavernSyncProbe\napi-version: "1.21"\nfolia-supported: true\ndepend: [KaleidoscopeLib, UltimateAdvancementAPI]\ncommands:\n  tavernsyncprobe: {}\n')
with zipfile.ZipFile(ROOT/f'build/distributions/KaleidoscopeLib-modules-{VERSION}.zip') as bundle:
 for name in bundle.namelist():
  if name.startswith('plugins/') and not name.endswith('/'):
   p=TARGET/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(bundle.read(name))
shutil.copytree(ROOT/'build/catalog/kaleidoscope_tavern',TARGET/'plugins/CraftEngine/resources/kaleidoscope_tavern',dirs_exist_ok=True)
log=TARGET/'tavern-sync.log';command=[str(args.java_home/'bin/java.exe'),'-Xms512M','-Xmx2G','-jar',str(SOURCE/'shiroha-bundler-26.2-c2859037.jar'),'--nogui']
with log.open('w',encoding='utf8') as out:
 process=subprocess.Popen(command,cwd=TARGET,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True,encoding='utf8',env=test_env);start=time.monotonic();ready=None;sent=False;stop=None;generation=None;pack_generated=False
 while process.poll() is None:
  content=log.read_text(encoding='utf8',errors='replace');now=time.monotonic()
  if 'Done (' in content and ready is None:ready=now
  if ready and now-ready>12 and not sent:
   if args.generate_pack and generation is None:process.stdin.write('ce reload all\n');process.stdin.flush();generation=now
   if generation is not None:pack_generated='资源包压缩完成' in content or 'Resource pack zipped' in content
   if not args.generate_pack or pack_generated and now-generation>5:process.stdin.write('tavernsyncprobe\n');process.stdin.flush();sent=True
  if stop is None and ('TAVERN_SYNC_PASS' in content or 'TAVERN_SYNC_FAIL' in content or 'Error occurred while enabling' in content or 'Module loading failed' in content or now-start>180):process.stdin.write('stop\n');process.stdin.flush();stop=now
  if stop and now-stop>40:process.terminate();break
  time.sleep(1)
 process.wait(timeout=15)
content=log.read_text(encoding='utf8',errors='replace');lines=[l for l in content.splitlines() if 'PASS' in l or 'FAIL' in l or 'Exception' in l or 'Error occurred' in l or '[ERROR]' in l]
report={'exit':process.returncode,'results':lines,'log':str(log),'pack_generated':pack_generated}
(ROOT/'build/tavern-content-smoke-report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
print(json.dumps(report,ensure_ascii=True),flush=True)
if process.returncode or 'TAVERN_SYNC_PASS' not in content or 'TAVERN_SYNC_FAIL' in content or args.generate_pack and not pack_generated:raise SystemExit(1)
