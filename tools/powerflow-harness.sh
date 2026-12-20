#!/usr/bin/env bash
# Runs the headless checks on what Run power flow does before it launches
# Helios: clearing data row ten, writing PFCcmd.txt and deleting the previous
# run's results. This repository has no unit-test framework; this is the
# substitute.
#
# lib/commons-io and lib/commons-exec are on the classpath for the reason
# tools/diagram-harness.sh gives: the check calls a StepssUI static, and loading
# StepssUI verifies every method's bytecode, including those that use types
# from those jars, though nothing here tees a stream or launches a process.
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
     my.stepss.PowerFlowRunCheck
