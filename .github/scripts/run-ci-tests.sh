#!/usr/bin/env bash
# Runs the targeted CI test slice, or the full suite with --all.
#
# Targeted slice source, in order:
#   1. TEST_CLASSES_INPUT environment variable (comma/space separated),
#      set from the workflow_dispatch input when provided.
#   2. .github/ci-test-classes.txt, one fully qualified test class per
#      line, with blank lines and lines starting with # ignored.
#
# The script fails loudly when the slice is missing, empty or contains a
# class that does not exist in the test source tree. It never passes
# without running tests. The CI versionCode is intentionally not injected:
# the suite asserts the local default versionCode.
set -uo pipefail

MODE="${1:-targeted}"
SLICE_FILE=".github/ci-test-classes.txt"
TEST_SOURCE_ROOT="app/src/test/java"

declare -a GRADLE_ARGS=(":app:testDebugUnitTest")
declare -a CLASSES=()

if [ "$MODE" = "--all" ]; then
  LABEL="Full unit test suite"
  COMMAND_DESC=":app:testDebugUnitTest --no-daemon --stacktrace (all tests, no filters)"
elif [ "$MODE" = "targeted" ]; then
  LABEL="Targeted unit tests"
  if [ -n "${TEST_CLASSES_INPUT:-}" ]; then
    # Split on commas and whitespace.
    read -r -a CLASSES <<< "$(printf '%s' "$TEST_CLASSES_INPUT" | tr ',' ' ')"
    SOURCE_DESC="workflow_dispatch input"
  else
    if [ ! -f "$SLICE_FILE" ]; then
      echo "ERROR: $SLICE_FILE is missing. The targeted test slice must be versioned with the delivery." >&2
      exit 1
    fi
    while IFS= read -r line || [ -n "$line" ]; do
      # Trim whitespace.
      line="${line#"${line%%[![:space:]]*}"}"
      line="${line%"${line##*[![:space:]]}"}"
      [ -z "$line" ] && continue
      case "$line" in
        \#*) continue ;;
      esac
      CLASSES+=("$line")
    done < "$SLICE_FILE"
    SOURCE_DESC="$SLICE_FILE"
  fi

  if [ "${#CLASSES[@]}" -eq 0 ]; then
    echo "ERROR: targeted test slice is empty (source: $SOURCE_DESC). Refusing to pass without testing." >&2
    exit 1
  fi

  for class in "${CLASSES[@]}"; do
    if ! printf '%s' "$class" | grep -Eq '^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$'; then
      echo "ERROR: invalid test class name in slice: '$class'" >&2
      exit 1
    fi
    class_path="$TEST_SOURCE_ROOT/$(printf '%s' "$class" | tr '.' '/')"
    if [ ! -f "${class_path}.kt" ] && [ ! -f "${class_path}.java" ]; then
      echo "ERROR: test class not found in source tree: $class (looked for ${class_path}.kt/.java)" >&2
      exit 1
    fi
    GRADLE_ARGS+=("--tests" "$class")
  done
  COMMAND_DESC=":app:testDebugUnitTest ${GRADLE_ARGS[*]:1} --no-daemon --stacktrace"
else
  echo "ERROR: unknown mode '$MODE' (expected 'targeted' or '--all')" >&2
  exit 1
fi

if [ -n "${GOOGLE_BOOKS_API_KEY:-}" ]; then
  printf 'GOOGLE_BOOKS_API_KEY=%s\n' "$GOOGLE_BOOKS_API_KEY" > .env
fi
trap 'rm -f .env' EXIT

START_EPOCH="$(date +%s)"
START_ISO="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
echo "$LABEL started (UTC): $START_ISO"
echo "Command: $COMMAND_DESC"
if [ "$MODE" = "targeted" ]; then
  echo "Slice source: $SOURCE_DESC"
  printf 'Slice class: %s\n' "${CLASSES[@]}"
fi

if [ -f ./gradlew ]; then
  chmod +x ./gradlew
  ./gradlew "${GRADLE_ARGS[@]}" --no-daemon --stacktrace
else
  gradle "${GRADLE_ARGS[@]}" --no-daemon --stacktrace
fi
STATUS=$?

END_EPOCH="$(date +%s)"
END_ISO="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
DURATION=$((END_EPOCH - START_EPOCH))
DURATION_HUMAN="$((DURATION / 60))m $((DURATION % 60))s"
echo "$LABEL finished (UTC): $END_ISO"
echo "$LABEL duration: ${DURATION}s (${DURATION_HUMAN})"
echo "$LABEL exit code: $STATUS"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "## $LABEL"
    echo ""
    echo "- Command: \`$COMMAND_DESC\`"
    if [ "$MODE" = "targeted" ]; then
      echo "- Slice source: $SOURCE_DESC"
      for class in "${CLASSES[@]}"; do
        echo "- Class: \`$class\`"
      done
    fi
    echo "- Started (UTC): $START_ISO"
    echo "- Finished (UTC): $END_ISO"
    echo "- Duration: ${DURATION}s (${DURATION_HUMAN})"
    echo "- Exit code: $STATUS"
    if [ "$STATUS" -eq 0 ]; then
      echo "- Result: passed"
    else
      echo "- Result: FAILED"
    fi
  } >> "$GITHUB_STEP_SUMMARY"
fi

exit "$STATUS"
