package com.marco.nuvox.util

/**
 * Destino de los logs. :core no conoce Android, así que escribe a través de
 * [PlatformLog]. Android conecta [PlatformLog.sink] a android.util.Log
 * (en AppSettings.init); en PC se usa la salida estándar.
 */
interface LogSink {
    fun d(tag: String, message: String)
    fun w(tag: String, message: String, throwable: Throwable?)
    fun e(tag: String, message: String, throwable: Throwable?)
}

object PlatformLog {
    @Volatile
    var sink: LogSink = StdoutLogSink

    fun d(tag: String, message: String) = sink.d(tag, message)

    fun w(tag: String, message: String, throwable: Throwable? = null) =
        sink.w(tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) =
        sink.e(tag, message, throwable)
}

/** Valor por defecto: imprime en la consola. */
object StdoutLogSink : LogSink {
    override fun d(tag: String, message: String) {
        println("D/$tag: $message")
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        println("W/$tag: $message")
        throwable?.printStackTrace()
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        println("E/$tag: $message")
        throwable?.printStackTrace()
    }
}