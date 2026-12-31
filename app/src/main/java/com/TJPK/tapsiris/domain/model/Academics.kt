package com.TJPK.tapsiris.domain.model

enum class Section(val path: String) {
    JOURNAL("journals"), REPORTS("reports"), PLANS("lesson-plans"),
    ASSIGNMENTS("assignments"), EXAMS("exams")
}

data class StudyItem(
    val id: String,
    val version: Long,
    val title: String,
    val details: String,
    val status: String,
    val actions: List<StudyAction>,
    val choices: List<String> = emptyList(),
    val link: String = ""
)

enum class StudyAction(val path: String) {
    DRAFT("grades"), CONFIRM("grades"), CORRECT("grade-corrections"),
    ACCEPT("grade-corrections"), REJECT("grade-corrections"), APPROVE("reports"),
    COMPLETE("lessons"), PUBLISH("assignments"), WITHDRAW("assignments"),
    IMPORT("exams"), START("attempts"), ANSWER("attempts"), SUBMIT("attempts")
}

data class StudyCommand(
    val item: StudyItem,
    val action: StudyAction,
    val value: String,
    val note: String,
    val requestId: String = java.util.UUID.randomUUID().toString()
)

data class Question(val title: String, val answers: List<String>, val correct: Int)

fun previewExam(text: String): List<Question> =
    text.trim().replace("\r\n", "\n").split(Regex("\\n[ \\t]*\\n(?:[ \\t]*\\n)*")).mapIndexed { i, block ->
        val lines = block.lines().map { it.trim() }
        val answers = lines.drop(1)
        val cleaned = answers.map { it.removePrefix("+").trim() }
        val marked = answers.indices.filter { answers[it].startsWith("+") }
        require(answers.size == 4 && marked.size == 1 &&
            cleaned.all { it.isNotEmpty() && !it.startsWith("+") }) { (i + 1).toString() }
        Question(lines.first(), cleaned, marked.single())
    }
