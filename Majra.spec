# -*- mode: python ; coding: utf-8 -*-
import os
from PyInstaller.utils.hooks import collect_data_files, collect_dynamic_libs

datas = [('templates', 'templates')]
if os.path.isdir('static'):
    datas.append(('static', 'static'))
binaries = []
for bin_name in ('ffmpeg.exe', 'ffprobe.exe'):
    if os.path.isfile(bin_name):
        binaries.append((bin_name, '.'))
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
    excludes=['IPython', 'pytest', 'numpy', 'pandas', 'matplotlib', 'torch', 'tensorflow', 'PyQt5', 'PyQt6', 'PySide6', 'tkinter', 'clr', 'pythonnet'],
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
    upx=True,
    upx_exclude=[],
    runtime_tmpdir=None,
    console=False,
    disable_windowed_traceback=False,
    argv_emulation=False,
    target_arch=None,
    codesign_identity=None,
    entitlements_file=None,
    icon=['app_icon.ico'],
)
