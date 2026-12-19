package com.brokenpip3.fatto.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.brokenpip3.fatto.ui.theme.CardTint
import com.brokenpip3.fatto.ui.theme.FontSize
import kotlin.math.roundToInt

@Composable
internal fun FontSizeSetting(
    fontSizePercent: Int,
    onFontSizePercentChange: (Int) -> Unit,
) {
    PercentSetting(
        label = "Font size",
        testTagPrefix = "FontSize",
        percent = fontSizePercent,
        onPercentChange = onFontSizePercentChange,
        defaultPercent = FontSize.DEFAULT_PERCENT,
        range = FontSize.MIN_PERCENT..FontSize.MAX_PERCENT,
        step = 10,
    )
}

@Composable
internal fun CardTintSetting(
    cardTintPercent: Int,
    onCardTintPercentChange: (Int) -> Unit,
) {
    PercentSetting(
        label = "Card tint",
        testTagPrefix = "CardTint",
        percent = cardTintPercent,
        onPercentChange = onCardTintPercentChange,
        defaultPercent = CardTint.DEFAULT_PERCENT,
        range = CardTint.MIN_PERCENT..CardTint.MAX_PERCENT,
        step = 1,
    )
}

@Composable
private fun PercentSetting(
    label: String,
    testTagPrefix: String,
    percent: Int,
    onPercentChange: (Int) -> Unit,
    defaultPercent: Int,
    range: IntRange,
    step: Int,
) {
    var selectedPercent by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$label: ${selectedPercent.roundToInt()}%",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onPercentChange(defaultPercent) },
                enabled = percent != defaultPercent,
                modifier = Modifier.testTag("Reset${testTagPrefix}Button").semantics { contentDescription = "Reset ${label.lowercase()}" },
            ) {
                Text("Reset")
            }
        }
        Slider(
            value = selectedPercent,
            onValueChange = { selectedPercent = it },
            onValueChangeFinished = { onPercentChange(selectedPercent.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            modifier =
                Modifier.fillMaxWidth().testTag("${testTagPrefix}Slider").semantics {
                    contentDescription = label
                    stateDescription = "${selectedPercent.roundToInt()}%"
                },
        )
    }
}
