package com.TJPK.tapsiris.data

import com.TJPK.tapsiris.data.local.UserManager
import com.TJPK.tapsiris.data.local.UserRole.*
import com.TJPK.tapsiris.data.repository.StudyConflict
import com.TJPK.tapsiris.domain.model.*
import com.TJPK.tapsiris.domain.model.StudyAction.*
import com.TJPK.tapsiris.domain.repository.StudyRepository

// Volatile, fictional classroom. All rules here apply only to the offline exercise.
class LocalStudy(private val current: () -> com.TJPK.tapsiris.data.local.UserProfile) : StudyRepository {
    private class Classroom {
        var version = 1L
        val grades = mutableListOf(80, 90, 70, 100, 90)
        val drafts = mutableMapOf<Int, Int>()
        val confirmed = mutableSetOf<Int>()
        val requests = mutableMapOf<Int, Pair<Int, String>>()
        val reports = mutableListOf<String>()
        var hours = 30
        var assignment = ""
        var link = ""
        var questions = previewExam("Байт / Byte?\n4\n+8\n16\n32")
        var started = false
        val answers = mutableMapOf<Int, Int>()
        var score: Int? = null
        val completed = mutableSetOf<String>()
        fun summary() = grades.joinToString(" · ") + " → " +
            (grades.take(4).average() * 0.6 + grades.last() * 0.4)
    }

    private val classes = mutableMapOf<String, Classroom>()

    override suspend fun list(group: String, section: Section): List<StudyItem> {
        val profile = current()
        require(Fixtures.groups(profile).any { it.id == group })
        val teacher = profile.role == TEACHER
        val student = profile.role == STUDENT
        val admin = profile.role == ADMINISTRATOR
        return with(classes.getOrPut(group) { Classroom() }) {
            when (section) {
                Section.JOURNAL -> grades.indices.mapNotNull { i ->
                    val request = requests[i]
                    if (student && i !in confirmed) return@mapNotNull null
                    val result = if (i == 4) "Exam" else "РО ${i+1}"
                    StudyItem("grade$i", version, "Student A · $result",
                        (drafts[i] ?: grades[i]).toString() +
                            (if (!student && request != null) " → ${request.first} · ${request.second}" else ""),
                        if (i in confirmed) "✓" else "✎",
                        when {
                            admin && request != null -> listOf(ACCEPT, REJECT)
                            teacher && i !in confirmed -> listOf(DRAFT, CONFIRM)
                            teacher && request == null -> listOf(CORRECT)
                            else -> emptyList()
                        })
                }
                Section.REPORTS -> buildList {
                    if (!student) add(StudyItem("report", version, "Student A · 60/40",
                        if (confirmed.size == 5) summary() else "… ${confirmed.size}/5", "✎",
                        if (admin && confirmed.size == 5 && reports.isEmpty() && requests.isEmpty())
                            listOf(APPROVE) else emptyList()))
                    reports.forEachIndexed { i, snapshot ->
                        add(StudyItem("v$i", version, "Student A · v${i+1}", snapshot, "✓", emptyList()))
                    }
                }
                Section.PLANS -> listOf(StudyItem("plan", version, "Android · РО 1", "$hours / 32",
                    if (hours == 32) "✓" else "…", if (teacher && hours < 32) listOf(COMPLETE) else emptyList()))
                Section.ASSIGNMENTS -> if (!teacher && assignment.isBlank()) emptyList() else
                    listOf(StudyItem("task", version, "Android · Kotlin", assignment,
                        if (assignment.isEmpty()) "✎" else "✓",
                        if (!teacher) emptyList() else if (assignment.isBlank()) listOf(PUBLISH)
                        else listOf(WITHDRAW), link = link))
                Section.EXAMS -> buildList {
                    add(StudyItem("exam", version, "Android", score?.let { "$it / ${questions.size}" }
                        ?: "… ${answers.size} / ${questions.size}", if (score == null) "…" else "✓",
                        when {
                            teacher && !started -> listOf(IMPORT)
                            student && !started -> listOf(START)
                            student && score == null -> listOf(SUBMIT)
                            else -> emptyList()
                        }))
                    if (student && started && score == null) questions.forEachIndexed { i, q ->
                        add(StudyItem("q$i", version, q.title, answers[i]?.let { q.answers[it] }.orEmpty(),
                            if (i in answers) "✓" else "…", listOf(ANSWER), q.answers))
                    }
                }
            }
        }
    }

    override suspend fun submit(group: String, command: StudyCommand) {
        val (item, action, value, note, id) = command
        val rows = Section.entries.flatMap { list(group, it) }
        with(classes.getValue(group)) {
            if (id in completed) return
            if (item.version != version) throw StudyConflict()
            require(item in rows && action in item.actions)
            val i = item.id.filter { it.isDigit() }.toIntOrNull() ?: 0
            when (action) {
                DRAFT, CONFIRM, CORRECT -> {
                    val v = value.toInt()
                    require(v in 0..100)
                    when (action) {
                        DRAFT -> drafts[i] = v
                        CONFIRM -> { confirmed.add(i); drafts.remove(i); grades[i] = v }
                        else -> { require(note.isNotBlank()); requests[i] = v to note }
                    }
                }
                ACCEPT -> {
                    grades[i] = requests.getValue(i).first
                    requests.remove(i)
                    if (reports.isNotEmpty()) reports.add(summary())
                }
                REJECT -> requests.remove(i)
                APPROVE -> reports.add(summary())
                COMPLETE -> { require(value.toInt() in 1..(32-hours)); hours += value.toInt() }
                PUBLISH -> { require(value.isNotBlank()); assignment = value; link = note }
                WITHDRAW -> { assignment = ""; link = "" }
                IMPORT -> questions = previewExam(value)
                START -> started = true
                ANSWER -> { require(value.toInt() in 0..3); answers[i] = value.toInt() }
                SUBMIT -> score = questions.indices.count { questions[it].correct == answers[it] }
            }
            completed.add(id)
            version++
        }
    }
}
