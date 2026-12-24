#!/usr/bin/env python3
"""Package manage-oj-docs into .skill/.zip archives plus a fresh snapshot of current docs/."""

import argparse
import hashlib
import pathlib
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import zipfile


def find_project_root(start: pathlib.Path) -> pathlib.Path:
    cur = start.resolve()
    for cand in (cur, *cur.parents):
        if (cand / ".qoder/skills/manage-oj-docs").is_dir() and (cand / "docs/INDEX.md").is_file():
            return cand
    raise SystemExit("ERROR: 未找到同时包含 .qoder/skills/manage-oj-docs 与 docs/INDEX.md 的项目根目录，请用 --root 指定")


def read_version(skill_md: pathlib.Path) -> str:
    text = skill_md.read_text(encoding="utf-8")
    m = re.search(r'^version:\s*["\']?([^"\'\n]+)["\']?\s*$', text.split("---")[1], re.M)
    return m.group(1).strip() if m else "1.0.0"


def write_zip(zip_path: pathlib.Path, staging: pathlib.Path) -> None:
    files = sorted(
        p for p in staging.rglob("*")
        if p.is_file() and "__pycache__" not in p.parts and p.name != ".DS_Store" and p.suffix != ".pyc"
    )
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for p in files:
            arc = p.relative_to(staging).as_posix()
            info = zipfile.ZipInfo(arc, date_time=(2026, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.compress_type = zipfile.ZIP_DEFLATED
            info.flag_bits |= 0x800
            mode = 0o755 if p.suffix == ".py" else 0o644
            info.external_attr = (stat.S_IFREG | mode) << 16
            zf.writestr(info, p.read_bytes())


def verify_archives(skill_zip: pathlib.Path, root: pathlib.Path) -> None:
    scripts_check = subprocess.run(
        [sys.executable, str(pathlib.Path(__file__).resolve().parent / "check_docs.py"), "--root", str(root)],
        capture_output=True, text=True,
    )
    if scripts_check.returncode != 0:
        raise SystemExit(f"仓库 docs 自检未通过，拒绝打包：\n{scripts_check.stdout}")

    with zipfile.ZipFile(skill_zip) as zf:
        assert zf.testzip() is None
        names = zf.namelist()
        assert "SKILL.md" in names, "ZIP 根目录必须包含 SKILL.md"
        assert "__MACOSX" not in "\n".join(names)
        assert ".DS_Store" not in names
        for info in zf.infolist():
            assert not stat.S_ISLNK(info.external_attr >> 16), f"禁止软链接: {info.filename}"

        with tempfile.TemporaryDirectory() as tmp:
            tmp_p = pathlib.Path(tmp)
            zf.extractall(tmp_p)
            unpacked = tmp_p
            # 1) 已存在 docs 的仓库：自检脚本在解压目录直接可用
            r = subprocess.run(
                [sys.executable, str(unpacked / "scripts/check_docs.py"), "--root", str(root)],
                capture_output=True, text=True,
            )
            assert r.returncode == 0, f"解包后 check_docs 失败: {r.stdout}\n{r.stderr}"

            # 2) 空目录：bootstrap 恢复全套文档 -> 自检通过 -> 二次执行不覆盖已有文件
            empty_repo = tmp_p / "fresh-repo"
            empty_repo.mkdir()
            r2 = subprocess.run(
                [sys.executable, str(unpacked / "scripts/bootstrap_docs.py"), "--root", str(empty_repo)],
                capture_output=True, text=True,
            )
            assert r2.returncode == 0, f"bootstrap 初始化失败: {r2.stdout}\n{r2.stderr}"
            index_orig = (empty_repo / "docs/INDEX.md").read_text(encoding="utf-8")
            (empty_repo / "docs/INDEX.md").write_text(index_orig + "\n<!-- SENTINEL-KEEP -->\n", encoding="utf-8")
            r3 = subprocess.run(
                [sys.executable, str(unpacked / "scripts/bootstrap_docs.py"), "--root", str(empty_repo)],
                capture_output=True, text=True,
            )
            assert r3.returncode == 0, f"二次 bootstrap 自检失败: {r3.stdout}\n{r3.stderr}"
            assert (empty_repo / "docs/INDEX.md").read_text(encoding="utf-8") == index_orig + "\n<!-- SENTINEL-KEEP -->\n", "默认模式不得覆盖已有文件"

            # 3) 覆盖空目录但已存在部分文档（且已有 TECH_STACK.md 不被误覆盖）
            partial_repo = tmp_p / "partial-repo"
            (partial_repo / "docs").mkdir(parents=True)
            (partial_repo / "TECH_STACK.md").write_text("CUSTOM-TECH-STACK\n", encoding="utf-8")
            r4 = subprocess.run(
                [sys.executable, str(unpacked / "scripts/bootstrap_docs.py"), "--root", str(partial_repo)],
                capture_output=True, text=True,
            )
            assert r4.returncode == 0, f"部分仓库 bootstrap 失败: {r4.stdout}\n{r4.stderr}"
            assert (partial_repo / "TECH_STACK.md").read_text(encoding="utf-8") == "CUSTOM-TECH-STACK\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=pathlib.Path, default=None, help="OJ 项目根目录（默认自动向上查找）")
    args = parser.parse_args()
    root = args.root.resolve() if args.root else find_project_root(pathlib.Path.cwd())
    skill_dir = root / ".qoder/skills/manage-oj-docs"
    docs_dir = root / "docs"
    version = read_version(skill_dir / "SKILL.md")

    dist = root / "dist"
    dist.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory() as tmp:
        staging = pathlib.Path(tmp) / "staging"
        staging.mkdir()
        shutil.copy2(skill_dir / "SKILL.md", staging / "SKILL.md")
        shutil.copytree(
            skill_dir / "scripts",
            staging / "scripts",
            ignore=shutil.ignore_patterns("__pycache__", "*.pyc"),
        )
        shutil.copytree(skill_dir / "assets/templates", staging / "assets/templates")
        baseline = staging / "assets" / "baseline"
        shutil.copytree(docs_dir, baseline / "docs", ignore=shutil.ignore_patterns("__pycache__", ".DS_Store"))
        shutil.copy2(root / "TECH_STACK.md", baseline / "TECH_STACK.md")

        skill_file = dist / f"manage-oj-docs-{version}.skill"
        zip_file = dist / f"manage-oj-docs-{version}.zip"
        write_zip(skill_file, staging)
        shutil.copyfile(skill_file, zip_file)

    verify_archives(skill_file, root)

    sums = []
    for f in (skill_file, zip_file):
        digest = hashlib.sha256(f.read_bytes()).hexdigest()
        sums.append(f"{digest}  {f.name}")
    (dist / "SHA256SUMS.txt").write_text("\n".join(sums) + "\n", encoding="utf-8")

    print(f"Packaged v{version} successfully and passed unpacked verification:")
    for f in (skill_file, zip_file, dist / "SHA256SUMS.txt"):
        print(f"  {f} ({f.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
