package com.hayday.aifarmer.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** A natural-language skill summary that the user explicitly confirmed. */
data class ConfirmedSkillMemory(
    val id: String,
    val name: String,
    val trigger: String,
    val summary: String,
    val steps: List<String>,
    val confirmedAtMillis: Long
)

/**
 * Durable, private, local-first memory for skills confirmed in conversation.
 * Unconfirmed AI interpretations are never written to this store.
 */
class SkillMemoryStore(context: Context) {
    private val archive = File(context.applicationContext.filesDir, ARCHIVE_NAME)
    private val temporary = File(context.applicationContext.filesDir, "$ARCHIVE_NAME.tmp")

    @Synchronized
    @Throws(IOException::class)
    fun loadAll(): List<ConfirmedSkillMemory> {
        if (!archive.exists()) return emptyList()
        return try {
            val array = JSONArray(archive.readText(Charsets.UTF_8))
            (0 until array.length()).map { decode(array.getJSONObject(it)) }
        } catch (error: Exception) {
            throw IOException("Could not read confirmed skill memory.", error)
        }
    }

    @Synchronized
    @Throws(IOException::class)
    fun saveConfirmed(memory: ConfirmedSkillMemory) {
        require(memory.id.isNotBlank() && memory.name.isNotBlank())
        require(memory.summary.isNotBlank() && memory.confirmedAtMillis > 0L)
        val current = loadAll().associateBy { it.id }.toMutableMap()
        current[memory.id] = memory
        val json = JSONArray()
        current.values.sortedBy { it.confirmedAtMillis }.forEach { json.put(encode(it)) }
        try {
            temporary.writeText(json.toString(), Charsets.UTF_8)
            if (!temporary.renameTo(archive)) {
                throw IOException("Could not atomically save confirmed skill memory.")
            }
        } catch (error: Exception) {
            temporary.delete()
            if (error is IOException) throw error
            throw IOException("Could not save confirmed skill memory.", error)
        }
    }

    @Synchronized
    @Throws(IOException::class)
    fun delete(skillId: String): Boolean {
        require(skillId.isNotBlank())
        val current = loadAll().filterNot { it.id == skillId }
        if (current.size == loadAll().size) return false
        val json = JSONArray()
        current.forEach { json.put(encode(it)) }
        temporary.writeText(json.toString(), Charsets.UTF_8)
        if (!temporary.renameTo(archive)) {
            temporary.delete()
            throw IOException("Could not atomically update confirmed skill memory.")
        }
        return true
    }

    private fun encode(memory: ConfirmedSkillMemory) = JSONObject().apply {
        put("id", memory.id)
        put("name", memory.name)
        put("trigger", memory.trigger)
        put("summary", memory.summary)
        put("steps", JSONArray(memory.steps))
        put("confirmed_at_ms", memory.confirmedAtMillis)
    }

    private fun decode(json: JSONObject): ConfirmedSkillMemory {
        val steps = json.getJSONArray("steps")
        return ConfirmedSkillMemory(
            id = json.getString("id"),
            name = json.getString("name"),
            trigger = json.optString("trigger"),
            summary = json.getString("summary"),
            steps = (0 until steps.length()).map { steps.getString(it) },
            confirmedAtMillis = json.getLong("confirmed_at_ms")
        )
    }

    companion object {
        private const val ARCHIVE_NAME = "confirmed-skill-memory-v1.json"
    }
}
