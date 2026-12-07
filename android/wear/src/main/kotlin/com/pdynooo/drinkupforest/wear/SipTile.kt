package com.pdynooo.drinkupforest.wear

import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.pdynooo.drinkupforest.common.Dufa
import com.pdynooo.drinkupforest.common.SyncWorker
import com.pdynooo.drinkupforest.core.cups
import com.pdynooo.drinkupforest.core.fmtL
import com.pdynooo.drinkupforest.core.half
import com.pdynooo.drinkupforest.core.today
import kotlinx.coroutines.Dispatchers

/** 타일: 오늘 양과 「+1컵」. 버튼을 누르면 타일이 다시 불리며(LoadAction) 그때 한 컵을 기록한다 */
class SipTile : TileService() {
    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture(Dispatchers.Default) {
            val repo = Dufa.repo(applicationContext)
            // 누른 버튼 id 에 그린 시각을 넣어, 같은 누름으로 타일이 다시 불려도 한 번만 기록한다
            val clicked = req.currentState.lastClickableId
            val done = getSharedPreferences("dufa-tile", MODE_PRIVATE)
            if (clicked.startsWith(SIP) && clicked != done.getString("last", null)) {
                done.edit().putString("last", clicked).commit()
                repo.drink(repo.state.cup)
                SyncWorker.soon(applicationContext)   // 타일은 바로 돌려주고 맞추기는 뒤에서
            }
            val s = repo.state; val t = today(s, System.currentTimeMillis())
            TileBuilders.Tile.Builder()
                .setResourcesVersion("1")
                .setFreshnessIntervalMillis(15 * 60_000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout("${half(cups(t, s.cup))}컵", "${fmtL(t)} / ${fmtL(s.goal)}")))
                .build()
        }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture { ResourceBuilders.Resources.Builder().setVersion("1").build() }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = LayoutElementBuilders.Text.Builder().setText(s)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
            .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL).build()).build()

    private fun layout(amount: String, sub: String): LayoutElementBuilders.LayoutElement {
        val button = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(96f)).setHeight(dp(48f))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setClickable(ModifiersBuilders.Clickable.Builder().setId("$SIP:${System.currentTimeMillis()}").setOnClick(ActionBuilders.LoadAction.Builder().build()).build())
                .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF6AAEFF.toInt()))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(24f)).build()).build())
                .setSemantics(ModifiersBuilders.Semantics.Builder().setContentDescription("물 한 컵 기록").build())
                .build())
            .addContent(text("+1컵", 18f, 0xFF0E0F11.toInt(), bold = true)).build()
        return LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text("오늘 물", 13f, 0xFFB0B4BA.toInt()))
            .addContent(text(amount, 34f, 0xFFFFFFFF.toInt(), bold = true))
            .addContent(text(sub, 14f, 0xFFB0B4BA.toInt()))
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(10f)).build())
            .addContent(button)
            .build()
    }

    companion object { const val SIP = "sip" }
}
