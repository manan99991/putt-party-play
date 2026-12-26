#!/usr/bin/env bash
# Old-video reader for Android (14 Dec, the Android twin of iOS LegacyVideo.swift).
#
# Builds FFmpeg as SHARED libraries (LGPL 2.1: each library can be swapped for another build) with the NDK, for
# arm64-v8a and armeabi-v7a (the phones) and x86_64 (the emulator tests). Decoders, demuxers, parsers and the few filters
# the deinterlacer needs only: no encoders, no muxers, no network or protocol other than reading a local file, no GPL
# and no non-free parts (never pass --enable-gpl / --enable-nonfree here). Then builds libtenzyff.so (tenzyff.c), the
# small reader the app calls.
#
#   build-ffmpeg.sh <out-dir>     → <out-dir>/<abi>/lib*.so   (FFmpeg itself is cached by CI on this file's hash)
#
# Needs: an NDK (ANDROID_NDK_HOME / ANDROID_NDK_LATEST_HOME / $ANDROID_HOME/ndk/<ver>), curl, make.
set -euo pipefail

FFMPEG_VERSION=7.1
API=26                                     # the app's minSdk
OUT="${1:?out dir}"
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${FFMPEG_WORK:-$RUNNER_TEMP/ffmpeg-work}"
mkdir -p "$OUT" "$WORK"
OUT="$(cd "$OUT" && pwd)"

NDK="${ANDROID_NDK_HOME:-}"
[ -d "$NDK" ] || NDK="${ANDROID_NDK_LATEST_HOME:-}"
[ -d "$NDK" ] || NDK="$(ls -d "${ANDROID_HOME:-$ANDROID_SDK_ROOT}"/ndk/* 2>/dev/null | sort -V | tail -1)"
[ -d "$NDK" ] || { echo "no NDK found"; exit 1; }
echo "NDK: $NDK"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"

VIDEO_DECODERS="mpeg1video mpeg2video mpeg4 msmpeg4v1 msmpeg4v2 msmpeg4v3 wmv1 wmv2 wmv3 wmv3image vc1 vc1image flv h263 h263p h264 vp6 vp6a vp6f rv10 rv20 rv30 rv40 dvvideo mjpeg cinepak msvideo1 svq1 svq3 theora indeo3 indeo4 indeo5"
AUDIO_DECODERS="ac3 eac3 mp1 mp2 mp3 mp1float mp2float mp3float wmav1 wmav2 wmapro wmavoice aac aac_latm dca cook ra_144 ra_288 sipr atrac3 nellymoser vorbis amrnb alac flac pcm_s16le pcm_s16be pcm_u8 pcm_s24le pcm_s24be pcm_s32le pcm_dvd pcm_bluray pcm_alaw pcm_mulaw adpcm_ima_wav adpcm_ms adpcm_swf adpcm_ima_qt pcm_s32be pcm_f32be pcm_f64be pcm_f32le pcm_f64le pcm_s8 pcm_s24le_planar mace3 mace6 gsm qdm2"
DEMUXERS="mpegps mpegts mpegtsraw mpegvideo asf asf_o flv live_flv rm avi dv mov matroska h264 m4v h263 ac3 eac3 dts mp3 wav aac ogg aiff caf"
PARSERS="mpegvideo mpeg4video mpegaudio ac3 aac aac_latm dca h263 h264 vc1 mjpeg dvd_nav cook rv30 rv40 vorbis flac dvdsub"
FILTERS="buffer buffersink abuffer abuffersink bwdif yadif format scale null anull aformat aresample"

flags() { local kind="$1"; shift; for x in "$@"; do printf -- '--enable-%s=%s ' "$kind" "$x"; done; }

