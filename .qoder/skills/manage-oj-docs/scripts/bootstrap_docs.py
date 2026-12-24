#!/usr/bin/env python3
"""Restore missing OJ docs baseline files without overwriting existing files by default."""

import argparse
import pathlib
import sys

from check_docs import check, find_root


def main() -> int:
    skill_root = pathlib.Path(__file__).resolve().parent.parent
    baseline = skill_root / "assets" / "baseline"
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--root",
        type=pathlib.Path,
        default=None,
        help="目标 OJ 项目根目录（默认自动识别当前目录或上级目录）",
    )
    parser.add_argument(
        "--overwrite",
        action="store_true",
        help="显式覆盖同名已有文档（危险，默认绝不覆盖）",
    )
    args = parser.parse_args()

    if not baseline.is_dir():
        print(f"ERROR: baseline docs not found at {baseline}")
        return 1

    root = args.root.resolve() if args.root else find_root(pathlib.Path.cwd())
    root.mkdir(parents=True, exist_ok=True)
    created: list[str] = []
    skipped: list[str] = []
    overwritten: list[str] = []

    for src in sorted(baseline.rglob("*.md")):
        rel = src.relative_to(baseline)
        dst = root / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        if dst.exists() and not args.overwrite:
            skipped.append(str(rel))
            continue
        existed = dst.exists()
        dst.write_bytes(src.read_bytes())
        if existed:
            overwritten.append(str(rel))
        else:
            created.append(str(rel))

    errors = check(root)
    print(f"root: {root}")
    print(f"created: {len(created)}, overwritten: {len(overwritten)}, skipped_existing: {len(skipped)}")
    if created:
        print("new files:\n  " + "\n  ".join(created))
    if errors:
        print("check_docs FAILED:")
        print("\n".join(errors))
        return 1
    print(f"check_docs OK (docs files: {len(list((root / 'docs').rglob('*.md')))})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
