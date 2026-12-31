import com.TJPK.tapsiris.data.Fixtures
import com.TJPK.tapsiris.data.LocalStudy
import com.TJPK.tapsiris.data.repository.StudyConflict
import com.TJPK.tapsiris.domain.model.*
import com.TJPK.tapsiris.domain.model.StudyAction.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StudyTest {
    private fun profile(name: String) = Fixtures.login(name, Fixtures.shortcuts.getValue(name))
    private var user = profile("teacher.demo")
    private val study = LocalStudy { user }
    private val group = "is21"
    private suspend fun first(section: Section) = study.list(group, section).first()

    @Test fun hoursAndConflict() = runBlocking {
        val cmd = StudyCommand(first(Section.PLANS), COMPLETE, "2", "")
        study.submit(group, cmd)
        study.submit(group, cmd)
        assertEquals("32 / 32", first(Section.PLANS).details)
        assertTrue(runCatching { study.submit(group, cmd.copy(requestId = "another")) }
            .exceptionOrNull() is StudyConflict)
    }

    @Test fun draftAndReport() = runBlocking {
        listOf(80, 90, 70, 100, 90).forEachIndexed { i, value ->
            val row = study.list(group, Section.JOURNAL)[i]
            study.submit(group, StudyCommand(row, CONFIRM, value.toString(), ""))
        }
        user = profile("admin.demo")
        study.submit(group, StudyCommand(first(Section.REPORTS), APPROVE, "", ""))
        user = profile("student.demo")
        assertTrue(first(Section.REPORTS).details.endsWith("87.0"))
        assertTrue(first(Section.JOURNAL).actions.isEmpty())
    }

    @Test fun testImport() {
        val t = "Q\r\na\r\n + b\r\nc\r\nd"
        assertEquals(1, previewExam(t).single().correct)
        for (bad in listOf(t.replace("+", ""), t.replace("a", "+a"), t+"\ne")) {
            assertThrows(IllegalArgumentException::class.java) { previewExam(bad) }
        }
    }

    @Test fun resumeAttempt() = runBlocking {
        user = profile("student.demo")
        study.submit(group, StudyCommand(first(Section.EXAMS), START, "", ""))
        val q = study.list(group, Section.EXAMS).last()
        study.submit(group, StudyCommand(q, ANSWER, "1", ""))
        study.list(group, Section.PLANS)
        assertEquals("8", study.list(group, Section.EXAMS).last().details)
    }
}
