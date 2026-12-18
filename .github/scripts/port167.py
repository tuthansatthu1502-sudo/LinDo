import re, subprocess, sys
from pathlib import Path

BASE = '195279f956bd37d79af179c838b55c86ca6c759b'
unmerged_file = sys.argv[1] if len(sys.argv) > 1 else '/tmp/unmerged.txt'

def sh(*a):
    r = subprocess.run(a, text=True, capture_output=True)
    if r.returncode != 0:
        raise SystemExit(f'cmd failed {a}: {r.stderr}')
    return r.stdout

# 1. Build translation maps from localized base
base_files = sh('git', 'ls-tree', '-r', '--name-only', BASE, 'composeApp/src').splitlines()
enum_map, wrap_map = {}, {}
for p in base_files:
    if not p.endswith('.kt'):
        continue
    s = sh('git', 'show', f'{BASE}:{p}')
    if '/core/copy/LinDo' in p and p.endswith('Copy.kt'):
        for m in re.finditer(r'^\s*[A-Z][A-Z0-9_]+\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"', s, re.M):
            enum_map[m.group(1)] = m.group(2)
    for m in re.finditer(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)', s):
        wrap_map[m.group(1)] = m.group(2)
print(f'dict: enum={len(enum_map)} wrap={len(wrap_map)}')

# New translations added during port iterations (original -> Vietnamese)
NEW_WRAP = {}
NEW_ENUM = {}
wrap_map.update(NEW_WRAP)
enum_map.update(NEW_ENUM)

def apply_wrap(s):
    protected = []
    def protect(m):
        protected.append(m.group(0))
        return f'\x00{len(protected)-1}\x00'
    s = re.sub(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)', protect, s)
    out = []
    for line in s.splitlines(keepends=True):
        st = line.lstrip()
        if st.startswith('//') or st.startswith('*') or st.startswith('/*'):
            out.append(line); continue
        def repl(m):
            key = m.group(1)
            vi = wrap_map.get(key)
            if vi is None:
                return m.group(0)
            return f'platformCopy("{key}", "{vi}")'
        out.append(re.sub(r'"((?:[^"\\]|\\.)*)"', repl, line))
    s = ''.join(out)
    s = re.sub('\x00(\\d+)\x00', lambda m: protected[int(m.group(1))], s)
    if 'platformCopy(' in s and 'import do_.linux.lindo.core.copy.platformCopy' not in s:
        s = re.sub(r'(^package .*\n)', r'\1import do_.linux.lindo.core.copy.platformCopy\n', s, count=1)
    return s

def apply_enum(s):
    def repl(m):
        pre, name, orig, vi, tail = m.groups()
        if vi is None:
            vi = enum_map.get(orig)
        if vi is None:
            return m.group(0)
        return f'{pre}{name}("{orig}", "{vi}"){tail}'
    return re.sub(r'^(\s*)([A-Z][A-Z0-9_]+)\(\s*"((?:[^"\\]|\\.)*)"\s*(?:,\s*"((?:[^"\\]|\\.)*)")?\s*\)(,?.*)$', repl, s, flags=re.M)

# 2. Resolve conflicts
unmerged = [l.strip() for l in open(unmerged_file) if l.strip()]
for path in unmerged:
    if path.endswith('LinDoCopyContract.kt'):
        sh('git', 'checkout', '--ours', '--', path)
        p = Path(path); s = p.read_text()
        anchor = '                clean.contains("登录状态已过期") ||\n'
        add = ('                clean.contains("登录状态已失效") ||\n'
               '                clean.contains("you need to be logged in", ignoreCase = true) ||\n'
               '                clean.contains("not logged in", ignoreCase = true) ||\n'
               '                clean.contains(LinDoNetworkCopy.AUTH_EXPIRED_RELOGIN_RETRY.text) ||\n')
        assert anchor in s, 'anchor missing'
        s = s.replace(anchor, anchor + add, 1)
        p.write_text(s)
    else:
        sh('git', 'checkout', '--theirs', '--', path)
        p = Path(path); s = p.read_text()
        if '/core/copy/' in path:
            s = apply_enum(s)
        elif '/ui/' in path or '/core/network/' in path:
            s = apply_wrap(s)
        p.write_text(s)
    sh('git', 'add', path)

# 3. Scan remaining Chinese literals in upstream-changed composeApp sources
UPSTREAM_165 = '7f279ca55ec3319a4e8869cd266147bdf57c3bf9'
UPSTREAM_167 = sh('git', 'rev-parse', 'FETCH_HEAD').strip()
changed = set(sh('git', 'diff', '--name-only', UPSTREAM_165, UPSTREAM_167, '--', 'composeApp/src/commonMain', 'composeApp/src/androidMain').splitlines())
report = []
for p in sorted(Path('composeApp/src').rglob('*.kt')):
    rel = str(p)
    if rel not in changed:
        continue
    s = p.read_text()
    masked = re.sub(r'platformCopy\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"(?:[^"\\]|\\.)*"\s*\)',
                    lambda m: 'platformCopy("__VI__")', s)
    masked = re.sub(r'^(\s*[A-Z][A-Z0-9_]+\(\s*)"((?:[^"\\]|\\.)*)"(\s*,\s*"(?:[^"\\]|\\.)*"\s*\))',
                    r'\1"__VI__"\3', masked, flags=re.M)
    for i, line in enumerate(masked.splitlines(), 1):
        st = line.lstrip()
        if st.startswith('//') or st.startswith('*') or st.startswith('/*'):
            continue
        for m in re.finditer(r'"((?:[^"\\]|\\.)*)"', line):
            t = m.group(1)
            if re.search(r'[\u4e00-\u9fff]', t):
                report.append(f'{rel}:{i}: {t}')
print('=== REMAINING CHINESE ===')
print(f'TOTAL={len(report)}')
for r in report:
    print(r)
