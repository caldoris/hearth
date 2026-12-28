#!/usr/bin/env python3
"""Arrow-form switch (statement or expression) -> classic switch. Handles: statement, `return switch`, `x = switch`."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from convert import match_close

def skip_expr(src, i):
    """From i, return index of the ';' that ends the expression (depth 0), skipping strings/chars/comments."""
    depth, n = 0, len(src)
    while i < n:
        c = src[i]
        if src.startswith('//', i): i = src.index('\n', i); continue
        if src.startswith('/*', i): i = src.index('*/', i) + 2; continue
        if c == '"':
            i += 1
            while src[i] != '"': i += 2 if src[i] == '\\' else 1
            i += 1; continue
        if c == "'":
            i += 1
            while src[i] != "'": i += 2 if src[i] == '\\' else 1
            i += 1; continue
        if c in '({[': depth += 1
        elif c in ')}]': depth -= 1
        elif c == ';' and depth == 0: return i
        i += 1
    raise ValueError

SW = re.compile(r'switch\s*\(')

def convert_one(src, m):
    s0 = m.start()
    p_open = m.end() - 1
    p_close = match_close(src, p_open, '(', ')')
    selector = src[p_open + 1:p_close]
    b_open = src.index('{', p_close)
    b_close = match_close(src, b_open)
    body = src[b_open + 1:b_close]
    if '->' not in re.sub(r'"(\\.|[^"\\])*"', '""', body):
        return None
    line_start = src.rfind('\n', 0, s0) + 1
    prefix = src[line_start:s0]
    mode, target = 'stmt', None
    pm = re.match(r'^(\s*)return\s+$', prefix)
    am = re.match(r'^(\s*)(?:[\w<>\[\], .?]+\s+)?(\w+)\s*=\s*$', prefix)
    if pm: mode = 'return'; indent = pm.group(1)
    elif am: mode = 'assign'; target = am.group(2); indent = am.group(1)
    elif prefix.strip() == '': indent = prefix
    else: return 'manual'
    end = b_close + 1
    if mode != 'stmt':
        assert src[end] == ';', src[s0:end + 20]
        end += 1
    i, out, has_default = 0, [], False
    ind2 = indent + '    '
    while True:
        while i < len(body) and body[i].isspace(): i += 1
        if i >= len(body): break
        if body.startswith('//', i) or body.startswith('/*', i):
            j = body.index('\n', i) if body.startswith('//', i) else body.index('*/', i) + 2
            out.append(ind2 + body[i:j].strip()); i = j; continue
        arrow = body.index('->', i)
        labels = body[i:arrow].strip()
        if labels.startswith('default'):
            has_default = True; lab = ['default:']
        else:
            assert labels.startswith('case '), labels
            lab = [f'case {x.strip()}:' for x in labels[5:].split(',')]
        i = arrow + 2
        while body[i].isspace(): i += 1
        for l in lab[:-1]: out.append(ind2 + l)
        if body[i] == '{':
            j = match_close(body, i)
            blk = body[i:j + 1]; i = j + 1
            if mode == 'return':
                blk = re.sub(r'\byield\s+', 'return ', blk)
            elif mode == 'assign':
                blk = re.sub(r'\byield\s+([^;]*);', lambda mm: f'{target} = {mm.group(1)}; break;', blk)
            last = re.findall(r'(\w+)[^;{}]*;\s*\}\s*$', blk)
            nocomments = re.sub(r'//[^\n]*', '', blk)
            ends_abrupt = bool(re.search(r'\b(return|throw|continue|break)\b[^;{}]*;\s*\}\s*$', nocomments))
            out.append(ind2 + lab[-1] + ' ' + blk + ('' if ends_abrupt else ' break;'))
        else:
            j = skip_expr(body, i)
            expr = body[i:j].strip(); i = j + 1
            if expr.startswith('throw '):
                out.append(ind2 + lab[-1] + ' ' + expr + ';')
            elif mode == 'return':
                out.append(ind2 + lab[-1] + ' return ' + expr + ';')
            elif mode == 'assign':
                out.append(ind2 + lab[-1] + f' {target} = {expr}; break;')
            else:
                out.append(ind2 + lab[-1] + ' ' + expr + '; break;')
    if mode == 'assign' and not has_default:
        out.append(ind2 + 'default: throw new IllegalStateException("Unhandled: " + (' + selector + '));')
    new = f'switch ({selector}) {{\n' + '\n'.join(out) + f'\n{indent}}}'
    if mode == 'return' and not has_default:
        new += f'\n{indent}throw new IllegalStateException("Unhandled: " + ({selector}));'
    if mode == 'assign' and not has_default:
        pass
    if mode == 'return':
        new = new
    return (line_start + len(prefix) - len(prefix) if False else s0 - (len(prefix) if mode in ('return', 'assign') else 0), end, new if mode == 'stmt' else new, mode, prefix)

def convert(src):
    pos = 0
    manual = []
    while True:
        m = SW.search(src, pos)
        if not m: break
        r = convert_one(src, m)
        if r is None: pos = m.end(); continue
        if r == 'manual':
            manual.append(src[:m.start()].count('\n') + 1); pos = m.end(); continue
        start, end, new, mode, prefix = r
        if mode == 'assign':
            decl = re.match(r'^(\s*)((?:[\w<>\[\], .?]+\s+)?)(\w+)\s*=\s*$', prefix)
            if decl.group(2).strip():
                head = f'{decl.group(1)}{decl.group(2).rstrip()} {decl.group(3)};\n{decl.group(1)}'
            else:
                head = decl.group(1)
            src = src[:start] + head + new + src[end:]
        elif mode == 'return':
            ind = re.match(r'^(\s*)', prefix).group(1)
            src = src[:start] + ind + new + src[end:]
        else:
            src = src[:start] + new + src[end:]
        pos = start + 1
    return src, manual

if __name__ == '__main__':
    for p in sys.argv[1:]:
        s = open(p).read()
        s, manual = convert(s)
        open(p, 'w').write(s)
        if manual: print(p, 'MANUAL switch at lines', manual)
