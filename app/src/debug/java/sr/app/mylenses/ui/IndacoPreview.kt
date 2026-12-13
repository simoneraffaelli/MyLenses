package sr.app.mylenses.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import sr.app.mylenses.ui.comingsoon.ShopScreen
import sr.app.mylenses.ui.theme.IndacoScreen

@Preview(name = "Light", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, locale = "it-rIT", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large text", widthDp = 320, heightDp = 640, fontScale = 2f, locale = "it-rIT")
@Composable
private fun ShopPreview() {
    IndacoScreen {
        ShopScreen(title = "Negozio", message = "Prossimamente", onBack = {})
    }
}
