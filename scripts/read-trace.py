"""Prints where the time of each traced start went (scripts/trace-start.sh).

    python3 -I scripts/read-trace.py DIR

For every start in DIR: the app's own phases, and for each of its threads the
trace sections that ran for at least LONG_MS on their own thread, nested. The
fastest and the slowest start come with the whole list, the others with their
phases only.
"""

import pathlib
import re
import sys
import zlib

LONG_MS = 25.0
LINE = re.compile(r"^\s*(?P<comm>.+)-(?P<tid>\d+)\s+\(\s*(?P<pid>[\d-]+)\)\s+\[\d+\]\s+\S+\s+(?P<time>\d+\.\d+): (?P<event>\w+): (?P<rest>.*)$")


def text_of(path):
    data = path.read_bytes()
    at = data.find(b"TRACE:")
    body = data[at + len(b"TRACE:"):].lstrip(b"\r\n") if at >= 0 else data
    try:
        return zlib.decompressobj().decompress(body).decode("utf-8", "replace")
    except zlib.error:
        return body.decode("utf-8", "replace")


def sections(text, pids):
    """Finished sections of the given processes: (thread, depth, start, ms, name)."""
    stacks, done, names = {}, [], {}
    for line in text.splitlines():
        match = LINE.match(line)
        if not match or match["event"] not in ("tracing_mark_write", "print"):
            continue
        rest = match["rest"]
        rest = rest.split(": ", 1)[1] if rest.startswith("0x") else rest
        kind = rest[:1]
        if kind not in "BE" or (len(rest) > 1 and rest[1] != "|"):
            continue
        tid, time = int(match["tid"]), float(match["time"]) * 1000
        names[tid] = match["comm"].strip()
        stack = stacks.setdefault(tid, [])
        if kind == "B":
            parts = rest.split("|", 2)
            stack.append((time, parts[2] if len(parts) > 2 else "", int(parts[1] or 0)))
        elif stack:
            begun, name, pid = stack.pop()
            if pid in pids:
                done.append((f"{names[tid]} {tid}", len(stack), begun, time - begun, name))
    return done


def processes(text):
    """The app's process and the WebView's renderer, by the sections they wrote."""
    found = {}
    for match in re.finditer(r"^\s*(.+?)-(\d+)\s+\(\s*(\d+)\).*?tracing_mark_write: B\|(\d+)\|", text, re.M):
        found.setdefault(int(match[4]), set()).add(match[1].strip())
    return {pid for pid, threads in found.items()
            if any("leanslides" in name or "lides.app" in name or name.startswith(("CrRendererMain", "Chrome_", "CrGpuMain", "Compositor"))
                   or "sandboxed" in name for name in threads)}


def main():
    folder = pathlib.Path(sys.argv[1])
    starts = []
    for log in sorted(folder.glob("*.log"), key=lambda path: int(path.stem)):
        phases = re.findall(r"phase (.+?) (\d+) ms", log.read_text())
        starts.append((dict((name, int(ms)) for name, ms in phases), log.stem))
    for phases, number in starts:
        print(f"start {number}: " + ", ".join(f"{name} {ms}" for name, ms in phases.items()))
    timed = sorted((entry for entry in starts if "drawn" in entry[0]), key=lambda entry: entry[0]["drawn"])
    if not timed:
        return
    for title, (phases, number) in (("fastest", timed[0]), ("middle", timed[len(timed) // 2]), ("slowest", timed[-1])):
        text = text_of(folder / f"{number}.trace")
        found = sections(text, processes(text))
        print(f"\n=== {title}: start {number}, drawn {phases['drawn']} ms after creation ===")
        if not found:
            print("no sections; first lines of the trace:")
            print("\n".join(text.splitlines()[:30]))
            continue
        created = min((begun for _, _, begun, _, name in found if "activityStart" in name or "performCreate" in name), default=min(entry[2] for entry in found))
        print("ms from activity start, length, thread: section (indented by depth)")
        for thread, depth, begun, length, name in sorted(found, key=lambda entry: (entry[2], entry[1])):
            if length >= LONG_MS:
                print(f"{begun - created:8.0f} {length:7.0f}  {thread:<28} {'  ' * depth}{name[:110]}")


main()
