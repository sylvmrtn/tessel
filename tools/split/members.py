"""Splits a Java class body into its top-level members (with the comments right above each), word for word."""
import re

def scan_end(s, i):
    """Index just past the member starting at i: its ';' at depth 0, or its closing '}' (then a ';' for field arrays)."""
    d = 0; n = len(s)
    while i < n:
        c = s[i]
        if s.startswith('//', i): i = s.index('\n', i); continue
        if s.startswith('/*', i): i = s.index('*/', i) + 2; continue
        if s.startswith('"""', i): i = s.index('"""', i + 3) + 3; continue
        if c == '"' or c == "'":
            q = c; i += 1
            while s[i] != q: i += 2 if s[i] == '\\' else 1
            i += 1; continue
        if c in '({[': d += 1
        elif c in ')}]':
            d -= 1
            if d == 0 and c == '}':
                # a method/class body ends here unless it is an initializer value (then a ';' follows)
                j = i + 1
                while s[j] in ' \t': j += 1
                if s[j] == ';': return j + 1
                if s[j] in ',)': i += 1; continue
                return i + 1
        elif c == ';' and d == 0: return i + 1
        i += 1
    raise ValueError('unterminated')

def members(src, cls):
    """[(kind, name, text, start, end)] for the top-level members of class cls in src; text includes leading comments."""
    m = re.search(r'^(public |final |abstract )*class ' + cls + r'\b[^{]*\{', src, re.M)
    body_start = m.end(); out = []; i = body_start
    pending = i
    while True:
        # skip blank lines and comments, remembering where this member's comments start
        j = i
        while True:
            k = j
            while k < len(src) and src[k] in ' \t\n': k += 1
            if src.startswith('//', k): j = src.index('\n', k) + 1; continue
            if src.startswith('/*', k): j = src.index('*/', k) + 2; continue
            break
        if src[k] == '}': return out, k  # end of class
        end = scan_end(src, k)
        nl = src.index('\n', end)
        rest_of_line = src[end:nl].strip()
        if rest_of_line == '' or rest_of_line.startswith('//'): end = nl + 1
        head = strip(src[k:end])
        sig = re.sub(r'^\s*(@[\w.]+(\s*\([^)]*\))?\s*)+', '', head).split('{')[0].split('=')[0]
        if re.match(r'\s*(@\w+\s*)*((public|private|protected|static|final|abstract)\s+)*(class|interface|record|enum)\s', head):
            kind = 'type'; name = re.search(r'(class|interface|record|enum)\s+(\w+)', head).group(2)
        elif '(' in sig and not re.search(r'=', head.split('(')[0]):
            kind = 'method'; name = re.search(r'(\w+)\s*\(', sig).group(1)
        elif head.lstrip().startswith(('static {', '{')):
            kind = 'init'; name = '<init>'
        else:
            kind = 'field'; name = ','.join(re.findall(r'(\w+)\s*(?:=|;|,)', re.sub(r'=.*', '=', head.replace('\n', ' '), flags=re.S) if '=' in head else head))
            # names declared: every "name =" or "name;" at top level of the declaration
            decl = head.split('=')[0]
            names = re.findall(r'(\w+)\s*(?=[=;,])', head[:len(head)])
        start = i
        out.append([kind, name, src[start:end], start, end, k])
        i = end

def strip(s):
    """The code without comments, strings or chars, same length."""
    out = list(s); i = 0; n = len(s)
    while i < n:
        if s.startswith('//', i):
            j = s.find('\n', i); j = n if j < 0 else j
            for k in range(i, j): out[k] = ' '
            i = j; continue
        if s.startswith('/*', i):
            j = s.index('*/', i) + 2
            for k in range(i, j): out[k] = ' ' if s[k] != '\n' else '\n'
            i = j; continue
        if s[i] in '"\'':
            q = s[i]; j = i + 1
            while s[j] != q: j += 2 if s[j] == '\\' else 1
            for k in range(i + 1, j): out[k] = ' '
            i = j + 1; continue
        i += 1
    return ''.join(out)

def field_names(text):
    t = strip(text)
    t = t[:t.rindex(';')]
    parts, d, cur = [], 0, ''
    for c in t:
        if c in '({[<': d += 1
        elif c in ')}]>': d -= 1
        if c == ',' and d == 0: parts.append(cur); cur = ''
        else: cur += c
    parts.append(cur)
    return [re.findall(r'(\w+)\s*(?:\[\s*\])*\s*$', p.split('=')[0])[0] for p in parts]

def analyse(path, cls):
    s = open(path).read()
    ms, close = members(s, cls)
    sec = None; secs = [m.start() for m in re.finditer(r'// -{5,} (.*?) -{3,}', s)]
    names = {}
    for m in ms:
        if m[0] == 'field': m[1] = ','.join(field_names(m[2]))
        tag = [t for t in re.finditer(r'// -{5,} (.*?) -{3,}', s) if t.start() < m[5]]
        m.append(tag[-1].group(1) if tag else '(top)')
        for n in m[1].split(','): names.setdefault(n, []).append(m)
    for m in ms:
        code = strip(m[2])
        refs = set()
        for x in re.finditer(r'(?<![.\w])(\w+)\b', code):
            if x.group(1) in names: refs.add(x.group(1))
        for x in re.finditer(r'\b(?:this|' + cls + r'\.this)\s*\.\s*(\w+)', code):
            if x.group(1) in names: refs.add(x.group(1))
        m.append(refs - set(m[1].split(',')))
    return s, ms, names, close
