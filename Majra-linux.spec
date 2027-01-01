# -*- mode: python ; coding: utf-8 -*-
import os
from PyInstaller.utils.hooks import collect_data_files, collect_dynamic_libs

datas = [('templates', 'templates')]
if os.path.isdir('static'):
    datas.append(('static', 'static'))
binaries = []
hiddenimports = ['yt_dlp_ejs', 'curl_cffi', 'mutagen', 'cryptography', 'cryptography.hazmat.primitives.asymmetric.ed25519']
datas += collect_data_files('yt_dlp_ejs')
binaries += collect_dynamic_libs('curl_cffi')

a = Analysis(
    ['app.py'],
    pathex=[],
    binaries=binaries,
    datas=datas,
    hiddenimports=hiddenimports,
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=['IPython', 'pytest', 'numpy', 'pandas', 'matplotlib', 'torch', 'tensorflow', 'tkinter'],
    noarchive=False,
    optimize=0,
)
pyz = PYZ(a.pure)

exe = EXE(
    pyz,
    a.scripts,
    a.binaries,
    a.datas,
    [],
    name='Majra',
    debug=False,
    bootloader_ignore_signals=False,
    strip=False,
    upx=False,
    console=False,
)
