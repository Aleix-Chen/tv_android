"""Cross-check Java linkage against original application and patched DEX definitions."""
from pathlib import Path
import re, subprocess, sys
classes,patched,original=map(Path,sys.argv[1:])
def definition(owner,ref,method):
    for root in (patched,original):
        p=root/(owner+'.smali')
        if p.exists():
            text=p.read_text()
            marker='.method ' if method else '.field '
            if any(line.startswith(marker) and ' public ' in line and line.split(' = ')[0].endswith(' '+ref) for line in text.splitlines()):
                return True
            parent=re.search(r'^\.super L([^;]+);',text,flags=re.M)
            if parent and parent[1].startswith(('com/','org/orson/')): return definition(parent[1],ref,method)
            return False
    return False
links=set()
names=sorted((classes/'tv/orson').glob('Nfo*.class'))
for row in subprocess.check_output(['javap','-c','-p']+list(map(str,names)),text=True).splitlines():
    m=re.search(r'// (Field|Method|InterfaceMethod) ((?:org/orson|com/hierynomus)/[\w$/]+)\.([\w$"<>]+):(\S+)',row)
    if not m: continue
    kind,owner,name,desc=m.groups()
    ref=name.strip('"')+(':' if kind=='Field' else '')+desc
    assert definition(owner,ref,kind!='Field'),(kind,owner,ref)
    links.add((owner,ref))
assert len(links)>=30,links
print('Verified',len(links),'application and SMBJ references')
