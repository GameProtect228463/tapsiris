"""Domain rules for one group, module and period. Storage must serialize changes per module."""
import re
from dataclasses import dataclass, field
from fractions import Fraction


class Conflict(Exception):
    pass


def check(value):
    if not value:
        raise ValueError()


@dataclass(frozen=True)
class Method:
    version: str
    outcomes: tuple[str, ...]
    permitted: frozenset[int]

    def calculate(self, values):
        check(self.version and self.outcomes and len(set(self.outcomes)) == len(self.outcomes))
        check("exam" not in self.outcomes)
        missing = tuple(k for k in (*self.outcomes, "exam") if k not in values)
        if missing:
            return missing, None
        check(all(type(v) is int and v in self.permitted for v in values.values()))
        mean = Fraction(sum(values[k] for k in self.outcomes), len(self.outcomes))
        return (), (3*mean + 2*values["exam"])/5


@dataclass(frozen=True)
class Snapshot:
    version: int
    method: str
    author: str
    at: int
    rows: tuple


@dataclass
class Journal:
    method: Method
    students: tuple[str, ...]
    teachers: frozenset[str]
    approvers: frozenset[str]
    closes: int
    corrections_until: int
    version: int = 0
    grades: dict = field(default_factory=dict)
    pending: dict = field(default_factory=dict)
    history: list = field(default_factory=list)
    reports: list = field(default_factory=list)
    notifications: list = field(default_factory=list)

    def guard(self, actor, allowed, version):
        if actor not in allowed:
            raise PermissionError()
        if self.version != version:
            raise Conflict()

    def validate(self, key, score):
        student, result = key
        check(student in self.students and result in (*self.method.outcomes, "exam"))
        check(type(score) is int and score in self.method.permitted)

    def record(self, actor, at, version, key, score, confirmed=False):
        self.guard(actor, self.teachers, version)
        self.validate(key, score)
        old, locked = self.grades.get(key, (None, False))
        if at >= self.closes or locked or self.reports:
            raise PermissionError()
        self.grades[key] = score, confirmed
        self.history.append((at, actor, key, old, score, "confirm" if confirmed else "draft"))
        self.version += 1

    def preview(self, grades=None):
        source = self.grades if grades is None else grades
        for student in self.students:
            values = {k: v for (s, k), (v, locked) in source.items() if s == student and locked}
            missing, total = self.method.calculate(values)
            yield student, tuple(sorted(values.items())), missing, total

    def snapshot(self, actor, at, grades):
        rows = tuple(self.preview(grades))
        check(rows and all(not row[2] for row in rows))
        return Snapshot(len(self.reports)+1, self.method.version, actor, at, rows)

    def approve(self, actor, at, version):
        self.guard(actor, self.approvers, version)
        check(not self.reports and not self.pending)
        self.reports.append(self.snapshot(actor, at, self.grades))
        self.version += 1

    def request(self, actor, at, version, key, score, reason):
        self.guard(actor, self.teachers, version)
        self.validate(key, score)
        old, locked = self.grades.get(key, (None, False))
        check(locked and score != old and reason.strip() and key not in self.pending)
        check(at < self.corrections_until)
        self.pending[key] = at, actor, key, old, score, reason
        self.version += 1

    def decide(self, actor, at, version, key, accept):
        self.guard(actor, self.approvers, version)
        request = self.pending[key]
        check(request[1] != actor and request[0] <= at < self.corrections_until)
        check(self.grades[key] == (request[3], True) and type(accept) is bool)
        if accept:
            updated = {**self.grades, key: (request[4], True)}
            if self.reports:
                revision = self.snapshot(actor, at, updated)
                self.reports.append(revision)
                self.notifications.append((self.reports[0].author, revision.version))
            self.grades = updated
        self.history.append((*request, actor, at, accept))
        del self.pending[key]
        self.version += 1


@dataclass
class Plan:
    limit: int
    hours: dict = field(default_factory=dict)

    def complete(self, lesson_id, hours):
        check(lesson_id and type(hours) is int and hours > 0)
        if lesson_id in self.hours and self.hours[lesson_id] != hours:
            raise Conflict()
        updated = {**self.hours, lesson_id: hours}
        total = sum(updated.values())
        check(total <= self.limit)
        self.hours = updated
        return total


def import_exam(text):
    questions, errors = [], []
    for n, block in enumerate(re.split(r"\n[ \t]*\n(?:[ \t]*\n)*", text.strip().replace("\r\n", "\n")), 1):
        lines = [line.strip() for line in block.splitlines()]
        answers = [s.removeprefix("+").strip() for s in lines[1:]]
        marked = [i for i, s in enumerate(lines[1:]) if s.startswith("+")]
        if len(answers) != 4 or not all(answers) or len(marked) != 1 or any(a.startswith("+") for a in answers):
            errors.append(n)
        else:
            questions.append((lines[0], tuple(answers), marked[0]))
    if errors:
        raise ValueError(errors)
    return tuple(questions)


@dataclass
class Attempt:
    owner: str
    questions: tuple
    until: int
    answers: dict = field(default_factory=dict)
    result: int | None = None

    def guard(self, user, at):
        if user != self.owner or at >= self.until or self.result is not None:
            raise PermissionError()

    def save(self, user, at, question, answer):
        self.guard(user, at)
        check(0 <= question < len(self.questions) and 0 <= answer < 4)
        self.answers[question] = answer

    def submit(self, user, at):
        self.guard(user, at)
        self.result = sum(self.answers.get(i) == q[2] for i, q in enumerate(self.questions))
        return self.result
