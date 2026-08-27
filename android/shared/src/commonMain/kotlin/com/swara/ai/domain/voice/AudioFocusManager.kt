package com.swara.ai.domain.voice

interface AudioFocusManager {
    fun requestFocus(): Boolean
    fun abandonFocus()
}
