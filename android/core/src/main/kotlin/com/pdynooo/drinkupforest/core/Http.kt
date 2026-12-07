package com.pdynooo.drinkupforest.core

import java.net.HttpURLConnection
import java.net.URL

/** 서버 주소 · 공개용 publishable 키. 누가 무엇을 읽고 쓰는지는 서버의 행 수준 보안(RLS)이 정한다 */
object Supa {
    const val URL = "https://yxnkzkbujfktunlwuqca.supabase.co"
    const val KEY = "sb_publishable_rZN2QjzSA6xxfIFUE_d_Jw_G6iEvlTz" // 공개용 publishable 키(권한은 RLS). gitleaks:allow
    const val REDIRECT = "dufa-auth://callback"
}

data class HttpResult(val status: Int, val body: String)

/** 시험에서 바꿔 끼우려고 인터페이스로 둔다 */
fun interface Http {
    fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult
}

class UrlHttp(private val timeoutMs: Int = 15_000) : Http {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return HttpResult(code, text)
        } finally { c.disconnect() }
    }
}

class HttpError(val status: Int, msg: String) : Exception(msg)
