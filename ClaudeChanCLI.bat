@echo off
setlocal
set BASE=%~dp0
if "%BASE:~-1%"=="\" set BASE=%BASE:~0,-1%
set JAVA=
if exist "D:\wxr-workspace\IntelliJ IDEA 2026.1\jbr\bin\java.exe" set JAVA=D:\wxr-workspace\IntelliJ IDEA 2026.1\jbr\bin\java.exe
if not defined JAVA if exist "D:\jdk17\jdk-17.0.2\bin\java.exe" set JAVA=D:\jdk17\jdk-17.0.2\bin\java.exe
if not defined JAVA if exist "D:\jdk8\jdk8u512-b09\bin\java.exe" set JAVA=D:\jdk8\jdk8u512-b09\bin\java.exe
if not defined JAVA set JAVA=java
"%JAVA%" -Ddecompilercn.home="%BASE%" -jar "%BASE%\ClaudeChan.jar" %*
exit /b %ERRORLEVEL%
