#!/usr/bin/env python3
"""Patch release web assets on identical native base; never handle signing credentials."""
import argparse,hashlib,pathlib,struct,zipfile,copy,re,json
P=argparse.ArgumentParser()
P.add_argument("old_apk",type=pathlib.Path)
P.add_argument("dist",type=pathlib.Path)
P.add_argument("out",type=pathlib.Path)
P.add_argument("--manifest",type=pathlib.Path,required=True)
A=P.parse_args()
u16=lambda b,o:struct.unpack_from("<H",b,o)[0]
u32=lambda b,o:struct.unpack_from("<I",b,o)[0]
def patch_manifest(m):
    b=bytearray(m)
    assert u16(b,0)==0x0003 and u16(b,2)==8 and u32(b,4)==len(b)
    pool=None; strings=[]; ranges=[]; manifests=0; count_patch=0; name_index=None; attrs=[]
    i=8
    while i<len(b):
        typ=u16(b,i); hs=u16(b,i+2); n=u32(b,i+4); assert 8<=hs<=n and i+n<=len(b)
        if typ==1:
            assert pool is None
            pool=i; count=u32(b,i+8); flags=u32(b,i+16); start=u32(b,i+20); utf8=bool(flags&256)
            def l8(pos):
                a=b[pos];return (((a&127)<<8)|b[pos+1],pos+2) if a&128 else (a,pos+1)
            def l16(pos):
                a=u16(b,pos);return (((a&0x7fff)<<16)|u16(b,pos+2),pos+4) if a&0x8000 else (a,pos+2)
            for k in range(count):
                offset=i+start+u32(b,i+hs+4*k)
                if utf8:
                    _,off=l8(offset);length,pos=l8(off);end=pos+length;value=bytes(b[pos:end]).decode("utf-8");enc="utf-8";assert b[end]==0
                else:
                    length,pos=l16(offset);end=pos+length*2;value=bytes(b[pos:end]).decode("utf-16le");enc="utf-16le";assert b[end:end+2]==b"\0\0"
                strings.append(value);ranges.append((pos,end,enc))
        elif typ==0x0102:
            assert pool is not None and hs>=16
            ext=i+hs; element=strings[u32(b,ext+4)]
            attr_start=u16(b,ext+8);attr_size=u16(b,ext+10);attr_count=u16(b,ext+12)
            assert attr_size==20 and ext+attr_start+attr_size*attr_count<=i+n
            if element=="manifest":manifests+=1
            for k in range(attr_count):
                p=ext+attr_start+k*attr_size; ns,name,raw=u32(b,p),u32(b,p+4),u32(b,p+8)
                typv=b[p+15];data=u32(b,p+16);name_str=strings[name]
                attrs.append((element,name_str,raw,data if typv==3 else None))
                if element=="manifest" and name_str=="versionCode":
                    assert strings[ns]=="http://schemas.android.com/apk/res/android" and typv==0x10 and raw==0xffffffff and data==17
                    struct.pack_into("<I",b,p+16,18);count_patch+=1
                if element=="manifest" and name_str=="versionName":
                    assert strings[ns]=="http://schemas.android.com/apk/res/android" and typv==3 and raw==data and strings[data]=="1.3.0"
                    assert name_index is None;name_index=data
        i+=n
    assert i==len(b) and manifests==1 and count_patch==1 and name_index is not None
    assert [item for item in attrs if item[2]==name_index or item[3]==name_index]==[("manifest","versionName",name_index,name_index)]
    pos,end,enc=ranges[name_index];new="1.3.1".encode(enc);assert len(new)==end-pos
    b[pos:end]=new
    assert len(b)==len(m)
    return bytes(b)
def permitted(rel):
    return rel.parts[0] not in (".well-known","downloads") and rel.name not in ("sw.js","firebase-messaging-sw.js","robots.txt","sitemap.xml") and rel.suffix not in (".apk",".idsig",".map")
assert (A.dist/"index.html").is_file()
files={str(p.relative_to(A.dist)):p for p in sorted(A.dist.rglob("*")) if p.is_file() and permitted(p.relative_to(A.dist))}
assert len([p for p in files if p.endswith(".mp3")])==8
assert len([p for p in files if p.startswith("fonts/") and p.endswith(".ttf")])==4
with zipfile.ZipFile(A.old_apk) as old, zipfile.ZipFile(A.out,"w",allowZip64=False) as out:
    assert old.testzip() is None
    for info in old.infolist():
        if info.filename.startswith("assets/web/"): continue
        assert not re.match(r"META-INF/[^/]+\.(RSA|DSA|EC|SF)$",info.filename,re.I)
        content=old.read(info.filename)
        if info.filename=="AndroidManifest.xml":content=patch_manifest(content)
        dest=copy.copy(info);dest.extra=b"";out.writestr(dest,content,compress_type=info.compress_type)
    for rel,p in files.items():
        name="assets/web/"+rel;info=zipfile.ZipInfo(name,date_time=(2027,1,1,0,0,0));info.external_attr=0o100644<<16
        try:method=old.getinfo(name).compress_type
        except KeyError:method=zipfile.ZIP_STORED if p.suffix==".mp3" else zipfile.ZIP_DEFLATED
        out.writestr(info,p.read_bytes(),compress_type=method)
A.manifest.write_text("".join(hashlib.sha256(p.read_bytes()).hexdigest()+"  "+rel+"\n" for rel,p in files.items()))
with zipfile.ZipFile(A.old_apk) as old,zipfile.ZipFile(A.out) as new:
    assert new.testzip() is None and len(new.namelist())==len(set(new.namelist()))
    old_native={n:hashlib.sha256(old.read(n)).hexdigest() for n in old.namelist() if not n.startswith("assets/web/") and n!="AndroidManifest.xml"}
    new_native={n:hashlib.sha256(new.read(n)).hexdigest() for n in new.namelist() if not n.startswith("assets/web/") and n!="AndroidManifest.xml"}
    assert old_native==new_native
print("PASS exact old native payload (DEX/resources/compiled FCM), version-only AndroidManifest binary edit,",len(files),"reviewed Web assets")
