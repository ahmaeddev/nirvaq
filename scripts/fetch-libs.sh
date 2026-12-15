#!/usr/bin/env bash
# Downloads the build dependencies. Versions are read from Maven Central, never guessed:
# the two coordinates below are the ones the app itself resolves at runtime.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p libs

fetch() { # url dest
  [ -f "$2" ] && { echo "have $(basename "$2")"; return; }
  echo "get  $(basename "$2")"
  curl -fsSL --retry 3 -o "$2" "$1"
}

M=https://repo1.maven.org/maven2
G=https://dl.google.com/dl/android/maven2

fetch "$M/org/eclipse/jdt/ecj/3.26.0/ecj-3.26.0.jar"                     libs/ecj-3.26.0.jar
fetch "$M/org/eclipse/jgit/org.eclipse.jgit/5.13.0.202109080827-r/org.eclipse.jgit-5.13.0.202109080827-r.jar" libs/org.eclipse.jgit-5.13.0.202109080827-r.jar
fetch "$M/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar"             libs/slf4j-api-1.7.36.jar
fetch "$M/org/slf4j/slf4j-nop/1.7.36/slf4j-nop-1.7.36.jar"             libs/slf4j-nop-1.7.36.jar
fetch "$G/com/android/tools/r8/8.2.42/r8-8.2.42.jar"                   libs/r8-8.2.42.jar
fetch "$G/com/android/tools/build/apksig/8.2.2/apksig-8.2.2.jar"       libs/apksig-8.2.2.jar

# androidx.core is an AAR, not a jar: pull it and lift classes.jar out, flattened so the
# build's libs/*.jar glob picks it up. FileProvider lives here.
if [ ! -f libs/androidx-core-1.13.1.jar ]; then
  echo "get  androidx-core-1.13.1.jar (from the AAR)"
  curl -fsSL --retry 3 -o /tmp/core.aar "$G/androidx/core/core/1.13.1/core-1.13.1.aar"
  rm -rf /tmp/coreaar && mkdir -p /tmp/coreaar
  (cd /tmp/coreaar && unzip -q -o /tmp/core.aar classes.jar)
  cp /tmp/coreaar/classes.jar libs/androidx-core-1.13.1.jar
fi

echo "libs ready"
