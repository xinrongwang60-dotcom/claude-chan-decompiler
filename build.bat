@echo off
setlocal
set BASE=%~dp0
set SRC=%BASE%src
set OUT=%BASE%build
set DIST=%BASE%dist
set JAVAC=D:\jdk8\jdk8u512-b09\bin\javac.exe
set JAR=D:\jdk8\jdk8u512-b09\bin\jar.exe

if exist "%OUT%" rmdir /s /q "%OUT%"
if not exist "%OUT%" mkdir "%OUT%"
dir /s /b "%SRC%\*.java" > "%OUT%\sources.txt"
"%JAVAC%" -encoding UTF-8 -source 1.8 -target 1.8 -g -nowarn -cp "%BASE%lib\rsyntaxtextarea.jar" -d "%OUT%" @"%OUT%\sources.txt"
if errorlevel 1 goto :fail

rem RSyntaxTextArea 类合并进主 jar（免 Class-Path，单文件分发）
pushd "%OUT%"
"%JAR%" xf "%BASE%lib\rsyntaxtextarea.jar"
popd

if not exist "%DIST%" mkdir "%DIST%"
if exist "%DIST%\ClaudeChan.jar" del "%DIST%\ClaudeChan.jar"
if not exist "%OUT%\res" mkdir "%OUT%\res"
if exist "%BASE%icons\claude_chan_256.png" copy /y "%BASE%icons\claude_chan_256.png" "%OUT%\res\" >nul
for %%S in (16 32 48 64 128) do (
  if exist "%BASE%icons\claude_chan_%%S.png" copy /y "%BASE%icons\claude_chan_%%S.png" "%OUT%\res\" >nul
)
rem v3.0.0 多语言资源打进 jar
if exist "%BASE%res\i18n" (
  if not exist "%OUT%\res\i18n" mkdir "%OUT%\res\i18n"
  copy /y "%BASE%res\i18n\*.properties" "%OUT%\res\i18n\" >nul
)
"%JAR%" cfe "%DIST%\ClaudeChan.jar" cn.wxr.decompiler.Main -C "%OUT%" .
if errorlevel 1 goto :fail
if not exist "%DIST%\lib" mkdir "%DIST%\lib"
if exist "%BASE%lib\cfr-bcv.jar" copy /y "%BASE%lib\cfr-bcv.jar" "%DIST%\lib\" >nul
if exist "%BASE%lib\dex2jar-bcv.jar" copy /y "%BASE%lib\dex2jar-bcv.jar" "%DIST%\lib\" >nul
if exist "%BASE%ClaudeChanCLI.bat" copy /y "%BASE%ClaudeChanCLI.bat" "%DIST%\" >nul
echo BUILD OK: %DIST%\ClaudeChan.jar
goto :eof
:fail
echo BUILD FAILED
exit /b 1
