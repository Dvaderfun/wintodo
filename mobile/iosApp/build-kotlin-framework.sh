#!/bin/sh
set -eu

# The KMP IDE run configuration builds this dependency before invoking Xcode.
if [ "${OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED:-NO}" = "YES" ]; then
    exit 0
fi

if [ -z "${JAVA_HOME:-}" ]; then
    JAVA_HOME=$(/usr/libexec/java_home -v 21)
    export JAVA_HOME
fi

cd "$SRCROOT/.."
exec ./gradlew :shared:embedAndSignAppleFrameworkForXcode
