#!/usr/bin/env bash
# Runs the headless checks on copying files, chiefly that a file copied onto
# itself keeps its content. This repository has no unit-test framework; this
# is the substitute.
#
# lib/commons-io is on the classpath because fileOps copies with it.
#
# java.io.tmpdir follows TMPDIR because the checks write their fixtures there,
# and some sandboxes mount /tmp read-only while pointing TMPDIR somewhere
# writable.
set -eu
cd "$(dirname "$0")/.."
if [ ! -d build/classes ]; then
    echo "build/classes not found - run 'ant compile' (or 'ant jar') first." >&2
    exit 1
fi
exec java -Djava.awt.headless=true -Djava.io.tmpdir="${TMPDIR:-/tmp}" \
     -cp "build/classes:lib/commons-io-2.11.0.jar" my.stepss.FileCopyCheck
