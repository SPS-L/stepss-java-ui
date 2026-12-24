#!/usr/bin/env bash
# Runs every tools/*-harness.sh against the built classes and reports them in
# one table. The push workflow and the release workflow both call this script,
# so the two run the same checks.
#
# A harness is found by its file name: adding tools/<name>-harness.sh is enough
# to have it run. The one this script must not run is named in EXCLUDED.
#
# All harnesses run even after one has failed, and the exit status is 1 if any
# of them did. A harness fails when it exits with a non-zero status, when it
# prints nothing, or when it prints a skip line that expected_skip() does not
# list: each of these would otherwise leave something unchecked in a green run.
#
# Usage: tools/run-harnesses.sh [name ...]
#   With names (docs, file-copy, ...) only those harnesses run.
# Requires: the output of `ant jar`.
#
# Works on bash 3.2, which is what macOS ships.
set -euo pipefail
cd "$(dirname "$0")/.."

# deb: needs the built .deb and Docker. The deb leg of release.yml runs it on
# the package it has just built.
EXCLUDED=deb

# The skips that are correct, by harness and text. The letter-case check has
# nothing to test on a file system where names are case-sensitive, which is the
# case on Linux. The docs harness runs with --offline, see below.
expected_skip() {
    case "$1:$2" in
        "file-copy:skip  another letter case: names are case-sensitive here") ;;
        "docs:Skipping the site: --offline") ;;
        *) return 1 ;;
    esac
}

error() {
    if [ -n "${GITHUB_ACTIONS:-}" ]; then
        echo "::error::$1"
    else
        echo "error: $1"
    fi
}

# A renamed harness must not leave its old name behind here: the new name would
# then run where it cannot, or the entry would hide a harness added later.
if [ ! -f "tools/$EXCLUDED-harness.sh" ]; then
    error "tools/$EXCLUDED-harness.sh does not exist, but EXCLUDED in tools/run-harnesses.sh names it"
    exit 1
fi

names=()
if [ "$#" -gt 0 ]; then
    for name in "$@"; do
        if [ "$name" = "$EXCLUDED" ]; then
            error "$name is excluded here; run tools/$name-harness.sh itself"
            exit 2
        fi
        if [ ! -f "tools/$name-harness.sh" ]; then
            error "no harness called $name: tools/$name-harness.sh does not exist"
            exit 2
        fi
        names+=("$name")
    done
else
    for script in tools/*-harness.sh; do
        name="$(basename "$script" -harness.sh)"
        # The pattern itself comes back when it matches no file.
        if [ -f "$script" ] && [ "$name" != "$EXCLUDED" ]; then
            names+=("$name")
        fi
    done
fi
if [ "${#names[@]}" -eq 0 ]; then
    error "no harness found in tools/"
    exit 1
fi

# Headless on every machine, so that a check that opens a window fails with a
# HeadlessException here as it does on a runner without a display.
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.awt.headless=true"

log="$(mktemp "${TMPDIR:-/tmp}/run-harnesses.XXXXXX")"
trap 'rm -f "$log"' EXIT

failed=0
table="$(printf '%-18s %-6s %7s  %s' harness status seconds note)"

for name in "${names[@]}"; do
    # The live half of the docs harness checks another repository's site, so a
    # change there would fail a push here. docs-links.yml runs that half.
    arguments=()
    if [ "$name" = docs ]; then
        arguments=(--offline)
    fi

    if [ -n "${GITHUB_ACTIONS:-}" ]; then
        echo "::group::$name"
    else
        echo "=== $name"
    fi
    started=$SECONDS
    code=0
    # The ${...+...} form because bash 3.2 calls an empty array unset.
    bash "tools/$name-harness.sh" ${arguments[@]+"${arguments[@]}"} \
        < /dev/null 2>&1 | tee "$log" || code=$?
    seconds=$((SECONDS - started))
    if [ -n "${GITHUB_ACTIONS:-}" ]; then
        echo "::endgroup::"
    fi

    status=pass
    note=""
    if [ "$code" -ne 0 ]; then
        status=FAIL
        note="exit status $code"
    # The JVM's own JAVA_TOOL_OPTIONS line does not show that a check ran.
    # -a here and below: GNU grep otherwise takes output with an invalid byte
    # for a binary file and does not print its lines.
    elif ! grep -aqv -e '^Picked up JAVA_TOOL_OPTIONS' -e '^[[:space:]]*$' "$log"; then
        status=FAIL
        note="printed nothing, so nothing shows that it checked anything"
    fi
    # read strips the indentation of the line.
    while read -r line; do
        label=skip
        if ! expected_skip "$name" "$line"; then
            status=FAIL
            label="unexpected skip"
        fi
        note="${note:+$note; }$label: ${line#skip  }"
    done < <(grep -ai '^[[:space:]]*skip' "$log" || true)

    if [ "$status" = FAIL ]; then
        failed=$((failed + 1))
        error "$name: $note"
    fi
    table="$table
$(printf '%-18s %-6s %7d  %s' "$name" "$status" "$seconds" "$note")"
done

echo
echo "$table"
echo
echo "${#names[@]} harnesses, $failed failed"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    printf '```\n%s\n```\n' "$table" >> "$GITHUB_STEP_SUMMARY"
fi
[ "$failed" -eq 0 ]
