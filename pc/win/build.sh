#!/bin/bash
# Fabrique Socle-Setup.exe depuis Linux.
# Usage : pc/win/build.sh <JDK 21 Windows décompressé> <fichier de sortie>
# Il faut aussi un JDK 21, mingw-w64 et nsis. Lancer « gradle :pc:jar » d'abord.
set -euo pipefail
JDK=$(realpath "$1"); OUT=$(realpath -m "$2"); cd "$(dirname "$0")"
V=$(sed -n "s/^version = '\(.*\)'/\1/p" ../build.gradle)
B=$(realpath -m ../build/win); rm -rf "$B"; mkdir -p "$B/dist/app"
java -Djava.awt.headless=true -cp ../build/libs/socle.jar app.socle.IconFile "$B/socle.ico"
jlink --module-path "$JDK/jmods" --add-modules java.desktop,jdk.crypto.ec,jdk.crypto.mscapi \
      --strip-debug --no-header-files --no-man-pages --output "$B/dist/runtime"
cp ../build/libs/socle.jar "$B/dist/app/"
cp socle.rc socle.manifest "$B/"
(cd "$B" && x86_64-w64-mingw32-windres socle.rc -O coff -o socle.res)
x86_64-w64-mingw32-gcc -O2 -Wall -municode -mwindows -static -finput-charset=UTF-8 -I"$JDK/include" -I"$JDK/include/win32" \
      socle.c "$B/socle.res" -o "$B/dist/Socle.exe" -lsetupapi -ldwmapi -lole32 -s
makensis -V2 -INPUTCHARSET UTF8 -DVERSION="$V" -DSRC="$B/dist" -DICO="$B/socle.ico" -DOUT="$OUT" setup.nsi
ls -l "$OUT"
