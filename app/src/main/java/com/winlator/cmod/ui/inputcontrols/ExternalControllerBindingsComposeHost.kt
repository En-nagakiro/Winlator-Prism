@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.winlator.cmod.ui.inputcontrols

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.theme.WinZTheme

data class ExternalControllerBindingItem(
    val keyCode: Int,
    val title: String,
    val type: Int,
    val binding: String
)

interface ExternalControllerBindingsCallbacks {
    fun onBack()
    fun onRemove(keyCode: Int)
    fun onBindingSelected(keyCode: Int, type: Int, position: Int)
}

class ExternalControllerBindingsState {
    var items by mutableStateOf<List<ExternalControllerBindingItem>>(emptyList())
        private set
    var activeKeyCode by mutableStateOf<Int?>(null)
        private set
    var activation by mutableStateOf(0L)
        private set

    fun update(items: List<ExternalControllerBindingItem>) {
        this.items = items.toList()
    }

    fun activate(keyCode: Int) {
        activeKeyCode = keyCode
        activation++
    }
}

object ExternalControllerBindingsComposeHost {
    @JvmStatic
    fun create(
        context: Context,
        title: String,
        state: ExternalControllerBindingsState,
        bindingLabels: List<List<String>>,
        callbacks: ExternalControllerBindingsCallbacks
    ): ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            WinZTheme {
                ExternalControllerBindingsScreen(title, state, bindingLabels, callbacks)
            }
        }
    }
}

@Composable
private fun ExternalControllerBindingsScreen(
    title: String,
    state: ExternalControllerBindingsState,
    bindingLabels: List<List<String>>,
    callbacks: ExternalControllerBindingsCallbacks
) {
    val listState = rememberLazyListState()
    val types = stringArrayResource(R.array.binding_type_entries)
    var editingKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val editingItem = state.items.firstOrNull { it.keyCode == editingKey }

    LaunchedEffect(state.activation) {
        val index = state.items.indexOfFirst { it.keyCode == state.activeKeyCode }
        if (index >= 0) listState.scrollToItem(index)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = callbacks::onBack) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                stringResource(androidx.appcompat.R.string.abc_action_bar_up_description)
                            )
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        }
    ) { padding ->
        if (state.items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AtelierIconBadge(icon = Icons.Outlined.Gamepad, active = true, size = 44.dp)
                        Text(
                            stringResource(R.string.press_any_button_on_your_controller),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.items, key = { it.keyCode }) { item ->
                    val alpha = remember { Animatable(0f) }
                    var choosingType by remember { mutableStateOf(false) }
                    LaunchedEffect(state.activation) {
                        if (state.activeKeyCode == item.keyCode) {
                            alpha.snapTo(0.28f)
                            alpha.animateTo(0f, tween(240))
                        } else {
                            alpha.snapTo(0f)
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha.value))
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(onClick = { callbacks.onRemove(item.keyCode) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        stringResource(R.string.remove) + ": " + item.title,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.weight(1f)) {
                                    BindingSelectorChip(
                                        label = types.getOrElse(item.type) { types.first() },
                                        accent = false,
                                        onClick = { choosingType = true }
                                    )
                                    DropdownMenu(
                                        expanded = choosingType,
                                        onDismissRequest = { choosingType = false },
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ) {
                                        types.forEachIndexed { index, label ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        label,
                                                        fontWeight = if (index == item.type) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (index == item.type) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    choosingType = false
                                                    if (index != item.type) {
                                                        callbacks.onBindingSelected(item.keyCode, index, 0)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                Box(Modifier.weight(1.25f)) {
                                    BindingSelectorChip(
                                        label = item.binding,
                                        accent = true,
                                        onClick = { editingKey = item.keyCode }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingItem != null) {
        AlertDialog(
            onDismissRequest = { editingKey = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.binding) + ": " + editingItem.title) },
            text = {
                val labels = bindingLabels.getOrElse(editingItem.type) { emptyList() }
                val selectionState = rememberLazyListState(
                    initialFirstVisibleItemIndex = labels.indexOf(editingItem.binding).coerceAtLeast(0)
                )
                LazyColumn(
                    state = selectionState,
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(labels.size) { index ->
                        val active = labels[index] == editingItem.binding
                        TextButton(
                            onClick = {
                                callbacks.onBindingSelected(editingItem.keyCode, editingItem.type, index)
                                editingKey = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                labels[index],
                                Modifier.fillMaxWidth(),
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingKey = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun BindingSelectorChip(
    label: String,
    accent: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(38.dp),
        shape = RoundedCornerShape(11.dp),
        color = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            0.65.dp,
            if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
