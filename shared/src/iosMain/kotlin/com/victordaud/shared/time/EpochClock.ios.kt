package com.victordaud.shared.time

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

private const val MS_PER_SECOND = 1_000.0

// NSDate gives seconds as a Double.
internal actual fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * MS_PER_SECOND).toLong()
