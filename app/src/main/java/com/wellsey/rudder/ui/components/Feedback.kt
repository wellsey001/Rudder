package com.wellsey.rudder.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/*
 * Rudder's own versions of Material's small controls: the same look, plus the springy press
 * every card has and a light tick (Buzz) so taps can be felt.
 */

@Composable
private fun squish(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.86f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 700f), label = "squish"
    )
    return Modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.IconButton(
        onClick = { Buzz.tick(); onClick() }, modifier = modifier.then(squish(source)), enabled = enabled, interactionSource = source, content = content
    )
}

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    androidx.compose.material3.TextButton(
        onClick = { Buzz.tick(); onClick() }, modifier = modifier.then(squish(source)), enabled = enabled, interactionSource = source, content = content
    )
}

@Composable
fun Switch(
    checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
) {
    androidx.compose.material3.Switch(
        checked = checked, onCheckedChange = onCheckedChange?.let { f -> { v: Boolean -> Buzz.toggle(v); f(v) } },
        modifier = modifier, enabled = enabled, colors = colors,
    )
}

@Composable
fun Checkbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true, colors: CheckboxColors = CheckboxDefaults.colors()) {
    androidx.compose.material3.Checkbox(
        checked = checked, onCheckedChange = onCheckedChange?.let { f -> { v: Boolean -> Buzz.toggle(v); f(v) } },
        modifier = modifier, enabled = enabled, colors = colors,
    )
}
