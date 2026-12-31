import com.TJPK.tapsiris.data.Fixtures
import com.TJPK.tapsiris.data.local.UserRole
import com.TJPK.tapsiris.domain.model.WeekType
import org.junit.Assert.*
import org.junit.Test

class FixtureTest {
    @Test fun profiles() {
        val roles = Fixtures.shortcuts.map { Fixtures.login(it.key, it.value).role }
        assertEquals(listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.ADMINISTRATOR), roles)
    }

    @Test fun denied() {
        assertThrows(IllegalArgumentException::class.java) { Fixtures.login("admin.demo", "bad") }
        val student = Fixtures.login("student.demo", "DemoStudent26!")
        assertThrows(IllegalArgumentException::class.java) {
            Fixtures.schedule(student, "is31", WeekType.ODD)
        }
    }
}
