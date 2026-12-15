#!/usr/bin/env bash
set -euo pipefail

# Unset GITHUB_OUTPUT in test runner so tests do not write to the GitHub step output file
unset GITHUB_OUTPUT

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DETERMINE_SCRIPT="${SCRIPT_DIR}/determine-version.sh"
CHANGELOG_SCRIPT="${SCRIPT_DIR}/generate-changelog.sh"

PASSED=0
FAILED=0

assert_equals() {
  local expected="$1"
  local actual="$2"
  local msg="$3"
  if [[ "$expected" == "$actual" ]]; then
    echo "  [PASS] $msg"
    PASSED=$((PASSED + 1))
  else
    echo "  [FAIL] $msg"
    echo "    Expected: '$expected'"
    echo "    Actual:   '$actual'"
    FAILED=$((FAILED + 1))
  fi
}

assert_contains() {
  local haystack="$1"
  local needle="$2"
  local msg="$3"
  if [[ "$haystack" == *"$needle"* ]]; then
    echo "  [PASS] $msg"
    PASSED=$((PASSED + 1))
  else
    echo "  [FAIL] $msg"
    echo "    Expected to contain: '$needle'"
    echo "    Haystack: '$haystack'"
    FAILED=$((FAILED + 1))
  fi
}

assert_not_contains() {
  local haystack="$1"
  local needle="$2"
  local msg="$3"
  if [[ "$haystack" != *"$needle"* ]]; then
    echo "  [PASS] $msg"
    PASSED=$((PASSED + 1))
  else
    echo "  [FAIL] $msg"
    echo "    Expected NOT to contain: '$needle'"
    echo "    Haystack: '$haystack'"
    FAILED=$((FAILED + 1))
  fi
}

# Helper to create a sandbox git repo
create_sandbox() {
  local sandbox_dir
  sandbox_dir="$(mktemp -d)"
  cd "$sandbox_dir"
  git init -q
  git config user.name "Test User"
  git config user.email "test@example.com"
  echo "minecraft_version=1.21.11" > gradle.properties
  echo "initial" > file.txt
  git add file.txt gradle.properties
  git commit -m "init" -q
  echo "$sandbox_dir"
}

# -------------------------------------------------------------
echo "Running Version Determination Tests..."
# -------------------------------------------------------------

SANDBOX=$(create_sandbox)
cd "$SANDBOX"
git tag v1.1.14

# Test 1: A beta is a pre-release of the next version, not of the last release
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "beta" "patch" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
tag_name=$(echo "$output" | sed -n 's/^tag_name=//p')
version_type=$(echo "$output" | sed -n 's/^version_type=//p')
assert_equals "1.1.15-beta.1" "$version" "First beta after 1.1.14 is 1.1.15-beta.1"
assert_equals "v1.1.15-beta.1" "$tag_name" "Tag name matches v1.1.15-beta.1"
assert_equals "beta" "$version_type" "Version type is beta"

# Test 2: Beta increments monotonically
git tag v1.1.15-beta.1
git tag v1.1.15-beta.2
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "beta" "patch" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "1.1.15-beta.3" "$version" "Beta increments to 1.1.15-beta.3"

# Test 3: Beta follows the selected bump type
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "beta" "minor" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "1.2.0-beta.1" "$version" "Minor beta after 1.1.14 is 1.2.0-beta.1"
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "beta" "major" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "2.0.0-beta.1" "$version" "Major beta after 1.1.14 is 2.0.0-beta.1"

# Test 4: Main release with patch bump
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "release" "patch" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
version_type=$(echo "$output" | sed -n 's/^version_type=//p')
assert_equals "1.1.15" "$version" "Release patch bumps 1.1.14 -> 1.1.15"
assert_equals "release" "$version_type" "Version type is release"

# Test 5: Main release with minor bump
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "release" "minor" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "1.2.0" "$version" "Release minor bumps 1.1.14 -> 1.2.0"

# Test 6: Main release with major bump
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "release" "major" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "2.0.0" "$version" "Release major bumps 1.1.14 -> 2.0.0"

