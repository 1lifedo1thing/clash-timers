package com.kuswa.clashtimer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuswa.clashtimer.R
import com.kuswa.clashtimer.core.Countdown
import com.kuswa.clashtimer.core.CountdownStyle
import com.kuswa.clashtimer.core.FallbackIcon
import com.kuswa.clashtimer.core.RowButton
import com.kuswa.clashtimer.core.RowKind
import com.kuswa.clashtimer.core.WidgetRow
import com.kuswa.clashtimer.ui.theme.Lilita
import com.kuswa.clashtimer.ui.theme.Wood
import com.kuswa.clashtimer.widget.WidgetIcons

/*
 * The app's building blocks (1.2 redesign, `app_mockup.html`): wood cards, gold and slot buttons, chips,
 * segmented choices, switches, steppers and the widget's timer row, all in the widget's colours.
 */

/** Drop shadow under Lilita text on wood, like the game. */
val TextOnWood = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 0f)
private val RowShadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1.5f), 2f)

fun lilita(size: Float, color: Color = Wood.Text, shadow: Shadow? = TextOnWood) =
    TextStyle(fontFamily = Lilita, fontSize = size.sp, color = color, shadow = shadow)

/** The dark radial background behind every screen. */
fun Modifier.woodBackground(): Modifier = drawBehind {
    drawRect(Wood.BgLo)
    drawRect(
        Brush.radialGradient(
            0f to Wood.BgTop, 0.4f to Wood.BgHi, 1f to Wood.BgLo,
            center = Offset(size.width / 2, 0f),
            radius = size.height * 0.75f,
        ),
    )
}

private val CardShape = RoundedCornerShape(18.dp)
private val CardBrush = Brush.verticalGradient(0f to Wood.Hi, 0.3f to Wood.Mid, 1f to Wood.Lo)
private val GoldBrush = Brush.verticalGradient(listOf(Wood.GoldHi, Wood.GoldLo))

/** A wooden panel; [title] in gold Lilita with [trailing] at its end. */
@Composable
fun WoodCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // Soft shadow under the card.
                drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(0f, 4.dp.toPx()), size, CornerRadius(18.dp.toPx()))
            }
            .clip(CardShape)
            .background(CardBrush)
            .border(2.dp, Wood.Edge, CardShape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null || trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title.orEmpty(), style = lilita(15f, Wood.Gold, Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 1.5f), 0f)), modifier = Modifier.weight(1f))
                trailing?.invoke(this)
            }
        }
        content()
    }
}

/** Body text on a card. */
@Composable
fun CardText(text: String, modifier: Modifier = Modifier, color: Color = Wood.Sub) {
    Text(text, modifier = modifier, fontSize = 12.5.sp, lineHeight = 18.sp, color = color)
}

/** Small hint text. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, color: Color = Wood.Dim, align: TextAlign? = null) {
    Text(text, modifier = modifier, fontSize = 11.5.sp, lineHeight = 16.sp, color = color, textAlign = align)
}

/** The big gold button (Sync, Save key). */
@Composable
fun GoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Int? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .drawBehind { drawRoundRect(Color(0xFF6B4308), Offset(0f, 3.dp.toPx()), size, CornerRadius(14.dp.toPx())) }
            .clip(shape)
            .background(GoldBrush)
            .border(1.5.dp, Wood.GoldEdge, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = Wood.GoldInk, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = lilita(18f, Wood.GoldInk, null))
    }
}

enum class Tone { NORMAL, GOLD, RED, GREEN }

