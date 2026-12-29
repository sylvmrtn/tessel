"""
Proof that a split kept behaviour: every member of every class, bytecode included, is the same before and after once
the split classes are read as one, except these changes, each counted and listed:
  1. "(Home) this": a checkcast to the top class (this is always one at run time)
  2. super.onX() calls now name the layer below instead of Activity (no layer between defines onX: checked)
  3. abstract declarations, which have no code
  4. constructors and static blocks: the same field initialisations, spread over the layers (compared chunk by chunk)
usage: prove.py before after Top Part1,Part2,...
"""
import sys, os, re, collections
a, b = sys.argv[1], sys.argv[2]
groups = [(g.split('=')[0], g.split('=')[1].split(',')) for g in sys.argv[3].split(';')]  # Top=Part1,Part2;Top2=...
tops = '|'.join(t for t, _ in groups)
casts = collections.Counter(); supers = collections.Counter()
def norm(t):
    for top, parts in groups:
        alt = '|'.join(sorted(parts + [top], key=len, reverse=True))
        t = re.sub(r'(app[./]tessel[./])(?:' + alt + r')(?![\w])(\$\d+(?![\w]))?', lambda m: m.group(1) + top + ('$ANON' if m.group(2) else ''), t)
    t = re.sub(r'lambda\$(\w+)\$\d+', r'lambda$\1$N', t)
    # javap names a member's class only when it is not the one being read: one name for the family now, so drop it
    t = re.sub(r'(// (?:Method|Field|InterfaceMethod) )app/tessel/(?:' + tops + r')\.(?=\w)', r'\1', t)
    return t
def relabel(code, side):
    kept = []
    for l in code:
        if re.match(r'\s*\d+: checkcast\s+// class app/tessel/(' + tops + r')$', l): casts[side] += 1; continue
        m = re.match(r'(\s*\d+: invokespecial\s+// Method )(android/[\w/]+|app/tessel/(?:' + tops + r'))\.(\w+)(:.*)', l)
        if m and m.group(3) != '"<init>"':
            supers[(side, m.group(2))] += 1; l = m.group(1) + 'SUPER.' + m.group(3) + m.group(4)
        kept.append(l)
    at = {}; i = 0
    for l in kept:
        m = re.match(r'\s*(\d+): [a-z_]', l)
        if m: at[m.group(1)] = i; i += 1
    out = []
    for l in kept:
        l = l.replace('ldc_w ', 'ldc ').replace('ldc2_w ', 'ldc2 ')
        m = re.match(r'(\s*)(\d+): ([a-z_]\w*)(.*)', l)
        if m:
            op, rest = m.group(3), m.group(4)
            if op.startswith('if') or op.startswith('goto'): rest = re.sub(r'\d+', lambda x: 'L' + str(at.get(x.group(0), '?')), rest, count=1)
            l = 'I ' + op + rest
        else:
            m2 = re.match(r'(\s*)(-?\w+): (\d+)$', l)
            if m2: l = m2.group(1) + m2.group(2) + ': L' + str(at.get(m2.group(3), '?'))
            m3 = re.match(r'\s*(\d+)\s+(\d+)\s+(\d+)\s+(.*)', l)
            if m3: l = ' '.join('L' + str(at.get(g, 'end')) for g in m3.groups()[:3]) + ' ' + m3.group(4)
        out.append(l)
    return out
family = set()
def units(d, side):
    out = collections.Counter(); inits = collections.Counter(); abstract = []
    for f in sorted(os.listdir(d)):
        raw = open(os.path.join(d, f)).read()
        cls = f[:-4]
        fam = None
        for top_, parts_ in groups:
            if cls in ['app.tessel.' + x for x in parts_ + [top_]]: fam = top_
        txt = norm(raw); lines = txt.split('\n')[1:]
        cur = []
        for l in lines + ['']:
            if l.strip() == '' or l == '}':
                if cur:
                    sig = re.sub(r'\b(private|public|protected|abstract|final) ', '', cur[0]).strip()
                    code = relabel(cur[1:], side)
                    if fam and (re.fullmatch(r'(app\.tessel\.)?' + fam + r'\(.*\);', sig) or sig == 'static {};'):
                        # field initialisations, chunk by chunk: everything up to each put, minus the super() call
                        ins = [x for x in code if x.startswith('I ')]
                        first = next((i for i, x in enumerate(ins) if re.match(r'I invokespecial // Method (android/[\w/]+|java/lang/Object|app/tessel/' + fam + r')\."<init>"', x)), None)
                        if first is not None: del ins[:first + 1]  # super(...): its arguments and its call
                        chunk = []
                        for x in ins:
                            chunk.append(re.sub(r'L\d+', 'L', x))
                            if x.startswith(('I putfield', 'I putstatic')): inits[tuple(chunk)] += 1; chunk = []
                        rest = [x for x in chunk if x not in ('I aload_0', 'I return')]
                        if rest: inits[tuple(rest)] += 1
                    elif 'abstract ' in cur[0] and len(cur) == 1: abstract.append(sig)
                    else: out[(sig, '\n'.join(code))] += 1
                cur = []
            else: cur.append(l)
    return out, inits, abstract
ua, ia, aa = units(a, 'before'); ub, ib, ab = units(b, 'after')
gone, new = ua - ub, ub - ua
print(f'members compared: {sum(ua.values())} before, {sum(ub.values())} after')
print(f'1. checkcast to {tops} added: {casts["after"] - casts["before"]}')
print(f'2. super calls: {dict(supers)}')
print(f'3. abstract declarations added: {len(ab) - len(aa)}')
print(f'4. field initialisations: {sum(ia.values())} before, {sum(ib.values())} after, differing: {sum((ia - ib).values()) + sum((ib - ia).values())}')
print(f'OTHER DIFFERENCES: {sum(gone.values())} gone, {sum(new.values())} new')
for k in gone: print('--- ' + k[0])
for k in new: print('+++ ' + k[0])
for k in (ia - ib): print('--- init', k)
for k in (ib - ia): print('+++ init', k)
# 5. what the layers could break on their own: a method with code in two layers (a super call would then stop halfway),
#    and a lower layer's constructor that reads a field or calls a method (it runs before the layers above are set up)
for top, parts in groups:
    seen = collections.defaultdict(list); early = {}
    for c in parts + [top]:
        t = open(os.path.join(b, 'app.tessel.' + c + '.txt')).read()
        for m in re.finditer(r'^ (?!.*abstract)(?:[\w.$<>\[\], ]+ )?(\w+)\(([^)]*)\);\n Code:', t, re.M):
            if not m.group(1).startswith('lambda$') and m.group(1) != c: seen[(m.group(1), m.group(2))].append(c)
        if c != top:
            for m in re.finditer(r'^ (?:public |protected )?app\.tessel\.' + c + r'\([^)]*\);\n Code:\n(.*?)\n\n', t, re.M | re.S):
                r = [l.split('//')[-1].strip() for l in m.group(1).split('\n') if re.search(r'getfield|invokevirtual|invokeinterface', l)]
                if r: early[c] = r
    print(f'5. {top}: code in two layers: {dict((k, v) for k, v in seen.items() if len(v) > 1) or "none"}; lower constructors reading or calling: {early or "none"}')
