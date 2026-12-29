"""
Splits a class into a chain of layers, word for word: Top extends L_n extends ... L_1 extends Base extends <old super>.
Each member goes to its group's layer; a field or static used by a lower layer goes down to the lowest one (Base when
used by several); an instance method called from a lower layer gets an abstract declaration in Base.
usage: split.py File Cls spec.json [--plan]   spec: {"base": "HomeBase", "layers": [["HomeOpen", [sections or @member...]], ...]}
Layers are listed bottom to top; members not listed stay in Cls (the top). A pick is a section's name, "@member", or
"~regex" matched against member names; a member pick wins over its section.
"""
import sys, json, re, itertools
sys.path.insert(0, sys.argv[0].rsplit('/', 1)[0])
from members import analyse, strip
path, cls, spec = sys.argv[1], sys.argv[2], json.load(open(sys.argv[3]))
plan = '--plan' in sys.argv
s, ms, names, close = analyse(path, cls)
layers = [spec['base']] + [l[0] for l in spec['layers']] + [cls]
lvl = {}
for m in ms:
    lvl[id(m)] = len(layers) - 1
    for i, (ln, picks) in enumerate(spec['layers']):  # a whole section, then a member named alone, which wins
        if m[6] in picks: lvl[id(m)] = i + 1
    for i, (ln, picks) in enumerate(spec['layers']):
        if any(p == '@' + n or p[:1] == '~' and re.fullmatch(p[1:], n) for p in picks for n in m[1].split(',')): lvl[id(m)] = i + 1
    if m[6] in spec.get('base_picks', []) or any(p == '@' + n or p[:1] == '~' and re.fullmatch(p[1:], n) for p in spec.get('base_picks', []) for n in m[1].split(',')): lvl[id(m)] = 0
    if m[1] == cls: lvl[id(m)] = len(layers) - 1  # the constructor stays in the top class
# a member's users
users = {id(m): [u for u in ms if u is not m and set(m[1].split(',')) & u[7]] for m in ms}
def static(m): return re.match(r'\s*(?:/\*.*?\*/\s*|//[^\n]*\n\s*)*(?:@\w+\s*)*((public|private|protected|final|volatile|transient)\s+)*static\b', m[2], re.S) is not None
changed = True
while changed:  # fields and statics sink to their lowest user, which may pull what they use down too
    changed = False
    for m in ms:
        if m[0] in ('field', 'init') or (m[0] == 'method' and static(m)) or (m[0] == 'type' and static(m)):
            low = min([lvl[id(u)] for u in users[id(m)]] + [lvl[id(m)]])
            if m[0] == 'field' and low < lvl[id(m)] and any(lvl[id(u)] != low for u in users[id(m)]): low = 0 if len({lvl[id(u)] for u in users[id(m)]} | {lvl[id(m)]}) > 2 else low
            if low < lvl[id(m)]: lvl[id(m)] = low; changed = True
# abstract declarations: instance methods called from below
abstracts = []
for m in ms:
    # an @Override is already declared by the super class (or by an interface Base must then implement)
    if m[0] == 'method' and m[1] != cls and not static(m) and '@Override' not in m[2] and any(lvl[id(u)] < lvl[id(m)] for u in users[id(m)]): abstracts.append(m)
inner_types = [m for m in ms if m[0] == 'type' and not static(m)]
if plan:
    for i, l in enumerate(layers):
        mm = [m for m in ms if lvl[id(m)] == i]
        print(f'{l}: {sum(m[2].count(chr(10)) for m in mm)} lines, {len(mm)} members')
    print('abstract:', len(abstracts), [m[1] for m in abstracts])
    print('inner types:', [(m[1], layers[lvl[id(m)]]) for m in inner_types])
    sys.exit()
head = s[:re.search(r'^(public |final |abstract )*class ' + cls + r'\b', s, re.M).start()]
pkg = head[:head.index('\n', head.index('package')) + 1]
imports = ''.join(l + '\n' for l in head.split('\n') if l.startswith('import '))
decl = re.search(r'^((?:public |final |abstract )*)class ' + cls + r'\b([^{]*)\{', s, re.M)
ext = re.search(r'extends\s+([\w.<>]+)', decl.group(2)); sup = ext.group(1) if ext else None  # None: Object
def private_off(text): return re.sub(r'^(\s*(?:/\*.*?\*/\s*|//[^\n]*\n\s*)*(?:@\w+\s*)*)private ', r'\1', text, count=1, flags=re.S)
def body(i):
    out = []
    for m in ms:
        if lvl[id(m)] != i: continue
        t = m[2]
        if any(lvl[id(u)] != lvl[id(m)] for u in users[id(m)]) or m in abstracts: t = private_off(t)
        if i < len(layers) - 1: t = re.sub(r'\b' + cls + r'\.this\b', layers[i] + '.this', t)
        out.append(t)
    return ''.join(out)
nested = [m[1] for m in ms if m[0] == 'type']
def ctor(l):
    c = spec.get('ctor')
    return f'    {l}({c[0]}) {{ super({c[1]}); }}\n\n' if c else ''
for i, l in enumerate(layers[:-1]):
    sup_i = sup if i == 0 else layers[i - 1]
    text = body(i)
    extra = ''.join(f'import app.tessel.{layers[lvl[id(m)]]}.{m[1]};\n' for m in ms if m[0] == 'type' and lvl[id(m)] > i and re.search(r'\b' + m[1] + r'\b', strip(text)))
    if i == 0 and abstracts:
        text += '\n    // ---------- Called here, written in a part above ----------\n\n'
        for m in abstracts:
            sig = strip(m[2]); sig = m[2][:sig.index('{', sig.index('('))].rstrip()
            sig = re.sub(r'^\s*(?:/\*.*?\*/\s*|//[^\n]*\n\s*)*', '', sig, flags=re.S)
            sig = re.sub(r'@Override\s*', '', private_off('    ' + sig.strip()))
            text += '    abstract ' + sig.strip().replace('final ', '') + ';\n'
    open(f'{path.rsplit("/", 1)[0] + "/" if "/" in path else ""}{l}.java', 'w').write(
        pkg + '\n' + imports + extra + '\n' + f'abstract class {l}' + (f' extends {sup_i}' if sup_i else '') + ' {\n' + ctor(l) + text.rstrip('\n').lstrip('\n') + '\n}\n')
top = body(len(layers) - 1)
new = s[:decl.start()] + (decl.group(0).replace('extends ' + sup, 'extends ' + layers[-2]) if sup else decl.group(0).replace('class ' + cls, 'class ' + cls + ' extends ' + layers[-2], 1)) + top + s[close:]
open(path, 'w').write(new)
print('written', layers)
