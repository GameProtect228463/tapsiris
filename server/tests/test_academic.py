import tempfile
import unittest
from server.academic import Attempt, Conflict, Journal, Method, Plan, import_exam
from server.registry import issue, lookup


class AcademicTests(unittest.TestCase):
    def setUp(self):
        method = Method("proposal-60-40", ("1", "2", "3", "4"), frozenset(range(101)))
        self.j = Journal(method, ("s",), frozenset({"t"}), frozenset({"head"}), 10, 20)

    def test_correction(self):
        j = self.j
        for key, score in zip(("1", "2", "3", "4", "exam"), (80, 90, 70, 100, 90)):
            j.record("t", 1, j.version, ("s", key), score, True)
        j.approve("head", 2, j.version)
        key = "s", "exam"
        self.assertRaises(PermissionError, j.record, "t", 3, j.version, key, 85)
        j.request("t", 11, j.version, key, 85, "typo")
        j.decide("head", 12, j.version, key, True)
        self.assertEqual([r.rows[0][-1] for r in j.reports], [87, 85])
        self.assertEqual(j.notifications, [("head", 2)])
        self.assertEqual(j.history[-1], (11, "t", key, 90, 85, "typo", "head", 12, True))

    def test_incomplete(self):
        j = self.j
        key = "s", "1"
        self.assertRaises(ValueError, j.record, "t", 1, 0, key, 101)
        self.assertRaises(PermissionError, j.record, "admin", 1, 0, key, 99)
        self.assertRaises(PermissionError, j.record, "t", 10, 0, key, 99)
        j.record("t", 1, 0, key, 80)
        self.assertRaises(Conflict, j.record, "t", 2, 0, key, 90)
        self.assertIn("1", next(j.preview())[2])
        self.assertRaises(ValueError, j.approve, "head", 3, 1)

    def test_hours(self):
        p = Plan(32)
        p.complete("a", 30)
        for _ in range(2):
            self.assertEqual(p.complete("b", 2), 32)
        self.assertRaises(ValueError, p.complete, "c", 2)
        self.assertRaises(Conflict, p.complete, "b", 1)

    def test_exam(self):
        text = "Bits?\n4\n + 8\n16\n32"
        exam = import_exam(text+"\r\n\r\n"+text)
        self.assertEqual(exam[0][2], 1)
        for invalid in (text.replace("+", ""), text.replace("16", "+16"), text+"\n64"):
            self.assertRaises(ValueError, import_exam, invalid)
        a = Attempt("s", exam, 10)
        a.save("s", 1, 0, 1)
        self.assertRaises(PermissionError, a.save, "other", 2, 0, 0)
        self.assertEqual(a.submit("s", 3), 1)
        self.assertRaises(PermissionError, a.save, "s", 4, 1, 1)

    def test_registry(self):
        with tempfile.TemporaryDirectory() as d:
            path = d+"/db"
            issue(path, "org", "1", 1, 5, "active", "owner")
            self.assertRaises(PermissionError, lookup, path, "other")
            self.assertRaises(ValueError, issue, path, "other", "1", 1, 5, "active", "owner")
            issue(path, "org", "1", 1, 5, "revoked", "owner")
            self.assertEqual(lookup(path, "org")["status"], "revoked")
