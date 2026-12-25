#!/usr/bin/env bash
# Linux x86_64, JDK 21, Android command-line tools. Run prepare before generating
# the personal JNI library. Run assemble after, without CI credentials in the environment.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Android SDK not found}}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export NDK_VERSION=27.2.12479018
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/$NDK_VERSION"
export ABIS=arm64-v8a
export API=23
build_tools="$ANDROID_HOME/build-tools/36.0.0"
jni=TMessagesProj/jni

check_native_archives() {
    local name archive
    for name in avcodec avformat avutil crypto dav1d openh264 opus sqlite ssl swresample \
                swscale tde2e tdutils tgrust twidget_rust vpx; do
        archive="$jni/prebuild/lib/$ABIS/lib$name.a"
        if [[ ! -s "$archive" || "$(head -c 7 "$archive")" != '!<arch>' ]]; then
            echo "Missing or invalid archive: $archive" >&2
            exit 1
        fi
    done
}

prepare() {
    local sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    local missing=()
    [[ -f "$ANDROID_HOME/platforms/android-36/android.jar" ]] || missing+=('platforms;android-36')
    [[ -x "$ANDROID_HOME/build-tools/36.0.0/aapt2" ]] || missing+=('build-tools;36.0.0')
    [[ -x "$ANDROID_HOME/platform-tools/adb" ]] || missing+=('platform-tools')
    [[ -x "$ANDROID_HOME/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android23-clang++" ]] || missing+=("ndk;$NDK_VERSION")
    [[ -x "$ANDROID_HOME/cmake/3.22.1/bin/cmake" ]] || missing+=('cmake;3.22.1')
    if (( ${#missing[@]} )); then
        "$sdkmanager" --sdk_root="$ANDROID_HOME" "${missing[@]}"
    fi

    git submodule sync --recursive
    git submodule update --init --recursive --depth=1 --jobs=4 ||
        git -c http.version=HTTP/1.1 submodule update --init --recursive --depth=1 --jobs=2
    # Telegram ships pinned static dependencies and generated headers in prebuild/.
    # Rebuild these only for changes to native dependencies, in a disposable CI checkout.
    if [[ "${REBUILD_NATIVE:-0}" == 1 ]]; then
        sudo apt-get update
        sudo apt-get install -y --no-install-recommends \
            build-essential git golang gperf meson nasm ninja-build pkg-config yasm zlib1g-dev
        export CMAKE_BIN="$ANDROID_HOME/cmake/3.22.1/bin/cmake"
        local crate
        for crate in rust-bundle gram-wallet twidget/rust; do
            (cd "$jni/$crate" && rustup show active-toolchain && rustup target add aarch64-linux-android)
        done
        "$jni/prebuild/build_all.sh"
    fi
    check_native_archives
}

assemble() {
    check_native_archives
    local init_script
    init_script="$(mktemp --suffix=.gradle)"
    trap 'rm -f "$init_script"' RETURN
    cat >"$init_script" <<'EOF'
def mirrorUrl = 'https://maven-central.storage-download.googleapis.com/maven2/'
def prependMirror = { repos ->
    if (repos.findByName('googleMavenCentralMirror') != null) return
    def r = repos.maven {
        name = 'googleMavenCentralMirror'
        url = uri(mirrorUrl)
    }
    repos.remove(r)
    repos.add(0, r)
}
def ensurePluginPortal = { repos ->
    if (repos.findByName('Gradle Central Plugin Repository') == null) {
        repos.gradlePluginPortal()
    }
}
beforeSettings { settings ->
    prependMirror(settings.pluginManagement.repositories)
    ensurePluginPortal(settings.pluginManagement.repositories)
    prependMirror(settings.dependencyResolutionManagement.repositories)
}
settingsEvaluated { settings ->
    prependMirror(settings.pluginManagement.repositories)
    ensurePluginPortal(settings.pluginManagement.repositories)
    prependMirror(settings.dependencyResolutionManagement.repositories)
}
allprojects { proj ->
    prependMirror(proj.buildscript.repositories)
    if (!proj.repositories.isEmpty()) {
        prependMirror(proj.repositories)
    }
}
EOF
    if [[ -z "${LUMA_CCACHE_BIN:-}" && -n "${CCACHE_DIR:-}" ]] && command -v ccache >/dev/null 2>&1; then
        export LUMA_CCACHE_BIN="$(command -v ccache)"
    fi
    ./gradlew --no-daemon --build-cache --no-configuration-cache --no-parallel \
        --init-script "$init_script" \
        --max-workers=2 -PpersonalBuild=true :TMessagesProj_App:assembleAfatRelease

    local apk=TMessagesProj_App/build/outputs/apk/afat/release/app.apk
    local info
    info="$("$build_tools/aapt2" dump badging "$apk")"
    grep -q "^package: name='org\.telegram\.messenger\.personalmod' " <<<"$info" || {
        echo 'Unexpected personal package identifier.' >&2
        exit 1
    }
    if grep -q '^application-debuggable' <<<"$info"; then
        echo 'Refusing a debuggable APK.' >&2
        exit 1
    fi
    grep -Eq "^native-code:[[:space:]]+'arm64-v8a'[[:space:]]*$" <<<"$info" || {
        echo 'The APK must contain only arm64-v8a native libraries.' >&2
        exit 1
    }
}

if ! java -version 2>&1 | grep -Eq 'version "21([."]|-)'; then
    echo 'Select JDK 21 before preparing or building the personal APK.' >&2
    exit 1
fi

case "${1:-}" in
    prepare) prepare ;;
    assemble) assemble ;;
    *) echo "Usage: $0 prepare|assemble" >&2; exit 2 ;;
esac
