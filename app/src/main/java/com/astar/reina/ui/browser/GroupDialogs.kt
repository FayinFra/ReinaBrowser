package com.astar.reina.ui.browser

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.astar.reina.ui.theme.LocalReinaColors

/** Fondo y contenido (texto, iconos) de un color de grupo. */
fun groupColor(color: Int): Color = Color(color)
fun groupContentColor(color: Int): Color = Color(GroupColors.contentFor(color))

/** Círculo del color de un grupo con una carpeta, para listas de grupos. */
@Composable
fun GroupDot(color: Int, size: Int = 28) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(groupColor(color)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Folder, null, tint = groupContentColor(color), modifier = Modifier.size((size * 0.55f).dp))
    }
}

/**
 * Diálogo de grupo nuevo o de edición: nombre (validado con [TabGroupRules]) y color, con la
 * paleta pastel y un color personalizado.
 */
@Composable
fun GroupDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialColor: Int,
    groups: List<TabGroup>,
    except: Long?,
    onConfirm: (name: String, color: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    // Al editar, el nombre actual llega seleccionado para reemplazarlo de una vez.
    var field by remember { mutableStateOf(TextFieldValue(initialName, TextRange(0, initialName.length))) }
    var color by remember { mutableIntStateOf(initialColor) }
    var picking by remember { mutableStateOf(false) }
    val name = field.text
    val error = TabGroupRules.validateName(name, groups, except)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Con el teclado abierto puede no caber entero en pantallas bajas.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = field,
                    onValueChange = { field = it },
                    label = { Text("Nombre") },
                    placeholder = { Text("Lectura, Recetas…") },
                    singleLine = true,
                    isError = error == GroupNameError.DUPLICATE || error == GroupNameError.TOO_LONG,
                    supportingText = {
                        when (error) {
                            GroupNameError.DUPLICATE -> Text("Ya hay un grupo con ese nombre")
                            GroupNameError.TOO_LONG -> Text("Máximo ${TabGroupRules.MAX_NAME_LENGTH} caracteres")
                            else -> {}
                        }
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (error == null) onConfirm(name, color) }),
                    modifier = Modifier.focusRequester(focus),
                )
                Text(
                    "Color",
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalReinaColors.current.muted,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                ColorChoices(selected = color, onSelect = { color = it }, onCustom = { picking = true })
            }
        },
        confirmButton = { TextButton(enabled = error == null, onClick = { onConfirm(name, color) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )

    if (picking) {
        ColorPickerDialog(
            initial = color,
            onPick = { color = it; picking = false },
            onDismiss = { picking = false },
        )
    }
}

/** La paleta en filas y, al final, el color personalizado (arcoíris, o el elegido si no es de la paleta). */
@Composable
private fun ColorChoices(selected: Int, onSelect: (Int) -> Unit, onCustom: () -> Unit) {
    val custom = selected !in GroupColors.PALETTE
    val choices: List<Int?> = GroupColors.PALETTE + null // null = personalizado
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.chunked(GroupColors.COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { c ->
                    if (c != null) {
                        Swatch(
                            brush = SolidColor(groupColor(c)),
                            selected = c == selected,
                            checkTint = groupContentColor(c),
                            description = "Color ${GroupColors.toHex(c)}",
                            onClick = { onSelect(c) },
                        )
                    } else {
                        Swatch(
                            brush = if (custom) SolidColor(groupColor(selected)) else RAINBOW,
                            selected = custom,
                            checkTint = groupContentColor(selected),
                            description = "Color personalizado",
                            onClick = onCustom,
                            icon = if (custom) null else Icons.Rounded.Colorize,
                        )
                    }
                }
            }
        }
    }
}

private val RAINBOW = Brush.sweepGradient(
    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red),
)

@Composable
private fun Swatch(
    brush: Brush,
    selected: Boolean,
    checkTint: Color,
    description: String,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = LocalReinaColors.current
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(brush)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.ink else colors.muted.copy(alpha = 0.4f), CircleShape)
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            selected -> Icon(Icons.Rounded.Check, description, tint = checkTint, modifier = Modifier.size(20.dp))
            icon != null -> Icon(icon, description, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Selector libre: cuadrado de saturación (horizontal) y brillo (vertical), barra de tono y campo
 * hexadecimal. Todo dibujado con Canvas, sin librerías.
 */
@Composable
fun ColorPickerDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val start = remember { GroupColors.colorToHsv(initial) }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val color = GroupColors.hsvToColor(hue, saturation, value)
    // El campo se reescribe al mover el selector; al teclear un hex válido, mueve el selector.
    var hexText by remember { mutableStateOf(GroupColors.toHex(initial)) }
    LaunchedEffect(color) {
        if (GroupColors.parseHex(hexText) != color) hexText = GroupColors.toHex(color)
    }
    val colors = LocalReinaColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Color personalizado") },
        text = {
            Column {
                SaturationValueSquare(hue, saturation, value) { s, v -> saturation = s; value = v }
                Spacer(Modifier.height(16.dp))
                HueBar(hue) { hue = it }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(groupColor(color))
                            .border(1.dp, colors.muted.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                    )
                    Spacer(Modifier.size(12.dp))
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { text ->
                            hexText = text
                            GroupColors.parseHex(text)?.let { parsed ->
                                val hsv = GroupColors.colorToHsv(parsed)
                                hue = hsv[0]; saturation = hsv[1]; value = hsv[2]
                            }
                        },
                        label = { Text("Hexadecimal") },
                        singleLine = true,
                        isError = GroupColors.parseHex(hexText) == null,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color) }) { Text("Elegir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun SaturationValueSquare(hue: Float, saturation: Float, value: Float, onChange: (Float, Float) -> Unit) {
    val pure = Color(GroupColors.hsvToColor(hue, 1f, 1f))
    fun update(offset: Offset, width: Int, height: Int) {
        onChange((offset.x / width).coerceIn(0f, 1f), 1f - (offset.y / height).coerceIn(0f, 1f))
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.4f)
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(Unit) { detectTapGestures { update(it, size.width, size.height) } }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { update(it, size.width, size.height) }) { change, _ ->
                    change.consume()
                    update(change.position, size.width, size.height)
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val center = Offset(saturation * size.width, (1f - value) * size.height)
        drawCircle(Color.White, radius = 11.dp.toPx(), center = center, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.4f), radius = 13.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun HueBar(hue: Float, onChange: (Float) -> Unit) {
    val hues = remember { (0..6).map { Color(GroupColors.hsvToColor(it * 60f, 1f, 1f)) } }
    fun update(x: Float, width: Int) = onChange((x / width).coerceIn(0f, 0.9999f) * 360f)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) { detectTapGestures { update(it.x, size.width) } }
            .pointerInput(Unit) {
                detectDragGestures(onDragStart = { update(it.x, size.width) }) { change, _ ->
                    change.consume()
                    update(change.position.x, size.width)
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(hues))
        val x = (hue / 360f) * size.width
        drawCircle(Color.White, radius = 11.dp.toPx(), center = Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
    }
}
