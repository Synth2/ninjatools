#!/usr/bin/env python3
"""srg.py <official.Class.Name> [member ...] - print SRG names of fields/methods (all overloads) for MC 1.20.1."""
import re
import sys

BASE = '/home/homer/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/libraries/'
MOJ = BASE + 'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-mappings.txt'
TSRG = BASE + 'de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412-mappings-merged.txt'

PRIM = {'void': 'V', 'boolean': 'Z', 'byte': 'B', 'char': 'C', 'short': 'S', 'int': 'I', 'long': 'J', 'float': 'F', 'double': 'D'}

classes = {}   # official -> obf
members = {}   # official class -> list of (kind, official name, obf name, ret, params)
cur = None
for line in open(MOJ):
    if line.startswith('#'):
        continue
    if not line.startswith(' '):
        off, obf = line.rstrip(':\n').split(' -> ')
        classes[off] = obf
        cur = members.setdefault(off, [])
        continue
    line = line.strip()
    left, obf = line.split(' -> ')
    m = re.match(r'(?:\d+:\d+:)?(\S+) (\S+)\((.*)\)$', left)
    if m:
        cur.append(('m', m.group(2), obf, m.group(1), [p for p in m.group(3).split(',') if p]))
    else:
        typ, name = left.split(' ')
        cur.append(('f', name, obf, typ, None))


def desc(t):
    dims = t.count('[]')
    t = t.replace('[]', '')
    d = PRIM.get(t) or 'L' + classes.get(t, t).replace('.', '/') + ';'
    return '[' * dims + d


tsrg = {}  # obf class -> {(obf name, obf desc or None): srg}
cur = None
for line in open(TSRG):
    if line.startswith('tsrg2'):
        continue
    if not line.startswith('\t'):
        obf = line.split()[0]
        cur = tsrg.setdefault(obf, {})
        continue
    if line.startswith('\t\t'):
        continue
    parts = line.split()
    if len(parts) == 2:
        cur[(parts[0], None)] = parts[1]
    elif len(parts) == 3:
        cur[(parts[0], parts[1])] = parts[2]

cls = sys.argv[1]
want = set(sys.argv[2:])
obfc = classes[cls]
for kind, name, obf, ret, params in members[cls]:
    if want and name not in want:
        continue
    if kind == 'f':
        print('field ', ret, name, '->', tsrg[obfc].get((obf, None), '?'))
    else:
        d = '(' + ''.join(desc(p) for p in params) + ')' + desc(ret)
        print('method', ret, name + '(' + ','.join(params) + ')', '->', tsrg[obfc].get((obf, d), '?(' + d + ')'))
