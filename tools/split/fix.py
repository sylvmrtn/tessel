"""
After a split, applies the two fixes the compiler asks for and that change no behaviour, from ./build.sh's output:
  "x has private access in L"           -> x loses `private` in L.java (another layer uses it)
  "cannot assign a value to final variable x" / "variable x not initialized in the default constructor"
                                        -> x loses `final` where it is declared (the top class's constructor sets it once)
usage: ./build.sh 2>&1 | python3 tools/split/fix.py Layer1,Layer2,...   (run from the repo root; repeat until no change)
"""
import sys, re, glob
layers = sys.argv[1].split(','); log = sys.stdin.read(); changed = 0
src = 'src/app/tessel/'
def edit(cls, name, word):
    global changed
    p = src + cls + '.java'; s = open(p).read()
    # the declaration line: a field (name followed by ; = or ,) or a method/type (name followed by '(' or '{')
    pat = re.compile(r'^(\s+(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:public|protected|static|volatile|transient)\s+)*)' + word +
                     r'\s+((?:(?:static|final|volatile|private)\s+)*[\w.<>\[\], ?]+?\b' + name + r'\b\s*[;=,({])', re.M)
    pat2 = re.compile(r'^(\s+(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:(?:public|protected|private|static|volatile|transient)\s+)*)' + word +
                      r'\s+((?:(?:static|final|volatile|private)\s+)*(?:class|interface|enum|record)\s+' + name + r'\b)', re.M)
    s2, n = pat.subn(r'\1\2', s, count=1)
    if not n: s2, n = pat2.subn(r'\1\2', s, count=1)
    if not n:  # a field declared in a list: "final A a, b;"
        s2, n = re.subn(r'^(\s+(?:(?:static|private|volatile)\s+)*)' + word + r'\s+([\w.<>\[\], ?]+?\s+(?:\w+\s*,\s*)*' + name + r'\b[^;]*;)', r'\1\2', s, count=1, flags=re.M)
    if n and s2 != s: open(p, 'w').write(s2); changed += 1; return True
    return False
for name, cls in set(re.findall(r'error: (\w+) has private access in (\w+)', log)):
    if cls in layers and not edit(cls, name, 'private'): print('not found:', name, 'private in', cls)
finals = set(re.findall(r'error: cannot assign a value to final variable (\w+)', log)) | set(re.findall(r'error: variable (\w+) not initialized in the default constructor', log))
for name in finals:
    if not any(edit(c, name, 'final') for c in layers): print('not found: final', name)
print(changed, 'declarations changed')
