#!/usr/bin/env bash
# Builds tinyasr (github.com/dkaraush/tinyasr, Apache 2.0) as a static library for each Android ABI
# and puts it where app/src/main/cpp/CMakeLists.txt looks for it.
set -euo pipefail
SHA=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
NDK="${ANDROID_NDK_LATEST_HOME:?ANDROID_NDK_LATEST_HOME is not set}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
OUT="$(pwd)/app/src/main/cpp/tinyasr"
SRC=/tmp/tinyasr

if [ ! -d "$SRC/.git" ]; then
  git init -q "$SRC"
  git -C "$SRC" fetch -q --depth 1 https://github.com/dkaraush/tinyasr "$SHA"
  git -C "$SRC" checkout -q FETCH_HEAD
fi

rustup target add aarch64-linux-android x86_64-linux-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$BIN/aarch64-linux-android29-clang"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$BIN/x86_64-linux-android29-clang"
export CC_aarch64_linux_android="$BIN/aarch64-linux-android29-clang"
export CC_x86_64_linux_android="$BIN/x86_64-linux-android29-clang"
export AR_aarch64_linux_android="$BIN/llvm-ar"
export AR_x86_64_linux_android="$BIN/llvm-ar"

mkdir -p "$OUT/include" "$OUT/lib/arm64-v8a" "$OUT/lib/x86_64"
cp "$SRC/include/tinyasr.h" "$OUT/include/"
( cd "$SRC" && cargo build --release --features c-api --target aarch64-linux-android )
( cd "$SRC" && cargo build --release --features c-api --target x86_64-linux-android )
cp "$SRC/target/aarch64-linux-android/release/libtinyasr.a" "$OUT/lib/arm64-v8a/"
cp "$SRC/target/x86_64-linux-android/release/libtinyasr.a" "$OUT/lib/x86_64/"
ls -la "$OUT/lib"/*
