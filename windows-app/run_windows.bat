@echo off
cd /d "%~dp0"
py -3 enhanced_sound_pc.py
if errorlevel 1 pause
