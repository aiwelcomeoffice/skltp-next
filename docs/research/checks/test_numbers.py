"""Recount fixed, public test-number CSV resources in memory. Emit only aggregates."""

from collections import Counter
from datetime import date
import hashlib
import re
from urllib.request import urlopen

REFERENCE = date(2026, 12, 19)
PERSON = [149, 535, 686, 1026, 1271, 1580, 1886, *range(1933, 1942),
          1943, 1944, 2217, 2425, 2614, 2627, 2629, 2810]
COORDINATION = [*range(2456, 2463), 2630]


def classify(value, offset):
    if not re.fullmatch("[0-9]{12}", value):
        raise ValueError("Unexpected CSV format")
    checksum = sum(sum(divmod(int(n) * (2 - i % 2), 10)) for i, n in enumerate(value[2:]))
    if checksum % 10:
        return "checksum"
    try:
        day = date(int(value[:4]), int(value[4:6]), int(value[6:8]) - offset)
    except ValueError:
        return "date"
    return "future" if day > REFERENCE else "candidate"


def check(header, resources, offset, expected):
    digest = hashlib.sha256()
    seen = set()
    counts = Counter()
    for resource in resources:
        url = f"https://skatteverket.entryscape.net/store/9/resource/{resource}"
        with urlopen(url, timeout=30) as response:
            raw = response.read()
        digest.update(raw)
        lines = raw.decode("utf-8-sig").splitlines()
        if not lines or lines[0] != header:
            raise ValueError("Unexpected CSV header")
        for value in lines[1:]:
            status = classify(value, offset)
            counts["duplicate" if value in seen else status] += 1
            seen.add(value)
    print(header, sum(counts.values()), len(seen), dict(counts), digest.hexdigest())
    if digest.hexdigest() != expected:
        raise ValueError("Source changed, review before use")


if __name__ == "__main__":
    check("Testpersonnummer", PERSON, 0,
          "f4f40c1ad80e9492011dddcecfcf942badde907d3d1871e114e08337251bc785")
    check("Testsamordningsnummer", COORDINATION, 60,
          "05fc66ab1ffaa413d78935dd811f827d064148a8fd2d52bc774e94b6f23cc386")
