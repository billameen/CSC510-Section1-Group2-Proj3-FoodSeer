#!/usr/bin/env python3
"""Writes shields.io endpoint JSON for the README badges.

  make-badge.py tests OUT.json [--junit DIR ...] [--jest FILE ...]
      Counts tests from JUnit XML report folders (Maven Surefire) and Jest
      --json result files: "612 passed", or "3 failed, 609 passed" in red.

  make-badge.py mutation OUT.json PIT_MUTATIONS_XML
      Mutation score from PITest's mutations.xml: killed / all mutants.
"""
import argparse
import glob
import json
import os
import xml.etree.ElementTree as ET


def badge(label, message, color):
    return {"schemaVersion": 1, "label": label, "message": message, "color": color}


def count_junit(folder):
    total = failed = skipped = 0
    for path in glob.glob(os.path.join(folder, "TEST-*.xml")):
        root = ET.parse(path).getroot()
        suites = [root] if root.tag == "testsuite" else root.iter("testsuite")
        for s in suites:
            total += int(s.get("tests", 0))
            failed += int(s.get("failures", 0)) + int(s.get("errors", 0))
            skipped += int(s.get("skipped", 0))
    return total, failed, skipped


def count_jest(path):
    with open(path) as f:
        r = json.load(f)
    return (r["numTotalTests"], r["numFailedTests"],
            r["numPendingTests"] + r.get("numTodoTests", 0))


def tests_badge(args):
    total = failed = skipped = 0
    for counts in [count_junit(d) for d in args.junit] + [count_jest(p) for p in args.jest]:
        total, failed, skipped = total + counts[0], failed + counts[1], skipped + counts[2]
    passed = total - failed - skipped
    if total == 0:
        return badge("tests", "no results", "lightgrey")
    if failed:
        return badge("tests", f"{failed} failed, {passed} passed", "red")
    return badge("tests", f"{passed} passed", "brightgreen")


def mutation_badge(args):
    mutants = list(ET.parse(args.mutations).getroot().iter("mutation"))
    if not mutants:
        return badge("mutation score", "no mutants", "lightgrey")
    killed = sum(1 for m in mutants if m.get("detected") == "true")
    score = round(100 * killed / len(mutants))
    color = ("brightgreen" if score >= 80 else "green" if score >= 70
             else "yellow" if score >= 60 else "orange" if score >= 50 else "red")
    return badge("mutation score (PIT)", f"{score}%", color)


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="kind", required=True)
    t = sub.add_parser("tests")
    t.add_argument("out")
    t.add_argument("--junit", action="append", default=[])
    t.add_argument("--jest", action="append", default=[])
    m = sub.add_parser("mutation")
    m.add_argument("out")
    m.add_argument("mutations")
    args = p.parse_args()

    result = tests_badge(args) if args.kind == "tests" else mutation_badge(args)
    with open(args.out, "w") as f:
        json.dump(result, f)
    print(json.dumps(result))


if __name__ == "__main__":
    main()
