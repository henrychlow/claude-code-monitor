package com.henry.claudeoffice

import kotlinx.serialization.Serializable

@Serializable
data class PromptResponse(val queued: Boolean = false, val id: String? = null)
