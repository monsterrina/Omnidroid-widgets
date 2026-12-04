package com.omnidroid.app.widgets

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.shared.game.GameLauncher
import com.omnidroid.app.tv.shared.TVHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.omnidroid.app.mobile.feature.main.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class WidgetGameActivity : AppCompatActivity() {
    @Inject lateinit var gameLauncher: GameLauncher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val game = withContext(Dispatchers.IO) {
                (applicationContext as OmnidroidApplication).retrogradeDb.gameDao().selectById(intent.getIntExtra("game_id", -1))
            }
            if (game == null || !game.isAvailable) {
                startActivity(Intent(this@WidgetGameActivity, MainActivity::class.java))
                finish()
            } else {
                val launched = gameLauncher.launchGameAsync(
                    activity = this@WidgetGameActivity,
                    game = game,
                    loadSave = true,
                    leanback = TVHelper.isTV(applicationContext),
                    isExternalLaunch = true,
                    onLaunched = { finish() },
                )
                if (!launched) finish()
            }
        }
    }
}
