#!/usr/bin/env bash
# Builds the H.264 encoder: x264 from vendor/x264 with the bridge in media/src/main/cpp. Gradle runs this.
# Usage: scripts/build_x264.sh <output folder> <Android NDK folder> <ABI>...
#        scripts/build_x264.sh <output folder> <JDK folder> host      (for the tests on this computer)
set -euo pipefail
cd "$(dirname "$0")/.."

out="$(realpath -m "$1")"
kit="$(realpath "$2")"
shift 2
x264="$PWD/vendor/x264"
bridge="$PWD/media/src/main/cpp/h264_encoder.c"
min_sdk=23

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Runs a step quietly, but shows the end of what it said when it fails.
quietly() { "$@" > "$work/log" 2>&1 || { tail -20 "$work/log" >&2; exit 1; }; }

for abi in "$@"; do
  tools="$kit/toolchains/llvm/prebuilt/linux-x86_64"
  options=(--enable-static --enable-pic --disable-cli --disable-opencl --disable-interlaced --bit-depth=8
    --chroma-format=420)
  flags=()
  link=(-Wl,-z,max-page-size=16384)
  case "$abi" in
    # x264 wants large-file calls that 32-bit Android 6 lacks. Only its log files would use them.
    armeabi-v7a) target=armv7a-linux-androideabi; flags=(-mfpu=neon -Dfseeko=fseek -Dftello=ftell) ;;
    arm64-v8a) target=aarch64-linux-android ;;
    # Few TVs have these, and x264's fast code for 32-bit x86 is not allowed on Android 6 and newer.
    x86) target=i686-linux-android; options+=(--disable-asm); flags=(-Dfseeko=fseek -Dftello=ftell) ;;
    x86_64) target=x86_64-linux-android; options+=(--disable-asm) ;;
    host) target=; options+=(--disable-asm); flags=(-I"$kit/include" -I"$kit/include/linux"); link=() ;;
    *) echo "Unknown ABI: $abi" >&2; exit 2 ;;
  esac
  if [ -n "$target" ]; then
    export CC="$tools/bin/$target$min_sdk-clang" AR="$tools/bin/llvm-ar" RANLIB="$tools/bin/llvm-ranlib" \
      STRIP="$tools/bin/llvm-strip" STRINGS="$tools/bin/llvm-strings"
    options+=(--host="${target/armv7a/arm}")
  else
    export CC=cc
  fi

  mkdir -p "$work/$abi" "$out/$abi"
  (
    cd "$work/$abi"
    quietly "$x264/configure" "${options[@]}" --extra-cflags="${flags[*]} -ffile-prefix-map=$work=. -ffile-prefix-map=$PWD=."
    quietly make -j"$(nproc)" libx264.a
    quietly "$CC" -O2 -std=gnu99 -Wall -Wextra -Werror -Wno-unused-parameter -fPIC -shared -s "${flags[@]}" -I"$x264" -I. \
      "$bridge" libx264.a -lm -pthread "${link[@]}" -Wl,--gc-sections -Wl,-z,defs -Wl,-Bsymbolic \
      -Wl,--exclude-libs,ALL -o "$out/$abi/libloopivy_x264.so"
  )
done
