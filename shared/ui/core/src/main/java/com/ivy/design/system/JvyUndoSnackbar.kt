package com.ivy.design.system

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ivy.ui.R

@Composable
fun <T : Any> JvyPaymentUndoSnackbar(
    payment: T?,
    undo: suspend (T) -> Boolean,
    dismiss: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = remember { SnackbarHostState() }
    val undoPayment = rememberUpdatedState(undo)
    val dismissPayment = rememberUpdatedState(dismiss)
    val recorded = stringResource(R.string.jvy_payment_recorded)
    val undoLabel = stringResource(R.string.jvy_payment_undo)
    val unavailable = stringResource(R.string.jvy_payment_undo_unavailable)
    LaunchedEffect(payment) {
        if (payment != null) {
            val result = host.showSnackbar(recorded, undoLabel, withDismissAction = true, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed && !undoPayment.value(payment)) {
                host.showSnackbar(unavailable)
            }
            dismissPayment.value(payment)
        }
    }
    SnackbarHost(host, modifier)
}
