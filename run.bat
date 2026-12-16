@echo off
setlocal EnableExtensions
cd /d "%~dp0.." || goto fail
if not exist "bank\gui\BankApp.java" (
    echo Missing bank\gui\BankApp.java. Check archive extraction.
    goto fail
)
if not exist "bank\audit\AuditJournal.java" (
    echo Missing bank\audit\AuditJournal.java.
    goto fail
)
where javac || goto fail
where java || goto fail
if not exist out mkdir out
javac --release 17 -encoding UTF-8 -cp . -sourcepath . -d out bank/gui/BankApp.java
if errorlevel 1 goto fail
if not exist "out\bank\gui\BankApp.class" (
    echo Compilation did not produce BankApp.class.
    goto fail
)
java -cp "out;." bank.gui.BankApp
if errorlevel 1 goto fail
exit /b 0
:fail
echo NAE Bank launch failed. Check the errors above.
pause
exit /b 1
