@echo off
setlocal
cd /d "%~dp0" || goto fail
if not exist out\bank\gui\assets mkdir out\bank\gui\assets
javac --release 17 -encoding UTF-8 -d out api\*.java core\*.java audit\*.java simulation\*.java gui\*.java || goto fail
copy /Y gui\assets\*.png out\bank\gui\assets\ >nul || goto fail
set "entry=bank.gui.BankApp"
if /I "%~1"=="simulation" set "entry=bank.simulation.Main"
if /I "%~1"=="test" (
    java -cp out bank.audit.AuditSelfTest || goto fail
    set "entry=bank.simulation.SimulationSelfTest"
)
java -cp out %entry% || goto fail
exit /b 0
:fail
echo BankingLab launch failed.
pause
exit /b 1
