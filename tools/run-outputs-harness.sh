#!/usr/bin/env bash
# Runs the headless checks on the files a simulation run replaces and leaves
# behind: asking before it replaces a file this session did not write, deleting
# the previous run's output.trj before the launch, refusing a run that would
# write over a loaded file, deleting only its own traces, offering
# Extract curves and Save current trajectory only when one is on disk, and
# extracting curves only to file names that are free. This repository has no
# unit-test framework; this is the substitute.
#
# The jars in lib/ are on the classpath because the checks load StepssUI for
# its headless helpers.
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
     -cp "build/classes:lib/*" my.stepss.RunOutputsCheck
