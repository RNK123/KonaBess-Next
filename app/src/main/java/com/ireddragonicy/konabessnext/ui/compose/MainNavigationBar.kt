package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ireddragonicy.konabessnext.R

@Composable
fun MainNavigationBar(
    selectedItem: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp
        ) {
            NavigationBarItem(
                icon = { Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.nav_dashboard), modifier = Modifier.size(22.dp)) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_dashboard),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selectedItem == 0) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                selected = selectedItem == 0,
                onClick = { onItemSelected(0) }
            )
            NavigationBarItem(
                icon = { Icon(Icons.Rounded.Science, contentDescription = stringResource(R.string.nav_stability), modifier = Modifier.size(22.dp)) },
                label = {
                    Text(
                        text = stringResource(R.string.nav_stability),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selectedItem == 1) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                selected = selectedItem == 1,
                onClick = { onItemSelected(1) }
            )
            NavigationBarItem(
                icon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = stringResource(R.string.import_export), modifier = Modifier.size(22.dp)) },
                label = {
                    Text(
                        text = stringResource(R.string.import_export),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selectedItem == 2) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                selected = selectedItem == 2,
                onClick = { onItemSelected(2) }
            )
            NavigationBarItem(
                icon = { Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings), modifier = Modifier.size(22.dp)) },
                label = {
                    Text(
                        text = stringResource(R.string.settings),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selectedItem == 3) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                selected = selectedItem == 3,
                onClick = { onItemSelected(3) }
            )
        }
    }
}