/** A dark "slot" button (secondary actions). */
@Composable
fun SlotButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Tone = Tone.NORMAL,
) {
    val shape = RoundedCornerShape(10.dp)
    val (fg, edge, bg) = when (tone) {
        Tone.GOLD -> Triple(Wood.Gold, Color(0xFFC98A1A), Brush.verticalGradient(listOf(Color(0xFF3B2A12), Color(0xFF2A1E10))))
        Tone.RED -> Triple(Color(0xFFFFB4A8), Wood.ButtonEdge, SolidColor(Wood.Button))
        Tone.GREEN -> Triple(Wood.Ok, Wood.ButtonEdge, SolidColor(Wood.Button))
        Tone.NORMAL -> Triple(Wood.Text, Wood.ButtonEdge, SolidColor(Wood.Button))
    }
    Box(
        modifier
            .heightIn(min = 36.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, edge, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Buttons side by side, wrapping onto the next line when they don't fit. */
@Composable
fun ButtonRow(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

enum class ChipTone { PLAIN, ON, GOLD, IDLE, ERROR }

@Composable
fun WoodChip(text: String, tone: ChipTone = ChipTone.PLAIN, modifier: Modifier = Modifier, check: Boolean = false) {
    val (fg, bg, edge) = when (tone) {
        ChipTone.ON -> Triple(Color(0xFF123B0C), Wood.Ok, Wood.GreenEdge)
        ChipTone.GOLD -> Triple(Wood.GoldInk, Wood.GoldHi, Wood.GoldEdge)
        ChipTone.IDLE -> Triple(Wood.Idle, Color.Black.copy(alpha = 0.3f), Color.White.copy(alpha = 0.12f))
        ChipTone.ERROR -> Triple(Wood.Error, Color.Black.copy(alpha = 0.3f), Wood.Error.copy(alpha = 0.4f))
        ChipTone.PLAIN -> Triple(Wood.Sub, Color.Black.copy(alpha = 0.3f), Color.White.copy(alpha = 0.12f))
    }
    Row(
        modifier
            .height(24.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, edge, CircleShape)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (check) Icon(painterResource(R.drawable.ic_check), contentDescription = "ready", tint = Color.Unspecified, modifier = Modifier.size(12.dp))
    }
}

/** One-of-N choice in a dark well; the selected part is gold. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Wood.Well)
            .border(1.5.dp, Wood.WellEdge, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((value, label) in options) {
            val on = value == selected
            val inner = RoundedCornerShape(8.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .clip(inner)
                    .then(if (on) Modifier.background(GoldBrush) else Modifier)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (on) Wood.GoldInk else Wood.Dim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** On/off switch: green wood when on. */
@Composable
fun WoodSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Box(
        modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(shape)
            .background(if (checked) Brush.verticalGradient(listOf(Wood.GreenHi, Wood.Green)) else SolidColor(Wood.Well))
            .border(1.5.dp, if (checked) Wood.GreenEdge else Wood.WellEdge, shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .size(18.dp)
                .offset(x = if (checked) 18.dp else 0.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else Wood.Knob),
        )
    }
}

/**
 * One setting: label (and hint) on the left, [trailing] on the right. [divider] draws the groove
 * between settings inside a card.
 */
@Composable
fun SettingLine(
    label: String,
    hint: String? = null,
    divider: Boolean = true,
    /** An `assets/icons` name drawn before the label, e.g. `builder_potion`. */
    icon: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Column {
        if (divider) Groove()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                gameIcon(listOf(icon), 28.dp)?.let { Image(it, contentDescription = null, modifier = Modifier.size(28.dp)) }
            }
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 13.sp, color = Wood.Text, lineHeight = 18.sp)
                hint?.let { Text(it, fontSize = 11.sp, color = Wood.Dim, lineHeight = 15.sp) }
            }
            trailing?.invoke(this)
        }
    }
}

/** A switch setting. */
@Composable
fun SwitchLine(label: String, checked: Boolean, hint: String? = null, divider: Boolean = true, onChange: (Boolean) -> Unit) {
    SettingLine(label, hint, divider) { WoodSwitch(checked, onChange) }
}

/** The carved line between settings. */
@Composable
fun Groove() {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.25f)))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
    }
}

/** `[-] value [+]`; a null action greys its button out. */
@Composable
fun WoodStepper(value: String, onMinus: (() -> Unit)?, onPlus: (() -> Unit)?, minValueWidth: Dp = 48.dp) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.clip(shape).border(1.5.dp, Wood.WellEdge, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperKey("-", "Less", onMinus)
        Box(
            Modifier.widthIn(min = minValueWidth).height(34.dp).background(Wood.Well).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(value, style = lilita(14f, Wood.Gold, null), maxLines = 1)
        }
        StepperKey("+", "More", onPlus)
    }
}

