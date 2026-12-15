package com.cloudimage.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * The house switch for dense rows (v1.0.18): the material3 switch drawn
 * at 80% — the stock 52x32dp control reads oversized next to card titles
 * and settings rows, while the scaled ~42x26dp footprint matches the
 * compact toggles standard mobile settings use.
 *
 * Colors, thumb animation, and interaction behavior are exactly the
 * material3 defaults; only the drawn scale changes. Callers keep their
 * own modifiers (padding, test tags) as with a plain [Switch].
 *
 * UI-audit R02: the drawn control is smaller than the 48dp touch
 * minimum, so the tap area and the switch semantics move to this 48dp
 * box while the switch inside paints only — the compact look survives
 * and the guarantee no longer rests on the library's internal
 * minimum-size enforcement.
 */
@Composable
fun CompactSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .toggleable(
                    value = checked,
                    enabled = onCheckedChange != null,
                    role = Role.Switch,
                    onValueChange = { onCheckedChange?.invoke(it) },
                ),
    ) {
        Switch(
            checked = checked,
            // The box owns the tap and the semantics; the switch paints.
            onCheckedChange = null,
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .scale(CompactSwitchScale),
        )
    }
}

private const val CompactSwitchScale = 0.8f
