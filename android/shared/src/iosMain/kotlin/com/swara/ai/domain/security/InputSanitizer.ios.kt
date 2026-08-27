package com.swara.ai.domain.security

import platform.Foundation.NSString
import platform.Foundation.precomposedStringWithCanonicalMapping

actual fun String.normalizeNfc(): String =
    (this as NSString).precomposedStringWithCanonicalMapping()
