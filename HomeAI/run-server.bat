@echo off
title HomeSense Web Server
echo Starting HomeSense Server on http://localhost:8000 ...
set PYTHONPATH=C:\Users\TOT DIGI\AppData\Local\Temp\opencode\hsvenv\Lib\site-packages;D:\HomeAI\server
"C:\Users\TOT DIGI\AppData\Local\Python\pythoncore-3.14-64\python.exe" -m uvicorn homesense.main:app --host 0.0.0.0 --port 8000
pause
