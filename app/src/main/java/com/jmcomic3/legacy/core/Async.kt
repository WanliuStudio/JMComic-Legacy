package com.jmcomic3.legacy.core

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Tiny background/main-thread dispatcher. The app deliberately avoids a
 * coroutine dependency so the dex stays small on legacy devices.
 */
object Async {
    private val io: ExecutorService = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(task: () -> T, callback: (Result<T>) -> Unit) {
        io.execute {
            val result = try {
                Result.success(task())
            } catch (t: Throwable) {
                Result.failure(t)
            }
            main.post { callback(result) }
        }
    }

    fun background(task: () -> Unit) {
        io.execute(task)
    }

    fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            main.post(block)
        }
    }
}
