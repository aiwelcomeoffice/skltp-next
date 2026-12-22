import sqlite3
import unittest

from fixtures import contacts, diagnoses, producer


class SyntheticCare(unittest.TestCase):
    def test_isolation_and_optional_reference(self):
        with producer("A") as a, producer("B") as b:
            self.assertEqual(diagnoses(a, "P1", allowed=True), [
                ("D1", "TEST-A", "2026-01-01"), ("D2", "TEST-X", None)])
            self.assertEqual(diagnoses(b, "P1", allowed=True), [("D1", "TEST-B", "2026-01-04")])
            self.assertEqual(diagnoses(a, "P2", allowed=True), [])

    def test_period_and_empty_result(self):
        with producer("A") as db:
            self.assertEqual(contacts(db, "P1", "2026-01-01", "2026-01-02", allowed=True),
                             [("S1", "C1", "2026-01-01")])
            self.assertEqual(contacts(db, "P3", "2026-01-01", "2026-02-01", allowed=True), [])

    def test_contact_lookup_requires_source(self):
        with producer("A") as db:
            args = (db, "P1", "2026-01-01", "2026-02-01")
            for source in (None, " ", ""):
                with self.assertRaises(ValueError):
                    contacts(*args, allowed=True, contact_id="C1", source=source)
                with self.assertRaises(ValueError):
                    diagnoses(db, "P1", allowed=True, contact_id="C1", source=source)
            self.assertEqual(contacts(*args, allowed=True, contact_id="C1", source="S2"),
                             [("S2", "C1", "2026-01-02")])
            self.assertEqual(diagnoses(db, "P1", allowed=True, contact_id="C1", source="S2"), [])
            self.assertEqual(diagnoses(db, "P1", allowed=True, contact_id="C1", source="S1"),
                             [("D1", "TEST-A", "2026-01-01")])

    def test_denial_precedes_query(self):
        with producer("A") as db:
            statements = []
            db.set_trace_callback(lambda _: statements.append(1))
            for decision in (False, None):
                with self.assertRaises(PermissionError):
                    contacts(db, "P1", "2026-01-01", "2026-02-01", allowed=decision)
                with self.assertRaises(PermissionError):
                    diagnoses(db, "P1", allowed=decision)
            self.assertEqual(statements, [])
            diagnoses(db, "P1", allowed=True)
            self.assertEqual(statements, [1])

    def test_broken_links_and_rollback(self):
        with producer("A") as db:
            for patient, source, ref in [("P2", "S1", "C1"), ("P1", "S3", "C1"),
                                         ("P1", "S1", "missing"), ("unknown", "S1", None)]:
                with self.assertRaises(sqlite3.IntegrityError), db:
                    db.execute("INSERT INTO contact VALUES ('P1', 'S1', 'TEMP', '2026-01-05')")
                    db.execute("INSERT INTO diagnosis VALUES (?, ?, 'D3', ?, 'TEST')",
                               (patient, source, ref))
                self.assertEqual(db.execute("SELECT COUNT(*) FROM contact").fetchone(), (3,))

    def test_rebuild_after_mutation(self):
        with producer("A") as first:
            baseline = list(first.iterdump())
            first.execute("DELETE FROM diagnosis")
            first.commit()
            self.assertEqual(diagnoses(first, "P1", allowed=True), [])
        with producer("A") as second:
            self.assertEqual(list(second.iterdump()), baseline)


if __name__ == "__main__":
    unittest.main()
