#!/usr/bin/env python3
"""Bump the iOS app and test target marketing versions.

Usage: python3 .github/scripts/bump_version.py [patch|minor|major]
"""

import os
import re
import sys

XCPROJ = os.path.join(
    os.path.dirname(__file__),
    "../../ios/ETTCounter/ETTCounter.xcodeproj/project.xcproj",
)

TARGETS = [
    r"com\.kinn\.ETTCounter",
    r"com\.kinn\.ETTCounterTests",
    r"com\.kinn\.ETTCounterUITests",
]


def parse_version(version_str: str) -> tuple[int, int, int]:
    parts = [int(p) for p in version_str.split(".")]
    if len(parts) == 2:
        return parts[0], parts[1], 0
    if len(parts) == 3:
        return parts[0], parts[1], parts[2]
    sys.exit(f"ERROR: Unexpected MARKETING_VERSION format '{version_str}'")


def bump(action: str) -> str:
    with open(XCPROJ, "r", encoding="utf-8") as f:
        content = f.read()

    # Read current version from the first MARKETING_VERSION occurrence
    m = re.search(r'"MARKETING_VERSION"\s*:\s*"(\d+\.\d+(?:\.\d+)?)"', content)
    if not m:
        sys.exit("ERROR: Could not find MARKETING_VERSION in project.xcproj")

    current = m.group(1)
    major, minor, patch = parse_version(current)

    if action == "major":
        major += 1
        minor = 0
        patch = 0
    elif action == "minor":
        minor += 1
        patch = 0
    elif action == "patch":
        patch += 1
    else:
        sys.exit(f"ERROR: Unknown action '{action}'. Use patch, minor, or major.")

    new_version = f"{major}.{minor}.{patch}"
    print(f"Version: {current} -> {new_version}")

    for bundle_id in TARGETS:
        content, n = re.subn(
            rf'("MARKETING_VERSION"\s*:\s*")\d+\.\d+(?:\.\d+)?(",\s*\n\s*"PRODUCT_BUNDLE_IDENTIFIER"\s*:\s*"{bundle_id}",)',
            rf"\g<1>{new_version}\2",
            content,
        )
        if n == 0:
            sys.exit(f"ERROR: no match for bundle identifier: {bundle_id}")

    with open(XCPROJ, "w", encoding="utf-8") as f:
        f.write(content)

    if output_path := os.environ.get("GITHUB_OUTPUT"):
        with open(output_path, "a", encoding="utf-8") as f:
            f.write(f"new_version={new_version}\n")

    print(f"Done. New version: {new_version}")
    return new_version


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(f"Usage: {sys.argv[0]} [patch|minor|major]")
    bump(sys.argv[1])
