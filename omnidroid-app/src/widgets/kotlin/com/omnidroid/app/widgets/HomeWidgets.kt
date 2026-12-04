package com.omnidroid.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.graphics.drawable.toBitmap
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil.imageLoader
import coil.size.Size
import coil.request.SuccessResult
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.main.MainActivity
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private fun Context.games() = (applicationContext as OmnidroidApplication).retrogradeDb.gameDao()
private fun Context.libraryIntent() = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
private fun Context.libraryClick() = PendingIntent.getActivity(this, 0, libraryIntent(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
private fun Context.systemName(game: Game) = runCatching { getString(GameSystem.findById(game.systemId).shortTitleResId) }.getOrDefault(game.systemId.uppercase())
private fun Context.gameIntent(id: Int) = Intent(this, WidgetGameActivity::class.java).putExtra("game_id", id)
private suspend fun Context.cover(game: Game): Bitmap? = withTimeoutOrNull(12000) {
    try {
        val request = CoverUtils.coverRequest(this@cover, game, size = Size(160, 200)).newBuilder().allowHardware(false).build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return@withTimeoutOrNull null
        val drawable = result.drawable
        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(160f / width, 200f / height, 1f)
        drawable.toBitmap((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, false)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        android.util.Log.w("OmniWidgets", "Cover failed for game ${game.id}", e)
        null
    }
}

private fun RemoteViews.bindCover(bitmap: Bitmap?, width: Int, height: Int) {
    setInt(R.id.widget_cover, "setBackgroundResource", if (bitmap == null) R.drawable.widget_cover_bg else 0)
    if (bitmap == null) {
        setImageViewResource(R.id.widget_cover, R.drawable.widget_placeholder)
        return
    }
    val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
    val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
    val rounded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setScale(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height) })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    val radius = minOf(w, h) * 0.075f
    Canvas(rounded).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, paint)
    setImageViewBitmap(R.id.widget_cover, rounded)
}

open class HomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        HomeWidgetRefresh.enqueue(context)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        HomeWidgetRefresh.enqueue(context)
    }
}
class ContinueWidget : HomeWidgetProvider()
class LibraryWidget : HomeWidgetProvider()

class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HomeWidgetRefresh.enqueue(context)
    }
}

object HomeWidgetRefresh {
    fun recordLaunch(context: Context, gameId: Int) {
        val playedAt = System.currentTimeMillis()
        if (gameId != 0) {
            OmnidroidApplication.scope(context).launch(Dispatchers.IO) {
                try {
                    context.games().markPlayed(gameId, playedAt)
                    notifyMain(context)
                } catch (e: Exception) {
                    android.util.Log.w("OmniWidgets", "Unable to record game launch", e)
                }
            }
        }
    }

    fun notifyMain(context: Context) {
        context.sendBroadcast(Intent(context, WidgetRefreshReceiver::class.java))
    }

    fun enqueue(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (listOf(ContinueWidget::class.java, LibraryWidget::class.java).none {
                manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty()
            }) return
        WorkManager.getInstance(context).enqueueUniqueWork("home-widgets-refresh", ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<HomeWidgetWorker>().build())
    }
}

class HomeWidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val manager = AppWidgetManager.getInstance(ctx)
        val recentIds = manager.getAppWidgetIds(ComponentName(ctx, ContinueWidget::class.java))
        if (recentIds.isNotEmpty()) {
            val game = ctx.games().asyncSelectFirstRecents(20).firstOrNull { it.isAvailable }
            val bitmap = game?.let { ctx.cover(it) }
            for (id in recentIds) {
                val view = RemoteViews(ctx.packageName, R.layout.widget_continue)
                view.setTextViewText(R.id.widget_title, game?.displayName ?: ctx.getString(R.string.widget_no_recent))
                view.setTextViewText(R.id.widget_subtitle, game?.let { ctx.systemName(it) } ?: ctx.getString(R.string.widget_open_library))
                view.setTextViewText(R.id.widget_cta, ctx.getString(if (game == null) R.string.widget_open_library else R.string.widget_resume))
                view.bindCover(bitmap, 152, 188)
                val click = if (game == null) ctx.libraryClick() else PendingIntent.getActivity(ctx, game.id, ctx.gameIntent(game.id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                view.setOnClickPendingIntent(R.id.widget_root, click)
                manager.updateAppWidget(id, view)
            }
        }
        for (id in manager.getAppWidgetIds(ComponentName(ctx, LibraryWidget::class.java))) {
            val view = RemoteViews(ctx.packageName, R.layout.widget_library)
            val service = Intent(ctx, GameGridService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                data = Uri.parse("omniwidget://grid/$id")
            }
            view.setRemoteAdapter(R.id.widget_grid, service)
            view.setEmptyView(R.id.widget_grid, R.id.widget_empty)
            view.setOnClickPendingIntent(R.id.widget_header, ctx.libraryClick())
            view.setOnClickPendingIntent(R.id.widget_empty, ctx.libraryClick())
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val template = PendingIntent.getActivity(ctx, id, Intent(ctx, WidgetGameActivity::class.java).setAction("com.omnidroid.WIDGET_GAME"), flags)
            view.setPendingIntentTemplate(R.id.widget_grid, template)
            manager.updateAppWidget(id, view)
            manager.notifyAppWidgetViewDataChanged(id, R.id.widget_grid)
        }
        Result.success()
    }
}

class GameGridService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = GameGridFactory(applicationContext)
}
private class GameGridFactory(private val ctx: Context) : RemoteViewsService.RemoteViewsFactory {
    private var games = emptyList<Game>()
    override fun onCreate() = Unit
    override fun onDataSetChanged() {
        games = ctx.games().selectAllBlocking().filter { it.isAvailable }.sortedBy { it.displayName.lowercase() }
    }
    override fun onDestroy() { games = emptyList() }
    override fun getCount() = games.size
    override fun getViewAt(position: Int): RemoteViews? {
        val game = games.getOrNull(position) ?: return null
        return RemoteViews(ctx.packageName, R.layout.widget_game_tile).apply {
            setTextViewText(R.id.widget_title, game.displayName)
            val bitmap = runBlocking(Dispatchers.IO) { ctx.cover(game) }
            bindCover(bitmap, 160, 180)
            setOnClickFillInIntent(R.id.widget_root, Intent().putExtra("game_id", game.id))
        }
    }
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = games.getOrNull(position)?.id?.toLong() ?: -1L
    override fun hasStableIds() = true
}
