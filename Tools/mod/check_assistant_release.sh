#!/usr/bin/env bash
# JVM-only R8 smoke test for the native assistant's protobuf initialization.
# It builds no APK, touches no account/model data, and makes no network requests.
set -euo pipefail

if [[ $# != 3 || -z "${JAVA_HOME:-}" ]]; then
    echo "Usage (JDK 21): JAVA_HOME=/path/to/jdk bash $0 /path/to/builder-9.5.2.jar /path/to/tasks-genai-0.10.32.aar /path/to/protobuf-javalite-4.26.1.jar" >&2
    exit 2
fi
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
rules="$root/TMessagesProj/src/mod/consumer-rules.pro"
for input in "$1" "$2" "$3" "$rules"; do
    [[ -s "$input" ]] || { echo "Missing or empty input: $input" >&2; exit 2; }
done
java="$JAVA_HOME/bin/java"
javac="$JAVA_HOME/bin/javac"
jar="$JAVA_HOME/bin/jar"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
unzip -p "$2" classes.jar > "$tmp/mediapipe.jar"
cat > "$tmp/LumaReleaseProbe.java" <<'JAVA'
import com.google.mediapipe.tasks.genai.llminference.jni.proto.LlmOptionsProto.LlmModelSettings;

public final class LumaReleaseProbe {
    public static void main(String[] args) throws Exception {
        byte[] settings = LlmModelSettings.newBuilder()
                .setModelPath("synthetic-local-model")
                .setMaxTokens(1280)
                .setLlmPreferredBackend(LlmModelSettings.LlmPreferredBackend.CPU)
                .build()
                .toByteArray(); // The real engine performs this before calling nativeCreateEngine().
        LlmModelSettings roundTrip = LlmModelSettings.parseFrom(settings);
        if (roundTrip.getMaxTokens() != 1280
                || !"synthetic-local-model".equals(roundTrip.getModelPath())
                || roundTrip.getLlmPreferredBackend() != LlmModelSettings.LlmPreferredBackend.CPU) {
            throw new IllegalStateException("MediaPipe settings round trip mismatch");
        }
        System.out.println("Minified MediaPipe settings round trip OK");
    }
}
JAVA
"$javac" --release 17 -cp "$tmp/mediapipe.jar:$3" -d "$tmp" "$tmp/LumaReleaseProbe.java"
"$jar" cf "$tmp/probe.jar" -C "$tmp" LumaReleaseProbe.class
cat > "$tmp/probe.pro" <<'RULES'
# This JVM probe deliberately omits Android runtime classes. It runs only the protobuf path.
-dontwarn **
-keep class LumaReleaseProbe { public static void main(java.lang.String[]); }
RULES
"$java" -cp "$1" com.android.tools.r8.R8 --classfile --release --lib "$JAVA_HOME" \
    --pg-conf "$tmp/probe.pro" --pg-conf "$rules" --output "$tmp/optimized.jar" \
    "$tmp/probe.jar" "$tmp/mediapipe.jar" "$3"
"$java" -cp "$tmp/optimized.jar" LumaReleaseProbe
