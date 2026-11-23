#!/usr/bin/env bash
# Run Rekkt.
#   ./run.sh            multiplayer server (reads ./rekkt.properties)
#   ./run.sh local      single player in this terminal, nothing saved
set -euo pipefail
cd "$(dirname "$0")"

PG_JAR="${PG_JAR:-/usr/share/java/postgresql.jar}"
[ -f build/rekkt.jar ] || ./build.sh

exec java -Xmx256m -Djava.net.preferIPv4Stack=true -cp "build/rekkt.jar:$PG_JAR" rekkt.Main "${@:-server}"
