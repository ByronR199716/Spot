package com.marco.nuvox.player

// Estaba dentro de PlaybackQueue.kt (:app). Se mueve a :core porque lo usan
// QueueStore y QueuePersistenceManager. Mismo package: los imports no cambian.
enum class RepeatMode {
    OFF, REPEAT_QUEUE, REPEAT_ONE
}
