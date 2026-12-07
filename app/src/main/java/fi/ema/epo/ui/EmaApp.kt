package fi.ema.epo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.ema.epo.data.Settings

sealed interface Screen {
    data object Home : Screen
    data class Answer(val promptId: Long) : Screen
    data object Chart : Screen
    data object Settings : Screen
    data object Info : Screen
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF2A5DB0),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFDCE6F7),
    surface = Color(0xFFFCFCFF),
    background = Color(0xFFFCFCFF),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8DB2F0),
    onPrimary = Color(0xFF0B1F44),
    secondaryContainer = Color(0xFF243A5E),
)

@Composable
fun EmaApp(
    openPromptId: Long?,
    onPromptHandled: () -> Unit,
    refreshKey: Int,
    requestRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var onboarded by remember { mutableStateOf(settings.onboardingDone) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(openPromptId) {
        if (openPromptId != null && onboarded) {
            screen = Screen.Answer(openPromptId)
            onPromptHandled()
        }
    }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                if (!onboarded) {
                    OnboardingScreen(onDone = { onboarded = true; requestRefresh() })
                    return@Column
                }
                if (screen != Screen.Home) BackHandler { screen = Screen.Home }
                val go: (Screen) -> Unit = { screen = it; requestRefresh() }
                when (val s = screen) {
                    Screen.Home -> HomeScreen(refreshKey, message, go) { message = null }
                    is Screen.Answer -> AnswerScreen(s.promptId, onDone = { msg ->
                        message = msg.ifBlank { null }; go(Screen.Home)
                    })
                    Screen.Chart -> ChartScreen(refreshKey, onBack = { go(Screen.Home) })
                    Screen.Settings -> SettingsScreen(refreshKey, onBack = { go(Screen.Home) }, requestRefresh)
                    Screen.Info -> InfoScreen(onBack = { go(Screen.Home) })
                }
            }
        }
    }
}

// ---------- small shared building blocks ----------

@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) TextButton(onClick = onBack) { Text("‹ Takaisin") }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

@Composable
fun InfoCard(
    title: String? = null,
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        colors = if (highlight) CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ) else CardDefaults.cardColors()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
