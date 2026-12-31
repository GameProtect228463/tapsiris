package com.TJPK.tapsiris.data

import com.TJPK.tapsiris.data.local.UserProfile
import com.TJPK.tapsiris.domain.model.*

interface LocalSource {
    val study: com.TJPK.tapsiris.domain.repository.StudyRepository
    fun login(login: String, password: String): UserProfile
    fun groups(profile: UserProfile): List<StudentGroup>
    fun schedule(profile: UserProfile, id: String, week: WeekType): List<DaySchedule>
    val bells: List<BellTime>
}
