#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $(uname -s) != Darwin || $(uname -m) != arm64 ]]; then
    echo "The packaging script supports Apple Silicon macOS." >&2
    exit 2
fi
export JAVA_HOME=${JAVA_HOME:-$(/usr/libexec/java_home -v 25)}
if [[ $("$JAVA_HOME/bin/jpackage" --version) != 25* ]] ||
   ! "$JAVA_HOME/bin/java" -XshowSettings:properties -version 2>&1 | grep -q 'os.arch = aarch64'; then
    echo "Set JAVA_HOME to an Apple Silicon JDK 25." >&2
    exit 2
fi
destination=${1:-target/package}
if [[ -e "$destination/DriverAlert.app" ]]; then
    echo "Choose a destination without an existing DriverAlert.app." >&2
    exit 2
fi
mkdir -p "$destination" target
destination=$(cd "$destination" && pwd)
./mvnw -B -ntp package -DskipTests dependency:build-classpath -Dmdep.includeScope=runtime -Dmdep.outputFile=target/runtime-classpath.txt
staging=$(mktemp -d "$PWD/target/macos-build.XXXXXXXX")
input="$staging/input"
resources="$staging/resources"
mkdir -p "$input" "$resources"

IFS=: read -r -d '' -a jars < <(cat target/runtime-classpath.txt && printf '\0')
manifest="$staging/MANIFEST.MF"
printf 'Manifest-Version: 1.0\nClass-Path: ' > "$manifest"
for dependency in "${jars[@]}"; do
    name=$(basename "$dependency")
    case "$name" in
        javafx-*-mac-aarch64.jar|onnxruntime-*.jar|jackson-*.jar|javacv-[0-9]*.jar|javacpp-[0-9]*.jar|openblas-[0-9]*.jar|opencv-[0-9]*.jar|ffmpeg-[0-9]*.jar)
            case "$name" in
                *-platform-*|*-linux-*|*-windows-*|*-android-*|*-ios-*|*-macosx-x86_64.jar|*-freebsd-*) continue ;;
            esac
            cp "$dependency" "$input/$name"
            printf '\n  %s' "$name" >> "$manifest"
            ;;
    esac
done
printf '\n\n' >> "$manifest"
for artifact in javafx-graphics javacpp openblas opencv ffmpeg; do
    if ! compgen -G "$input/$artifact-*a*r*64.jar" >/dev/null; then
        echo "Required Apple Silicon runtime library missing: $artifact" >&2
        exit 1
    fi
done
"$JAVA_HOME/bin/jar" --create --file "$input/driveralert.jar" --manifest "$manifest" -C target/classes .
cp scripts/download-models.sh THIRD_PARTY_NOTICES.md docs/packaging.md "$input/"
"$JAVA_HOME/bin/java" -Djava.awt.headless=true scripts/packaging/MacIcon.java "$staging/DriverAlert.icns"
"$JAVA_HOME/bin/jmod" extract --dir "$staging/jpackage" "$JAVA_HOME/jmods/jdk.jpackage.jmod"
template="$staging/jpackage/classes/jdk/jpackage/internal/resources/Info-lite.plist.template"
awk '/<\/dict>/ && !added {
    print "  <key>NSCameraUsageDescription</key>"
    print "  <string>DriverAlert uses your camera for local, stationary eye, mouth, and head tracking.</string>"
    added=1
} {print}' "$template" > "$resources/Info.plist"

version=$(sed -n 's/^version=//p' target/classes/driveralert-version.properties)
"$JAVA_HOME/bin/jpackage" --type app-image --name DriverAlert --dest "$destination" \
    --input "$input" --main-jar driveralert.jar --main-class com.driveralert.Launcher \
    --app-version "${version%%-*}" --mac-package-identifier com.driveralert.desktop \
    --icon "$staging/DriverAlert.icns" --resource-dir "$resources" \
    --add-modules java.se,jdk.unsupported,jdk.crypto.ec \
    --jlink-options '--strip-debug --no-man-pages --no-header-files' --java-options '--enable-native-access=ALL-UNNAMED' \
    --java-options '-Ddriveralert.bundle=true'
/usr/libexec/PlistBuddy -c 'Print :NSCameraUsageDescription' "$destination/DriverAlert.app/Contents/Info.plist" >/dev/null
printf 'Built local macOS app image: %s\n' "$destination/DriverAlert.app"
