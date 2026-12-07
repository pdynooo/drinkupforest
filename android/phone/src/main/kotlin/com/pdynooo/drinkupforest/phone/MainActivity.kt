package com.pdynooo.drinkupforest.phone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.lifecycle.lifecycleScope
import com.pdynooo.drinkupforest.common.Dufa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repo by lazy { Dufa.repo(this) }
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()   // 상태 표시줄 글자색을 밝은/어두운 화면에 맞춘다
        super.onCreate(savedInstanceState)
        setContent { ForestApp(repo, ::signIn, ::background) }
        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    // 앱을 열 때마다 다른 기기 기록을 받는다
    override fun onResume() { super.onResume(); background { repo.syncNow() } }

    private fun background(f: () -> Unit) { lifecycleScope.launch(Dispatchers.IO) { runCatching(f) } }

    private val pkce get() = getSharedPreferences("dufa-login", Context.MODE_PRIVATE)

    /** 구글 로그인: verifier 를 저장해 두고(브라우저에 있는 동안 앱이 꺼져도 남게) Custom Tab 으로 연다 */
    private fun signIn() {
        val (url, verifier) = repo.signInUrl()
        pkce.edit().putString("verifier", verifier).putLong("at", System.currentTimeMillis()).commit()
        CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
    }

    /** 로그인에서 돌아온 주소. 이 앱이 시작한 로그인(verifier 가 있을 때)만 받고, 한 번 쓰면 지운다 */
    private fun handle(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "dufa-auth" || data.host != "callback") return
        val verifier = pkce.getString("verifier", null) ?: return
        val started = pkce.getLong("at", 0)
        pkce.edit().remove("verifier").remove("at").commit()
        // 10분이 지난 로그인은 받지 않는다(그만둔 로그인에 다른 앱이 주소를 보내는 것을 막는다)
        if (System.currentTimeMillis() - started > 10 * 60_000) return
        setIntent(Intent(this, MainActivity::class.java))
        background { repo.finishSignIn(data.toString(), verifier) }
    }
}
