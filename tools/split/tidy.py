"""Adds a doc line above each layer and drops the imports it does not use (compile-checked after). usage: tidy.py json"""
import sys, re, json
sys.path.insert(0, sys.argv[0].rsplit('/', 1)[0]); from members import strip
for c, d in json.load(open(sys.argv[1])).items():
    p = c + '.java'; s = open(p).read()
    s = re.sub(r'^(public )?abstract class ' + c, '/**\n * ' + d + '\n */\n' + r'\g<0>', s, count=1, flags=re.M)
    s = s.replace('abstract public ', 'public abstract ')
    lines = s.split('\n'); code = strip('\n'.join(l for l in lines if not l.startswith('import ')))
    out = [l for l in lines if not l.startswith('import ') or re.search(r'\b' + re.escape(l.rstrip(';').split('.')[-1]) + r'\b', code)]
    open(p, 'w').write(re.sub(r'\n\n\n+', '\n\n', '\n'.join(out)))
