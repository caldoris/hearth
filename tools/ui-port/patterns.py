#!/usr/bin/env python3
"""`E instanceof T v` -> `(E instanceof T && (v = (T) E) != null)` with `T v;` hoisted before the statement."""
import os, re, sys
PAT = re.compile(r'\binstanceof\s+([A-Za-z_][\w.]*(?:<[^>()]*>)?)\s+([a-z]\w*)\b(?!\s*[(.])')

def recv_start(src, i):
    """i = index just before 'instanceof' (after trailing space stripped). Return start of receiver expression."""
    j = i
    while True:
        while j > 0 and src[j - 1] == ' ': j -= 1
        if j > 0 and src[j - 1] in ')]':
            close = src[j - 1]; open_ = '(' if close == ')' else '['
            depth = 0
            while j > 0:
                j -= 1
                if src[j] == close: depth += 1
                elif src[j] == open_:
                    depth -= 1
                    if depth == 0: break
            continue
        if j > 0 and src[j - 1] == '"':
            j -= 1
            while j > 0 and not (src[j - 1] == '"' and src[j - 2] != '\\'): j -= 1
            j -= 1
            continue
        k = j
        while k > 0 and (src[k - 1].isalnum() or src[k - 1] in '_$'): k -= 1
        if k == j: return j
        j = k
        if j > 0 and src[j - 1] == '.': j -= 1; continue
        return j

def stmt_start(src, pos):
    depth = 0; j = pos
    while j > 0:
        c = src[j - 1]
        if c == ')': depth += 1
        elif c == '(':
            depth -= 1
        elif depth <= 0 and c in ';{}':
            break
        j -= 1
    while j < pos and src[j] in ' \t\r\n': j += 1
    return j

def convert(src, path):
    manual = []
    while True:
        m = PAT.search(src)
        if not m: return src, manual
        typ, name = m.group(1), m.group(2)
        rs = recv_start(src, m.start())
        recv = src[rs:m.start()].rstrip()
        S = stmt_start(src, rs)
        head = src[S:rs]
        if re.match(r'^(\}\s*)?else\b', src[S:rs].lstrip()) or src[S:S+4] == 'else':
            manual.append(src[:m.start()].count('\n') + 1)
            src = src[:m.start()] + 'instanceof ' + typ + ' /*MANUAL*/ ' + name + src[m.end():]
            continue
        line_start = src.rfind('\n', 0, S) + 1
        indent = re.match(r'[ \t]*', src[line_start:]).group(0)
        repl = f'instanceof {typ} && ({name} = ({typ}) {recv}) != null'
        new_expr = f'({recv} {repl})'
        src = src[:rs] + new_expr + src[m.end():]
        decl = f'{typ} {name};\n{indent}'
        src = src[:S] + decl + src[S:]
