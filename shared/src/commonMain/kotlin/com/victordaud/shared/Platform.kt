package com.victordaud.shared

expect fun platform(): String

fun greetings(): String = "Running from ${platform()}"
