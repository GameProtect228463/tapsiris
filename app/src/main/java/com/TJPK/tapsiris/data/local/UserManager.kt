package com.TJPK.tapsiris.data.local

import android.content.Context


/**
 * Тип (роль) учетной записи в системе колледжа (1С).
 */
enum class UserRole(val code: String) {
    STUDENT("student"),           // Студент
    PARENT("parent"),             // Родитель
    TEACHER("teacher"),           // Преподаватель
    HEAD("head"),
    SYSTEM("system"),
    ADMINISTRATOR("admin")        // Администратор
}

/**
 * =========================================================================================
 * СЛОЙ DATA / LOCAL: Профиль пользователя и менеджер сессии.
 * Сохраняет статус авторизации, профиль и роль (Студент, Родитель, Преподаватель, Администратор).
 * =========================================================================================
 */
data class UserProfile(
    val fullName: String,
    val login: String,
    val role: UserRole = UserRole.STUDENT,
    val groupName: String = "",
    /** UUID группы из справочника 1С (нужен для запроса расписания по groupId) */
    val groupId: String = "",
    val department: String = "",
    /** UUID / код привязанного ученика из 1С (для роли PARENT) */
    val linkedStudentId: String = "",
    /** ФИО привязанного ученика (для роли PARENT) */
    val linkedStudentName: String = ""
)

class UserManager(private val context: Context) {
    companion object {
        @Volatile var current: UserProfile? = null
            private set
    }

    fun isLoggedIn() = current != null
    fun getUserProfile() = current ?: UserProfile("", "")
    fun saveUser(profile: UserProfile) { current = profile }

    fun logout() {
        current = null
        context.getSharedPreferences("user_auth_prefs", 0).edit().clear().apply()
        context.getSharedPreferences("one_c_config_prefs", 0).edit().clear().apply()
        context.deleteDatabase("tapsiris_schedule.db")
        com.TJPK.tapsiris.notifications.NotificationHistoryManager.clear(context)
        context.getSystemService(android.app.NotificationManager::class.java)?.cancelAll()
    }
}
