#!/usr/bin/env python3
"""mch: the Minecraft modding agent harness (docs/adr/0002-modding-harness.md).

Run from the repository root:  python3 tools/mch.py <command> [...]
Every command prints FAIL lines and exits 1 on a problem. Standard library only.
"""
from __future__ import annotations

import argparse
import logging
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from mcharness import commands  # noqa: E402


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="mch", description="Minecraft modding agent harness (hierarchy, swarms, mod checks)")
    sub = p.add_subparsers(dest="harness_command", required=True)
    commands.add_parsers(sub)
    return p


def main(argv: list[str] | None = None) -> int:
    logging.basicConfig(level=logging.WARNING, format="%(levelname)s %(message)s")
    args = build_parser().parse_args(argv)
    return commands.run(args, logging.getLogger("mch"))


if __name__ == "__main__":
    sys.exit(main())
