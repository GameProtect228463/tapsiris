package com.TJPK.tapsiris.data

import com.TJPK.tapsiris.BuildConfig
import com.TJPK.tapsiris.data.local.*
import com.TJPK.tapsiris.data.mock.MockScheduleData
import com.TJPK.tapsiris.domain.model.WeekType

val localSource: LocalSource? = if (BuildConfig.TAPSIRIS_URL.isEmpty()) Fixtures else null

object Fixtures : LocalSource {
    private val accounts = mapOf(
        "student.demo" to ("DemoStudent26!" to UserRole.STUDENT),
        "teacher.demo" to ("DemoTeacher26!" to UserRole.TEACHER),
        "admin.demo" to ("DemoAdmin26!" to UserRole.ADMINISTRATOR)
    )
    override val study = LocalStudy { checkNotNull(UserManager.current) }
    val shortcuts = accounts.mapValues { it.value.first }
    override fun login(login: String, password: String): UserProfile {
        val (expected, role) = accounts.getValue(login)
        require(password == expected)
        val group = MockScheduleData.groups.first()
        return UserProfile(login, login, role, group.name, group.id)
    }
    override fun groups(profile: UserProfile) = MockScheduleData.groups.take(
        when (profile.role) {
            UserRole.ADMINISTRATOR -> 6
            UserRole.TEACHER -> 2
            else -> 1
        }
    )
    override fun schedule(profile: UserProfile, id: String, week: WeekType) =
        MockScheduleData.getWeekSchedule(week).also { require(groups(profile).any { g -> g.id == id }) }
    override val bells = MockScheduleData.bells
}


@androidx.compose.runtime.Composable
fun QuickLogin(enabled: Boolean, onLogin: (String, String) -> Unit) {
    if (localSource != null) Fixtures.shortcuts.forEach { (id, secret) ->
        androidx.compose.material3.TextButton({ onLogin(id, secret) }, enabled = enabled) {
            androidx.compose.material3.Text(id)
        }
    }
}

@androidx.compose.runtime.Composable
fun localBanner(): String = androidx.compose.ui.res.stringResource(com.TJPK.tapsiris.R.string.demo_mode_banner)
