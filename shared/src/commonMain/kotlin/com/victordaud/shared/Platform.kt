package com.victordaud.shared

import kotlinx.coroutines.flow.flow

expect fun platform(): String

fun greetings(): String = "Running from ${platform()}"