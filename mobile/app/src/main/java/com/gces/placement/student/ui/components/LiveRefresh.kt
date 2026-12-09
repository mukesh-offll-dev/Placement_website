package com.gces.placement.student.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import com.gces.placement.student.core.Topics
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter

/**
 * Reloads a screen's data the moment the server says one of [topics] changed (live stream or push),
 * so what the student sees is always current without pulling to refresh. Bursts of signals (a bulk
 * update) are merged into one reload.
 */
@OptIn(FlowPreview::class)
@Composable
fun LiveRefresh(vararg topics: String, reload: suspend () -> Unit) {
    val latest by rememberUpdatedState(reload)
    val wanted = topics.toSet()
    LaunchedEffect(Unit) {
        AppEvents.events
            .filter { it is AppEvent.DataChanged && (it.topic == Topics.ALL || it.topic in wanted) }
            .debounce(250)
            .collect { runCatching { latest() } }
    }
}
