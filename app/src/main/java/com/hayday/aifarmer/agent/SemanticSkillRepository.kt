package com.hayday.aifarmer.agent

import java.io.IOException

/** Storage contract used by the teaching lifecycle and its JVM tests. */
interface SemanticSkillRepository {
    @Throws(IOException::class)
    fun loadAll(): List<SemanticSkill>

    @Throws(IOException::class)
    fun findById(skillId: String): SemanticSkill?

    @Throws(IOException::class)
    fun save(skill: SemanticSkill)

    @Throws(IOException::class)
    fun delete(skillId: String): Boolean
}
