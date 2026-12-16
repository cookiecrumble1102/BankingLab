#!/bin/sh
set -eu
cd "$(dirname "$0")/.." || exit 1
rm -rf out
mkdir out
javac --release 17 -encoding UTF-8 -d out bank/api/*.java bank/core/*.java bank/audit/*.java bank/gui/*.java
java -cp 'out:.' bank.gui.BankApp
