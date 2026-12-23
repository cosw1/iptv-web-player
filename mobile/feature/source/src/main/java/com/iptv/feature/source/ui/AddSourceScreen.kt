package com.iptv.feature.source.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iptv.core.designsystem.tv.TvTextField
import com.iptv.feature.source.R
import com.iptv.feature.source.domain.SyncStep

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSourceScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    onExplore: (() -> Unit)? = null,
    viewModel: AddSourceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.completedSourceId) {
        if (state.completedSourceId != null) onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Iniciar Sesión") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.source_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Selecciona tu servidor:",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PREDEFINED_SERVERS.forEachIndexed { index, option ->
                    FilterChip(
                        selected = state.selectedServerIndex == index,
                        onClick = { viewModel.onServerSelect(index) },
                        enabled = !state.busy,
                        label = { Text(option.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            TvTextField(
                value = state.username,
                onValueChange = viewModel::onUsernameChange,
                label = stringResource(R.string.source_field_username),
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            Spacer(Modifier.height(12.dp))
            TvTextField(
                value = state.password,
                onValueChange = viewModel::onPasswordChange,
                label = stringResource(R.string.source_field_password),
                enabled = !state.busy,
                visualTransformation = if (state.showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                trailingIcon = {
                    IconButton(onClick = viewModel::onTogglePassword) {
                        Icon(
                            imageVector = if (state.showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = stringResource(R.string.source_cd_toggle_password),
                        )
                    }
                },
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = viewModel::loginXtream,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.source_action_login)) }

            if (state.busy) {
                Spacer(Modifier.height(20.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(
                    text = progressLabel(state.step, state.count),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            state.errorRes?.let { res ->
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(res),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (state.partialDoneSourceId != null) {
                val sections = mutableListOf<String>()
                for (res in state.partialSections) sections += stringResource(res)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.source_sync_partial, sections.joinToString(", ")),
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::confirmDone,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.source_continue)) }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun progressLabel(step: SyncStep?, count: Int): String = when (step) {
    SyncStep.CONNECTING -> stringResource(R.string.source_progress_connecting)
    SyncStep.AUTHENTICATING -> stringResource(R.string.source_progress_authenticating)
    SyncStep.FETCHING -> stringResource(R.string.source_progress_fetching)
    SyncStep.IMPORTING -> stringResource(R.string.source_progress_importing, count)
    null -> stringResource(R.string.source_progress_connecting)
}
