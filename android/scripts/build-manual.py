import pathlib,subprocess,json,zipfile,xml.etree.ElementTree as ET,shutil,os,re
BASE=pathlib.Path(__file__).resolve().parents[1]; WORK=BASE/'.manual-build/output'; SRC=BASE/'app/src/main'
if WORK.exists():shutil.rmtree(WORK)
WORK.mkdir(parents=True)
SDK=pathlib.Path(os.environ['ANDROID_HOME']); TOOL=SDK/'build-tools/35.0.0';ANDROID=SDK/'platforms/android-35/android.jar'
JDK=pathlib.Path(os.environ['JAVA_HOME']); env=os.environ.copy();env['PATH']=str(JDK/'bin')+':'+env['PATH']
def run(args): print('RUN',pathlib.Path(str(args[0])).name,flush=True);subprocess.run(list(map(str,args)),check=True,env=env)
deps=pathlib.Path(os.environ.get('PRANGON_DEPS_DIR',BASE/'.manual-build/deps')); artifacts=json.load(open(deps/'artifacts.json'))
jars=[];reszips=[];packages=[]
ANDROID_NS='http://schemas.android.com/apk/res/android'
ET.register_namespace('android',ANDROID_NS);ET.register_namespace('tools','http://schemas.android.com/tools')
manifest=ET.parse(SRC/'AndroidManifest.xml');root=manifest.getroot();root.set('package','app.prangon.android')
queries=ET.SubElement(root,'queries')
intent=ET.SubElement(queries,'intent');ET.SubElement(intent,'action',{f'{{{ANDROID_NS}}}name':'android.intent.action.VIEW'});ET.SubElement(intent,'category',{f'{{{ANDROID_NS}}}name':'android.intent.category.BROWSABLE'});ET.SubElement(intent,'data',{f'{{{ANDROID_NS}}}scheme':'https'})
intent=ET.SubElement(queries,'intent');ET.SubElement(intent,'action',{f'{{{ANDROID_NS}}}name':'android.support.customtabs.action.CustomTabsService'})
root.find('application').set(f'{{{ANDROID_NS}}}appComponentFactory','androidx.core.app.CoreComponentFactory')
manifest.write(WORK/'AndroidManifest.xml',encoding='utf-8',xml_declaration=True)
for i,a in enumerate(artifacts):
 f=pathlib.Path(a['file'])
 if a['type']=='jar':jars.append(f);continue
 out=WORK/f'lib{i}';out.mkdir()
 with zipfile.ZipFile(f) as z:z.extractall(out)
 if (out/'classes.jar').is_file():jars.append(out/'classes.jar')
 for nested in (out/'libs').glob('*.jar'):jars.append(nested)
 mp=out/'AndroidManifest.xml'
 if mp.is_file():
  try:
   pkg=ET.parse(mp).getroot().attrib.get('package')
   if pkg and (out/'res').is_dir() and any((out/'res').rglob('*.*')):packages.append(pkg)
  except Exception:pass
 if (out/'res').is_dir() and any((out/'res').rglob('*.*')):
  result=WORK/f'lib{i}-compiled.zip';run([TOOL/'aapt2','compile','--dir',out/'res','-o',result]);reszips.append(result)
app_resource=WORK/'app-compiled.zip';run([TOOL/'aapt2','compile','--dir',SRC/'res','-o',app_resource]);reszips.append(app_resource)
generated=WORK/'generated';generated.mkdir()
config=(BASE/'app/build.gradle').read_text()
def field(name): return re.search(r'\b'+name+r'\s+[\"\']?([^\s\"\']+)',config).group(1)
version_code=field('versionCode'); version_name=field('versionName'); min_sdk=field('minSdk'); target_sdk=field('targetSdk')

args=[TOOL/'aapt2','link','-o',WORK/'base.apk','-I',ANDROID,'--manifest',WORK/'AndroidManifest.xml','--java',generated,'--min-sdk-version',min_sdk,'--target-sdk-version',target_sdk,'--version-code',version_code,'--version-name',version_name,'--auto-add-overlay','--extra-packages',':'.join(dict.fromkeys(packages))]
for r in reszips:args+=['-R',r]
run(args)
classes=WORK/'generated-classes';classes.mkdir()
run([JDK/'bin/javac','-source','8','-target','8','-d',classes,*generated.rglob('*.java')])
rjar=WORK/'resources.jar';run([JDK/'bin/jar','cf',rjar,'-C',classes,'.']);jars.append(rjar)
dex=WORK/'dex';dex.mkdir();run([TOOL/'d8','--release','--min-api',min_sdk,'--lib',ANDROID,'--output',dex,*jars])
unsigned=WORK/'unsigned.apk';shutil.copy(WORK/'base.apk',unsigned)
with zipfile.ZipFile(unsigned,'a',compression=zipfile.ZIP_DEFLATED) as z:
 for d in dex.glob('classes*.dex'):z.write(d,d.name)
release=BASE/'release';release.mkdir(exist_ok=True)
aligned=WORK/'aligned.apk';run([TOOL/'zipalign','-f','4',unsigned,aligned])
for required in ('PRANGON_KEYSTORE','PRANGON_STORE_PASSWORD','PRANGON_KEY_PASSWORD'):
 if not env.get(required): raise RuntimeError('Missing signing environment variable: '+required)
apk=release/'prangon.apk'
run([TOOL/'apksigner','sign','--ks',env['PRANGON_KEYSTORE'],'--ks-key-alias',env.get('PRANGON_KEY_ALIAS','prangon'),'--ks-pass','env:PRANGON_STORE_PASSWORD','--key-pass','env:PRANGON_KEY_PASSWORD','--out',apk,aligned])
run([TOOL/'apksigner','verify','--verbose','--print-certs',apk])
run([TOOL/'aapt2','dump','badging',apk])
print('APK_BYTES',apk.stat().st_size)
