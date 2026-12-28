#!/usr/bin/env python3
"""Modern-Java Hearth UI source -> Java 8 source (records, switches, patterns, Java 9+ library calls)."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from convert import convert_records
from switches import convert as convert_switches
from patterns import convert as convert_patterns

def convert_text(s, path=''):
    recv = r'([A-Za-z_]\w*(?:\.[A-Za-z_]\w*|\([^()]*\))*)'
    for a, b in (('List.of(', 'Compat.listOf('), ('Set.of(', 'Compat.setOf('), ('Map.of(', 'Compat.mapOf('),
                 ('List.copyOf(', 'Compat.listCopy('), ('Set.copyOf(', 'Compat.setCopy('), ('Path.of(', 'Compat.path('),
                 ('Files.readString(', 'Compat.readString('), ('Files.writeString(', 'Compat.writeString(')):
        s = re.sub(r'(?<![\w.])' + re.escape(a), b, s)
    s = s.replace('.toList()', '.collect(java.util.stream.Collectors.toList())')
    s = re.sub(recv + r'\.isBlank\(\)', r'Compat.isBlank(\1)', s)
    s = re.sub(recv + r'\.strip\(\)', r'Compat.strip(\1)', s)
    s = re.sub(recv + r'\.repeat\(([^()]*)\)', r'Compat.repeat(\1, \2)', s)
    s = re.sub(r'URLEncoder\.encode\(([^;\n]*?), StandardCharsets\.UTF_8\)', r'Compat.urlEncode(\1)', s)
    for name in set(re.findall(r'\bStringBuilder\s+(\w+)', s)):
        s = re.sub(r'(?<![\w.])' + re.escape(name) + r'\.isEmpty\(\)', '(' + name + '.length() == 0)', s)
    s = convert_records(s)
    s, manual = convert_switches(s)
    s, manual2 = convert_patterns(s, path)
    if 'Compat.' in s and 'caldoris.hearth.util.Compat' not in s:
        s = re.sub(r'(?m)^(package [^;]+;\s*\n)', r'\1\nimport caldoris.hearth.util.Compat;\n', s, count=1)
    return s, manual, manual2

if __name__ == '__main__':
    src, dst = sys.argv[1], sys.argv[2]
    for root, _, files in os.walk(src):
        for n in files:
            if not n.endswith('.java'): continue
            p = os.path.join(root, n); rel = os.path.relpath(p, src)
            out, m1, m2 = convert_text(open(p).read(), rel)
            o = os.path.join(dst, rel); os.makedirs(os.path.dirname(o), exist_ok=True)
            open(o, 'w').write(out)
            if m1 or m2: print('MANUAL', rel, m1, m2)
