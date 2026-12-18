#!/usr/bin/env bash
set -euo pipefail

ROOT="${1:?Termux:X11 checkout directory is required}"
JAVA_FILE="$ROOT/lorie/src/main/java/com/termux/x11/CmdEntryPoint.java"

python3 - "$JAVA_FILE" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
needle = """        ctx = createContext();

        String path = "lib/" + (android.os.Process.is64Bit() ? Build.SUPPORTED_64_BIT_ABIS[0] : Build.SUPPORTED_32_BIT_ABIS[0]) + "/libXlorie.so";"""
replacement = """        ctx = createContext();

        // Standalone GeoGebra host extracts JNI libraries into nativeLibraryDir.
        // app_process is started with the exact absolute library path by the host.
        String embeddedLibrary = System.getenv("GEOGEBRA_XLORIE_LIBRARY");
        if (embeddedLibrary != null && !embeddedLibrary.isEmpty()) {
            try {
                System.load(embeddedLibrary);
                return;
            } catch (Throwable error) {
                Log.e("CmdEntryPoint", "Failed to load embedded Xlorie library " + embeddedLibrary, error);
                System.err.println("Failed to load embedded Xlorie library: " + error);
                System.exit(134);
            }
        }

        String path = "lib/" + (android.os.Process.is64Bit() ? Build.SUPPORTED_64_BIT_ABIS[0] : Build.SUPPORTED_32_BIT_ABIS[0]) + "/libXlorie.so";"""
if needle not in source:
    raise SystemExit("CmdEntryPoint initEntryPoint patch anchor not found; upstream source changed")
if "GEOGEBRA_XLORIE_LIBRARY" not in source:
    path.write_text(source.replace(needle, replacement, 1))
PY

grep -q 'GEOGEBRA_XLORIE_LIBRARY' "$JAVA_FILE"

# The upstream Termux:X11 client and server both use TCP port 7892.
# Give the embedded server a private port so an installed/running standalone
# Termux:X11 instance cannot capture the embedded LorieView's connection knock.
HEADER_FILE="$ROOT/lorie/src/main/cpp/lorie/lorie.h"
python3 - "$HEADER_FILE" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
source = source.replace("#define PORT 7892", "#define PORT 17892")
source = source.replace("#define DOCUMENT_PORT_BASE 7900", "#define DOCUMENT_PORT_BASE 17900")
if "#define PORT 17892" not in source:
    raise SystemExit("Could not set the standalone X11 knock port")
if "#define DOCUMENT_PORT_BASE 17900" not in source:
    raise SystemExit("Could not set the standalone X11 document port")
path.write_text(source)
PY

grep -q "^#define PORT 17892" "$HEADER_FILE"
grep -q "^#define DOCUMENT_PORT_BASE 17900" "$HEADER_FILE"
