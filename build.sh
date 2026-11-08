#!/usr/bin/env bash
set -e

# Resolve directory of this script (root of cms repository)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

echo "=========================================="
echo " Building CMS JAR (eu.ardoid:cms)..."
echo " Directory: $SCRIPT_DIR/cms"
echo "=========================================="

# Check for Maven
if ! command -v mvn &> /dev/null; then
    echo "Error: Maven (mvn) not found in PATH." >&2
    exit 1
fi

# Run maven build
mvn clean package -f "$SCRIPT_DIR/cms/pom.xml"

JAR_PATH="$SCRIPT_DIR/cms/target/cms-1.0-SNAPSHOT.jar"

if [ -f "$JAR_PATH" ]; then
    echo ""
    echo "=========================================="
    echo " Build SUCCESSFUL!"
    echo " Output JAR: $JAR_PATH"
    echo " Size: $(du -h "$JAR_PATH" | cut -f1)"
    echo "=========================================="
else
    echo "Error: Target JAR was not created." >&2
    exit 1
fi
