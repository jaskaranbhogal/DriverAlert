#!/usr/bin/env bash
set -euo pipefail
if [[ $# -ne 2 ]]; then
    echo "Usage: smoke-gui.sh GENERATED_VIDEO OUTPUT_DIRECTORY" >&2
    exit 2
fi
cd "$(dirname "$0")/.."
destination=$2
mkdir -p "$destination"
destination=$(cd "$destination" && pwd)
export DRIVERALERT_DATA_DIR
DRIVERALERT_DATA_DIR=$(mktemp -d "$destination/history-data.XXXXXXXX")
./mvnw -B -ntp test-compile dependency:build-classpath -Dmdep.includeScope=runtime -Dmdep.outputFile=target/runtime-classpath.txt
java_command=java
if [[ -n ${JAVA_HOME:-} ]]; then
    java_command="$JAVA_HOME/bin/java"
fi
exec "$java_command" --enable-native-access=ALL-UNNAMED \
  -cp "target/classes:target/test-classes:$(cat target/runtime-classpath.txt)" \
  com.driveralert.ui.GuiIntegrationSmoke "$1" "$destination"
