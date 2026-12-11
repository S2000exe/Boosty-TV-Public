package ru.slartus.boostbuddy.utils

import ru.slartus.boostbuddy.data.log.logger

suspend fun <T> fetchOrError(block: suspend () -> T): Result<T> {
    return runCatching {
        val data = block()

        Result.success(data)
    }.getOrElse {
        logger.e("Request failed: ${it::class.simpleName}")
        Result.failure(it.toServerException())
    }
}