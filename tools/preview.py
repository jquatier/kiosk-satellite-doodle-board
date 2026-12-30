#!/usr/bin/env python3
"""Draw the cards on this computer, without a kiosk, and write the README's pictures to docs/.

The card is drawn by its own code, BoardCard, onto a stand-in for Android's drawing classes under tools/preview.
It needs a JDK and nothing else. Fonts differ a little from a kiosk's. What the peek's template
writes over it, how long ago it was drawn on, is added by the preview where the template puts it.

    python3 tools/preview.py            # the README's pictures, into docs/
    python3 tools/preview.py out/       # every picture, into out/
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
README = {'light-auto.png': 'board-light.png', 'note-dark.png': 'board-dark.png', 'peek.png': 'peek.png', 'locked.png': 'board-locked.png', 'small.png': 'board-small.png'}
java_home = os.environ.get('JAVA_HOME')
def tool(name):
    return str(Path(java_home) / 'bin' / name) if java_home else name
package = 'io/github/jquatier/doodleboard'
sources = [*sorted((root / 'tools/preview').rglob('*.java')),
           root / 'sdk/src/me/jxl/kiosk/plugins/CardRenderer.java', root / 'sdk/src/me/jxl/kiosk/plugins/CardSurface.java',
           root / 'src' / package / 'Notes.java', root / 'src' / package / 'BoardCard.java']
with tempfile.TemporaryDirectory(prefix='doodle-board-preview-') as temp:
    classes, shots = Path(temp) / 'classes', Path(temp) / 'shots'
    classes.mkdir()
    shots.mkdir()
    subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-nowarn', '-d', str(classes), *map(str, sources)], check=True)
    subprocess.run([tool('java'), '-Djava.awt.headless=true', '-ea', '-cp', str(classes), 'io.github.jquatier.doodleboard.Preview', str(shots)], check=True, stdout=subprocess.DEVNULL)
    if len(sys.argv) > 1:
        out = Path(sys.argv[1])
        out.mkdir(parents=True, exist_ok=True)
        for shot in sorted(shots.glob('*.png')):
            shutil.copy(shot, out / shot.name)
    else:
        for shot, name in README.items():
            shutil.copy(shots / shot, root / 'docs' / name)
    print('Pictures written to', sys.argv[1] if len(sys.argv) > 1 else 'docs/')
