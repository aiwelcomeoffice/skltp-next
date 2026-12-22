"""Offline TPDB references. The downloaded index is never written to disk."""
import argparse
import ast
from collections import Counter, defaultdict
import csv
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
COLUMNS = ("row_id", "domain_id", "domain", "batch", "major", "flags", "name_sha256", "row_sha256")


def digest(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def read_csv(path):
    with path.open(encoding="utf-8", newline="") as stream:
        return list(csv.DictReader(stream))


def domains():
    return {r["domain"]: r for r in read_csv(ROOT / "docs/research/011-domain-batches.csv")}


def project(source_domains, contracts):
    """Preserve distinct source IDs even for identical comparison tuples."""
    batches = domains()
    names = {d["id"]: d["domainName"] for d in source_domains}
    namespaces = Counter(c["namespace"] for c in contracts)
    variants = defaultdict(set)
    for c in contracts:
        variants[c["serviceDomainId"], c["name"], c["major"]].add(c["namespace"])

    rows = []
    for c in sorted(contracts, key=lambda x: x["id"]):
        domain_id, name = c["serviceDomainId"], c["name"]
        major, ns = c["major"], c["namespace"]
        domain = names[domain_id]
        batch = batches[domain]["batch"]
        flags = []
        if batch == "Q":
            flags.append("unresolved-domain")
        if not name:
            flags.append("missing-name")
        if namespaces[ns] > 1:
            flags.append("shared-namespace")
        if len(variants[domain_id, name, major]) > 1:
            flags.append("multiple-namespaces")
        if ns != f"urn:riv:{domain}:{name}Responder:{major}":
            flags.append("other-pattern")
        fingerprint = digest(f"{domain}\t{name}\t{major}\t{ns}\n")
        rows.append({
            "row_id": f"tpdb-{c['id']}", "domain_id": str(domain_id), "domain": domain,
            "batch": batch, "major": str(major), "flags": "|".join(flags),
            "name_sha256": digest(name), "row_sha256": fingerprint,
        })
    return rows


def row_digest(rows):
    return digest("".join("\t".join(r[k] for k in COLUMNS) + "\n" for r in rows))


def validate_rows(rows, review):
    if len(rows) != 504 or len({r["row_id"] for r in rows}) != len(rows):
        raise ValueError("missing or duplicate row ID")
    batches = domains()
    if Counter(r["domain"] for r in rows) != {d: int(b["rows"]) for d, b in batches.items()}:
        raise ValueError("domain counts changed")
    for row in rows:
        if tuple(row) != COLUMNS or row["batch"] != batches[row["domain"]]["batch"]:
            raise ValueError("invalid columns or batch")
        for flag in row["flags"].split("|"):
            if flag and not review["checks"].get(flag):
                raise ValueError("missing next check")
    if row_digest(rows) != review["rows_sha256"]:
        raise ValueError("row references changed")


def local_file(path):
    target = (ROOT / path).resolve()
    if not target.is_file() or not target.is_relative_to(ROOT) or str(target.relative_to(ROOT)) != path:
        raise ValueError("missing local reference")
    return target


def check_test(reference):
    path, _, name = reference.partition("::")
    target = local_file(path)
    if target.suffix != ".py" or not target.name.startswith("test_") or not name.startswith("test_"):
        raise ValueError("invalid test reference")
    tree = ast.parse(target.read_text(encoding="utf-8"))
    functions = list(tree.body)
    for node in tree.body:
        if isinstance(node, ast.ClassDef):
            functions.extend(node.body)
    if sum(isinstance(n, ast.FunctionDef) and n.name == name for n in functions) != 1:
        raise ValueError("missing test function")


def validate_links(rows, review):
    by_id = {r["row_id"]: r for r in rows}
    keys = set()
    claims = defaultdict(set)
    for profile in review["profiles"]:
        key = (profile["row_id"], profile["version"], profile["service"], profile["role"])
        if key in keys or key[0] not in by_id:
            raise ValueError("unknown or duplicate profile")
        keys.add(key)
        row = by_id[key[0]]
        if (row["flags"] or digest(profile["interaction"]) != row["name_sha256"]
                or not profile["version"].startswith(row["major"] + ".")
                or not all(part.isdecimal() for part in profile["version"].split("."))
                or not all(profile[k].strip() for k in ("service", "role", "tag", "revision", "publisher"))):
            raise ValueError("unresolved profile identity")
        local_file(profile["basis"])
        tests = profile["tests"]
        if not isinstance(tests, list) or profile["status"] != ("linked" if tests else "untested"):
            raise ValueError("missing or inconsistent test references")
        for reference in tests:
            check_test(reference)
            claims[reference].add(key[0])
    for reference, ids in claims.items():
        if len(ids) > 1:
            proof = review["equivalence"].get(reference)
            if not proof or set(proof["rows"]) != ids or not proof["reason"].strip():
                raise ValueError("unsubstantiated merge")
            local_file(proof["basis"])
    names = {r["name_sha256"] for r in rows}
    for gap in review["outside_tpdb"]:
        if not gap["next"] or not gap["source"] or digest(gap["interaction"]) in names:
            raise ValueError("recheck external gap")


def load():
    rows = read_csv(HERE / "rows.csv")
    review = json.loads((HERE / "review.json").read_text(encoding="utf-8"))
    local_file(review["baseline"])
    validate_rows(rows, review)
    validate_links(rows, review)
    return rows, review


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    query = parser.add_mutually_exclusive_group()
    query.add_argument("--name", help="Exact interaction name, including case")
    query.add_argument("--row", help="Local row ID with review steps and profile candidates")
    args = parser.parse_args()
    rows, review = load()
    if args.name is not None:
        matches = [r for r in rows if r["name_sha256"] == digest(args.name)]
        for row in matches:
            print(row["row_id"], row["batch"], row["domain"], row["major"], row["flags"] or "-")
        if not matches:
            raise SystemExit("No exact TPDB match")
        return
    if args.row:
        row = next((r for r in rows if r["row_id"] == args.row), None)
        if not row:
            raise SystemExit("Unknown row ID")
        checks = [review["checks"][f] for f in row["flags"].split("|") if f]
        profiles = [p for p in review["profiles"] if p["row_id"] == args.row]
        print(json.dumps({"row": row, "next": checks or [review["next"]], "profiles": profiles},
                         ensure_ascii=False, indent=2))
        return
    print("batch rows flagged candidates linked")
    for batch in sorted({r["batch"] for r in rows}):
        group = [r for r in rows if r["batch"] == batch]
        ids = {r["row_id"] for r in group}
        profiles = [p for p in review["profiles"] if p["row_id"] in ids]
        print(batch, len(group), sum(bool(r["flags"]) for r in group),
              len(profiles), sum(bool(p["tests"]) for p in profiles))
    print("rows", len(rows), "domains", len(domains()), "flagged", sum(bool(r["flags"]) for r in rows))
    print("outside_tpdb", len(review["outside_tpdb"]), "behavior_coverage unknown")


if __name__ == "__main__":
    main()
