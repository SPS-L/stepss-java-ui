#!/usr/bin/env bash
# Runs the headless checks on the Fortran files a CODEGEN run writes: emptying
# the folder the GUI runs CODEGEN in, telling a successful run from a failed
# one, and offering only that run's files to Save. This repository has no
# unit-test framework; this is the substitute.
#
# Like tools/run-outputs-harness.sh, dist/lib is NOT on the classpath:
# CodegenOutputs depends on nothing outside the JDK, so build/classes alone is
# enough.
set -eu
cd "$(dirname "$0")/.."
if [ ! -d build/classes ]; then
    echo "build/classes not found - run 'ant compile' (or 'ant jar') first." >&2
    exit 1
fi
# java.io.tmpdir follows TMPDIR because the checks write their fixtures there,
# and some sandboxes mount /tmp read-only while pointing TMPDIR somewhere
# writable.
exec java -Djava.awt.headless=true -Djava.io.tmpdir="${TMPDIR:-/tmp}" \
     -cp build/classes my.stepss.CodegenOutputsCheck