# Test 7: Beta build number resets back to 1 when the base version changes after a release
git tag v1.1.15
output=$(bash "$DETERMINE_SCRIPT" "workflow_dispatch" "beta" "patch" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "1.1.16-beta.1" "$version" "Beta build number resets to 1 after release (1.1.16-beta.1)"

# Test 8: Dev builds are unpublished pre-releases of the next version
output=$(GITHUB_RUN_NUMBER=42 bash "$DETERMINE_SCRIPT" "push" "dev" "patch" "refs/heads/main" "main")
version=$(echo "$output" | sed -n 's/^version=//p')
version_type=$(echo "$output" | sed -n 's/^version_type=//p')
should_publish=$(echo "$output" | sed -n 's/^should_publish=//p')
should_publish_modrinth=$(echo "$output" | sed -n 's/^should_publish_modrinth=//p')
assert_equals "1.1.16-dev.42" "$version" "Dev build after 1.1.15 is 1.1.16-dev.42"
assert_equals "dev" "$version_type" "Version type is dev"
assert_equals "false" "$should_publish" "Dev builds are not released on GitHub"
assert_equals "false" "$should_publish_modrinth" "Dev builds are not published to Modrinth"

# Test 9: Push tag triggers preserve tag name directly
output=$(bash "$DETERMINE_SCRIPT" "push" "" "" "refs/tags/v2.1.0" "v2.1.0")
version=$(echo "$output" | sed -n 's/^version=//p')
version_type=$(echo "$output" | sed -n 's/^version_type=//p')
assert_equals "2.1.0" "$version" "Tag push parses version 2.1.0"
assert_equals "release" "$version_type" "Tag push version type is release"

# Test 10: Push tag with beta suffix sets version_type to beta
output=$(bash "$DETERMINE_SCRIPT" "push" "" "" "refs/tags/v2.1.0-beta.1" "v2.1.0-beta.1")
version_type=$(echo "$output" | sed -n 's/^version_type=//p')
assert_equals "beta" "$version_type" "Pre-release tag push sets beta version_type"

# Test 11: The workflows pass their inputs through the environment instead of arguments
output=$(INPUT_RELEASE_TYPE=release INPUT_BUMP_TYPE=minor GITHUB_REF=refs/heads/main GITHUB_REF_NAME=main bash "$DETERMINE_SCRIPT")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "1.2.0" "$version" "Dispatch inputs are read from the environment"
# A tag push leaves the dispatch inputs empty
output=$(INPUT_RELEASE_TYPE="" INPUT_BUMP_TYPE="" GITHUB_REF=refs/tags/v2.1.0 GITHUB_REF_NAME=v2.1.0 bash "$DETERMINE_SCRIPT")
version=$(echo "$output" | sed -n 's/^version=//p')
assert_equals "2.1.0" "$version" "Tag ref is read from the environment"

rm -rf "$SANDBOX"

# -------------------------------------------------------------
echo "Running Changelog Generation Tests..."
# -------------------------------------------------------------

SANDBOX=$(create_sandbox)
cd "$SANDBOX"
git tag v1.1.14

echo "feat 1" >> file.txt && git commit -am "feat: add party search" -q
echo "fix 1" >> file.txt && git commit -am "fix: emoji preview" -q

# Test 12: Standard release changelog
output=$(bash "$CHANGELOG_SCRIPT" "v1.1.15" "release" "AviciaGuild/AvoUtils" "v1.1.14")
assert_contains "$output" "- feat: add party search" "Release changelog contains commit 1"
assert_contains "$output" "- fix: emoji preview" "Release changelog contains commit 2"
assert_contains "$output" "**Full Changelog**: https://github.com/AviciaGuild/AvoUtils/compare/v1.1.14...v1.1.15" "Release changelog contains compare link"

# Test 13: Beta changelog has compare link and omits commit bullets
output=$(bash "$CHANGELOG_SCRIPT" "v1.1.15-beta.1" "beta" "AviciaGuild/AvoUtils" "v1.1.14")
assert_contains "$output" "**Full Changelog**: https://github.com/AviciaGuild/AvoUtils/compare/v1.1.14...v1.1.15-beta.1" "Beta changelog contains compare link"
assert_not_contains "$output" "- feat: add party search" "Beta changelog does not contain commit list"

# Test 14: The workflows pass the changelog inputs through the environment
output=$(TAG_NAME=v1.1.15 VERSION_TYPE=release PREV_TAG=v1.1.14 GITHUB_REPOSITORY=AviciaGuild/AvoUtils bash "$CHANGELOG_SCRIPT")
assert_contains "$output" "- feat: add party search" "Changelog inputs are read from the environment"
assert_contains "$output" "compare/v1.1.14...v1.1.15" "Changelog tags are read from the environment"

# Test 15: Shell metacharacters in a commit subject stay literal
echo "fix 2" >> file.txt && git commit -am 'fix: keep `ticks`, $(subshells) and "quotes" literal' -q
output=$(bash "$CHANGELOG_SCRIPT" "v1.1.15" "release" "AviciaGuild/AvoUtils" "v1.1.14")
assert_contains "$output" '- fix: keep `ticks`, $(subshells) and "quotes" literal' "Changelog keeps shell metacharacters literal"

# Test 16: Initial release with no previous tags
SANDBOX_INITIAL=$(create_sandbox)
cd "$SANDBOX_INITIAL"
output=$(bash "$CHANGELOG_SCRIPT" "v1.0.0" "release" "AviciaGuild/AvoUtils" "")
assert_contains "$output" "- init" "Initial release changelog lists initial commit"

rm -rf "$SANDBOX" "$SANDBOX_INITIAL"

# -------------------------------------------------------------
echo "----------------------------------------"
echo "Test Results: ${PASSED} passed, ${FAILED} failed"
echo "----------------------------------------"

if [[ "$FAILED" -ne 0 ]]; then
  exit 1
fi
