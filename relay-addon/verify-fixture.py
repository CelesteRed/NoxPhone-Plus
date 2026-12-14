#!/usr/bin/env python3
"""Compile/run the adapter against deliberately minimal upstream API stubs, not a live relay."""
from pathlib import Path
import shutil, subprocess, tempfile
here=Path(__file__).resolve().parent
with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp); src=root/'src'; shutil.copytree(here/'fixture',src)
    pkg=src/'dev/phonemod/relay'; shutil.copy2(here/'PlusGroups.java',pkg)
    for name in ['GroupConsent','GroupRoute']:
        original=here.parent/'relay-lab/src/dev/phonemod/lab'/f'{name}.java'
        (pkg/f'{name}.java').write_text(original.read_text(encoding='utf-8').replace('package dev.phonemod.lab;','package dev.phonemod.relay;',1),encoding='utf-8')
    classes=root/'classes'; classes.mkdir()
    subprocess.run(['javac','-d',str(classes),*[str(p) for p in src.rglob('*.java')]],check=True)
    subprocess.run(['java','-ea','-cp',str(classes),'dev.phonemod.relay.Fixture'],check=True)
