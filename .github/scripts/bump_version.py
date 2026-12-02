#!/usr/bin/env python3
"""Bump marketing/app versions across iOS, Android, and MetaQuest.

Usage: python3 .github/scripts/bump_version.py [patch|minor|major]
"""

import os
import re
import sys

ROOT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))

XCPROJ = os.path.join(
    ROOT_DIR,
    "ios/ETTCounter/ETTCounter.xcodeproj/project.xcproj",
)
ANDROID_GRADLE = os.path.join(ROOT_DIR, "android/app/build.gradle.kts")
METAQUEST_GRADLE = os.path.join(ROOT_DIR, "metaquest/app/build.gradle.kts")

IOS_TARGETS = [
    r"com\.kinn\.ETTCounter",
    r"com\.kinn\.ETTCounterTests",
    r"com\.kinn\.ETTCounterUITests",
]


def parse_version(version_str: str) -> tuple[int, int, int]:
    """Parse X.Y or X.Y.Z into (major, minor, patch)."""
    parts = [int(p) for p in version_str.split(".")]
    if len(parts) == 2:
        return parts[0], parts[1], 0
    if len(parts) == 3:
        return parts[0], parts[1], parts[2]
    sys.exit(f"ERROR: Unexpected version format '{version_str}'")


def bump_ios(new_version: str) -> None:
    """Update MARKETING_VERSION for all targets in project.xcproj."""
    with open(XCPROJ, "r", encoding="utf-8") as f:
        content = f.read()

    for bundle_id in IOS_TARGETS:
        content, n = re.subn(
            rf'("MARKETING_VERSION"\s*:\s*")\d+\.\d+(?:\.\d+)?(",\s*\n\s*"PRODUCT_BUNDLE_IDENTIFIER"\s*:\s*"{bundle_id}",)',
            rf"\g<1>{new_version}\2",
            content,
        )
        if n == 0:
            sys.exit(f"ERROR: no match for iOS bundle identifier: {bundle_id}")

    with open(XCPROJ, "w", encoding="utf-8") as f:
        f.write(content)


def bump_gradle(gradle_path: str, new_version: str) -> None:
    """Increment versionCode and set versionName in a Gradle build script."""
    with open(gradle_path, "r", encoding="utf-8") as f:
        content = f.read()

    code_match = re.search(r"(\bversionCode\s*=\s*)(\d+)", content)
    if not code_match:
        sys.exit(f"ERROR: Could not find versionCode in {gradle_path}")

    old_code = int(code_match.group(2))
    new_code = old_code + 1

    content, n_code = re.subn(
        r"(\bversionCode\s*=\s*)\d+",
        rf"\g<1>{new_code}",
        content,
        count=1,
    )
    content, n_name = re.subn(
        r'(\bversionName\s*=\s*")[^"]+(")',
        rf"\g<1>{new_version}\2",
        content,
        count=1,
    )
    if n_code != 1 or n_name != 1:
        sys.exit(f"ERROR: Failed to update versionCode/versionName in {gradle_path}")

    with open(gradle_path, "w", encoding="utf-8") as f:
        f.write(content)

    print(f"Updated {os.path.relpath(gradle_path, ROOT_DIR)}: versionCode {old_code} -> {new_code}, versionName -> {new_version}")


def bump(action: str) -> str:
    """Bump iOS, Android, and MetaQuest versions and emit GITHUB_OUTPUT."""
    with open(XCPROJ, "r", encoding="utf-8") as f:
        ios_content = f.read()

    m = re.search(r'"MARKETING_VERSION"\s*:\s*"(\d+\.\d+(?:\.\d+)?)"', ios_content)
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

    bump_ios(new_version)
    bump_gradle(ANDROID_GRADLE, new_version)
    bump_gradle(METAQUEST_GRADLE, new_version)

    if output_path := os.environ.get("GITHUB_OUTPUT"):
        with open(output_path, "a", encoding="utf-8") as f:
            f.write(f"new_version={new_version}\n")

    print(f"Done. New version: {new_version}")
    return new_version


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(f"Usage: {sys.argv[0]} [patch|minor|major]")
    bump(sys.argv[1])
