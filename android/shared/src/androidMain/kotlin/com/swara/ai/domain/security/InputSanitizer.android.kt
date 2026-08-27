package com.swara.ai.domain.security

import java.text.Normalizer

actual fun String.normalizeNfc(): String =
    Normalizer.normalize(this, Normalizer.Form.NFC)
