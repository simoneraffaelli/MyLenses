package sr.app.mylenses.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import org.joda.time.DateTime
import sr.app.mylenses.ui.addnewlenses.EditorLabels
import sr.app.mylenses.ui.addnewlenses.LensDraft
import sr.app.mylenses.ui.addnewlenses.LensEditorSheet
import sr.app.mylenses.ui.addnewlenses.LensEditorUiState
import sr.app.mylenses.ui.charts.ChartsScreen
import sr.app.mylenses.ui.charts.ChartsUiState
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.home.HomeLabels
import sr.app.mylenses.ui.home.HomeScreen
import sr.app.mylenses.ui.home.HomeUiState
import sr.app.mylenses.ui.navigation.IndacoTabs
import sr.app.mylenses.ui.navigation.Tab
import sr.app.mylenses.ui.settings.SettingsScreen
import sr.app.mylenses.ui.stocks.StocksSheetContent
import sr.app.mylenses.ui.stocks.StocksUiState
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.ui.theme.IndacoTheme
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair
import sr.app.mylenses.utils.lang.Curiosity
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.MotionPreferences

@Preview(name = "Light", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 640, fontScale = 2f, locale = "it-rIT")
@Composable
private fun ShopPreview() {
    IndacoScreen {
        ShopScreen(title = "Negozio", message = "Prossimamente", onBack = {})
    }
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 640, fontScale = 2f, locale = "it-rIT")
@Composable
private fun SettingsPreview() {
    IndacoScreen {
        SettingsScreen(
            motion = MotionPreferences(), hasTilt = true, systemMotion = true,
            onAnimations = {}, onTilt = {},
            autoRotate = true,
            onRotate = {},
            theme = AppTheme.SYSTEM,
            time = "09:30",
            saving = false,
            readFailed = false,
            notificationsEnabled = false,
            onTheme = {},
            onTime = {},
            onNotifications = {},
            onBack = {}
        )
    }
}

@Preview(name = "Light", widthDp = 390, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 480, fontScale = 2f, locale = "it-rIT")
@Composable
private fun StocksPreview() {
    IndacoTheme {
        StocksSheetContent(
            state = StocksUiState(stocks = 8),
            onEdit = {},
            onStep = {},
            onSave = {},
            onReset = {},
            onClose = {}
        )
    }
}

@Preview(name = "Light", widthDp = 390, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 580, fontScale = 2f, locale = "it-rIT")
@Composable
private fun LensEditorPreview() {
    val now = DateTime(2026, 12, 13, 12, 0)
    IndacoTheme {
        LensEditorSheet(
            state = LensEditorUiState(
                left = LensDraft(Duration.monthly, now.minusDays(3), null),
                right = LensDraft(Duration.annual, now.minusDays(1), null)
            ),
            editing = true,
            initialEye = Type.Left,
            today = now.toLocalDate(),
            labels = EditorLabels(
                "Sinistra", "Destra", "Data di apertura",
                listOf("Settimanali", "Bisettimanali", "Mensili", "Bimestrali", "Quadrimestrali", "Semestrali", "Annuali")
            ),
            onDay = { _, _ -> },
            onDuration = { _, _ -> },
            onSave = {},
            onRemove = {},
            onCancelRemoval = {},
            onConfirmRemoval = {},
            onClose = {}
        )
    }
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 640, fontScale = 2f, locale = "it-rIT")
@Composable
private fun StatisticsPreview() {
    val durations = mapOf(Duration.monthly to 12, Duration.biWeekly to 6, Duration.weekly to 2)
    val labels = mapOf(
        Duration.monthly to "Mensili", Duration.biWeekly to "Bisettimanali", Duration.weekly to "Settimanali"
    )
    IndacoScreen {
        ChartsScreen(
            state = ChartsUiState(total = 20, withinDeadline = 17, byDuration = durations),
            title = "Statistiche",
            emptyMessage = "Nessuna lente nel periodo",
            durationName = labels::getValue,
            onBack = {}
        )
    }
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 640, fontScale = 2f, locale = "it-rCH")
@Composable
private fun HomePreview() {
    val now = DateTime(2026, 12, 13, 9, 0)
    val pair = LensPair(
        Lens(Type.Left, Duration.monthly, now.minusDays(3)),
        Lens(Type.Right, Duration.biWeekly, now.minusDays(6)),
        true, 1L
    )
    IndacoTabs(Tab.Home, {}, {}, stats = "Statistiche", shop = "Negozio") {
        HomeScreen(
            state = HomeUiState(pair, 8),
            today = now.toLocalDate(),
            labels = HomeLabels("Sinistra", "Destra", "Lo sapevi?"),
            facts = listOf(Curiosity("cur-6", "Leonardo da Vinci studiò la funzione visiva e descrisse una lente nel 1508.")),
            autoRotate = false,
            onSettings = {}, onStocks = {}, onAdd = {}, onEdit = { _, _ -> }
        )
    }
}
