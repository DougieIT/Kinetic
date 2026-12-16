package com.specknet.pdiotapp.classification

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One consumer per interpreter set. Only completed windows can be superseded. */
internal class InferenceWorker<I, T>(
    scope: CoroutineScope,
    predict: CoroutineScope.(I) -> T,
    publish: (T) -> Unit,
    close: () -> Unit
) {
    private val snapshots = Channel<I>(Channel.CONFLATED)

    init {
        scope.launch {
            for (input in snapshots) {
                val result = withContext(Dispatchers.Default) { predict(input) }
                publish(result)
            }
        }.invokeOnCompletion {
            // A native run may outlive cancellation. Close only after it returns.
            snapshots.cancel()
            close()
        }
    }

    fun submit(snapshot: I) {
        snapshots.trySend(snapshot)
    }
}
