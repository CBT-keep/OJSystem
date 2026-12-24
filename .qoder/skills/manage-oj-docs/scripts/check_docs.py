#!/usr/bin/env python3
"""Check OJ project docs links, task statuses, and INDEX registration."""

import argparse
import pathlib
import re
import sys

ALLOWED_STATUS = {"TODO", "DOING", "DONE", "BLOCKED"}
LINK_RE = re.compile(r"\[[^\]]*\]\(([^)#\s]+)(?:#[^)]*)?\)")


def split_row(line: str) -> list[str]:
    return [c.strip() for c in line.strip().strip("|").split("|")]


def find_root(start: pathlib.Path) -> pathlib.Path:
    cur = start.resolve()
    for cand in (cur, *cur.parents):
        if (cand / "docs" / "INDEX.md").is_file() or (cand / "TECH_STACK.md").is_file():
            return cand
    return cur


def check(root: pathlib.Path) -> list[str]:
    docs = root / "docs"
    index = docs / "INDEX.md"
    if not index.is_file():
        return [f"MISSING: {index.relative_to(root)}"]

    errors = []
    md_files = sorted(docs.rglob("*.md"))
    index_text = index.read_text(encoding="utf-8")
    for md in md_files:
        if md != index:
            rel_to_docs = md.relative_to(docs).as_posix()
            if rel_to_docs not in index_text:
                errors.append(f"NOT_IN_INDEX: {md.relative_to(root)}")

    for md in md_files:
        for target in LINK_RE.findall(md.read_text(encoding="utf-8")):
            if target.startswith(("http://", "https://", "mailto:")):
                continue
            if not (md.parent / target).resolve().exists():
                errors.append(f"BROKEN_LINK: {md.relative_to(root)} -> {target}")

    for table_md in md_files:
        status_cols: set[int] | None = None
        for lineno, line in enumerate(table_md.read_text(encoding="utf-8").splitlines(), 1):
            if line.startswith("|") and line.endswith("|"):
                cells = split_row(line)
                if status_cols is None:
                    if "状态" in cells:
                        status_cols = {i for i, c in enumerate(cells) if c == "状态"}
                elif not set("".join(cells)) <= set("-: "):
                    for col in status_cols:
                        if col < len(cells) and cells[col] and cells[col] not in ALLOWED_STATUS:
                            errors.append(
                                f"BAD_STATUS: {table_md.relative_to(root)}:{lineno} value={cells[col]!r}"
                            )
            else:
                status_cols = None
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--root",
        type=pathlib.Path,
        default=None,
        help="OJ 项目根目录（默认从当前工作目录向上查找包含 docs/INDEX.md 或 TECH_STACK.md 的目录）",
    )
    args = parser.parse_args()
    root = args.root.resolve() if args.root else find_root(pathlib.Path.cwd())
    errors = check(root)
    if errors:
        print("\n".join(errors))
        return 1
    count = len(list((root / "docs").rglob("*.md")))
    print(f"OK: {count} docs checked (root={root})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
