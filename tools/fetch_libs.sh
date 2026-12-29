#!/bin/sh
# Downloads the jars AscensionLib compiles against but does not keep in git (ascensionlib/libs/README.md). For CI, here and in the feature mods' repos.
set -e
cd "$(dirname "$0")/../ascensionlib/libs"
# Polymer's resource-pack API: two small jars from the Nucleoid Maven.
base=https://maven.nucleoid.xyz/eu/pb4
for artifact in polymer-resource-pack polymer-common; do
  curl -fsSL -o "$artifact-0.9.19+1.21.1.jar" "$base/$artifact/0.9.19%2B1.21.1/$artifact-0.9.19%2B1.21.1.jar"
done
# The Fuser bond compiles against Cobblemon Project Fusion (All Rights Reserved): fetched from CurseForge's CDN for the build only, checked
# against its known hash, never committed or shipped in the jar.
curl -fsSL -o project-fusion-fabric-2.1.0.jar "https://mediafilez.forgecdn.net/files/9587/558/Cobblemon-Project-Fusion-fabric-2.1.0.jar"
echo "7ed038a3e5ee6d380319f6d1e167ee0ef3cbb5694f3b99ad0d11480129937b82  project-fusion-fabric-2.1.0.jar" | sha256sum -c -