build_ffmpeg() {
  local abi="$1" arch cpu triple extra=""
  case "$abi" in
    arm64-v8a)   arch=aarch64; cpu=armv8-a;  triple=aarch64-linux-android ;;
    armeabi-v7a) arch=arm;     cpu=armv7-a;  triple=armv7a-linux-androideabi; extra="--enable-neon --enable-thumb" ;;
    x86_64)      arch=x86_64;  cpu=x86-64;   triple=x86_64-linux-android;     extra="--disable-x86asm" ;;
  esac
  local cc="$TC/bin/${triple}${API}-clang"
  local src="$WORK/ffmpeg-$FFMPEG_VERSION" build="$WORK/build-$abi" prefix="$WORK/prefix-$abi"
  rm -rf "$build" "$prefix"; mkdir -p "$build"
  # shellcheck disable=SC2046
  configure() {
    (cd "$build" && "$src/configure" \
      --prefix="$prefix" --target-os=android --arch="$arch" --cpu="$cpu" --enable-cross-compile \
      --cc="$cc" --cxx="${cc}++" --ld="$cc" --nm="$TC/bin/llvm-nm" --ar="$TC/bin/llvm-ar" --ranlib="$TC/bin/llvm-ranlib" \
      --strip="$TC/bin/llvm-strip" --sysroot="$TC/sysroot" \
      --enable-shared --disable-static --enable-pic --enable-small \
      --disable-programs --disable-doc --disable-debug --disable-network --disable-autodetect --disable-everything \
      --disable-avdevice --disable-postproc --disable-iconv --disable-zlib --disable-bzlib --disable-lzma \
      --enable-avcodec --enable-avformat --enable-avfilter --enable-swscale --enable-swresample \
      --enable-protocol=file \
      $(flags decoder $VIDEO_DECODERS $AUDIO_DECODERS) $(flags demuxer $DEMUXERS) $(flags parser $PARSERS) $(flags filter $FILTERS) \
      --extra-cflags="-O2 -fPIC -DANDROID" --extra-ldflags="-Wl,-z,max-page-size=16384 -Wl,--hash-style=both" \
      "$@" > "$build/configure.log" 2>&1) || { tail -40 "$build/configure.log"; return 1; }
  }
  configure $extra || { echo "configure failed for $abi with asm; trying without"; configure --disable-asm; }
  # Never ship GPL or non-free code: the configure summary says what the build is licensed as.
  grep -q '^CONFIG_GPL=yes\|^CONFIG_NONFREE=yes' "$build/ffbuild/config.mak" && { echo "GPL/non-free crept in"; exit 1; }
  grep -E "^License|license:" "$build/configure.log" | head -2 || true
  if ! make -C "$build" -j"$(nproc)" > "$build/make.log" 2>&1; then
    tail -40 "$build/make.log"
    if [ -z "${RETRIED:-}" ]; then echo "build failed for $abi; retrying without asm"; RETRIED=1; configure --disable-asm; make -C "$build" -j"$(nproc)" > "$build/make.log" 2>&1 || { tail -60 "$build/make.log"; return 1; }; unset RETRIED
    else return 1; fi
  fi
  make -C "$build" install > /dev/null
  mkdir -p "$OUT/$abi"
  for l in avutil swresample swscale avcodec avformat avfilter; do
    cp "$prefix/lib/lib$l.so" "$OUT/$abi/"
    "$TC/bin/llvm-strip" --strip-unneeded "$OUT/$abi/lib$l.so"
  done
  # Headers once (identical for every ABI apart from the config, which tenzyff.c doesn't read).
  [ -d "$OUT/include" ] || cp -r "$prefix/include" "$OUT/include"
  echo "$abi: $(du -ch "$OUT/$abi"/*.so | tail -1)"
}

build_wrapper() {
  local abi="$1" triple
  case "$abi" in
    arm64-v8a) triple=aarch64-linux-android ;; armeabi-v7a) triple=armv7a-linux-androideabi ;; x86_64) triple=x86_64-linux-android ;;
  esac
  "$TC/bin/${triple}${API}-clang" -O2 -fPIC -shared -Wall -Werror=implicit-function-declaration \
    -I"$OUT/include" "$HERE/tenzyff.c" -L"$OUT/$abi" \
    -lavfilter -lavformat -lavcodec -lswscale -lswresample -lavutil -llog -lm \
    -Wl,-z,max-page-size=16384 -Wl,-soname,libtenzyff.so -o "$OUT/$abi/libtenzyff.so"
  "$TC/bin/llvm-strip" --strip-unneeded "$OUT/$abi/libtenzyff.so"
}

ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"
if [ "${WRAPPER_ONLY:-}" != "1" ]; then
  if [ ! -d "$WORK/ffmpeg-$FFMPEG_VERSION" ]; then
    curl -fsSL "https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz" -o "$WORK/ffmpeg.tar.xz"
    tar -xJf "$WORK/ffmpeg.tar.xz" -C "$WORK"
  fi
  for abi in $ABIS; do build_ffmpeg "$abi"; done
  # FFmpeg's own licence travels with the libraries.
  cp "$WORK/ffmpeg-$FFMPEG_VERSION/COPYING.LGPLv2.1" "$OUT/COPYING.LGPLv2.1"
  echo "$FFMPEG_VERSION" > "$OUT/VERSION"
fi
for abi in $ABIS; do build_wrapper "$abi"; done
ls -la "$OUT"/*/
