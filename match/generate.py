"""Generate a compact key index. No table loading or transliteration on app startup."""
from pathlib import Path
import json,sys,collections,unicodedata
root=Path(__file__).parent/'data'
buckets=collections.defaultdict(list)
def push(key,value):
    assert key.isalnum() and value and all(ord(c)<=65535 for c in key)
    h=0
    for c in key:h=(31*h+ord(c))&0x7fffffff
    buckets[h%1021].append(key+'\t'+value)
films=set()
for file,prefix in [('initials.tsv','c'),('aliases.tsv','t'),('series.tsv',''),('evidence.tsv','')]:
    for line in (root/file).read_text().splitlines():
        k,v=line.split('\t')
        push(prefix+k,v)
        if prefix=='c':
            for title in v.split('|'):
                normalized=unicodedata.normalize('NFKC',title).lower()
                films.add(''.join(c for c in normalized if c.isalnum()))
for title in sorted(films):
    if title:push("f"+title,"1")
dest=Path(sys.argv[1])/'TitleIndex.java'
dest.write_text('''package tv.orson;
final class TitleIndex {
    private static final String[] EMPTY=new String[0];
    static String[] lookup(String word) {
        String bucket=bucket((word.hashCode() & Integer.MAX_VALUE)%1021);
        int offset=bucket.indexOf("\\n"+word+"\\t");
        if(offset<0)return EMPTY;
        int start=offset+word.length()+2;
        return bucket.substring(start,bucket.indexOf('\\n',start)).split("[|]");
    }
    static String bucket(int index) { switch(index){
'''+
  ''.join('case '+str(i)+':return '+json.dumps('\n'+'\n'.join(lines)+'\n',ensure_ascii=False)+';\n' for i,lines in sorted(buckets.items()))+
  'default: return ""; }}}\n')
