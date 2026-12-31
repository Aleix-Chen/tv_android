"""Generate a separate TV index, without including a pinyin runtime in the APK."""
from pathlib import Path
from collections import defaultdict
from pypinyin import lazy_pinyin
import re,unicodedata
root=Path(__file__).parent
def key(s):return ''.join(c for c in unicodedata.normalize('NFKC',s).lower() if c.isalnum())
names=defaultdict(set)
codes=defaultdict(set)
for line in (root/'series.txt').read_text().splitlines():
    if not line or line.startswith('#'):continue
    for entry in ([line] if '|' in line else line.split()):
        group=entry.split('|')
        for name in group:
            names[key(name)].update(group)
            if re.search('[一-鿿]',name):
                tokens=[t.lower() for t in lazy_pinyin(name,errors=lambda s:list(s)) if t.isalnum()]
                for code in (''.join(t[0] for t in tokens),''.join(tokens)):
                    if re.fullmatch('[a-z][a-z0-9]{1,47}',code):codes[code].add(group[0])
            elif len(name.split())>=3:codes[''.join(t[0].lower() for t in name.split())].add(group[0])
for pair in ('qyn2 庆余年','zhz 甄嬛传','casesc 长安十二时辰','lyb 琅琊榜','xyj 西游记','jmds 绝命毒师','xj3 仙剑奇侠传三','hlm 红楼梦','nge 新世纪福音战士'):
    a,b=pair.split()
    if b in names.get(key(b),()):codes[a.lower()].add(b)
with (root/'series.tsv').open('w') as f:
    for prefix,table in [('s',codes),('n',names)]:
        for k,v in sorted(table.items()):
            f.write(prefix+k+'\t'+'|'.join(sorted(v,key=lambda s:(s.isascii(),s)))+'\n')
print(len(names),len(codes))
