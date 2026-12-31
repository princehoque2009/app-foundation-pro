import pathlib, subprocess, xml.etree.ElementTree as ET, re, json, concurrent.futures, os
ROOT=pathlib.Path(os.environ.get('PRANGON_DEPS_DIR', pathlib.Path(__file__).resolve().parents[1]/'.manual-build/deps'));ROOT.mkdir(parents=True,exist_ok=True)
BASES=['https://dl.google.com/dl/android/maven2/','https://repo.maven.apache.org/maven2/']
NS={'m':'http://maven.apache.org/POM/4.0.0'}
def txt(el,path,default=''):
 v=el.find(path,NS);return v.text.strip() if v is not None and v.text else default
def fetch(group,artifact,version,extension):
 rel=f"{group.replace('.','/')}/{artifact}/{version}/{artifact}-{version}.{extension}"
 target=ROOT/rel;target.parent.mkdir(parents=True,exist_ok=True)
 if target.exists(): return target
 for base in BASES:
  temp=target.with_suffix(target.suffix+'.partial')
  p=subprocess.run(['curl','-fsSL','--max-time','35','-o',str(temp),base+rel],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
  if p.returncode==0:
   temp.replace(target);return target
  temp.unlink(missing_ok=True)
 raise RuntimeError('Official Maven artifact unavailable: '+rel)
def normalize(v,props):
 for _ in range(6):
  v2=re.sub(r'\$\{([^}]+)\}',lambda m:props.get(m.group(1),m.group()),v)
  if v2==v:break
  v=v2
 if v.startswith('[') and v.endswith(']') and ',' not in v:v=v[1:-1]
 return v
def scan(coord):
 g,a,v=coord
 f=fetch(g,a,v,'pom')
 root=ET.parse(f).getroot();props={'project.version':v,'pom.version':v,'project.groupId':g,'project.artifactId':a}
 pp=root.find('m:properties',NS)
 if pp is not None:
  props.update({x.tag.split('}')[-1]:x.text for x in pp if x.text})
 pack=txt(root,'m:packaging','jar')
 deps=[]
 for d in root.findall('m:dependencies/m:dependency',NS):
  scope=txt(d,'m:scope','compile')
  if scope in ('test','provided','system','import') or txt(d,'m:optional')=='true':continue
  dg=normalize(txt(d,'m:groupId'),props);da=normalize(txt(d,'m:artifactId'),props);dv=normalize(txt(d,'m:version'),props)
  if not dg or not da or not dv or chr(36)+'{' in dv or dv.startswith('['): print('UNRESOLVED',g,a,dg,da,dv);continue
  deps.append((dg,da,dv))
 return pack,deps
roots=[('com.google.androidbrowserhelper','androidbrowserhelper','2.5.0'),('androidx.browser','browser','1.4.0')]
seen={}; queue=roots[:]
while queue:
 batch=list(dict.fromkeys(c for c in queue if c not in seen));queue=[]
 with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
  for c,r in zip(batch,ex.map(scan,batch)):
   seen[c]=r;queue+=r[1];print('POM',':'.join(c),r[0],flush=True)
def version(v):return tuple(int(x) if x.isdigit() else x for x in re.split(r'[.-]',v))
selected={}
for g,a,v in seen:
 key=g,a
 if key not in selected or version(v)>version(selected[key]):selected[key]=v
coords=[(g,a,v) for (g,a),v in selected.items()]
def download(c):
 g,a,v=c;p=seen[c][0]
 if p=='pom':return None
 ext='aar' if p=='aar' else 'jar'
 f=fetch(g,a,v,ext);print('ARTIFACT',':'.join(c),ext,flush=True)
 return {'group':g,'artifact':a,'version':v,'type':ext,'file':str(f)}
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:files=[f for f in ex.map(download,coords) if f]
(ROOT/'artifacts.json').write_text(json.dumps(files,indent=2))
