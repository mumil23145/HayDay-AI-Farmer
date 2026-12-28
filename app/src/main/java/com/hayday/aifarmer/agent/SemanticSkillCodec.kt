package com.hayday.aifarmer.agent

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Versioned, deterministic binary encoding for learned semantic skills.
 * Uses only the JDK so the codec is testable on the local JVM.
 */
object SemanticSkillCodec {
    private const val MAGIC = 0x4844534B // HDSK
    private const val VERSION = 1
    private const val MAX_SKILLS = 10_000
    private const val MAX_ITEMS = 100_000

    fun encode(skills: Collection<SemanticSkill>): ByteArray {
        require(skills.size <= MAX_SKILLS) { "Too many skills to encode" }
        val ids = skills.map { it.id }
        require(ids.distinct().size == ids.size) { "Skill IDs must be unique" }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeInt(skills.size)
            skills.forEach { out.writeSkill(it) }
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): List<SemanticSkill> {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readInt() == MAGIC) { "Invalid semantic skill archive" }
            require(input.readInt() == VERSION) { "Unsupported semantic skill archive version" }
            val count = input.readCount(MAX_SKILLS)
            val skills = List(count) { input.readSkill() }
            require(input.available() == 0) { "Unexpected trailing data in semantic skill archive" }
            require(skills.map { it.id }.distinct().size == skills.size) { "Duplicate skill IDs in archive" }
            return skills
        }
    }

    private fun DataOutputStream.writeSkill(skill: SemanticSkill) {
        writeUTF(skill.id); writeUTF(skill.intent); writeUTF(skill.displayName)
        writeUTF(skill.goalPredicate)
        writePreconditions(skill.preconditions)
        writeCount(skill.steps.size)
        skill.steps.forEach { step ->
            writeUTF(step.action.name)
            writeNullableUTF(step.targetRole?.name)
            writePreconditions(step.preconditions)
            writeNullableUTF(step.expectedResultRole?.name)
            writeUTF(step.successDescription)
        }
        writePreconditions(skill.postconditions)
        writeUTF(skill.failureRecovery)
        writeCount(skill.evidence.size)
        skill.evidence.forEach { evidence ->
            writeUTF(evidence.intent)
            writeScene(evidence.before)
            writeScene(evidence.after)
            writeUTF(evidence.actionMeaning.name)
            writeNullableUTF(evidence.targetRole?.name)
            writeNullableUTF(evidence.expectedResultRole?.name)
            writeUTF(evidence.causalEvidence)
            writeFloat(evidence.confidence)
            writeNullableUTF(evidence.observedInputHint)
        }
        writeLong(skill.createdAtMillis)
        writeBoolean(skill.verifiedAtMillis != null)
        skill.verifiedAtMillis?.let { writeLong(it) }
        writeFloat(skill.confidence)
    }

    private fun DataInputStream.readSkill(): SemanticSkill {
        val id = readUTF(); val intent = readUTF(); val name = readUTF()
        val goal = readUTF()
        val preconditions = readPreconditions()
        val steps = List(readCount(MAX_ITEMS)) {
            AbstractSkillStep(
                action = enumValue(readUTF()),
                targetRole = readNullableUTF()?.let { enumValue<SemanticRole>(it) },
                preconditions = readPreconditions(),
                expectedResultRole = readNullableUTF()?.let { enumValue<SemanticRole>(it) },
                successDescription = readUTF()
            )
        }
        val postconditions = readPreconditions()
        val recovery = readUTF()
        val evidence = List(readCount(MAX_ITEMS)) {
            DemonstrationObservation(
                intent = readUTF(),
                before = readScene(),
                after = readScene(),
                actionMeaning = enumValue(readUTF()),
                targetRole = readNullableUTF()?.let { enumValue<SemanticRole>(it) },
                expectedResultRole = readNullableUTF()?.let { enumValue<SemanticRole>(it) },
                causalEvidence = readUTF(),
                confidence = readFloat(),
                observedInputHint = readNullableUTF()
            )
        }
        val created = readLong()
        val verified = if (readBoolean()) readLong() else null
        val confidence = readFloat()
        return SemanticSkill(
            id, intent, name, goal, preconditions, steps, postconditions,
            recovery, evidence, created, verified, confidence
        )
    }

    private fun DataOutputStream.writeScene(scene: SceneObservation) {
        writeUTF(scene.sceneId); writeLong(scene.timestampMillis)
        writeCount(scene.entities.size)
        scene.entities.forEach { entity ->
            writeUTF(entity.id); writeUTF(entity.role.name)
            writeCount(entity.visualAttributes.size)
            entity.visualAttributes.toSortedMap().forEach { (key, value) -> writeUTF(key); writeUTF(value) }
            writeBoolean(entity.observedRegion != null)
            entity.observedRegion?.let {
                writeFloat(it.left); writeFloat(it.top); writeFloat(it.right); writeFloat(it.bottom)
            }
            writeFloat(entity.confidence)
        }
        writeCount(scene.relations.size)
        scene.relations.sorted().forEach { writeUTF(it) }
    }

    private fun DataInputStream.readScene(): SceneObservation {
        val id = readUTF(); val time = readLong()
        val entities = List(readCount(MAX_ITEMS)) {
            val entityId = readUTF()
            val role = enumValue<SemanticRole>(readUTF())
            val attributes = LinkedHashMap<String, String>()
            repeat(readCount(MAX_ITEMS)) { attributes[readUTF()] = readUTF() }
            val region = if (readBoolean()) NormalizedRegion(readFloat(), readFloat(), readFloat(), readFloat()) else null
            SemanticEntity(entityId, role, attributes, region, readFloat())
        }
        val relations = buildSet { repeat(readCount(MAX_ITEMS)) { add(readUTF()) } }
        return SceneObservation(id, time, entities, relations)
    }

    private fun DataOutputStream.writePreconditions(items: List<SemanticPrecondition>) {
        writeCount(items.size)
        items.forEach { writeUTF(it.role.name); writeFloat(it.minimumConfidence) }
    }

    private fun DataInputStream.readPreconditions(): List<SemanticPrecondition> =
        List(readCount(MAX_ITEMS)) { SemanticPrecondition(enumValue(readUTF()), readFloat()) }

    private fun DataOutputStream.writeCount(value: Int) {
        require(value in 0..MAX_ITEMS) { "Collection is too large" }
        writeInt(value)
    }

    private fun DataInputStream.readCount(max: Int): Int {
        val value = readInt()
        require(value in 0..max) { "Invalid collection size in semantic skill archive" }
        return value
    }

    private fun DataOutputStream.writeNullableUTF(value: String?) {
        writeBoolean(value != null)
        if (value != null) writeUTF(value)
    }

    private fun DataInputStream.readNullableUTF(): String? = if (readBoolean()) readUTF() else null

    private inline fun <reified T : Enum<T>> enumValue(value: String): T =
        enumValues<T>().firstOrNull { it.name == value }
            ?: throw IllegalArgumentException("Unknown ${T::class.java.simpleName} value: $value")
}
