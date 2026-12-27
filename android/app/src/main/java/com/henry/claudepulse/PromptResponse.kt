package com.henry.claudepulse

import kotlinx.serialization.Serializable

@Serializable
data class PromptResponse(val queued: Boolean = false, val id: String? = null)
