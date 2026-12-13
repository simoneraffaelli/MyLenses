package sr.app.mylenses.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import sr.app.mylenses.R

@Preview(showBackground = true)
@Composable
private fun IndacoPreview() {
    MaterialTheme {
        Text(text = stringResource(R.string.app_name))
    }
}
