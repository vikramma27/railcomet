package io.github.vikramma27.railcomet.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.vikramma27.railcomet.MainActivity
import io.github.vikramma27.railcomet.R
import io.github.vikramma27.railcomet.data.Repo
import io.github.vikramma27.railcomet.ui.headline
import io.github.vikramma27.railcomet.ui.says
import kotlinx.coroutines.launch
import railcomet.core.*

/** The next journey on the home screen, always with its source and age. Ticket details never appear here. */
class NextTrain : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) { Repo.ready.await(); val f = facts(); provideContent { val c = { l: Long -> ColorProvider(Color(l)) }
        Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_sky)).cornerRadius(24.dp).padding(16.dp).clickable(actionStartActivity(Intent(context, MainActivity::class.java).putExtra("go", f.go).setAction("widget:" + f.go))), Alignment.Vertical.CenterVertically) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) { Image(ImageProvider(R.drawable.ic_comet), null, GlanceModifier.size(16.dp)); Spacer(GlanceModifier.width(6.dp)); Text(f.top, style = TextStyle(c(0xffd6e2f2), 13.sp, FontWeight.Medium), maxLines = 1) }
            Text(f.title, GlanceModifier.padding(top = 4.dp), TextStyle(c(0xffffffff), 20.sp, FontWeight.Bold), 2); if (f.line != null) Text(f.line, GlanceModifier.padding(top = 2.dp), TextStyle(c(0xffffd27a), 15.sp, FontWeight.Medium), 1)
            if (f.share != null) Spacer(GlanceModifier.height(8.dp)); if (f.share != null) LinearProgressIndicator(f.share, GlanceModifier.fillMaxWidth().height(5.dp), c(0xffffbe3d), c(0x55ffffff)); Text(f.age, GlanceModifier.padding(top = 6.dp), TextStyle(c(0xffd6e2f2), 12.sp), 1) } } }
    private class Facts(val top: String, val title: String, val line: String?, val share: Float?, val age: String, val go: String)
    private fun facts(): Facts { val now = Repo.now(); val m = Repo.mine(now); val x = m?.let { Repo.tt.train(it.train, it.start) }; val (h, p) = headline(now, true, null); if (m == null || x == null) return Facts("Railcomet", h, p, null, t("Tap to open", "திறக்கத் தட்டவும்"), "home"); val s = Repo.statusOf(x, m.start, now)
        // A widget can sit unchanged for a while, so it says when it was drawn as well.
        return Facts("${x.name}, ${x.no}", h, p, if (s.phase == Phase.ON) s.share else null, says(s, now).trimEnd('.') + ". " + t("Shown at ${hm(now)}", "காட்டிய நேரம் ${hm(now)}"), "train:${x.no}") }
    companion object { fun refresh(c: Context) { Repo.scope.launch { runCatching { NextTrain().updateAll(c) } } } }
}
class NextTrainReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NextTrain() }
