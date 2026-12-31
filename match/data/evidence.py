"""Compact runtime facts and partial pinyin spellings, built only on the workstation."""
from pathlib import Path
from collections import defaultdict
from pypinyin import lazy_pinyin
import csv,sys,re,unicodedata
root=Path(__file__).parent
t=defaultdict(set)
for row in csv.DictReader(open(sys.argv[1],encoding='utf-8-sig')):
    name=''.join(c for c in unicodedata.normalize("NFKC",row['name']).lower() if c.isalnum())
    if len(name)>45 or not re.search('[一-鿿]',name):continue
    if row['date'].isdigit() and row['duration'].isdigit() and 1880<int(row['date'])<2040 and 40<=int(row['duration'])<=360:
        t['d'+name].add(row['date']+','+row['duration'])
for table in ['initials','series']:
    for line in (root/(table+'.tsv')).read_text().splitlines():
        code,choices=line.split('\t')
        if table=='series':
            if not code.startswith('s'):continue
            code=code[1:]
        for name in choices.split('|'):
            chars=''.join(c for c in name if c.isalnum())
            if len(chars)!=len(code) or not 3<=len(chars)<=20:continue
            for ch in chars:
                if '一'<=ch<='鿿':t['p'+ch].add(lazy_pinyin(ch)[0][0].lower())
with (root/'evidence.tsv').open('w') as out:
    for k,v in sorted(t.items()):
        if not any(ord(c)>65535 for c in k):out.write(k+'\t'+'|'.join(sorted(v))+'\n')
print('facts',sum(k.startswith('d') for k in t),'characters',sum(k.startswith('p') for k in t))
