#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
full="$root/third_party/stockfish19/full"
lite="$root/third_party/stockfish19/lite"
compile() {
  local flavor="$1" source="$2" lib="$3" output="$tmp/$1"
  mkdir -p "$output"
  local -a defs=(-DUSE_PTHREADS -DIS_64BIT -DNDEBUG)
  if [[ "$flavor" == full ]]; then defs+=(-DNNUE_EMBEDDING_OFF); fi
  local f obj
  while IFS= read -r f; do
    obj="$output/$(echo "${f#$source/}" | tr / _).o"
    g++ -std=c++17 -O1 -fPIC "${defs[@]}" -I"$source" -I"$source/include/$lib" -I"$source/nnue" -c "$f" -o "$obj"
  done < <(find "$source" -name '*.cpp' ! -path '*/universal/*' ! -name main.cpp)
  local -a test_defs=()
  if [[ "$flavor" == lite ]]; then test_defs=(-DSTOCKFISH_LITE); fi
  g++ -std=c++17 -O1 -pthread "${test_defs[@]}" "$root/tests/stockfish_native_smoke.cpp" "$output"/*.o -o "$output/smoke"
}
compile lite "$lite" multistockfish_light
timeout 90 "$tmp/lite/smoke"
if [[ $# -gt 0 ]]; then
  test "$(sha256sum "$1" | cut -d' ' -f1)" = 1a298aa575a085434d29027978dc36867fe9c5bcea9376654b7a8eba1e52dfc2
  compile full "$full" multistockfish_chess
  timeout 120 "$tmp/full/smoke" "$1"
fi
