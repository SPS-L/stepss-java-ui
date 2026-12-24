#!/usr/bin/env bash
# Runs the headless checks on the prompt a save or a RAMSES run shows before it
# replaces a file. This repository has no unit-test framework; this is the
# substitute.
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
     -cp "build/classes" my.stepss.OverwritePromptCheck
