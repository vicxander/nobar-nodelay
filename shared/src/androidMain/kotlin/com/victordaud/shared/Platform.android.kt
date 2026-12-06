package com.victordaud.shared

import android.os.Build

actual fun platform() = "Android version ${Build.VERSION.SDK_INT}"
