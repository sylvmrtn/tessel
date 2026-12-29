"""Moves a nested static class out of Outer.java into its own file, word for word: only the indent and Outer.Name
references change. usage: move.py Outer Name"""
import re, sys, glob, os
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/app/tessel'))
outer, name = sys.argv[1], sys.argv[2]
s = open(outer + '.java').read()
m = re.search(r'^    ((?:(?:private|static|final|abstract)\s+)*)(class|interface|record|enum)\s+' + name + r'\b', s, re.M)
# its doc comment, if any, goes with it
start = m.start()
# its doc comment or line comments right above, if any, go with it
lines_before = s[:start].split('\n')[:-1]
k = len(lines_before)
if k and lines_before[k-1].strip().endswith('*/'):
    while not lines_before[k-1].strip().startswith('/**') and not lines_before[k-1].strip().startswith('/*'): k -= 1
    k -= 1
while k and lines_before[k-1].strip().startswith('//'): k -= 1
start = len('\n'.join(lines_before[:k])) + (1 if k else 0)
j = s.index('{', m.end()); d = 0
for k in range(j, len(s)):
    if s[k] == '{': d += 1
    elif s[k] == '}':
        d -= 1
        if d == 0: break
end = s.index('\n', k) + 1
body = s[start:end]
rest = s[:start] + s[end:]
rest = re.sub(r'\n\n\n+', '\n\n', rest)
body = '\n'.join(l[4:] if l.startswith('    ') else l for l in body.split('\n'))
body = re.sub(r'^((?:/\*\*.*?\*/\n)?)(private |)static ', r'\1', body, count=1, flags=re.S)  # top level: no static, no private
head = s[:s.index('\n', s.index('package'))+1]
imports = ''.join(l + '\n' for l in s.split('\n') if l.startswith('import '))
open(name + '.java', 'w').write(head + '\n' + imports + '\n' + body)
open(outer + '.java', 'w').write(rest)
for f in glob.glob('*.java'):
    t = open(f).read(); u = re.sub(r'\b' + outer + r'\.' + name + r'\b', name, t)
    if u != t: open(f, 'w').write(u)
print('moved', name, body.count('\n'), 'lines')
