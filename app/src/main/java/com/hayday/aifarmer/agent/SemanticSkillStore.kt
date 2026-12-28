package com.hayday.aifarmer.agent

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Private app-storage implementation of [SemanticSkillRepository] for reusable skills.
 * Writes use a temporary file and rename so an interrupted save does not
 * replace the last valid archive with a partial one.
 */
class SemanticSkillStore(context: Context) : SemanticSkillRepository {
    private val archive = File(context.applicationContext.filesDir, ARCHIVE_NAME)
    private val temporary = File(context.applicationContext.filesDir, "$ARCHIVE_NAME.tmp")

    @Synchronized
    @Throws(IOException::class)
    override fun loadAll(): List<SemanticSkill> {
        if (!archive.exists()) return emptyList()
        return try {
            SemanticSkillCodec.decode(archive.readBytes())
        } catch (error: Exception) {
            throw IOException("Could not read the saved semantic skill archive", error)
        }
    }

    @Synchronized
    @Throws(IOException::class)
    override fun findById(skillId: String): SemanticSkill? {
        require(skillId.isNotBlank())
        return loadAll().firstOrNull { it.id == skillId }
    }

    @Synchronized
    @Throws(IOException::class)
    override fun save(skill: SemanticSkill) {
        val current = loadAll().associateBy { it.id }.toMutableMap()
        current[skill.id] = skill
        writeAtomically(current.values.toList())
    }

    @Synchronized
    @Throws(IOException::class)
    override fun delete(skillId: String): Boolean {
        require(skillId.isNotBlank())
        val current = loadAll().associateBy { it.id }.toMutableMap()
        if (current.remove(skillId) == null) return false
        writeAtomically(current.values.toList())
        return true
    }

    private fun writeAtomically(skills: List<SemanticSkill>) {
        try {
            temporary.writeBytes(SemanticSkillCodec.encode(skills))
            // On Android/Linux rename replaces the destination atomically. Do not
            // delete the previous archive first: a failed rename must preserve it.
            if (!temporary.renameTo(archive)) {
                throw IOException("Could not atomically finalize the skill archive")
            }
        } catch (error: Exception) {
            temporary.delete()
            if (error is IOException) throw error
            throw IOException("Could not save semantic skills", error)
        }
    }

    companion object {
        private const val ARCHIVE_NAME = "semantic-skills-v1.bin"
    }
}
