@echo off
setlocal
set BASE=%~dp0
set STUB=D:\jd-gui-windows-1.6.6-原版备份\jd-gui.exe
if not exist "%STUB%" set STUB=D:\jd-gui-windows-1.6.6\jd-gui.exe
if not exist "%STUB%" (
  echo [ERROR] 找不到 launch4j 引导器 jd-gui.exe，请修改本脚本里的 STUB 路径
  exit /b 1
)
if not exist "%BASE%dist\ClaudeChan.jar" (
  echo [ERROR] 请先运行 build.bat 生成 ClaudeChan.jar
  exit /b 1
)
if not exist "%BASE%icons\icon_master.png" (
  python "%BASE%tools\icon_gen.py"
  if errorlevel 1 goto :fail
)
python "%BASE%tools\build_exe.py" "%STUB%" "%BASE%dist\ClaudeChan.jar" "%BASE%dist\ClaudeChan.exe"
if errorlevel 1 goto :fail
echo EXE OK: %BASE%dist\ClaudeChan.exe
goto :eof
:fail
echo EXE BUILD FAILED
exit /b 1
