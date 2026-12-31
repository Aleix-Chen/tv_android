"""Check the folder parser's regex literals with ICU, including code not exercised by desktop tests."""
from pathlib import Path
import ast
import ctypes as ct
from ctypes.util import find_library
import re
import sys

lib=find_library("icui18n")
if not lib:
    raise SystemExit("Please install ICU (libicui18n)")
icu=ct.CDLL(lib)
version=re.search(r"(?<=\.)[0-9]+",lib)
suffix="_"+version.group() if version else ""
def symbol(name):
    return getattr(icu,name+suffix,None) or getattr(icu,name)
compile_icu=symbol("uregex_open")
compile_icu.argtypes=[ct.c_char_p,ct.c_int32,ct.c_uint32,ct.c_void_p,ct.POINTER(ct.c_int32)]
compile_icu.restype=ct.c_void_p
close=symbol("uregex_close")
close.argtypes=[ct.c_void_p]
close.restype=None
source=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]/"match/src/tv/orson/FolderLookup.java"
text=source.read_text(encoding="utf-8")
numerals=ast.literal_eval(re.search(r'final String N=(.*);',text).group(1))
patterns=[]
for line in text.splitlines():
    named=re.search(r'final Pattern (\w+)=rx\((.*)\);',line)
    if named:
        name,expr=named.groups()
        patterns.append((name,numerals.join(ast.literal_eval(s) for s in expr.split("+N+"))))
    # Handle String.replaceAll etc., excluding the one-argument Matcher replacement methods.
    for literal in re.findall(r'\.(?:replaceAll|replaceFirst|split|matches)\(("(?:\\.|[^"\\])*")\s*,',line):
        patterns.append(("inline",ast.literal_eval(literal)))
if not patterns:
    raise SystemExit("No folder expressions found")
errors=[]
for name,expr in patterns:
    raw=expr.encode("utf-16le" if sys.byteorder=="little" else "utf-16be")
    status=ct.c_int32()
    handle=compile_icu(raw,len(raw)//2,2,None,ct.byref(status))
    if handle:
        close(handle)
    if status.value>0 or not handle:
        errors.append(f"{name} {expr}  ICU code {status.value}")
if errors:
    raise SystemExit("\n".join(errors))
print(len(patterns),"folder expressions passed",lib)
