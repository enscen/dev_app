$env:IDF_PATH = "D:\esp\esp-idf"
$env:IDF_TOOLS_PATH = "D:\esp\idf-tools"
$env:PATH = "D:\esp\idf-tools\tools\ccache\4.12.1\ccache-4.12.1-windows-x86_64;D:\esp\idf-tools\tools\ninja\1.12.1;D:\esp\idf-tools\tools\cmake\3.30.2\bin;D:\esp\idf-tools\tools\riscv32-esp-elf\esp-14.2.0_20260121\riscv32-esp-elf\bin;D:\esp\idf-tools\python_env\idf5.5_py3.11_env\Scripts;C:\WINDOWS\system32;C:\WINDOWS"
Set-Location "D:\HomeAI\firmware\esp32s3-node"
ninja -C build -j 2
