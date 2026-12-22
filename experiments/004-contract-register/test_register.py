"""Offline regression and mutation tests for the dated reference inventory."""
from collections import Counter
import unittest

from register import digest, load, project, validate_links, validate_rows


class Register(unittest.TestCase):
    def setUp(self):
        self.rows, self.review = load()
        self.by_id = {r["row_id"]: r for r in self.rows}

    def test_baseline(self):
        self.assertEqual(len(self.rows), 504)
        self.assertEqual(len({r["domain"] for r in self.rows}), 82)
        self.assertEqual(sum(bool(r["flags"]) for r in self.rows), 68)
        flags = Counter(f for r in self.rows for f in r["flags"].split("|") if f)
        self.assertEqual(flags, {"other-pattern": 49, "shared-namespace": 6,
                                 "multiple-namespaces": 18, "unresolved-domain": 9,
                                 "missing-name": 1})
        self.assertEqual(len(self.review["outside_tpdb"]), 2)

    def test_distinct_source_ids_for_identical_fields(self):
        for a, b in [(95, 235), (236, 260), (237, 259)]:
            first, second = self.by_id[f"tpdb-{a}"], self.by_id[f"tpdb-{b}"]
            self.assertEqual(first["row_sha256"], second["row_sha256"])
            self.assertEqual(first["flags"], "shared-namespace")
            self.assertNotEqual(first["row_id"], second["row_id"])

    def test_preserve_spelling_and_blank(self):
        matches = {r["row_id"] for r in self.rows if r["name_sha256"] == digest("GetCareContacts")}
        self.assertEqual(matches, {"tpdb-22", "tpdb-49", "tpdb-230"})
        self.assertEqual(self.by_id["tpdb-230"]["batch"], "Q")
        self.assertEqual(self.by_id["tpdb-212"]["name_sha256"], digest(""))

    def test_missing_and_repeated_rows(self):
        for rows in (self.rows[:-1], self.rows[:-1] + self.rows[:1]):
            with self.assertRaisesRegex(ValueError, "missing or duplicate"):
                validate_rows(rows, self.review)

    def test_changed_namespace_with_unchanged_flags(self):
        # Both forms deviate from the comparison pattern. Only the fingerprint changes.
        domain = [{"id": 15, "domainName": "clinicalprocess:healthcond:basic"}]
        regular = dict(id=39, serviceDomainId=15, major=1, name="GetObservations",
                       namespace="urn:riv:clinicalprocess:healthcond:basic:GetObservationsResponder:1")
        other = dict(regular, id=454, namespace=regular["namespace"][:-1] + "2")
        original = project(domain, [other, regular])
        self.assertEqual(original, [self.by_id["tpdb-39"], self.by_id["tpdb-454"]])
        other["namespace"] += "-changed"
        altered = project(domain, [regular, other])[1]
        self.assertEqual(original[1]["flags"], altered["flags"])
        self.by_id["tpdb-454"].update(altered)
        with self.assertRaisesRegex(ValueError, "references changed"):
            validate_rows(self.rows, self.review)

    def test_missing_next_check(self):
        del self.review["checks"]["unresolved-domain"]
        with self.assertRaisesRegex(ValueError, "missing next"):
            validate_rows(self.rows, self.review)

    def test_candidates_are_not_behavior_results(self):
        self.assertEqual({(p["row_id"], p["service"], p["status"]) for p in self.review["profiles"]},
                         {(row, service, "untested") for row in ("tpdb-49", "tpdb-36")
                          for service in ("NPÖ", "1177 journal")})

    def test_unresolved_or_mismatched_profile(self):
        profile = self.review["profiles"][0]
        for row in ("tpdb-230", "tpdb-22", "tpdb-36", "unknown"):
            profile["row_id"] = row
            with self.assertRaises(ValueError):
                validate_links(self.rows, self.review)

    def test_missing_test_reference(self):
        profile = self.review["profiles"][0]
        profile["status"] = "linked"
        for tests in ([], ["missing.py::test_case"],
                      ["experiments/004-contract-register/test_register.py::test_missing"]):
            profile["tests"] = tests
            with self.assertRaises(ValueError):
                validate_links(self.rows, self.review)

    def test_shared_test_needs_evidence_for_exact_rows(self):
        # Structural test only. No behavioral link is saved.
        ref = "experiments/004-contract-register/test_register.py::test_baseline"
        a, b = self.review["profiles"][0], self.review["profiles"][-1]
        a.update(status="linked", tests=[ref])
        validate_links(self.rows, self.review)
        b.update(status="linked", tests=[ref])
        with self.assertRaisesRegex(ValueError, "unsubstantiated merge"):
            validate_links(self.rows, self.review)
        proof = dict(rows=[a["row_id"]], reason="Test of reference validation",
                     basis=self.review["baseline"])
        self.review["equivalence"][ref] = proof
        with self.assertRaisesRegex(ValueError, "unsubstantiated merge"):
            validate_links(self.rows, self.review)
        proof["rows"].append(b["row_id"])
        validate_links(self.rows, self.review)

    def test_external_name_now_in_index(self):
        self.review["outside_tpdb"][0]["interaction"] = "GetDiagnosis"
        with self.assertRaisesRegex(ValueError, "recheck external gap"):
            validate_links(self.rows, self.review)
