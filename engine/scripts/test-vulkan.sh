#!/usr/bin/env bash
# Linux offscreen Vulkan 1.0 test. Set VK_DRIVER_FILES to a software ICD to
# run without a physical GPU. Pass a destination for the image captures.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
out="${1:-$root/build/vulkan-smoke}"
mkdir -p "$out"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to your NDK r27d installation}"
tool="$ANDROID_NDK_HOME/shader-tools/linux-x86_64/glslc"
src="$root/mre/src/main"
for stage in vert frag; do
    "$tool" --target-env=vulkan1.0 -O "$src/shaders/mre.$stage" -o "$out/mre.$stage.spv"
done
"${CXX:-c++}" -std=c++20 -O2 -Wall -Wextra -Werror -Wno-missing-field-initializers \
    -idirafter "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include" \
    -I"$src/cpp" "$src/cpp/mre.cpp" "$root/scripts/VulkanSmoke.cpp" -l:libvulkan.so.1 -o "$out/mre-vulkan-smoke"
cd "$out"
./mre-vulkan-smoke
