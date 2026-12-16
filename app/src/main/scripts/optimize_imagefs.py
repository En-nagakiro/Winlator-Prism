#!/usr/bin/env python3
"""
Reproducible archive optimizer for Winlator Prism.

Performs strictly zero-functional-loss size reduction on .tar.zst / .tzst archives:
1. Strips DWARF debug sections (`llvm-strip --strip-debug`) from ELF binaries/shared objects
   while preserving dynamic symbol tables (.dynsym/.dynstr), permissions, symlinks, and hardlinks.
2. Optionally removes non-runtime Linux documentation (usr/share/doc, man, info, gtk-doc)
   and non-supported gettext .mo catalogs for imagefs archives.
3. Recompresses with zstd level 19 (optional --long=27 matching upstream imagefs window).
"""

from __future__ import annotations

import argparse
import io
import os
import shutil
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

KEEP_LOCALES = ("en", "zh", "pt", "ja")
DROP_DOC_PREFIXES = (
    "usr/share/doc/",
    "usr/share/man/",
    "usr/share/info/",
    "usr/share/gtk-doc/",
)


def find_zstd(explicit: str | None) -> str:
    if explicit and Path(explicit).is_file():
        return explicit
    found = shutil.which("zstd")
    if found:
        return found
    raise FileNotFoundError("zstd executable not found in PATH")


def find_llvm_strip(explicit: str | None) -> str | None:
    if explicit and Path(explicit).is_file():
        return explicit
    for candidate in ("llvm-strip", "aarch64-linux-android-strip", "strip"):
        found = shutil.which(candidate)
        if found:
            return found
    return None


def should_drop_imagefs_entry(raw_name: str, prune_docs: bool, prune_locales: bool) -> bool:
    norm = raw_name.lstrip("./")
    if prune_docs:
        for prefix in DROP_DOC_PREFIXES:
            if norm.startswith(prefix):
                return True
    if prune_locales and norm.startswith("usr/share/locale/"):
        rest = norm[len("usr/share/locale/"):]
        loc = rest.split("/", 1)[0]
        if loc and not any(loc == k or loc.startswith(k + "_") or loc.startswith(k + "@") for k in KEEP_LOCALES):
            return True
    return False


def has_dwarf_debug(data: bytes) -> bool:
    if len(data) < 64 or data[:4] != b"\x7fELF":
        return False
    return (b".debug_info" in data) or (b".debug_line" in data) or (b".debug_abbrev" in data)


def optimize_archive(
    src: Path,
    dst: Path,
    zstd_bin: str,
    strip_bin: str | None,
    *,
    prune_docs: bool = False,
    prune_locales: bool = False,
    long_log: int | None = None,
    level: int = 19,
) -> dict[str, int]:
    if not src.is_file():
        raise FileNotFoundError(f"Source archive not found: {src}")

    orig_size = src.stat().st_size
    stats = {
        "orig_zst": orig_size,
        "raw_before": 0,
        "raw_after": 0,
        "stripped_files": 0,
        "stripped_saved_raw": 0,
        "dropped_files": 0,
        "dropped_raw": 0,
        "new_zst": 0,
    }

    dst.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="prism_slim_") as td:
        td_path = Path(td)
        in_tar = td_path / "in.tar"
        out_tar = td_path / "out.tar"
        elf_tmp = td_path / "target.elf"
        out_zst_tmp = td_path / "out.tar.zst"

        subprocess.run(
            [zstd_bin, "-dc", str(src), "-o", str(in_tar)],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.PIPE,
            encoding="utf-8",
            errors="replace",
        )

        with tarfile.open(in_tar, "r") as tin, tarfile.open(out_tar, "w", format=tarfile.GNU_FORMAT) as tout:
            for member in tin:
                if (prune_docs or prune_locales) and should_drop_imagefs_entry(
                    member.name, prune_docs=prune_docs, prune_locales=prune_locales
                ):
                    stats["dropped_files"] += 1
                    if member.isfile():
                        stats["raw_before"] += member.size
                        stats["dropped_raw"] += member.size
                    continue

                if member.isfile():
                    stats["raw_before"] += member.size
                    extracted = tin.extractfile(member)
                    data = extracted.read() if extracted is not None else b""
                    if strip_bin and has_dwarf_debug(data):
                        elf_tmp.write_bytes(data)
                        res = subprocess.run(
                            [strip_bin, "--strip-debug", str(elf_tmp)],
                            capture_output=True,
                            encoding="utf-8",
                            errors="replace",
                        )
                        if res.returncode == 0:
                            new_data = elf_tmp.read_bytes()
                            if 0 < len(new_data) < len(data):
                                stats["stripped_files"] += 1
                                stats["stripped_saved_raw"] += len(data) - len(new_data)
                                data = new_data
                        elf_tmp.unlink(missing_ok=True)
                    stats["raw_after"] += len(data)
                    member.size = len(data)
                    tout.addfile(member, io.BytesIO(data))
                else:
                    tout.addfile(member)

        zstd_cmd = [zstd_bin, f"-{level}", "-T0", "--check"]
        if long_log is not None:
            zstd_cmd.append(f"--long={long_log}")
        zstd_cmd.extend([str(out_tar), "-o", str(out_zst_tmp)])

        subprocess.run(
            zstd_cmd,
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.PIPE,
            encoding="utf-8",
            errors="replace",
        )

        # Verify output stream integrity before replacing target
        subprocess.run(
            [zstd_bin, "-t", str(out_zst_tmp)],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.PIPE,
            encoding="utf-8",
            errors="replace",
        )

        new_size = out_zst_tmp.stat().st_size
        stats["new_zst"] = new_size
        shutil.move(str(out_zst_tmp), str(dst))

    return stats


def main() -> int:
    parser = argparse.ArgumentParser(description="Optimize Winlator Prism .tar.zst / .tzst archives")
    parser.add_argument("--input", required=True, help="Input .tar.zst or .tzst path")
    parser.add_argument("--output", required=True, help="Output .tar.zst or .tzst path")
    parser.add_argument("--zstd", default=None, help="Path to zstd binary")
    parser.add_argument("--strip", default=None, help="Path to llvm-strip binary")
    parser.add_argument("--prune-docs", action="store_true", help="Remove usr/share/doc|man|info|gtk-doc")
    parser.add_argument("--prune-locales", action="store_true", help="Keep only en/zh/pt/ja under usr/share/locale")
    parser.add_argument("--long", dest="long_log", type=int, default=None, help="zstd --long=N window log (e.g. 27)")
    parser.add_argument("--level", type=int, default=19, help="zstd compression level (default 19)")
    args = parser.parse_args()

    zstd_bin = find_zstd(args.zstd)
    strip_bin = find_llvm_strip(args.strip)
    stats = optimize_archive(
        Path(args.input),
        Path(args.output),
        zstd_bin,
        strip_bin,
        prune_docs=args.prune_docs,
        prune_locales=args.prune_locales,
        long_log=args.long_log,
        level=args.level,
    )
    saved_mib = (stats["orig_zst"] - stats["new_zst"]) / (1024 * 1024)
    print(
        f"Optimized {Path(args.input).name}: "
        f"{stats['orig_zst']/1048576:.2f} MiB -> {stats['new_zst']/1048576:.2f} MiB "
        f"(saved {saved_mib:+.2f} MiB | raw {stats['raw_before']/1048576:.1f} -> {stats['raw_after']/1048576:.1f} MiB | "
        f"stripped={stats['stripped_files']}, dropped={stats['dropped_files']})"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
