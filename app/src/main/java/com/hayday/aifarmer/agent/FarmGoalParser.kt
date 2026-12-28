package com.hayday.aifarmer.agent

/**
 * Small deterministic intent mapper for the field operations currently supported
 * by FarmDecisionEngine. This is not an LLM and deliberately rejects ambiguous
 * or unsupported requests instead of guessing.
 */
class FarmGoalParser {
    data class Result(
        val goal: FarmGoal?,
        val crop: String?,
        val requiresClarification: Boolean,
        val message: String
    )

    fun parse(command: String): Result {
        val normalized = normalizeArabic(command.trim().lowercase())
        if (normalized.isBlank()) {
            return Result(null, null, true, "Please describe what to do with the fields.")
        }

        if (containsSellingIntent(normalized)) {
            return Result(
                null,
                null,
                true,
                "Selling and shop operations are not supported yet. No part of this command was accepted."
            )
        }

        val containsOperation = containsAny(
            normalized,
            listOf("harvest", "collect", "احصد", "حصاد", "اجمع", "plant", "sow", "ازرع", "زراعة", "بذر")
        )
        val containsNegation = containsAny(
            normalized,
            listOf("don't", "dont", "do not", "not", "لا ", "لا", "عدم", "ليس", "مو ")
        )
        if (containsOperation && containsNegation) {
            return Result(
                null,
                null,
                true,
                "The command contains a negation or restriction. Please rephrase it positively and specify the intended field operation."
            )
        }

        val harvest = containsAny(normalized, listOf("harvest", "collect", "احصد", "حصاد", "اجمع"))
        val plant = containsAny(normalized, listOf("plant", "sow", "ازرع", "زراعة", "بذر"))
        val wheat = containsAny(normalized, listOf("wheat", "قمح"))

        if (!harvest && !plant) {
            return Result(null, null, true, "I could not identify a supported field operation.")
        }
        if (plant && !wheat) {
            return Result(null, null, true, "Please specify the crop. Wheat is currently supported.")
        }

        val goal = when {
            harvest && plant -> FarmGoal.HARVEST_THEN_PLANT
            harvest -> FarmGoal.HARVEST_RIPE_WHEAT
            else -> FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT
        }
        return Result(
            goal = goal,
            crop = if (plant) "wheat" else null,
            requiresClarification = false,
            message = when (goal) {
                FarmGoal.HARVEST_RIPE_WHEAT -> "Harvest ripe wheat fields only."
                FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT -> "Plant wheat in empty fields only."
                FarmGoal.HARVEST_THEN_PLANT -> "Harvest ripe wheat, then plant wheat in empty fields."
            }
        )
    }

    private fun containsSellingIntent(text: String): Boolean {
        if (containsAny(text, listOf("sell", "sale", "shop", "store", "بيع", "المتجر", "السوق"))) return true
        val words = text.split(" ").map { it.trim('،', ',', '.', ':', '!', '؟', '?', '(', ')') }.filter { it.isNotBlank() }
        return words.any { it == "بع" || it == "وبع" }
    }

    private fun normalizeArabic(value: String): String =
        value.replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ى', 'ي')

    private fun containsAny(text: String, terms: List<String>): Boolean =
        terms.any { text.contains(it) }
}
