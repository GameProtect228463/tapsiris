package com.TJPK.tapsiris.data.repository

import android.content.Context
import com.TJPK.tapsiris.data.local.OneCSettingsManager
import com.TJPK.tapsiris.data.local.UserProfile
import com.TJPK.tapsiris.data.local.UserRole
import com.TJPK.tapsiris.data.local.db.ScheduleDatabaseHelper
import com.TJPK.tapsiris.data.localSource
import com.TJPK.tapsiris.data.local.UserManager
import com.TJPK.tapsiris.data.remote.Session
import com.TJPK.tapsiris.data.remote.OneCApiClient
import com.TJPK.tapsiris.domain.model.BellTime
import com.TJPK.tapsiris.domain.model.DaySchedule
import com.TJPK.tapsiris.domain.model.StudentGroup
import com.TJPK.tapsiris.domain.model.WeekType
import com.TJPK.tapsiris.domain.repository.ScheduleRepository

class ScheduleRepositoryImpl(
    private val settingsManager: OneCSettingsManager,
    context: Context
) : ScheduleRepository {
    private fun getClient() = OneCApiClient(settingsManager.getConfig())

    override suspend fun authenticate(login: String, password: String): Result<UserProfile> =
        localSource?.let { runCatching { it.login(login, password) } }
            ?: Session.login(login, password)

    override suspend fun getGroups() =
        localSource?.let { runCatching { it.groups(checkNotNull(UserManager.current)) } }
            ?: getClient().getGroups()

    override suspend fun getGroupsFromDb() = getGroups()

    override suspend fun getSchedule(groupId: String, weekType: WeekType) =
        localSource?.let { runCatching { it.schedule(checkNotNull(UserManager.current), groupId, weekType) } }
            ?: getClient().getSchedule(groupId, weekType)

    override suspend fun getBells() = localSource?.let { Result.success(it.bells) } ?: getClient().getBells()

    override suspend fun pingServer(): Result<String> {
        return getClient().ping()
    }

    override suspend fun createGroup(group: StudentGroup): Result<String> {
        return getClient().saveGroup(group)
    }

    override suspend fun deleteGroup(groupId: String): Result<String> {
        return getClient().deleteGroup(groupId)
    }

    override suspend fun saveLesson(
        groupId: String,
        weekType: WeekType,
        dayIndex: Int,
        lesson: com.TJPK.tapsiris.domain.model.Lesson
    ): Result<String> {
        return getClient().saveLesson(groupId, weekType, dayIndex, lesson)
    }

    override suspend fun deleteLesson(
        groupId: String,
        weekType: WeekType,
        dayIndex: Int,
        lessonId: String
    ): Result<String> {
        return getClient().deleteLesson(groupId, weekType, dayIndex, lessonId)
    }

    override suspend fun changeRoom(
        groupId: String,
        weekType: WeekType,
        dayIndex: Int,
        lessonId: String,
        newRoom: String
    ): Result<String> {
        return getClient().changeRoom(groupId, weekType, dayIndex, lessonId, newRoom)
    }

    override suspend fun setReplacement(
        groupId: String,
        weekType: WeekType,
        dayIndex: Int,
        lessonId: String,
        replacementInfo: String,
        newTeacher: String?,
        newSubject: String?
    ): Result<String> {
        return getClient().setReplacement(groupId, weekType, dayIndex, lessonId, replacementInfo, newTeacher, newSubject)
    }

    override suspend fun notifyDelay(
        groupId: String,
        weekType: WeekType,
        dayIndex: Int,
        lessonId: String,
        delayMinutes: Int,
        delayNotice: String
    ): Result<String> {
        return getClient().notifyDelay(groupId, weekType, dayIndex, lessonId, delayMinutes, delayNotice)
    }
}
