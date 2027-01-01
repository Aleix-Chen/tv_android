"""Build the public Android TV app offline. No service credentials are used."""
import argparse, hashlib, os, shutil, subprocess, sys, tempfile, zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def run(*args):
    subprocess.run(list(map(str,args)),check=True)

def main():
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument('apktool_jar',type=Path)
    args.add_argument('signing_folder',type=Path,help='External directory containing public.p12 and public.pass')
    args.add_argument('output',type=Path,help='Output APK. Existing files are left untouched.')
    options=args.parse_args()
    tool,keys,out=(p.resolve() for p in vars(options).values())
    if keys==ROOT or ROOT in keys.parents:raise SystemExit("Keep private signing keys outside the project")
    if out.exists():raise SystemExit("Output already exists")
    engine=ROOT/'runtime/engine.zip'
    if digest(engine)!=(ROOT/'runtime/engine.sha256').read_text().split()[0]:
        raise SystemExit('Unexpected runtime digest')
    if digest(tool)!='66cf4524a4a45a7f56567d08b2c9b6ec237bcdd78cee69fd4a59c8a0243aeafa':
        raise SystemExit('Expected Apktool 2.12.1')
    for filename in ['public.p12','public.pass']:
        if not (keys/filename).is_file():raise SystemExit('Missing '+filename)
    for command in ['javac','java','d8','zipalign','apksigner','aapt','bash','python3']:
        if not shutil.which(command):raise SystemExit('Missing tool '+command)
    os.umask(0o077)
    prev=Path.cwd()
    with tempfile.TemporaryDirectory() as tmp:
        try:
            os.chdir(tmp)
            modules=['match','av','subs','nfo','mkv']
            for module in modules:
                for folder in ['src','stubs','data']:
                    if (ROOT/module/folder).is_dir():shutil.copytree(ROOT/module/folder,Path(module)/folder)
            shutil.copyfile(ROOT/'match/generate.py','match/generate.py')
            run('bash',ROOT/'compile.sh')
            with zipfile.ZipFile(engine) as z:z.extractall('engine')
            manifest=Path('engine/AndroidManifest.xml')
            data=manifest.read_bytes()
            old='0.6.0-public'.encode('utf-16le')
            version='0.6.2-public'.encode('utf-16le')
            code=bytes.fromhex('080000100d000000')
            if data.count(old)!=1 or data.count(code)!=1:raise SystemExit('Unexpected manifest version')
            manifest.write_bytes(data.replace(old,version).replace(code,bytes.fromhex('080000100f000000')))
            for module in modules:run(sys.executable,ROOT/module/'patch.py','engine/smali')
            run('java','-jar',tool,'b','-api','24','-j','4','engine','-o','built.apk')
            with zipfile.ZipFile('built.apk','a',compression=zipfile.ZIP_DEFLATED) as apk:
                if not all('classes'+i+'.dex' in apk.namelist() for i in ('','2','3')):raise SystemExit('Missing DEX')
                apk.write('work/dex/classes.dex','classes4.dex')
                for name in ['NOTICE.txt','LICENSE.txt']:apk.write(Path('match/data',name),'assets/orson/'+name)
            run('zipalign','-p','-f','4','built.apk','aligned.apk')
            run('apksigner','sign','--ks',keys/'public.p12','--ks-key-alias','orson-public',
                '--ks-pass','file:'+str(keys/'public.pass'),'--v1-signing-enabled','false',
                '--v4-signing-enabled','false','--out','public.apk','aligned.apk')
            run('apksigner','verify','--verbose','public.apk')
            run('zipalign','-c','-p','4','public.apk')
            run(sys.executable,ROOT/'qa/public.py','public.apk')
            with out.open('xb') as stream:stream.write(Path('public.apk').read_bytes())
            print(digest(out),out.name)
        finally:
            os.chdir(prev)
if __name__=='__main__': main()
