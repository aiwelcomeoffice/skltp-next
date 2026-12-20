"""Compare the public TPDB index with the research snapshot, without storing it."""

import csv
import hashlib
import json
from pathlib import Path
from urllib.request import urlopen


def fetch(resource):
    base = "https://integrationer.tjansteplattform.se/tpdb/tpdbapi.php/api/v1/"
    with urlopen(base + resource, timeout=30) as response:
        return json.load(response)


def check(domains, contracts):
    snapshot = Path(__file__).resolve().parents[1] / "011-domain-batches.csv"
    with snapshot.open(encoding="utf-8") as source:
        batches = list(csv.DictReader(source))
    names = {d["id"]: d["domainName"] for d in domains}
    if (len(names) != len(domains) or len(batches) != len(domains)
            or {b["domain"] for b in batches} != set(names.values())):
        raise ValueError("Domain inventory changed")
    rows = sorted((names[c["serviceDomainId"]], c["name"], str(c["major"]), c["namespace"])
                  for c in contracts)
    for batch in batches:
        group = [r for r in rows if r[0] == batch["domain"]]
        actual = (len(group), len({r[1] for r in group}), len({r[3] for r in group}),
                  sum(ns != f"urn:riv:{d}:{n}Responder:{v}" for d, n, v, ns in group))
        columns = ("rows", "distinct_names", "distinct_namespaces", "other_pattern")
        if actual != tuple(int(batch[k]) for k in columns):
            raise ValueError("Counts changed for " + batch["domain"])
    data = "".join("\t".join(r) + "\n" for r in rows)
    digest = hashlib.sha256(data.encode()).hexdigest()
    print(len(names), len(rows), len({r[3] for r in rows}), digest)
    if digest != "42245065caeeafbdb0634da2294252390cdc7db8f66e108fa10746745ca6e3fd":
        raise ValueError("Contract inventory changed")


if __name__ == "__main__":
    check(fetch("domains"), fetch("contracts"))
