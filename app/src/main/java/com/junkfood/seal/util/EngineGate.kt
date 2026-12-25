package com.junkfood.seal.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** Downloads share the engine. An update replaces it and needs exclusive access. */
internal class EngineGate {
    private val readers = MutableStateFlow(0)

    fun tryEnter(): Boolean {
        while (true) {
            val count = readers.value
            if (count < 0) return false
            if (readers.compareAndSet(count, count + 1)) return true
        }
    }

    fun leave() = readers.update { it - 1 }

    suspend fun awaitAvailable() {
        readers.first { it >= 0 }
    }

    suspend fun <T> runAfterInitialization(
        awaitInitialization: suspend () -> Unit,
        block: suspend () -> T,
    ): Result<T> =
        try {
            awaitInitialization()
            Result.success(read(block))
        } catch (e: CancellationException) {
            throw e
        } catch (th: Throwable) {
            Result.failure(th)
        }

    suspend fun <T> read(block: suspend () -> T): T {
        while (!tryEnter()) awaitAvailable()
        return try {
            block()
        } finally {
            leave()
        }
    }

    suspend fun <T> update(block: suspend () -> T): T {
        while (!readers.compareAndSet(0, -1)) readers.first { it == 0 }
        return try {
            block()
        } finally {
            readers.value = 0
        }
    }
}

internal val engineGate = EngineGate()
