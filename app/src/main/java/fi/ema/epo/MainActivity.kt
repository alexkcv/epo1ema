package fi.ema.epo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import fi.ema.epo.schedule.EmaEngine
import fi.ema.epo.ui.EmaApp

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PROMPT_ID = "prompt_id"
    }

    /** Prompt opened from a notification (null = normal start). */
    private val openPromptId = mutableStateOf<Long?>(null)

    /** Bumped on every resume so screens re-read the database. */
    private val refresh = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent {
            EmaApp(
                openPromptId = openPromptId.value,
                onPromptHandled = { openPromptId.value = null },
                refreshKey = refresh.intValue,
                requestRefresh = { refresh.intValue++ },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        EmaEngine.sync(this)
        refresh.intValue++
    }

    private fun readIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_PROMPT_ID, 0L) ?: 0L
        if (id > 0) openPromptId.value = id
    }
}
