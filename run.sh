#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p out/bank/gui
javac --release 17 -encoding UTF-8 -d out api/*.java core/*.java audit/*.java simulation/*.java gui/*.java
cp -R gui/assets out/bank/gui/
case "${1:-gui}" in
    gui) exec java -cp out bank.gui.BankApp ;;
    simulation) exec java -cp out bank.simulation.Main ;;
    test) java -cp out bank.audit.AuditSelfTest
          exec java -cp out bank.simulation.SimulationSelfTest ;;
    *) echo "Use gui, simulation or test" >&2; exit 1 ;;
esac
