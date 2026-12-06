#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -B -ntp compile dependency:build-classpath -Dmdep.includeScope=runtime -Dmdep.outputFile=target/runtime-classpath.txt
java_command=java
if [[ -n ${JAVA_HOME:-} ]]; then
  java_command="$JAVA_HOME/bin/java"
fi
exec "$java_command" --enable-native-access=ALL-UNNAMED -Djava.awt.headless=true \
  "-Ddriveralert.benchmarkHardware=${DRIVERALERT_BENCHMARK_HARDWARE:-Unspecified hardware}" \
  -cp "target/classes:$(cat target/runtime-classpath.txt)" com.driveralert.evaluation.EvaluationRunner "$@"
