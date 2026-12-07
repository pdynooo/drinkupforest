package com.pdynooo.drinkupforest.phone

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.core.cups
import com.pdynooo.drinkupforest.core.fmtL
import com.pdynooo.drinkupforest.core.frameName
import com.pdynooo.drinkupforest.core.half
import com.pdynooo.drinkupforest.core.today
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 홈 화면 위젯: 숲 그림 · 오늘 양 · 한 컵 버튼. 숲을 누르면 앱이 열린다 */
class ForestWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Dufa.repo(context)
        provideContent {
            val s = repo.state; val now = System.currentTimeMillis(); val t = today(s, now)
            val bmp = Dufa.frame(context, frameName(s, now))
            Box(GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(Color.White).clickable(actionStartActivity<MainActivity>())) {
                if (bmp != null) Image(ImageProvider(bmp), "숲", GlanceModifier.fillMaxSize(), contentScale = androidx.glance.layout.ContentScale.Crop)
                Column(GlanceModifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.Bottom) {
                    Text("${half(cups(t, s.cup))}컵 · ${fmtL(t)} / ${fmtL(s.goal)}",
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ColorProvider(Color(0xFF17181A))),
                        modifier = GlanceModifier.background(Color(0xE6FFFFFF)).cornerRadius(10.dp).padding(horizontal = 8.dp, vertical = 4.dp))
                    Spacer(GlanceModifier.height(6.dp))
                    Box(GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(Color(0xFF2F7CF6)).padding(vertical = 8.dp)
                        .clickable(actionRunCallback<SipAction>()), contentAlignment = Alignment.Center) {
                        Text("+1컵", style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ColorProvider(Color.White)))
                    }
                }
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            if (GlanceAppWidgetManager(context).getGlanceIds(ForestWidget::class.java).isNotEmpty()) ForestWidget().updateAll(context)
        }
    }
}

class SipAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = Dufa.repo(context)
        // 위젯은 drink 뒤 App 의 onChange 가 다시 그린다
        repo.drink(repo.state.cup)
        withContext(Dispatchers.IO) { runCatching { repo.syncNow() } }
    }
}

class ForestWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = ForestWidget() }