@Composable
private fun StepperKey(text: String, description: String, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .size(34.dp)
            .background(Wood.Button)
            .clickable(enabled = onClick != null, role = Role.Button, onClickLabel = description) { onClick?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        // ASCII "-" / "+": the phone's font mangles some symbols.
        Text(text, color = if (onClick != null) Wood.Sub else Wood.Dim.copy(alpha = 0.4f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** `label ........ value` in the diagnostics. */
@Composable
fun KeyValue(key: String, value: String, valueColor: Color = Wood.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(key, fontSize = 12.5.sp, color = Wood.Sub, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.5.sp, color = valueColor, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}

/** Monospace text in a dark well (sync log, crash report), selectable and scrolling sideways. */
@Composable
fun MonoBox(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    SelectionContainer(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Wood.Well)
            .border(1.5.dp, Wood.WellEdge, shape)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, color = Color(0xFFD9CCB6), softWrap = false)
    }
}

/** A text field in a dark well. */
@Composable
fun WoodTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, fontSize = 13.sp, color = Wood.Dim) },
        singleLine = true,
        visualTransformation = visualTransformation,
        textStyle = TextStyle(fontSize = 14.sp, color = Wood.Text),
        shape = RoundedCornerShape(11.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Wood.Well,
            unfocusedContainerColor = Wood.Well,
            focusedBorderColor = Wood.Gold,
            unfocusedBorderColor = Wood.WellEdge,
            cursorColor = Wood.Gold,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** The square icon button in an app bar. */
@Composable
fun IconSquare(description: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        Modifier
            .size(36.dp)
            .clip(shape)
            .background(Wood.Button)
            .border(1.5.dp, Wood.ButtonEdge, shape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Screen title: big Lilita text, an optional small gold part, then [actions]. */
@Composable
fun AppBar(title: String, small: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            Text(title, style = lilita(24f))
            small?.let { Text(it, style = lilita(13f, Wood.Gold), modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)) }
        }
        actions()
    }
}

// ---------------------------------------------------------------- timer row (as on the widget)

private val SlotShape = RoundedCornerShape(9.dp)
private val BarBrush = Brush.verticalGradient(0f to Wood.BarHi, 0.45f to Wood.Bar, 1f to Wood.BarLo)
private val DoneBrush = Brush.verticalGradient(listOf(Wood.DoneHi, Wood.DoneLo))

/** A bundled or player-picked icon from `assets/icons`, or null. */
@Composable
fun gameIcon(names: List<String>, size: Dp): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    return remember(names, px) {
        val icons = WidgetIcons.get(context)
        names.firstNotNullOfOrNull { icons.bitmap(it, px) }?.asImageBitmap()
    }
}

fun fallbackDrawable(icon: FallbackIcon): Int = when (icon) {
    FallbackIcon.BUILDING -> R.drawable.ic_cat_building
    FallbackIcon.TROOP -> R.drawable.ic_cat_troop
    FallbackIcon.SQUAD -> R.drawable.ic_cat_squad
    FallbackIcon.SPELL -> R.drawable.ic_cat_spell
    FallbackIcon.PET -> R.drawable.ic_cat_pet
}

/**
 * One job like the widget draws it: slot, green progress bar, icon, name → level, clock and time, and the
 * gold helper badge. Read-only: helpers and potions are tapped on the widget.
 */
