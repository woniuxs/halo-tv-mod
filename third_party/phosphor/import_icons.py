"""Regenerate the exact subset referenced by HaloTV using a local Git clone of Phosphor core."""
from pathlib import Path
import hashlib
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

COMMIT = '2b75f3ad12b420c9504ef05df8d2564a28f8500e'
VERSION = '2.1.1'
UPSTREAM = 'https://github.com/phosphor-icons/core'
ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / 'app/src/main'
HERE = Path(__file__).resolve().parent


def fetch(path):
    return subprocess.check_output(['git', '-C', sys.argv[1], 'show', COMMIT + ':' + path])


def normalize_numbers(path):
    def normalized(match):
        number = match.group()
        if number.startswith('-.'):
            return '-0' + number[1:]
        if number.startswith('.'):
            # A positive value can immediately follow a previous decimal.
            prefix = ',' if match.start() and path[match.start()-1].isdigit() else ''
            return prefix + '0' + number
        return number
    return re.sub(r'-?(?:\d+(?:\.\d+)?|\.\d+)', normalized, path)


def convert(source):
    doc = ET.fromstring(source)
    assert doc.attrib['viewBox'] == '0 0 256 256'
    assert len(doc) == 1 and doc[0].tag.endswith('}path')
    assert set(doc[0].attrib) == {'d'} and 'transform' not in doc.attrib
    # Legacy Android path parsers need leading zeroes on signed and unsigned
    # fractions, including compact SVG pairs such as -.26.25.
    d = normalize_numbers(doc[0].attrib['d'])
    assert re.fullmatch(r'[A-Za-z0-9 ,.+\-]+', d)
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Phosphor Icons {VERSION} / MIT. See assets/licenses/Phosphor-MIT.txt. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="256" android:viewportHeight="256">
    <path android:fillColor="#FFFFFFFF" android:pathData="{d}" />
</vector>
'''


def main():
    notice = MAIN / 'assets/licenses/Phosphor-MIT.txt'
    notice.parent.mkdir(parents=True, exist_ok=True)
    notice.write_bytes(f'Phosphor Icons core {VERSION}\n{UPSTREAM}/tree/{COMMIT}\n\n'.encode() + fetch('LICENSE'))
    names = set()
    for module in ('app', 'lite'):
        for code in (ROOT / module / 'src/main').rglob('*.kt'):
            names.update(re.findall(r'R\.drawable\.(ph_[a-z0-9_]+)', code.read_text()))
    out = MAIN / 'res/drawable'
    out.mkdir(parents=True, exist_ok=True)
    manifest = ['resource\tstyle\tsource\tsource_sha256']
    for name in sorted(names):
        style = 'bold' if name.endswith('_bold') else 'regular'
        path = 'assets/' + style + '/' + name[3:].replace('_', '-') + '.svg'
        svg = fetch(path)
        (out / (name + '.xml')).write_text(convert(svg))
        manifest.append('\t'.join([name, style, path, hashlib.sha256(svg).hexdigest()]))
    for item in out.glob('ph_*.xml'):
        if item.stem not in names:
            item.unlink()
    (HERE / 'icons.tsv').write_text('\n'.join(manifest) + '\n')
    print(len(names), 'unique icons')


if __name__ == '__main__':
    main()
