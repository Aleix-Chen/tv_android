"""Fail public builds with embedded credentials, backup enabled or private build files."""
from pathlib import Path
import sys, re, zipfile, struct, subprocess
def check(ok,msg):
    if not ok:raise SystemExit(msg)
def dex_strings(data):
    count,offset=struct.unpack_from('<II',data,56)
    for i in range(count):
        pos=struct.unpack_from('<I',data,offset+4*i)[0]
        while data[pos]>=128:pos+=1
        yield data[pos+1:data.index(0,pos+1)].decode('utf8','replace')
def approved_constants():
    # The packaged database schema and bundled libraries contain 32-character
    # hexadecimal constants. Only accept their exact values, never app settings.
    with zipfile.ZipFile(Path(__file__).resolve().parents[1]/'runtime/engine.zip') as z:
        approved=set()
        for name in z.namelist():
            if not name.endswith('.smali'):continue
            if name.startswith('smali/org/bouncycastle/') or name.endswith('/AppDatabase_Impl$createOpenDelegate$_openDelegate$1.smali'):
                code=z.read(name).decode()
                approved.update(re.findall(r'"([a-fA-F0-9]{32})"',code))
        files={
           'smali/org/orson/tvplayer/MainActivity$onCreate$2.smali':('v17','v19'),
           'smali/org/orson/tvplayer/ui/screens/EditingApiKeyField.smali':('v5','v12','v18'),
           'smali/coil/compose/ConstraintsSizeResolver$size$$inlined$mapNotNull$1$2.smali':('v4',)
        }
        for name,regs in files.items():
            code=z.read(name).decode()
            for reg in regs:
                check(re.search('const-string(?:/jumbo)? '+reg+', ""',code),'Non-empty startup key')
        return approved
def check_public(path):
    manifest=subprocess.check_output(['aapt','dump','xmltree',path,'AndroidManifest.xml'],text=True)
    check('package="org.orson.tvplayer.standard"' in manifest and 'org.orson.tvplayer.MainActivity' in manifest,'Wrong ID')
    check(re.search(r'android:allowBackup.*=\(type 0x12\)0x0\b',manifest),'Backup must be off')
    check('android:debuggable' not in manifest,'Debug flag present')
    with zipfile.ZipFile(path) as z:
        entries=z.namelist()
        check(len(entries)==len(set(entries)) and z.testzip()==None,'Invalid package')
        check({'classes.dex','classes2.dex','classes3.dex','classes4.dex'}<set(entries),'Missing code')
        for name in entries:
            check(not re.search(r'(?i)(?:version-control-info|\.p12$|\.pem$|\.jks$|\.keystore$|\.pass$|\.env$|\.db$|\.sqlite(?:3)?(?:-wal|-shm)?$|shared_prefs|datastore/|local\.properties|\.log$|\.apk$)',name),'Unexpected file type')
            b=z.read(name)
            for suffix in ['192.168.','/Users/','/workspace/','/home/','/storage/emulated/0/Download/']:
                check(suffix.encode() not in b and suffix.encode('utf-16le') not in b,'Unexpected build or network identifier')
            if not name.endswith('.dex'):continue
            strings=list(dex_strings(b))
            for value in strings:
                check(not re.search(r'(?i)(?:[?&](?:api_key|access_token|token)=\S{7,}|^Bearer\s+\S{12,}|^(?:ghp_|github_pat_|AIza|eyJ[A-Za-z0-9_-]+\.)\S{10,}|https?://[^/\s]+:[^/\s]+@)',value),'Credential-like DEX value')
                check(not re.search(r'(?i)\b[\w.+-]+@[\w.-]+\.[a-z]{2,}\b',value),'Email-like DEX value')
                check(value not in ('已内置','自定义密钥优先于内置密钥','，留空保存可恢复内置密钥'),'Invalid settings text')
            if name=='classes.dex':
                hashes={v for v in strings if re.fullmatch('[0-9a-fA-F]{32}',v)}
                check(hashes==approved_constants(),'Unrecognized 32-digit literal')
    print('Public APK checks passed')
if __name__=='__main__':check_public(Path(sys.argv[1]))
