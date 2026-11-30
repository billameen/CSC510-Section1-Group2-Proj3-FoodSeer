#!/usr/bin/env python3
"""Place a burst of orders from several customers, for a Command Center demo.

Signs in as the demo profile's customers (demo_customer1..N, password
password123), then places --count orders spread over --seconds, on several
threads, through the real API. Each order goes through the order service, so
it reserves stock, may set off stock.low, and shows up live on the board.

    python3 scripts/order_burst.py                      # 20 orders over 10 s
    python3 scripts/order_burst.py --count 40 --seconds 30
    python3 scripts/order_burst.py --food YOGURT --count 3   # push one food below the threshold

Uses only the standard library.
"""

import argparse
import json
import random
import sys
import threading
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor


def call(base, method, path, token=None, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(base + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            text = resp.read().decode()
            return resp.status, (json.loads(text) if text else None)
    except urllib.error.HTTPError as e:
        text = e.read().decode()
        try:
            return e.code, json.loads(text)
        except ValueError:
            return e.code, text


def login(base, username, password):
    status, body = call(base, "POST", "/auth/login", body={"username": username, "password": password})
    if status != 200:
        raise SystemExit(f"Couldn't sign in as {username} ({status}): {body}. Is the demo profile loaded?")
    return body["accessToken"]


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--base-url", default="http://localhost:8080")
    p.add_argument("--prefix", default="demo", help="account prefix (demo -> demo_customer1..)")
    p.add_argument("--customers", type=int, default=6)
    p.add_argument("--password", default="password123")
    p.add_argument("--count", type=int, default=20, help="orders to place")
    p.add_argument("--seconds", type=float, default=10, help="spread the orders over this long")
    p.add_argument("--max-items", type=int, default=3, help="most units in one order")
    p.add_argument("--food", action="append", help="only order this food (repeatable, case-insensitive)")
    p.add_argument("--seed", type=int, default=None, help="random seed, for a repeatable burst")
    args = p.parse_args()

    rnd = random.Random(args.seed)
    base = args.base_url.rstrip("/")
    tokens = [login(base, f"{args.prefix}_customer{i}", args.password) for i in range(1, args.customers + 1)]

    status, foods = call(base, "GET", "/api/foods", tokens[0])
    if status != 200:
        raise SystemExit(f"Couldn't read the menu ({status}): {foods}")
    menu = [f for f in foods if f.get("amount", 0) > 0]
    if args.food:
        wanted = {name.upper() for name in args.food}
        menu = [f for f in menu if f["foodName"].upper() in wanted]
    if not menu:
        raise SystemExit("Nothing on the menu to order.")

    # Plan the whole burst up front: when, who, what.
    plan = sorted(
        (rnd.uniform(0, args.seconds), rnd.randrange(len(tokens)),
         [rnd.choice(menu)["id"] for _ in range(rnd.randint(1, args.max_items))])
        for _ in range(args.count))

    start = time.monotonic()
    lock = threading.Lock()
    results = {"placed": 0, "refused": 0}

    def place(n, at, who, food_ids):
        time.sleep(max(0.0, at - (time.monotonic() - start)))
        status, body = call(base, "POST", "/api/orders", tokens[who],
                            {"name": f"Burst {n + 1}", "foods": [{"id": i} for i in food_ids]})
        with lock:
            stamp = f"{time.monotonic() - start:6.2f}s"
            if 200 <= status < 300:
                results["placed"] += 1
                print(f"{stamp}  order #{body['id']} by {args.prefix}_customer{who + 1}: {len(food_ids)} item(s)")
            else:
                results["refused"] += 1
                message = body.get("message") if isinstance(body, dict) else body
                print(f"{stamp}  refused ({status}) for {args.prefix}_customer{who + 1}: {message}")

    with ThreadPoolExecutor(max_workers=min(8, args.count) or 1) as pool:
        for n, (at, who, food_ids) in enumerate(plan):
            pool.submit(place, n, at, who, food_ids)

    print(f"\n{results['placed']} placed, {results['refused']} refused "
          f"(out of stock or an allergy conflict) in {time.monotonic() - start:.1f} s")
    return 0 if results["placed"] else 1


if __name__ == "__main__":
    sys.exit(main())
