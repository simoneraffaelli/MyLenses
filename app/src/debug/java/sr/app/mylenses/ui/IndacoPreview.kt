package sr.app.mylenses.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.settings.SettingsScreen
import sr.app.mylenses.ui.stocks.StocksSheetContent
import sr.app.mylenses.ui.stocks.StocksUiState
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.ui.theme.IndacoTheme
import sr.app.mylenses.utils.preferences.AppTheme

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
