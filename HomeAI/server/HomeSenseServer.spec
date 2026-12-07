# -*- mode: python ; coding: utf-8 -*-
from PyInstaller.utils.hooks import collect_data_files

esptool_datas = collect_data_files('esptool')

a = Analysis(
    ['run_homesense.py'],
    pathex=[],
    binaries=[],
    datas=[('static', 'static'), ('firmware_bins', 'firmware_bins')] + esptool_datas,
    hiddenimports=['uvicorn.logging', 'uvicorn.loops.auto', 'uvicorn.protocols.http.auto', 'uvicorn.protocols.websockets.auto', 'uvicorn.lifespan.on', 'serial', 'esptool'],
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=[
        'torch', 'torchvision', 'torchaudio', 'cv2', 'scipy', 'onnxruntime',
        'matplotlib', 'pandas', 'openpyxl', 'playwright', 'transformers',
        'faster_whisper', 'ctranslate2', 'agentscope', 'demucs', 'diffq',
        'julius', 'lameenc', 'sklearn', 'tkinter', 'pytest', 'IPython',
        'numpy', 'lxml', 'cryptography', 'pytz', 'pydoc', 'grpc', 'google'
    ],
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
    name='HomeSenseServer',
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
)
