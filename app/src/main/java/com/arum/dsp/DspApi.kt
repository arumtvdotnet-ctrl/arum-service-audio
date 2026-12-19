package com.arum.dsp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ChannelState(
    val vol: Int = 88,
    val mute: Boolean = false,
    val hpf: Int = 30,
    val lpf: Int = 120,
    val slope: Int = 24,
    val muteAll: Boolean = false,
    val peq: List<Double> = listOf(0.0, 0.0, 0.0, 0.0, 0.0)
)

object DspApi {
    private const val BASE_URL = "http://192.168.4.1"

    suspend fun getState(ch: Int): Result<ChannelState> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = httpGet("$BASE_URL/api/state?ch=$ch")
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("peq")
            val peqList = (0 until 5).map { i -> arr?.optDouble(i, 0.0) ?: 0.0 }
            ChannelState(
                vol = obj.optInt("vol", 80),
                mute = obj.optInt("mute", 0) == 1,
                hpf = obj.optInt("hpf", 30),
                lpf = obj.optInt("lpf", 120),
                slope = obj.optInt("slope", 24),
                muteAll = obj.optInt("muteAll", 0) == 1,
                peq = peqList
            )
        }
    }

    suspend fun setParam(ch: Int, query: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            httpGet("$BASE_URL/api/set?ch=$ch&$query")
        }
    }

    suspend fun setPeqBand(ch: Int, band: Int, gainDb: Double): Result<Unit> =
        setParam(ch, "b=$band&g=${URLEncoder.encode(String.format("%.1f", gainDb), "UTF-8")}")

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 1500
            readTimeout = 2000
        }
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
