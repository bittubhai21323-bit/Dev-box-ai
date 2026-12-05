package com.example.devboxai.termux

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.ConcurrentHashMap

object TermuxResultBus {

    data class Result(
        val requestId: Int,
        val stdout: String,
        val stderr: String,
        val exit: Int
    )

    private val _results = MutableSharedFlow<Result>(extraBufferCapacity = 32)
    val results: SharedFlow<Result> = _results.asSharedFlow()

    // runAndWait ke liye pakka delivery: waiter pehle register hota hai,
    // phir command jata hai — SharedFlow collector ke subscribe hone se
    // pehle result aa jaye to wo kho jata tha aur command timeout tak
    // atka rehta tha.
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Result>>()

    fun register(requestId: Int): CompletableDeferred<Result> {
        val deferred = CompletableDeferred<Result>()
        pending[requestId] = deferred
        return deferred
    }

    fun unregister(requestId: Int) {
        pending.remove(requestId)
    }

    fun publish(r: Result) {
        _results.tryEmit(r)
        pending.remove(r.requestId)?.complete(r)
    }
}
