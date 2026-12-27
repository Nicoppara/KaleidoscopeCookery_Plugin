"""Check taps, bottling and drink protection in an isolated Folia server."""
from pathlib import Path
from release_version import VERSION
import subprocess,zipfile,time,shutil,socket,sys,json,argparse,os
ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description="Run tavern integration checks in an isolated Folia 26.2 server under build/.")
parser.add_argument('--server',type=Path,required=True)
parser.add_argument('--runtime',type=Path,required=True)
parser.add_argument('--java-home',type=Path,default=Path('D:/Java/jdk25'))
parser.add_argument('--generate-pack',action='store_true',help='Reload CE and generate the resource pack before the regression checks')
parser.add_argument('--distribution',type=Path,default=ROOT/f'build/distributions/KaleidoscopeLib-modules-{VERSION}.zip')
markers={'BarrelTapProbe':'BARREL_TAP','TapMechanicsProbe':'TAP_MECHANICS','DrinkProtectionProbe':'DRINK_GUARD'}
parser.add_argument('--probe',choices=markers,default='BarrelTapProbe')
args=parser.parse_args();TARGET=args.server.resolve(strict=True);SOURCE=args.runtime.resolve(strict=True)
probe=args.probe;command_name=probe.lower();marker=markers[probe]
test_temp=Path('D:/code_home/kaleidoscope-smoke-tmp');test_temp.mkdir(parents=True,exist_ok=True)
test_env={**os.environ,'JAVA_TOOL_OPTIONS':'-Djava.io.tmpdir='+str(test_temp)}
props=dict(line.split('=',1) for line in (TARGET/'server.properties').read_text(encoding='utf8').splitlines() if '=' in line and not line.startswith('#'))
port=int(props.get('server-port','25565'))
assert TARGET.resolve().is_relative_to((ROOT/'build').resolve())
with socket.socket() as sock:
 if sock.connect_ex(('127.0.0.1',port))==0:raise SystemExit('Smoke server running')
classes=ROOT/'.tmp'/('probe-'+probe);classes.mkdir(exist_ok=True)
ce=next((TARGET/'plugins').glob('craft-engine-paper-plugin-*.jar'),None) or next((SOURCE/'plugins').glob('craft-engine-paper-plugin-*.jar'))
cp=[next(p for p in (ROOT/'KaleidoscopeLib-Bukkit/api/build/libs').glob('*.jar') if 'sources' not in p.name),SOURCE/'versions/26.2/shiroha-26.2.jar',ce,*list((SOURCE/'libraries').rglob('*.jar')),*list((TARGET/'plugins').glob('*Advancement*.jar'))]
subprocess.run([str(args.java_home/'bin/javac.exe'),'-encoding','UTF-8','-cp',';'.join(map(str,cp)),'-d',str(classes),str(ROOT/'tests/integration/tavern'/(probe+'.java'))],check=True)
with zipfile.ZipFile(TARGET/'plugins'/(probe+'.jar'),'w') as jar:
 for p in classes.rglob('*.class'):jar.write(p,p.relative_to(classes).as_posix())
 jar.writestr('plugin.yml',f'name: {probe}\nversion: 1\nmain: {probe}\napi-version: "1.21"\nfolia-supported: true\ndepend: [KaleidoscopeLib, UltimateAdvancementAPI]\ncommands:\n  {command_name}: {{}}\n')
with zipfile.ZipFile(args.distribution) as bundle:
 for name in bundle.namelist():
  if name.startswith('plugins/') and not name.endswith('/'):
   p=TARGET/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(bundle.read(name))
shutil.copytree(ROOT/'build/catalog/kaleidoscope_tavern',TARGET/'plugins/CraftEngine/resources/kaleidoscope_tavern',dirs_exist_ok=True)
if probe=='DrinkProtectionProbe':
 for pack in ['kaleidoscope_world_liquor','kaleidoscopecookery']:
  shutil.copytree(ROOT/'build/catalog'/pack,TARGET/'plugins/CraftEngine/resources'/pack,dirs_exist_ok=True)
bundlers=sorted(SOURCE.glob('shiroha-bundler-26.2-*.jar'),key=lambda path:path.stat().st_mtime,reverse=True)
if not bundlers:raise SystemExit('Missing Folia 26.2 bundler in runtime directory')
log=TARGET/(marker.lower().replace('_','-')+'.log');command=[str(args.java_home/'bin/java.exe'),'-Xms512M','-Xmx2G','-jar',str(bundlers[0]),'--nogui']
with log.open('w',encoding='utf8') as out:
 process=subprocess.Popen(command,cwd=TARGET,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True,encoding='utf8',env=test_env);start=time.monotonic();ready=None;sent=False;stop=None;generation=None;pack_generated=False
 while process.poll() is None:
  content=log.read_text(encoding='utf8',errors='replace');now=time.monotonic()
  if 'Done (' in content and ready is None:ready=now
  if ready and now-ready>12 and not sent:
   if args.generate_pack and generation is None:process.stdin.write('ce reload all\n');process.stdin.flush();generation=now
   if generation is not None:pack_generated='资源包压缩完成' in content or 'Resource pack zipped' in content
   if not args.generate_pack or pack_generated and now-generation>5:process.stdin.write(command_name+'\n');process.stdin.flush();sent=True
  if stop is None and (marker+'_PASS' in content or marker+'_FAIL' in content or 'Error occurred while enabling' in content or 'Module loading failed' in content or now-start>180):process.stdin.write('stop\n');process.stdin.flush();stop=now
  if stop and now-stop>40:process.terminate();break
  time.sleep(1)
 process.wait(timeout=15)
content=log.read_text(encoding='utf8',errors='replace');lines=[l for l in content.splitlines() if 'PASS' in l or 'FAIL' in l or 'Exception' in l or 'Error occurred' in l or '[ERROR]' in l]
report={'exit':process.returncode,'results':lines,'log':str(log),'pack_generated':pack_generated}
(ROOT/'build'/(marker.lower().replace('_','-')+'-smoke-report.json')).write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8')
print(json.dumps(report,ensure_ascii=True),flush=True)
if process.returncode or marker+'_PASS' not in content or marker+'_FAIL' in content or args.generate_pack and not pack_generated:raise SystemExit(1)
