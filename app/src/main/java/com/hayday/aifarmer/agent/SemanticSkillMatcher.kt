package com.hayday.aifarmer.agent

/**
 * Conservative offline matcher for confirmed skills.
 *
 * It deliberately uses normalized exact phrases rather than fuzzy similarity:
 * a false match could trigger the wrong game task. Ambiguous matches are
 * returned as no match so the conversation can ask the user to clarify.
 */
object SemanticSkillMatcher {
    fun findUniqueMatch(skills: Collection<SemanticSkill>, request: String): SemanticSkill? {
        val normalizedRequest = normalize(request)
        if (normalizedRequest.isEmpty()) return null

        val matches = skills.asSequence()
            .filter { it.isVerified }
            .filter { skill ->
                normalize(skill.intent) == normalizedRequest ||
                    normalize(skill.displayName) == normalizedRequest ||
                    skill.evidence.any { normalize(it.intent) == normalizedRequest }
            }
            .distinctBy { it.id }
            .toList()

        return matches.singleOrNull()
    }

    internal fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
}
