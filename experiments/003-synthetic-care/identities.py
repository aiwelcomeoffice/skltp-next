"""Offline selection of Skatteverket test persons for Experiment 003."""

from contextlib import contextmanager
from datetime import date
import hashlib
import json
from pathlib import Path
import re

SOURCE_SPEC = json.loads(Path(__file__).with_name("source.json").read_text(encoding="utf-8"))
SOURCE = Path.home() / ".cache/skltp-next" / f"testpersonnummer-{SOURCE_SPEC['resource']}.csv"
ALIASES = ("P1", "P2", "P3")


class IdentityError(Exception):
    """Report a fixed reason only, never source rows or bindings."""

    def __init__(self, reason):
        super().__init__("blocked: " + reason)


def birth_date(number):
    if not re.fullmatch(r"[0-9]{12}", number):
        raise IdentityError("source format")
    try:
        return date(int(number[:4]), int(number[4:6]), int(number[6:8]))
    except ValueError:
        raise IdentityError("source date") from None


def verify_source(raw):
    if hashlib.sha256(raw).hexdigest() != SOURCE_SPEC["sha256"]:
        raise IdentityError("source hash")
    header, *rows = raw.decode("utf-8-sig").splitlines()
    if header != "Testpersonnummer" or SOURCE_SPEC["type"] != header:
        raise IdentityError("source type")
    start, end = SOURCE_SPEC["birth_years"]
    reference = date.fromisoformat(SOURCE_SPEC["reference_day"])
    pool = sorted(set(rows))
    if len(pool) != SOURCE_SPEC["unique_count"]:
        raise IdentityError("source count")
    for number in pool:
        born = birth_date(number)
        if not start <= born.year <= end or born > reference:
            raise IdentityError("source cohort")
        # Modulus 10 on the final ten digits, starting with weight two.
        total = sum(sum(divmod(int(n) * (2 - i % 2), 10)) for i, n in enumerate(number[2:]))
        if total % 10:
            raise IdentityError("source checksum")
    return pool


def load_pool():
    try:
        raw = SOURCE.read_bytes()
    except OSError:
        raise IdentityError("source unavailable") from None
    return verify_source(raw)


def select_people(pool):
    if SOURCE_SPEC["selection"] != "first-three-distinct-ascending-v1":
        raise IdentityError("selection rule")
    if len(pool) < len(ALIASES):
        raise IdentityError("insufficient pool")
    return dict(zip(ALIASES, pool[:len(ALIASES)], strict=True))


@contextmanager
def verified_people():
    pool = load_pool()
    people = select_people(pool)
    try:
        if set(people) != set(ALIASES):
            raise IdentityError("missing binding")
        if len(set(people.values())) != len(ALIASES):
            raise IdentityError("duplicate assignment")
        if any(number not in pool for number in people.values()):
            raise IdentityError("unlisted number")
        del pool
        yield people
    finally:
        people.clear()
