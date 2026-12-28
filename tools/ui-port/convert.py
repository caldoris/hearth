#!/usr/bin/env python3
"""One-way converter: modern-Java Hearth source -> Java 8 compatible shared-core source."""
import re, sys, os

def split_top(s, sep=','):
    parts, depth, cur = [], 0, ''
    for ch in s:
        if ch in '<(': depth += 1
        elif ch in '>)': depth -= 1
        if ch == sep and depth == 0:
            parts.append(cur); cur = ''
        else:
            cur += ch
    if cur.strip(): parts.append(cur)
    return [p.strip() for p in parts]

def match_close(src, i, open_ch='{', close_ch='}'):
    """src[i] == open_ch; return index of matching close, skipping strings/chars/comments."""
    depth, n = 0, len(src)
    while i < n:
        c = src[i]
        if src.startswith('//', i):
            i = src.index('\n', i); continue
        if src.startswith('/*', i):
            i = src.index('*/', i) + 2; continue
        if c == '"':
            i += 1
            while src[i] != '"':
                i += 2 if src[i] == '\\' else 1
            i += 1; continue
        if c == "'":
            i += 1
            while src[i] != "'":
                i += 2 if src[i] == '\\' else 1
            i += 1; continue
        if c == open_ch: depth += 1
        elif c == close_ch:
            depth -= 1
            if depth == 0: return i
        i += 1
    raise ValueError('unbalanced')

REC = re.compile(r'(?m)^([ \t]*)((?:public |private |protected |static |final )*)record\s+([A-Z]\w*)\s*(<[^>(]*>)?\s*\(')

def convert_records(src):
    while True:
        m = REC.search(src)
        if not m: return src
        indent, mods, name, generics = m.group(1), m.group(2), m.group(3), m.group(4) or ''
        p_open = m.end() - 1
        p_close = match_close(src, p_open, '(', ')')
        comps = split_top(src[p_open + 1:p_close])
        b_open = src.index('{', p_close)
        header_tail = src[p_close + 1:b_open].strip()
        b_close = match_close(src, b_open)
        body = src[b_open + 1:b_close]
        if re.search(r'(?m)^\s*(public\s+)?' + name + r'\s*\{', body):
            raise SystemExit('compact constructor in record ' + name)
        fields = []
        for c in comps:
            c = re.sub(r'^final\s+', '', c)
            t, n = c.rsplit(None, 1)
            fields.append((t.strip(), n))
        i2 = indent + '    '
        out = []
        access = ' '.join(w for w in mods.split() if w in ('public', 'private', 'protected'))
        out.append(f"{indent}{(access + ' ') if access else ''}static final class {name}{generics}{(' ' + header_tail) if header_tail else ''} {{")
        for t, n in fields: out.append(f"{i2}private final {t} {n};")
        out.append('')
        out.append(f"{i2}public {name}({', '.join(t + ' ' + n for t, n in fields)}) {{")
        for t, n in fields: out.append(f"{i2}    this.{n} = {n};")
        out.append(f"{i2}}}")
        for t, n in fields:
            if not re.search(r'\b' + re.escape(t.split('<')[0]) + r'[^\s(]*\s+' + n + r'\s*\(\s*\)', body) and not re.search(r'\s' + n + r'\s*\(\s*\)\s*\{', body):
                out.append('')
                out.append(f"{i2}public {t} {n}() {{ return {n}; }}")
        out.append(body.rstrip())
        if not re.search(r'\bboolean\s+equals\s*\(', body):
            out.append('')
            out.append(f"{i2}@Override")
            out.append(f"{i2}public boolean equals(Object o) {{")
            out.append(f"{i2}    if (this == o) return true;")
            out.append(f"{i2}    if (!(o instanceof {name})) return false;")
            raw = name + re.sub(r'<[^>]*>', '<?>' if generics else '', generics)
            out.append(f"{i2}    {name}{'<?>' if generics else ''} that = ({name}{'<?>' if generics else ''}) o;")
            conds = []
            for t, n in fields:
                if t in ('int', 'long', 'short', 'byte', 'char', 'boolean'): conds.append(f"{n} == that.{n}")
                elif t in ('double', 'float'): conds.append(f"{t.capitalize() if t=='float' else 'Double'}.compare({n}, that.{n}) == 0")
                else: conds.append(f"java.util.Objects.equals({n}, that.{n})")
            out.append(f"{i2}    return {' && '.join(conds) if conds else 'true'};")
            out.append(f"{i2}}}")
        if not re.search(r'\bint\s+hashCode\s*\(', body):
            out.append('')
            out.append(f"{i2}@Override")
            out.append(f"{i2}public int hashCode() {{")
            out.append(f"{i2}    return java.util.Arrays.deepHashCode(new Object[] {{ {', '.join(n for t, n in fields)} }});")
            out.append(f"{i2}}}")
        if not re.search(r'\bString\s+toString\s*\(', body):
            out.append('')
            out.append(f"{i2}@Override")
            out.append(f"{i2}public String toString() {{")
            out.append(f"{i2}    return \"{name}[\" + " + ' + ", " + '.join(f'"{n}=" + {n}' for t, n in fields) + ' + "]";' if fields else f'{i2}    return "{name}[]";')
            out.append(f"{i2}}}")
        out.append(f"{indent}}}")
        src = src[:m.start()] + '\n'.join(out) + src[b_close + 1:]

if __name__ == '__main__':
    path = sys.argv[1]
    s = open(path).read()
    open(path, 'w').write(convert_records(s))
