package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AiProviderType
import com.example.model.PlaygroundParameters
import com.example.model.SafetyPreset
import java.util.Locale

@Composable
fun RunSettingsPanel(
    params: PlaygroundParameters,
    availableModels: List<String>,
    isFetchingModels: Boolean,
    onSelectProvider: (AiProviderType) -> Unit,
    onUpdateParams: ((PlaygroundParameters) -> PlaygroundParameters) -> Unit,
    onRefreshModels: (AiProviderType) -> Unit,
    onSaveConfig: () -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var providerExpanded by remember { mutableStateOf(false) }
    var modelExpanded by remember { mutableStateOf(false) }
    var safetyExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Run Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row {
                    IconButton(
                        onClick = onSaveConfig,
                        modifier = Modifier.testTag("save_config_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Save configuration"
                        )
                    }
                    if (onClose != null) {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close run settings"
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 10.dp))

            Text("AI Provider Adapter", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Box {
                OutlinedButton(
                    onClick = { providerExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_selector")
                ) {
                    Text(
                        text = params.provider.displayName,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = providerExpanded,
                    onDismissRequest = { providerExpanded = false }
                ) {
                    AiProviderType.entries.forEach { provider ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(provider.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text(provider.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            onClick = {
                                providerExpanded = false
                                onSelectProvider(provider)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Model", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(
                    onClick = { onRefreshModels(params.provider) },
                    enabled = !isFetchingModels,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh provider models",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box {
                OutlinedButton(
                    onClick = { modelExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model_selector")
                ) {
                    Text(
                        text = params.modelId,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = modelExpanded,
                    onDismissRequest = { modelExpanded = false }
                ) {
                    availableModels.forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model, style = MaterialTheme.typography.labelMedium) },
                            onClick = {
                                modelExpanded = false
                                onUpdateParams { it.copy(modelId = model) }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text("System Instructions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = params.systemInstruction,
                onValueChange = { text -> onUpdateParams { it.copy(systemInstruction = text) } },
                placeholder = { Text("Define assistant persona, constraints, or coding standards...") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("system_instruction_input")
            )

            Spacer(modifier = Modifier.height(16.dp))

            SliderParam(
                label = "Temperature",
                valueText = String.format(Locale.US, "%.2f", params.temperature),
                value = params.temperature,
                range = 0f..2f,
                onValueChange = { v -> onUpdateParams { it.copy(temperature = v) } }
            )

            SliderParam(
                label = "Top P",
                valueText = String.format(Locale.US, "%.2f", params.topP),
                value = params.topP,
                range = 0.05f..1f,
                onValueChange = { v -> onUpdateParams { it.copy(topP = v) } }
            )

            SliderParam(
                label = "Top K",
                valueText = params.topK.toString(),
                value = params.topK.toFloat(),
                range = 1f..100f,
                onValueChange = { v -> onUpdateParams { it.copy(topK = v.toInt().coerceIn(1, 100)) } }
            )

            SliderParam(
                label = "Max Output Tokens",
                valueText = params.maxOutputTokens.toString(),
                value = params.maxOutputTokens.toFloat(),
                range = 256f..16384f,
                onValueChange = { v ->
                    val rounded = ((v.toInt() / 128) * 128).coerceIn(256, 16384)
                    onUpdateParams { it.copy(maxOutputTokens = rounded) }
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text("Safety Settings", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Box {
                OutlinedButton(
                    onClick = { safetyExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(params.safetyPreset.label, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                }
                DropdownMenu(expanded = safetyExpanded, onDismissRequest = { safetyExpanded = false }) {
                    SafetyPreset.entries.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label) },
                            onClick = {
                                safetyExpanded = false
                                onUpdateParams { it.copy(safetyPreset = preset) }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            ToggleRow(
                title = "Structured Output / JSON Mode",
                subtitle = "Enforce JSON output format",
                checked = params.jsonMode,
                onCheckedChange = { enabled -> onUpdateParams { it.copy(jsonMode = enabled) } }
            )

            if (params.jsonMode) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = params.structuredSchemaJson,
                    onValueChange = { s -> onUpdateParams { it.copy(structuredSchemaJson = s) } },
                    label = { Text("JSON Schema Hint") },
                    textStyle = MaterialTheme.typography.labelMedium,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            ToggleRow(
                title = "Function Calling Mode",
                subtitle = "Allow structured tool call proposals",
                checked = params.functionCallingEnabled,
                onCheckedChange = { enabled -> onUpdateParams { it.copy(functionCallingEnabled = enabled) } }
            )
        }
    }
}

@Composable
private fun SliderParam(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
