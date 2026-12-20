#!/usr/bin/env bash
# JVM-only checks for the mod. No Android SDK, native submodules or personal configuration.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../../TMessagesProj"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fetch_test_library() {
    local path="$1" digest="$2" jar="$work/${1##*/}"
    local mirror url
    for mirror in \
        "https://repo.maven.apache.org/maven2" \
        "https://maven-central.storage-download.googleapis.com/maven2"; do
        url="$mirror/$path"
        if curl -fsSL --retry 2 --retry-delay 2 "$url" --output "$jar"; then
            if printf '%s  %s\n' "$digest" "$jar" | sha256sum --check; then
                return 0
            fi
        fi
        rm -f "$jar"
    done
    echo "Failed to download verified test library: $path" >&2
    return 1
}
fetch_test_library junit/junit/4.13.2/junit-4.13.2.jar \
    8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3
fetch_test_library org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar \
    66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9
fetch_test_library com/google/code/gson/gson/2.11.0/gson-2.11.0.jar \
    57928d6e5a6edeb2abd3770a8f95ba44dce45f3b23b7a9dc2b309c581552a78b
mapfile -t tests < <(find src/test/java/org/telegram/ui src/test/java/org/telegram/messenger/forkgram src/test/java/org/telegram/lumaassistant src/test/java/org/telegram/lumamotion src/test/java/org/telegram/lumastyle \
    -name '*Test.java' -type f | LC_ALL=C sort)
javac --release 17 -proc:none -encoding UTF-8 -cp "$work/*" -sourcepath src/mod/java \
    -d "$work/classes" "${tests[@]}"
tests=("${tests[@]#src/test/java/}")
tests=("${tests[@]%.java}")
java -cp "$work/classes:$work/*" org.junit.runner.JUnitCore "${tests[@]//\//.}"
