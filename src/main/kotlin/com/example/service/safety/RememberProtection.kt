package com.example.service.safety

data class SavedProtectionTarget(val id: String = "")

object RememberProtectionEngine {
    fun decodeTargets(raw: String): List<SavedProtectionTarget> = emptyList()
    fun getSavedTargets(context: Any?): List<SavedProtectionTarget> = emptyList()
}
