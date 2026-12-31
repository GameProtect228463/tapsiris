package com.TJPK.tapsiris.domain.repository

import com.TJPK.tapsiris.domain.model.*

interface StudyRepository {
    suspend fun list(group: String, section: Section): List<StudyItem>
    suspend fun submit(group: String, command: StudyCommand)
}
