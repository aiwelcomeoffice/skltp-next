"""Compare the public TPDB index in memory. This is the only online step."""
import argparse
import csv
import sys

from register import COLUMNS, ROOT, load, project, row_digest

sys.path.insert(0, str(ROOT / "docs/research/checks"))
import tpdb


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--export", help="Create a new reference CSV without overwriting a file")
    parser.add_argument("--row", help="Show original identifiers for one local row ID")
    args = parser.parse_args()
    domains, contracts = tpdb.fetch("domains"), tpdb.fetch("contracts")
    tpdb.check(domains, contracts)
    rows = project(domains, contracts)
    print("rows_sha256", row_digest(rows))
    if args.export:
        with open(args.export, "x", encoding="utf-8", newline="") as out:
            writer = csv.DictWriter(out, COLUMNS, lineterminator="\n")
            writer.writeheader()
            writer.writerows(rows)
    stored, _ = load()
    if stored != rows:
        raise SystemExit("TPDB IDs or references changed, review before use")
    if args.row:
        match = next((c for c in contracts if f"tpdb-{c['id']}" == args.row), None)
        if not match:
            raise SystemExit("Unknown row ID")
        print(args.row, match["name"], match["namespace"])


if __name__ == "__main__":
    main()
