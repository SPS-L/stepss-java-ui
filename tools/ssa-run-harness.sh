#!/usr/bin/env bash
# Runs the headless checks on the files a small-signal run writes and deletes:
# refusing a run that would replace a loaded file, asking before it replaces one
# this session did not write, clearing the previous run's results and copying
# the new ones to the results directory. This repository has no unit-test
# framework; this is the substitute.
#
# lib/commons-io and lib/commons-exec are on the classpath for the reason
# tools/diagram-harness.sh gives: the check calls StepssUI statics, and loading
# StepssUI verifies every method's bytecode, including those that use types
# from those jars.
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
     -cp "build/classes:lib/commons-exec-1.3.jar:lib/commons-io-2.11.0.jar" \
     my.stepss.SsaRunCheck
