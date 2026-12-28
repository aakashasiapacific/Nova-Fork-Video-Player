#!/usr/bin/env bash
# probe.sh: what the profile tool on this machine offers, and whether the install profile comes out.
mkdir -p /tmp/out; exec > /tmp/out/probe.txt 2>&1
gradle :app:help --no-daemon -q | tail -5
for n in profgen; do
  J=$(find ~/.gradle /opt /usr/local -name "$n-3*.jar" 2>/dev/null | grep -v sources | head -1); echo "== $J"
  for c in $(unzip -l "$J" | grep -o "com/android/tools/profgen/[A-Za-z]*\.class" | sed 's/\.class//;s#/#.#g'); do javap -cp "$J" -public "$c"; done
done
gradle :app:installProfile :app:mergeReleaseAssets --no-daemon --stacktrace 2>&1 | tail -80
find app/build -name "*.prof*" | xargs ls -la
