package com.iptv.core.designsystem.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iptv.core.designsystem.R

/**
 * Buscador para TV: como [TvTextField], la fila enfocable no abre el teclado
 * al navegar con el mando — OK abre un diálogo con el campo real (donde el
 * IME al enfocar sí es el comportamiento esperado). A diferencia de
 * [TvTextField], los cambios se aplican en vivo mientras se teclea (la lista
 * filtra al momento), ATRÁS confirma el texto actual y Cancelar restaura el
 * valor previo.
 *
 * Sólo se compone en el factor TV (los llamadores conservan su campo táctil
 * con [LocalIsTv]); no dibuja nada fuera de él.
 */
@Composable
fun TvSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
) {
    if (!LocalIsTv.current) return

    var editing by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusAffordance(shape = CircleShape, focusedScale = 1.03f)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
            .clickable { editing = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value.ifEmpty { hint },
            color = if (value.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotEmpty()) {
            IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier
                    .size(32.dp)
                    .tvFocusAffordance(shape = CircleShape, focusedScale = 1.15f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.ds_clear),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    if (editing) {
        // El texto se aplica en vivo (filtra al teclear); ATRÁS confirma el
        // resultado que ya se ve detrás, mientras que Cancelar restaura el
        // valor previo.
        val original = remember { value }
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(hint) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    trailingIcon = {
                        if (value.isNotEmpty()) {
                            IconButton(
                                onClick = { onValueChange("") },
                                modifier = Modifier.tvFocusAffordance(shape = CircleShape),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.ds_clear),
                                )
                            }
                        }
                    },
                    keyboardOptions = keyboardOptions,
                    keyboardActions = KeyboardActions(
                        onSearch = { editing = false },
                        onDone = { editing = false },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { editing = false },
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.ds_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onValueChange(original); editing = false },
                    modifier = Modifier.tvFocusAffordance(),
                ) {
                    Text(stringResource(R.string.ds_cancel))
                }
            },
        )
    }
}
