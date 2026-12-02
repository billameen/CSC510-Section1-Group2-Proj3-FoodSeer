#!/usr/bin/env python3
"""Time GET /api/ops/summary for each window, for docs/command-center.md.

Signs in as staff, then for each window makes --warmup untimed calls and
--calls timed ones (one at a time), and prints the median and max. Exits 1 if
the 7d median is not under --limit-ms (300 ms in the acceptance criteria), so
it can be scripted, but this is a measurement to record, not a CI check.

Load the perf profile first (into its own database, see docs/command-center.md):

    python3 scripts/measure_ops_summary.py --user perf_staff

Uses only the standard library.
"""

import argparse
import json
import platform
import statistics
import sys
import time
import urllib.error
import urllib.request


def request(base, method, path, token=None, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(base + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode() or "null")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--base-url", default="http://localhost:8080")
    p.add_argument("--user", default="perf_staff")
    p.add_argument("--password", default="password123")
    p.add_argument("--windows", default="today,24h,7d")
    p.add_argument("--warmup", type=int, default=5)
    p.add_argument("--calls", type=int, default=20)
    p.add_argument("--limit-ms", type=float, default=300)
    args = p.parse_args()

    base = args.base_url.rstrip("/")
    try:
        token = request(base, "POST", "/auth/login", body={"username": args.user, "password": args.password})["accessToken"]
    except urllib.error.HTTPError as e:
        raise SystemExit(f"Couldn't sign in as {args.user}: HTTP {e.code}. Is the perf profile loaded?")

    print(f"{base}/api/ops/summary as {args.user}: {args.warmup} warm-up + {args.calls} timed calls per window")
    print(f"client: Python {platform.python_version()} on {platform.platform()}\n")
    print(f"{'window':<8}{'orders':>8}{'median ms':>12}{'max ms':>10}{'min ms':>10}")

    medians = {}
    for window in args.windows.split(","):
        path = f"/api/ops/summary?window={window}"
        for _ in range(args.warmup):
            request(base, "GET", path, token)
        times = []
        orders = None
        for _ in range(args.calls):
            t0 = time.perf_counter()
            body = request(base, "GET", path, token)
            times.append((time.perf_counter() - t0) * 1000)
            orders = body["totals"]["orders"]
        medians[window] = statistics.median(times)
        print(f"{window:<8}{orders:>8}{medians[window]:>12.1f}{max(times):>10.1f}{min(times):>10.1f}")

    if "7d" in medians:
        ok = medians["7d"] < args.limit_ms
        print(f"\n7d median {medians['7d']:.1f} ms is {'under' if ok else 'NOT under'} {args.limit_ms:.0f} ms")
        return 0 if ok else 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
