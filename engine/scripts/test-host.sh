#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17 installation}"
mkdir -p build/host
src=mre/src/main/cpp
cxx=${CXX:-c++}
flags=(-std=c++20 -O2 -Wall -Wextra -Werror -fno-exceptions -fno-rtti -I"$src")
"$cxx" "${flags[@]}" "$src/mre.cpp" "$src/bridge.cpp" -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -o build/host/libmre_phase01.so
"$cxx" "${flags[@]}" "$src/mre.cpp" mre/src/test/cpp/*.cpp -o build/host/mre-tests
build/host/mre-tests
"$JAVA_HOME/bin/javac" --release 17 -d build/host scripts/NativeBridgeSmoke.java
"$JAVA_HOME/bin/java" -Xcheck:jni -Djava.library.path="$PWD/build/host" -cp build/host studio.mubilabs.mre.NativeBridgeSmoke