@Composable
fun TimerRow(row: WidgetRow, style: CountdownStyle, modifier: Modifier = Modifier) {
    val running = row.kind == RowKind.RUNNING
    Box(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .clip(SlotShape)
            .background(Wood.Slot)
            .border(1.5.dp, Wood.SlotEdge, SlotShape),
    ) {
        val fill = if (running) row.progress.coerceIn(0f, 1f) else if (row.kind == RowKind.COMPLETED) 1f else 0f
        if (fill > 0f) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(if (running) BarBrush else DoneBrush).alpha(0.92f))
        }
        Row(Modifier.fillMaxHeight().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val icon = gameIcon(row.iconIds.map(Int::toString), 22.dp)
            Box(Modifier.padding(start = 5.dp, end = 6.dp).size(22.dp), contentAlignment = Alignment.Center) {
                if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                else Icon(painterResource(fallbackDrawable(row.fallbackIcon)), contentDescription = null, tint = Wood.Sub, modifier = Modifier.size(20.dp))
            }
            if (row.goblin) {
                Text(
                    "GOBLIN",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(end = 5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Wood.Green)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.name,
                    style = lilita(13.5f, Wood.Text, RowShadow),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (running && row.levelText != null) {
                    // The arrow is a drawable: Lilita One has no → and some phones' fonts mangle it.
                    if (row.showArrow) {
                        Icon(painterResource(R.drawable.ic_arrow), contentDescription = "to level", tint = Wood.Sub, modifier = Modifier.padding(horizontal = 3.dp).size(10.dp))
                    }
                    Text(
                        if (row.showArrow) row.levelText else " ${row.levelText}",
                        style = lilita(11.5f, Wood.Sub, RowShadow),
                        maxLines = 1,
                    )
                }
            }
            if (running) {
                Icon(painterResource(R.drawable.ic_clock), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.padding(start = 6.dp, end = 3.dp).size(12.dp))
                val time = if (style == CountdownStyle.TIME_LEFT) Countdown.text(row.remaining) else row.statusText(style)
                Text(time, style = lilita(13f, Wood.Text, RowShadow), maxLines = 1, modifier = Modifier.padding(end = 6.dp))
            } else {
                Text(row.statusText(style), style = lilita(13f, if (row.kind == RowKind.IDLE) Wood.Idle else Wood.Text, RowShadow), modifier = Modifier.padding(end = 4.dp))
                if (row.kind == RowKind.COMPLETED) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.padding(end = 7.dp).size(14.dp))
                } else Spacer(Modifier.width(4.dp))
            }
            val helper = when (row.button) {
                RowButton.APPRENTICE -> "apprentice"
                RowButton.LAB_ASSISTANT -> "lab_assistant"
                else -> null
            }
            if (helper != null && running) HelperBadge(helper)
        }
    }
}

@Composable
private fun HelperBadge(name: String) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier
            .padding(end = 4.dp)
            .size(24.dp)
            .clip(shape)
            .background(GoldBrush)
            .border(1.5.dp, Wood.GoldEdge, shape),
        contentAlignment = Alignment.Center,
    ) {
        val icon = gameIcon(listOf(name), 18.dp)
        if (icon != null) Image(icon, contentDescription = "helper", modifier = Modifier.size(18.dp))
        else Text("H", color = Wood.GoldInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- bottom navigation

enum class Tab(val label: String, val icon: ImageVector) {
    VILLAGES("Villages", strokeIcon("M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")),
    WIDGETS("Widgets", strokeIcon(roundRect(3f, 3f) + roundRect(13f, 3f) + roundRect(3f, 13f) + roundRect(13f, 13f))),
    ONLINE("Online", strokeIcon("M2 9a15 15 0 0 1 20 0M5 13a10 10 0 0 1 14 0M8.5 16.5a5 5 0 0 1 7 0" + circle(12f, 20f, 1f))),
    SETTINGS("Settings", strokeIcon("M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12" + circle(16f, 6f, 2f) + circle(10f, 12f, 2f) + circle(18f, 18f, 2f))),
    MORE("More", strokeIcon(circle(5f, 12f, 1.5f) + circle(12f, 12f, 1.5f) + circle(19f, 12f, 1.5f))),
}

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"
private fun roundRect(x: Float, y: Float) = "M${x + 2} ${y}h4a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2z"

private fun strokeIcon(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

/** The wooden bottom bar; the selected tab's icon sits in a gold pill. */
@Composable
fun WoodNavBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Wood.Lo, Color(0xFF21170E))))
            .drawBehind { drawRect(Wood.Edge, size = androidx.compose.ui.geometry.Size(size.width, 2.dp.toPx())) }
            .navigationBarsPadding()
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        for (tab in Tab.entries) {
            val on = tab == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val pill = CircleShape
                Box(
                    Modifier
                        .size(width = 48.dp, height = 30.dp)
                        .clip(pill)
                        .then(if (on) Modifier.background(GoldBrush).border(1.5.dp, Wood.GoldEdge, pill) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(tab.icon, contentDescription = null, tint = if (on) Wood.GoldInk else Wood.Dim, modifier = Modifier.size(19.dp))
                }
                Text(tab.label, style = lilita(11.5f, if (on) Wood.Gold else Wood.Dim, null))
            }
        }
    }
}
