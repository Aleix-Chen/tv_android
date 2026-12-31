"""Recreate both offline indices. The upstream CSV is only needed to refresh them."""
import re,csv,sys,collections,unicodedata
from pypinyin import lazy_pinyin,Style
from pathlib import Path
d=Path(__file__).resolve().parent
def key(s):
    return ''.join(c for c in unicodedata.normalize('NFKC',s).lower() if c.isalnum())
def valid(s):
    return s and not re.search('[|=\t\n"\\\\@?#/<>]',s) and len(s)<=80
titles=collections.defaultdict(set)
for row in csv.DictReader(open(sys.argv[1],encoding='utf-8-sig')):
    name=row['name'].strip()
    if not re.search('[一-鿿]',name) or not valid(name) or len(name)>32: continue
    a=row['english_name'].strip()
    titles[name].add(a if valid(a) and len(key(a))>=3 else '')
for name in (d/'recent.txt').read_text().splitlines():titles[name].add('')
manual={}
for line in (d/'aliases.txt').read_text().splitlines():
    if line.startswith('#') or not line:continue
    parts=line.split('|')
    for part in parts:
        assert valid(part)
        manual[key(part)]=parts
        if re.search('[一-鿿]',part):titles[part].add('')
out=collections.defaultdict(set)
def add(code,title):
    if re.fullmatch('[a-z][a-z0-9]{1,47}',code):out[code].add(manual.get(key(title),[title])[0])
def codes(name):
    parts=lazy_pinyin(unicodedata.normalize('NFKC',name),style=Style.NORMAL,errors=lambda x:list(x))
    words=[w.lower() for w in parts if w.isascii() and w.isalnum()]
    return ''.join(w[0] for w in words),''.join(words)
translations=collections.defaultdict(set)
for name,aliases in titles.items():
    initials,roman=codes(name)
    add(initials,name)
    if len(roman)>=5 and len(re.findall('[一-鿿]',name))>=2:add(roman,name)
    if '：' in name and re.search('[0-9]：',name):add(initials[:sum(c.isalnum() for c in name.split('：')[0])],name)
    for alias in aliases:
        if not alias:continue
        translations[key(name)].add(alias)
        tokens=re.findall('[a-z]+|[0-9]+',alias.lower())
        if len(tokens)>=3 and re.fullmatch("[a-zA-Z0-9 :.',?!&-]+",alias):add(''.join(t if t.isdigit() else t[0] for t in tokens),name)
for line in ['nezha2 哪吒之魔童闹海','nezha1 哪吒之魔童降世','wjd3 无间道3：终极无间','nz2 哪吒之魔童闹海','nz1 哪吒之魔童降世','fs1 封神第一部：朝歌风云','fs2 封神第二部：战火西岐','afd2 阿凡达：水之道','afd3 阿凡达：火与烬','tt3 唐人街探案3','tt2 唐人街探案2','caswl 长安三万里','cjh 长津湖','cqsl 重庆森林','nzzmtjs 哪吒之魔童降世','nzzmtnh 哪吒之魔童闹海','hkdg4 黑客帝国：矩阵重启','cjhzsmq 长津湖之水门桥','dhxy1 大话西游之月光宝盒','dhxy2 大话西游之大圣娶亲','jlczzwc 九龙城寨之围城','sq2 沙丘2']:
    add(*line.split())
# Keep alternate readings that were searchable in the ICU-based 0.5.0 index.
for line in (d/'legacy_codes.tsv').read_text().splitlines():
    code,choices=line.split('\t')
    for name in choices.split('|'):
        assert valid(name)
        add(code,name)
aliases={k:list(v) for k,v in translations.items() if len(v)==1 and len(k)>=3}
for k,v in manual.items(): aliases[k]=v
for k in list(out):
    if k in manual: out[k]={manual[k][0]}
(d/'initials.tsv').write_text(''.join(k+'\t'+'|'.join(sorted(v))+'\n' for k,v in sorted(out.items())))
(d/'aliases.tsv').write_text(''.join(k+'\t'+'|'.join(v)+'\n' for k,v in sorted(aliases.items())))
print(len(out),len({t for v in out.values() for t in v}),len(aliases))
