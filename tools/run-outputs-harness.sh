#!/usr/bin/env bash
# Runs the headless checks on the trajectory a simulation run leaves behind:
# deleting the previous run's output.trj before the launch, and offering
# Extract curves and Save current trajectory only when one is on disk. This
# repository has no unit-test framework; this is the substitute.
#
# Like tools/ssa-harness.sh, dist/lib is NOT on the classpath: RunOutputs
# depends on nothing outside the JDK, so build/classes alone is enough.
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
     -cp build/classes my.stepss.RunOutputsCheck
