package br.com.mundomagia.app

import androidx.room.RoomDatabase
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import androidx.room.withTransaction as roomTransaction

/**
 * Every transaction of the app starts here. Room keeps a transaction on one thread by removing the caller's
 * dispatcher from the context. That is enough in the app, and inside an open transaction, where there is only one.
 *
 * The Compose test tool puts two in the same context. Room removes one, runs the transaction on the other, and a
 * pause in the middle can bring it back on a thread that does not own the connection, waiting for itself forever.
 * In that case the transaction starts from a context without any of them.
 */
internal suspend fun <R> RoomDatabase.withTransaction(block: suspend () -> R): R {
    val rest = coroutineContext.minusKey(ContinuationInterceptor)
    if (rest[ContinuationInterceptor] == null) return roomTransaction(block)
    val work = CoroutineScope(rest.withoutDispatchers().minusKey(Job) + Dispatchers.IO).async { roomTransaction(block) }
    try {
        return work.await()
    } finally {
        // A cancelled caller only leaves after the transaction was undone.
        if (work.isActive) withContext(NonCancellable) { work.cancel(); work.join() }
    }
}

private tailrec fun CoroutineContext.withoutDispatchers(): CoroutineContext =
    if (this[ContinuationInterceptor] == null) this else minusKey(ContinuationInterceptor).withoutDispatchers()
