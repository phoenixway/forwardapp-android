package com.romankozak.forwardappmobile.features.sync

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.romankozak.forwardappmobile.R
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PreferenceConflictNoticeViewModel @Inject constructor(conflicts: WorkspacePreferenceConflicts) : ViewModel() {
    val hasPending = conflicts.hasPending()
}

@Composable
internal fun PreferenceConflictNotice(host: SnackbarHostState, onReview: () -> Unit) {
    val model: PreferenceConflictNoticeViewModel = hiltViewModel()
    val pending by model.hasPending.collectAsStateWithLifecycle<Boolean?>(initialValue = null)
    PreferenceConflictNotice(pending, host, onReview)
}

@Composable
internal fun PreferenceConflictNotice(pending: Boolean?, host: SnackbarHostState, onReview: () -> Unit) {
    var notified by rememberSaveable { mutableStateOf(false) }
    val message = stringResource(R.string.sync_preference_pending)
    val review = stringResource(R.string.sync_preference_review)
    LaunchedEffect(pending) {
        if (pending == false) notified = false
        if (pending == true && !notified) {
            notified = true
            if (host.showSnackbar(message, review, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) onReview()
        }
    }
}
