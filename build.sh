#!/usr/bin/env bash
# build.sh -- Builds NargboxFixes-1.0.0.jar from source.
#
# Usage:
#   bash build.sh /path/to/Nargbox.1.4.7.BetaX.zip
#
# The modpack zip is used only to extract Forge/ASM/MC jars as a compile-time
# classpath. They are NOT bundled into the output jar.
#
# Requirements:
#   Java 8  (openjdk-8-jdk)
#   unzip, jar (both come with the JDK)
#
# Output: NargboxFixes-1.0.0.jar (place in coremods/, not mods/)

set -e

MODPACK_ZIP="$1"
if [ -z "$MODPACK_ZIP" ] || [ ! -f "$MODPACK_ZIP" ]; then
    echo "Usage: bash build.sh /path/to/Nargbox.zip"
    exit 1
fi

# Require Java 8
if [ -d "/usr/lib/jvm/java-8-openjdk-amd64" ]; then
    export JAVA_HOME="/usr/lib/jvm/java-8-openjdk-amd64"
    export PATH="$JAVA_HOME/bin:$PATH"
fi

JAVAC_VER=$(javac -version 2>&1 | grep -o '1\.8\|8\.' | head -1)
if [ -z "$JAVAC_VER" ]; then
    echo "ERROR: Java 8 required. Install with: sudo apt-get install openjdk-8-jdk"
    echo "       Then re-run: export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64"
    exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
BUILD="$SCRIPT_DIR/build"
STUBS="$BUILD/stubs"
STUB_CLASSES="$BUILD/stub_classes"
MOD_CLASSES="$BUILD/mod_classes"

echo "[1/6] Java: $(javac -version 2>&1)"
echo "[2/6] Extracting compile-time stubs from modpack..."
mkdir -p "$STUBS" "$STUB_CLASSES" "$MOD_CLASSES"

# Extract Forge jar (contains FML + ASM classes we compile against)
unzip -p "$MODPACK_ZIP" \
    ".nargbox 1.4.7/JarMods/1minecraftforge-universal-1.4.7-6.6.2.534-hdpatch.zip" \
    > "$STUBS/forge.jar"
echo "  forge.jar: $(du -h "$STUBS/forge.jar" | cut -f1)"

# Extract LWJGL (needed for GL type references)
unzip -p "$MODPACK_ZIP" \
    ".nargbox 1.4.7/.minecraft/bin/lwjgl.jar" \
    > "$STUBS/lwjgl.jar" 2>/dev/null || echo "  lwjgl.jar: not found (ok)"

# Extract vanilla minecraft.jar (obfuscated, but needed for some stubs)
unzip -p "$MODPACK_ZIP" \
    ".nargbox 1.4.7/.minecraft/bin/minecraft.jar" \
    > "$STUBS/minecraft.jar" 2>/dev/null || echo "  minecraft.jar: not found (ok)"

CP="$STUBS/forge.jar:$STUBS/lwjgl.jar:$STUBS/minecraft.jar"

echo "[3/6] Writing compile-time stubs (FML/ASM/MC interfaces)..."
bash "$(dirname "$0")/write_stubs.sh" "$STUB_CLASSES"

echo "[4/6] Compiling mod sources (target: Java 7 / class version 51)..."
find "$SCRIPT_DIR/src/main/java" -name "*.java" > "$BUILD/sources.txt"
javac -source 7 -target 7 -encoding UTF-8 \
    -cp "$STUB_CLASSES:$CP" \
    -d "$MOD_CLASSES" \
    @"$BUILD/sources.txt"
echo "  Compile OK"

echo "[5/6] Verifying class file versions (must all be 51)..."
BAD=0
while IFS= read -r -d '' f; do
    VER=$(javap -verbose "$f" 2>/dev/null | grep "major version" | awk '{print $3}')
    if [ "$VER" != "51" ]; then
        echo "  BAD version $VER: $f"
        BAD=$((BAD+1))
    fi
done < <(find "$MOD_CLASSES" -name "*.class" -print0)
if [ "$BAD" -gt 0 ]; then
    echo "ERROR: $BAD class files have wrong version. FML's ASM 4.1 will reject them."
    exit 1
fi
echo "  All class files: version 51 (Java 7) -- OK"

echo "[6/6] Packaging jar..."
cp "$SCRIPT_DIR/src/main/resources/mcmod.info" "$MOD_CLASSES/"
mkdir -p "$MOD_CLASSES/META-INF"
cp "$SCRIPT_DIR/src/main/resources/META-INF/MANIFEST.MF" "$MOD_CLASSES/META-INF/"

JAR="$SCRIPT_DIR/NargboxFixes-1.0.0.jar"
cd "$MOD_CLASSES"
jar cfm "$JAR" META-INF/MANIFEST.MF .
cd "$SCRIPT_DIR"

echo ""
echo "Done! $(du -h "$JAR" | cut -f1)  $JAR"
echo ""
echo "Install: copy NargboxFixes-1.0.0.jar into coremods/ (NOT mods/)"
echo "Expected log output:"
echo "  [NargboxFixes] BetaCraft proxy enabled (betacraft.uk:11707)"
echo "  [NargboxFixes] all client handlers registered"
echo "  [NargboxFixes] tick thread started"
