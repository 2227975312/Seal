package com.junkfood.seal.ui.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.common.Route

private data class Destination(val route: String, val label: Int, val icon: ImageVector)

private val destinations =
    listOf(
        Destination(Route.HOME, R.string.download, Icons.Filled.Download),
        Destination(Route.DOWNLOADS, R.string.history_tab, Icons.Outlined.History),
        Destination(Route.SETTINGS_PAGE, R.string.settings, Icons.Outlined.Settings),
    )

@Composable
private fun DestinationIcon(destination: Destination, activeCount: Int) {
    BadgedBox(
        badge = {
            if (destination.route == Route.HOME && activeCount > 0) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Text(activeCount.toString())
                }
            }
        }
    ) {
        Icon(destination.icon, contentDescription = null)
    }
}

@Composable
fun MainNavigation(
    currentRoute: String?,
    activeCount: Int,
    hideNavigation: Boolean,
    onSelect: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    val visible = !hideNavigation && destinations.any { it.route == currentRoute }
    val expanded = LocalWindowWidthState.current == WindowWidthSizeClass.Expanded
    Row(Modifier.fillMaxSize()) {
        if (visible && expanded) {
            NavigationRail {
                destinations.forEach { item ->
                    NavigationRailItem(
                        selected = currentRoute == item.route,
                        onClick = { onSelect(item.route) },
                        icon = { DestinationIcon(item, activeCount) },
                        label = { Text(stringResource(item.label)) },
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Box(Modifier.weight(1f)) { content() }
            if (visible && !expanded) {
                NavigationBar {
                    destinations.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = { onSelect(item.route) },
                            icon = { DestinationIcon(item, activeCount) },
                            label = { Text(stringResource(item.label)) },
                        )
                    }
                }
            }
        }
    }
}
