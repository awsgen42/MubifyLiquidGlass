#!/usr/bin/env bash
# Requires Linux, a Vulkan loader and an ICD supporting VK_EXT_headless_surface.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
out="${1:-$root/build/shared-vulkan}"
mkdir -p "$out"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to your NDK r27d installation}"
tool="$ANDROID_NDK_HOME/shader-tools/linux-x86_64/glslc"
src="$root/mre/src/main"
for stage in vert frag; do
    "$tool" --target-env=vulkan1.0 -O -mfmt=c "$src/shaders/mre.$stage" -o "$out/$stage.inc"
done
cat > "$out/mre_shaders.h" <<'HEADER'
static const uint32_t mreVert[] =
#include "vert.inc"
;
static const uint32_t mreFrag[] =
#include "frag.inc"
;
HEADER
"${CXX:-c++}" -std=c++20 -Wall -Wextra -Werror -fno-exceptions -fno-rtti \
    -idirafter "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
    -I"$out" "$root/scripts/SharedVulkanSmoke.cpp" -l:libvulkan.so.1 -o "$out/shared-vulkan"
"$out/shared-vulkan"
