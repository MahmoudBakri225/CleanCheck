@echo off
cd /d "%~dp0"
if not defined JAVA_HOME (
  for /d %%J in ("C:\Program Files\Java\jdk*" "C:\Program Files\Eclipse Adoptium\jdk*" "C:\Program Files\Microsoft\jdk*" "C:\Program Files\Apache NetBeans\jdk") do (
    if not defined JAVA_HOME if exist "%%~fJ\bin\java.exe" set "JAVA_HOME=%%~fJ"
  )
)

set "JAVA_EXE=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"

"%JAVA_EXE%" -version >nul 2>&1
if errorlevel 1 (
  echo Java 21 or newer was not found. Install a JDK or set JAVA_HOME, then run this file again.
  pause
  exit /b 1
)

if not defined CLEANCHECK_API_USERNAME (
  echo [Notice] CLEANCHECK_API_USERNAME / CLEANCHECK_API_PASSWORD are not set.
  echo          The Web UI and HTML Dashboard work, while /api/v1/* endpoints require both env vars ^(12+ char password^).
)

if exist "%~dp0dist\cleancheck-1.0.0-all-platforms.jar" (
  "%JAVA_EXE%" -jar "%~dp0dist\cleancheck-1.0.0-all-platforms.jar" web . 8080
) else (
  call "%~dp0mvnw.cmd" compile exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=. 8080"
)
if errorlevel 1 echo Server stopped with an error. Check the message above.
pause
