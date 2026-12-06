#!/usr/bin/env python3
"""Exercise Claude preparation with cached official ARM64 archives, offline."""

import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


REPO = Path(__file__).resolve().parents[1]
BOOTSTRAP = REPO / "app/src/main/assets/claude-bootstrap.sh"
RUNTIME = Path(".local/share/termux-jobs/claude-code/2.1.330/claude")
SHELL = r'''
curl() {
    local target= archive=
    while (($#)); do
        case $1 in
            --output) shift; target=$1;;
            */claude-code-linux-arm64-2.1.330.tgz) archive=$CLAUDE_ARCHIVE;;
            */node-v22.22.1-linux-arm64.tar.xz) archive=$NODE_ARCHIVE;;
        esac
        shift
    done
    [[ -n $target && -n $archive ]] || return 1
    printf 'download\n' >> "$HOME/downloads"
    cp -- "$archive" "$target"
}
source "$1" || exit $?
printf '%s\n' "$JOBS_CLAUDE_BINARY"
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Cached Claude Code 2.1.330 ARM64 npm archive")
    parser.add_argument("--node-archive", type=Path, help="Optional Node 22.22.1 ARM64 archive for the private fallback check")
    args = parser.parse_args()
    archive = args.archive.resolve(strict=True)
    node = shutil.which("node")
    if not node:
        parser.error("the primary check requires Node 20 or newer on PATH")
    stand = REPO / ".verification/cli-baseline/claude"
    stand.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="bootstrap-", dir=stand) as temporary:
        fixture = Path(temporary)

        def run(home, claude_archive=archive, node_archive=None):
            home.mkdir(exist_ok=True)
            shell = SHELL
            if node_archive:
                shell = "type() { [[ $* != '-P node' ]] && builtin type \"$@\"; }\n" + shell
            env = {"HOME": str(home), "PATH": f"{Path(node).parent}{os.pathsep}{os.defpath}",
                   "CLAUDE_ARCHIVE": str(claude_archive), "NODE_ARCHIVE": str(node_archive or ""),
                   "DISABLE_AUTOUPDATER": "1", "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC": "1"}
            return subprocess.run(["bash", "--noprofile", "--norc", "-c", shell, "check", BOOTSTRAP],
                                  cwd=fixture, env=env, stdin=subprocess.DEVNULL,
                                  text=True, capture_output=True, timeout=120)

        home = fixture / "fresh"
        installed = run(home)
        binary = home / RUNTIME
        assert installed.returncode == 0, installed.stderr
        assert installed.stdout.splitlines()[-1] == str(binary) and binary.is_file()
        stamp = binary.stat().st_mtime_ns
        assert run(home).returncode == 0 and binary.stat().st_mtime_ns == stamp
        assert (home / "downloads").read_text().splitlines() == ["download"]

        binary.write_bytes(b"damaged runtime")
        assert run(home).returncode != 0 and binary.read_bytes() == b"damaged runtime"
        corrupt = fixture / "corrupt.tgz"
        corrupt.write_bytes(b"bad archive")
        failure = fixture / "failure"
        assert run(failure, corrupt).returncode != 0 and not (failure / RUNTIME).exists()

        if args.node_archive:
            private = fixture / "private-node"
            result = run(private, node_archive=args.node_archive.resolve(strict=True))
            assert result.returncode == 0, result.stderr
            node_receipt = private / RUNTIME.parents[1] / "controller-node"
            assert node_receipt.read_text().strip().endswith("/node-v22.22.1-linux-arm64/bin/node")

    print("PASS: official Claude archive, native installation, reuse and corrupt-file rejection")


if __name__ == "__main__":
    main()
