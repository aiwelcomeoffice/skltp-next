"""Small, offline research fixture. Each call creates one independent producer."""

from contextlib import contextmanager, closing
from datetime import date
import sqlite3

from identities import IdentityError, birth_date, verified_people

SCHEMA = """
PRAGMA foreign_keys = ON;
CREATE TABLE patient (id TEXT PRIMARY KEY NOT NULL);
CREATE TABLE contact (
    patient TEXT NOT NULL REFERENCES patient(id),
    source TEXT NOT NULL,
    id TEXT NOT NULL,
    day TEXT NOT NULL,
    PRIMARY KEY (source, id),
    UNIQUE (patient, source, id)
);
CREATE TABLE diagnosis (
    patient TEXT NOT NULL REFERENCES patient(id),
    source TEXT NOT NULL,
    id TEXT NOT NULL,
    contact_id TEXT,
    code TEXT NOT NULL,
    PRIMARY KEY (source, id),
    FOREIGN KEY (patient, source, contact_id) REFERENCES contact(patient, source, id)
);
"""

# Deliberate collisions across producers and across source systems.
CONTACTS = {
    "A": [("P1", "S1", "C1", "2026-01-01"), ("P1", "S2", "C1", "2026-01-02"),
          ("P2", "S1", "C2", "2026-01-03")],
    "B": [("P1", "S1", "C1", "2026-01-04")],
}
DIAGNOSES = {
    "A": [("P1", "S1", "D1", "C1", "TEST-A"), ("P1", "S1", "D2", None, "TEST-X")],
    "B": [("P1", "S1", "D1", "C1", "TEST-B")],
}


@contextmanager
def producer(key):
    with verified_people() as people:
        contacts = CONTACTS[key]
        diagnoses = DIAGNOSES[key]
        if any(row[0] not in people for row in contacts + diagnoses):
            raise IdentityError("unbound event")
        for alias, _, _, day in contacts:
            if date.fromisoformat(day) < birth_date(people[alias]):
                raise IdentityError("event before birth")

        with closing(sqlite3.connect(":memory:")) as db:
            db.executescript(SCHEMA)
            with db:
                db.executemany("INSERT INTO patient VALUES (?)", [(alias,) for alias in people])
                db.executemany("INSERT INTO contact VALUES (?,?,?,?)", contacts)
                db.executemany("INSERT INTO diagnosis VALUES (?,?,?,?,?)", diagnoses)
            yield db


def check_lookup(allowed, source, contact_id):
    # The caller supplies a local test decision. There is no identity service here.
    if allowed is not True:
        raise PermissionError
    if contact_id is not None and (not source or not source.strip()):
        raise ValueError("Contact lookup requires a source")


def contacts(db, patient, start, end, *, allowed, source=None, contact_id=None):
    check_lookup(allowed, source, contact_id)
    return db.execute("""
        SELECT source, id, day FROM contact
        WHERE patient = :patient AND day >= :start AND day < :end
          AND (:source IS NULL OR source = :source)
          AND (:contact_id IS NULL OR id = :contact_id)
        ORDER BY day, source, id
    """, {"patient": patient, "start": start, "end": end,
          "source": source, "contact_id": contact_id}).fetchall()


def diagnoses(db, patient, *, allowed, source=None, contact_id=None):
    check_lookup(allowed, source, contact_id)
    return db.execute("""
        SELECT d.id, d.code, c.day FROM diagnosis d
        LEFT JOIN contact c ON (d.patient, d.source, d.contact_id) = (c.patient, c.source, c.id)
        WHERE d.patient = :patient
          AND (:source IS NULL OR d.source = :source)
          AND (:contact_id IS NULL OR d.contact_id = :contact_id)
        ORDER BY d.source, d.id
    """, {"patient": patient, "source": source, "contact_id": contact_id}).fetchall()
