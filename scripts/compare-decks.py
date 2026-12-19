"""Compares two folders of generated test decks. Equal bytes pass. When the
bytes differ (another zlib can compress the same data differently), both
files must be ZIP archives with the same entries in the same order, each with
the same name, method, timestamp and uncompressed bytes.

  python3 -I scripts/compare-decks.py EXPECTED_FOLDER ACTUAL_FOLDER"""

import sys
import zipfile
from pathlib import Path


def entries(path):
    with zipfile.ZipFile(path) as archive:
        return [(info.filename, info.compress_type, info.date_time, archive.read(info))
                for info in archive.infolist()]


def main(expected, actual):
    names = sorted(p.relative_to(expected) for p in expected.rglob("*") if p.is_file())
    other = sorted(p.relative_to(actual) for p in actual.rglob("*") if p.is_file())
    problems = [f"only in {expected}: {n}" for n in names if n not in other]
    problems += [f"only in {actual}: {n}" for n in other if n not in names]
    for name in (n for n in names if n in other):
        a, b = (expected / name).read_bytes(), (actual / name).read_bytes()
        if a == b:
            continue
        try:
            same = entries(expected / name) == entries(actual / name)
        except (zipfile.BadZipFile, OSError, RuntimeError, ValueError, NotImplementedError):
            same = False
        if not same:
            problems.append(f"differs: {name}")
    for problem in problems:
        print(problem)
    print(f"{len(names)} decks compared, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("usage: compare-decks.py EXPECTED_FOLDER ACTUAL_FOLDER")
    sys.exit(main(Path(sys.argv[1]), Path(sys.argv[2])))
