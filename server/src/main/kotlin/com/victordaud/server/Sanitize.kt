package com.victordaud.server

import com.victordaud.shared.protocol.EventBody

private const val MAX_CHAT = 280
private const val MAX_EMOJI = 16

/** Never trust the client: cap lengths before relaying to everyone in the room. */
internal fun EventBody.sanitized(): EventBody = when (this) {
    is EventBody.Chat -> copy(text = text.take(MAX_CHAT))
    is EventBody.Reaction -> copy(emoji = emoji.take(MAX_EMOJI))
}
