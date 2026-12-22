import sqlite3
import unittest
from unittest.mock import patch

import identities
from fixtures import CONTACTS, producer


class VerifiedPeople(unittest.TestCase):
    def test_selection_and_cleanup(self):
        # Independent oracle from the reviewed raw rows, without printing values on failure.
        rows = identities.SOURCE.read_bytes().decode("utf-8-sig").splitlines()[1:]
        self.assertEqual(len(set(rows)), 7402)
        expected = dict(zip(("P1", "P2", "P3"), sorted(set(rows))[:3], strict=True))
        with identities.verified_people() as first, identities.verified_people() as second:
            self.assertTrue(first == second == expected)
        self.assertEqual(len(first), 0)
        self.assertEqual(len(second), 0)

    def test_cleanup_on_failure(self):
        with self.assertRaises(RuntimeError):
            with identities.verified_people() as people, producer("A") as db:
                self.assertTrue(people)
                self.assertFalse(any(number in line for line in db.iterdump()
                                     for number in people.values()))
                raise RuntimeError
        self.assertEqual(len(people), 0)
        with self.assertRaises(sqlite3.ProgrammingError):
            db.execute("SELECT 1")

    def assert_blocked(self, reason):
        with patch("fixtures.sqlite3.connect") as connect:
            with self.assertRaises(identities.IdentityError) as error:
                with producer("A"):
                    self.fail("Producer opened")
            connect.assert_not_called()
            self.assertEqual(str(error.exception), "blocked: " + reason)

    def test_missing_source(self):
        with patch.object(identities.Path, "read_bytes", side_effect=FileNotFoundError):
            self.assert_blocked("source unavailable")

    def test_changed_source(self):
        raw = identities.SOURCE.read_bytes()
        with patch.object(identities.Path, "read_bytes", return_value=raw + b"\n"):
            self.assert_blocked("source hash")

    def test_wrong_type(self):
        with patch.object(identities, "SOURCE_SPEC",
                          dict(identities.SOURCE_SPEC, type="Testsamordningsnummer")):
            self.assert_blocked("source type")

    def test_insufficient_pool(self):
        pool = identities.load_pool()
        for size in (0, 2):
            with patch("identities.load_pool", return_value=pool[:size]):
                self.assert_blocked("insufficient pool")

    def test_missing_binding(self):
        with patch("identities.select_people", return_value={}):
            self.assert_blocked("missing binding")

    def test_duplicate_assignment(self):
        selected = identities.select_people(identities.load_pool())
        selected["P3"] = selected["P1"]
        with patch("identities.select_people", return_value=selected):
            self.assert_blocked("duplicate assignment")
        self.assertEqual(len(selected), 0)

    def test_removed_member(self):
        # Keep the original selection, removing one genuine member from the allowed pool.
        pool = identities.load_pool()
        selected = identities.select_people(pool)
        with patch("identities.load_pool", return_value=pool[1:]), \
                patch("identities.select_people", return_value=selected):
            self.assert_blocked("unlisted number")
        self.assertEqual(len(selected), 0)

    def test_unknown_fixture_alias(self):
        with patch.dict(CONTACTS, A=[("unknown", "S1", "C1", "2026-01-01")]):
            self.assert_blocked("unbound event")

    def test_event_before_birth(self):
        with patch.dict(CONTACTS, A=[("P1", "S1", "C1", "1989-12-31")]):
            self.assert_blocked("event before birth")
