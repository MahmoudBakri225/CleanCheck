@echo off
cd /d "%~dp0"
if not defined JAVA_HOME (
  for /d %%J in ("C:\Program Files\Java\jdk*" "C:\Program Files\Eclipse Adoptium\jdk*" "C:\Program Files\Microsoft\jdk*" "C:\Program Files\Apache NetBeans\jdk") do (
    if not defined JAVA_HOME if exist "%%~fJ\bin\javac.exe" set "JAVA_HOME=%%~fJ"
  )
)
if not exist "%JAVA_HOME%\bin\javac.exe" (
  echo Java JDK 21 or newer was not found. Install a JDK, then run this file again.
  pause
  exit /b 1
)
call "%~dp0mvnw.cmd" compile exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=. 8080"
if errorlevel 1 echo Server stopped with an error. Check the message above.
pause
