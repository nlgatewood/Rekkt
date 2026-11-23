#!/usr/bin/env bash
# Build Rekkt into build/rekkt.jar (needs a JDK 17+).
set -euo pipefail
cd "$(dirname "$0")"

PG_JAR="${PG_JAR:-/usr/share/java/postgresql.jar}"

rm -rf build
mkdir -p build/classes

javac --release 17 -encoding UTF-8 -Xlint:unchecked -d build/classes -cp "$PG_JAR" $(find src -name '*.java')

# Game data (XML, banner) goes on the classpath alongside the classes
(cd src && find rekkt/lib -type f -exec install -D -m 644 {} ../build/classes/{} \;)

jar --create --file build/rekkt.jar --main-class rekkt.Main -C build/classes .
echo "Built build/rekkt.jar"
